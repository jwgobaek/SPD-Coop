package com.shatteredpixel.shatteredpixeldungeon.lan;

import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.ImpVaultTest;
import com.shatteredpixel.shatteredpixeldungeon.CoopMageTest;
import com.shatteredpixel.shatteredpixeldungeon.CoopSession;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.MiningBranchTest;
import com.shatteredpixel.shatteredpixeldungeon.PlayerGrowthTest;
import com.shatteredpixel.shatteredpixeldungeon.SewerSpecialActorTest;
import com.shatteredpixel.shatteredpixeldungeon.StagedInput;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Blob;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Freezing;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.SmokeScreen;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfCleansing;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.elixirs.ElixirOfIcyTouch;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.elixirs.ElixirOfFeatherFall;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.TimekeepersHourglass;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfWarding;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfHealing;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.darts.Dart;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.items.keys.Key;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.StoneOfFear;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.StoneOfAggression;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.StoneOfDeepSleep;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import java.io.File;
import java.lang.ref.WeakReference;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Stream;
import static org.junit.Assert.*;

/** One JVM, one backend, real persistent rooms and two authenticated TCP clients per room. */
public final class MixedRoomStability {
    // Linux test JVM only. Match the process's own inodes before logging a
    // local port. Never copy addresses, process arguments or peer details.
    static void sockets(String phase,int port) throws Exception {
        if (!Boolean.getBoolean("stability.sockets")) return;
        Map<String,String> sockets=new TreeMap<>();
        int count=0;
        try (var files=java.nio.file.Files.list(java.nio.file.Path.of("/proc/self/fd"))) {
            for(var file:files.toArray(java.nio.file.Path[]::new)) {
                try {
                    String link=java.nio.file.Files.readSymbolicLink(file).toString();
                    count++;
                    if(link.startsWith("socket:[")) sockets.put(link.substring(8,link.length()-1),file.getFileName().toString());
                } catch(java.nio.file.NoSuchFileException ignored) { /* closed after list */ }
            }
        }
        long workers=Thread.getAllStackTraces().keySet().stream().filter(t->t.getName().equals("spd-lan-io")).count();
        String head=String.format("SOCKET %d %d %s %d %d %d",ProcessHandle.current().pid(),System.nanoTime(),phase,port,count,workers);
        if(sockets.isEmpty()) System.out.println(head+" - - none 0 none");
        for(String protocol:new String[]{"unix","tcp","tcp6","udp","udp6"}) {
            var path=java.nio.file.Path.of("/proc/self/net",protocol);
            if(!java.nio.file.Files.isRegularFile(path)) continue;
            boolean unix=protocol.equals("unix");
            for(var line:java.nio.file.Files.readAllLines(path)) {
                String[] f=line.trim().split(" +");
                if(f.length<(unix?7:10)) continue;
                String ino=f[unix?6:9];
                if(!sockets.containsKey(ino)) continue;
                int local=unix?0:Integer.parseInt(f[1].substring(f[1].indexOf(':')+1),16);
                System.out.println(head+" "+sockets.remove(ino)+" "+ino+" "+protocol+" "+local+" "+(unix?f[4]+"-"+f[5]:f[3]));
            }
        }
        for(var pair:sockets.entrySet()) System.out.println(head+" "+pair.getValue()+" "+pair.getKey()+" unknown 0 unresolved");
    }

    final Map<String,Integer> verbs=new TreeMap<>();
    final List<Long> latencies=new ArrayList<>();
    final Map<String,List<Long>> latencyByVerb=new TreeMap<>();

    void record(String action,long start) {
        long elapsed=System.nanoTime()-start;
        if (Boolean.getBoolean("stability.intervals"))
            System.out.printf("OBS_ACTION %d %s %d%n",System.nanoTime(),action,elapsed);
        verbs.merge(action,1,Integer::sum);
        latencies.add(elapsed);
        latencyByVerb.computeIfAbsent(action,key->new ArrayList<>()).add(elapsed);
    }

    final List<WeakReference<LanRoom>> closed=new ArrayList<>();
    int rejected,duplicates,rejoins;
    long saveNanos;
    String[] normalRoster;
    private static VaultPublicRoute.Input input(PublicDungeon view,VaultPublicRoute.Guide guide) {
        if (view.source.rows.containsKey("scrollphase")) {
            if ("CHOICE".equals(view.source.rows.get("scrollphase")))
                return new VaultPublicRoute.Input("BOOK_CHOOSE",0,0);
            for (PublicDungeon.Loot gear : view.belongings)
                if (view.source.rows.containsKey("scrollgear"+gear.id))
                    return new VaultPublicRoute.Input("SCROLL_TARGET",0,gear.id);
            return new VaultPublicRoute.Input("SCROLL_CANCEL",0,0);
        }
        if (view.source.rows.containsKey("enchantphase")) {
            if (view.source.rows.get("enchantphase").equals("options"))
                return new VaultPublicRoute.Input("ENCHANT_CHOOSE", 0, 0);
            for (PublicDungeon.Loot gear : view.belongings)
                if (view.source.rows.containsKey("enchantgear"+gear.id))
                    return new VaultPublicRoute.Input("ENCHANT_TARGET", 0, gear.id);
            return new VaultPublicRoute.Input("ENCHANT_CANCEL", 0, 0);
        }
        for(Talent t:Talent.values()) {
            String rank=view.source.rows.get("learn"+t.ordinal());
            String tier=view.source.rows.get("tier"+t.ordinal());
            if(rank!=null && Integer.parseInt(rank)<t.maxPoints() &&
                    Integer.parseInt(view.source.rows.getOrDefault("freepoints"+tier,"0"))>0)
                return new VaultPublicRoute.Input("INVEST_TALENT",t.ordinal(),0);
        }
        if (Boolean.getBoolean("stability.rogue") && "ROGUE".equals(view.heroClass) && !view.monsters.isEmpty()) {
            for (PublicDungeon.Loot item : view.belongings) {
                if ("1".equals(view.source.rows.get("stealth"+item.id)) && item.charges>0
                        && !view.source.rows.containsKey("cloaked"+item.id))
                    return new VaultPublicRoute.Input("CLOAK",0,item.id);
            }
        }
        return guide.choose(view);
    }
    // Deliberately arranged rooms are reported separately from the ordinary start workload.
    static final String[] GROWTH = {"third0","enhanced1","shock0","endure1","blades0","beacon1",
            "recall0","crown0","battery1","cloak0","dart","food","healing","floor","mine"};

    static final String[] WAND_ARTS={"imbue0","volley1","hawk0","direct1","lunge0","spike1","charged0","light1","ward0","blessweapon1","ambush1","freerun0","smoke1","third1","floor","mine"};

    static final String[] TIER_GROWTH = {"holdfast0","holdfast1","scoutshot0","scoutshot1","cleanse0","cleanse1",
            "holylance0","holylance1","deathlesswait0","deathlesswait1","trinitymindmissilehistory0","trinitymindmissilehistory1",
            "spark0","monkfocus1","elestrike0","poisontip0","poisontip1","floor","mine"};
    static final String[] DISCOVERIES = {"trinitybodyhistory0", "trinitybodyhistory1", "trinitymindhistory0",
            "trinitymindhistory1", "trinityspirithistory0", "trinityspirithistory1", "trinityfirehistory0",
            "trinityfirehistory1", "strikeblock0", "strikeblock1", "strikeshock0", "strikeshock1",
            "strikevenom0", "strikevenom1", "heroicenergy0", "heroicenergy1", "food", "floor"};

    static final String[] SHARED_GROWTH = {"bowstone0","bowstone1","bowrank0","bowrank1","bowthrow0","bowthrow1",
            "paladinheal0","paladinheal1","paladinaura0","paladinaura1","prayer0","prayer1","hallow0","hallow1",
            "wall0","wall1","warpwraith0","warpwraith1","hornhit0","hornhit1","cloakring0","cloakring1",
            "packedcloak0","packedcloak1","bookward0","bookward1","spark0","monkfocus1","poisontip0","elestrike1","food","dart","floor","mine"};

    // A cycle of staged starts, each followed by ordinary seat actions. No mutation after START.
    static final String[] RATIONS = {
            "prisonitemcurse0","prisonitemcursekit1","prisonitemcursecast0","prisonitemrunic1",
            "prisonitemlocklinkgold0","prisonitemlocklinkcrystal1","prisonitemphasecast0","prisonitemgrabcast1",
            "readingmorpharttarget0","readingmorphspenttarget1","prisonitemshotback0","prisonitemmakebomb1",
            "readingmirror0","rosesummon1","rosesummon0","prisonitemfuseblast0","prisonitemstancedance0",
            "ringenergy","wardhold0","wardfree1","earthhold1","earthfree0","floor","floor-return","mine"};
    static final String[] FIELD = {"prisonitemmint0","prisonitemmintkit1","prisonitemmintone0","prisonitemmintall1",
            "prisonitemmintenergy1","prisonitemmintbatch0","prisonitemember1","prisonitememberkit0",
            "prisonitemembercall0","prisonitememberrecall1","prisonitemkatana1"};
    static final String[] LOCKS = {"prisonitemlockpickgold0","prisonitemlockpickcrystal1",
            "prisonitemlockgold1","prisonitemlockcrystal0","prisonitemlockdoor1",
            "prisonitemphase0","prisonitemphasekit1","prisonitemphasecast0","prisonitemfuryaxe1",
            "prisonitemgrabcast0","prisonitemrecyclecast1","readingmorpharttarget0","readingmorphspenttarget1",
            "prisonitemshotback0","prisonitemmakebomb1","prisonitemfuseblast0","readingmirror0","rosesummon1","floor","mine"};
    static final String[] RECYCLE = {"prisonitemgrab0","prisonitemgrabkit1","prisonitemgrabcast1","prisonitemgrabpins0",
            "prisonitemcombogloves0","prisonitemcombosai1","prisonitemcombogauntlet0","prisonitemrecycle0","prisonitemrecyclekit1","prisonitemrecyclecast0",
            "prisonitemrecyclecast1","readingmorpharttarget0","readingmorphspenttarget1","prisonitemshotback0",
            "readingmirror0","rosesummon1","floor","mine"};
    static final String[] KEY = {"prisoniteminsert0","prisoniteminsert1","prisonitemshotstar0","prisonitemshotstar1",
            "prisonitemshotback0","prisonitemshotback1","prisonitemshotcube0","prisonitemshotcube1",
            "prisonitemmakebomb0","prisonitemmakebomb1","prisonitemkitbomb0","prisonitemkitbomb1",
            "prisonitemkitbombfull0","prisonitemkitbombfull1","prisonitemfusion0","prisonitemfusion1",
            "prisonitemfusioncast0","prisonitemfusioncast1","readingmorphupperfive1","prisonitemfuseblast0",
            "readingmirror0","rosesummon1","floor","mine"};
    static final String[] FUSES = {"prisonitemfuseignite0","prisonitemfusewait1","prisonitemfuseblast0",
            "prisonitemfusepickup1","prisonitemfuseaway0","prisonitemfusereturn1","prisonitemdartrot0",
            "prisonitemdartclean1","prisonitemdartheal0","prisonitemdarthaste1","prisonitemdartholy0",
            "prisonitemstancedance1","prisonitemstanceguard0","readingmorphupperthree1","readingmorphupperfour0",
            "readingmorphupperfive1","readingmirror0","kitbrew1","rosesummon0","floor","mine"};
    static final String[] ARMBAND = {"prisonitemsteal0","prisonitemstealfull1","prisonitemblowcudgel0","prisonitemblowaxe1",
            "prisonitemblowmace0","prisonitemblowbattle1","prisonitemblowhammer0","prisonitemreachspear1",
            "prisonitemreachglaive0","prisonitemdartcraftcold0","prisonitemdartcold1","prisonitemdartshock0",
            "readingmorphstart1","readingmirror0","kitbrew1","rosesummon1","floor","mine"};
    static final String[] PASSAGE = {"readingpassoffer0","readingpassoffer1","readingblocked0","readingblocked1",
            "readingmorphstart0","readingmorphstart1","readingmirror0","readingprism1",
            "kitbrew0","kitstones1","hourstasis1","rosesummon0","floor","mine"};
    static final String[] READING = {"readingbegin0","readingbegin1","readingspirit0","readingspirit1",
            "readingmirror0","readingmirror1","readingprism0","readingprism1","readingbookdraw0","readingbookdraw1",
            "readingbookalt0","readingbookalt1","kitbrew0","kitstones1","hourstasis1","rosesummon0","floor","mine"};
    static final String[] SPELLBOOK = {"bookadd0","bookadd1","hourstasis0","hourstasis1","physicalrage0","physicaldread1",
            "prisonitemdagger0","prisonitemassassin1","prisonitemscythe0","roseoutfit1","floor","mine"};
    static final String[] PRISON_EQUIPMENT = {"prisonitemchain0", "prisonitemblind1", "prisonitemdirk0",
            "prisonitemsickle1", "prisonitemstamina0", "roseoutfit1", "prisonitemchain1", "prisonitemblind0",
            "prisonitemdirk1", "prisonitemsickle0", "prisonitemstamina1", "floor", "mine"};

    static final String[] ROSE = {"rosesummon0","rosedirect1","roseoutfit0","floor","rosesummon1","rosedirect0","roseoutfit1","mine"};
    static final String[] HORN_FORESIGHT = {"hornstore0","scry1","sandalsroot0","shielddrink1","trinitymindwardcast0",
            "trinitymindgrowcast1","sandalsfeed1","floor","kitbrew1","mine","hornsnack1","scry0","hornstore1","shielddrink0",
            "sandalsroot1","trinitymindwardcast1","trinitymindgrowcast0","seedbrew0"};
    static final String[] RING_EFFECTS = {"weararcana0","wearelements1","wearforce0","wearaim1","wearwealth0","chalice0","chalice1",
            "kitbrew0","healing","floor","mine","trinityspirithistory1","wardhold0","seedbrew1","prick0","prick1","trinitymindearthcast0","trinitymindearthcast1","hornsnack0","hornsnack1","swordcleave0","swordcleave1"};
    static final String[] SUMMONS_AND_RINGS = {"earthhold0","wardhold1","earthfree1","wardfree0",
            "ringenergy","ringaccuracy","kitbrew0","kitvision1","visiondrink1","healing","floor","mine",
            "trinityspirithistory0","trinityspirithistory1"};
    static final String[] WAND_GARDEN = {"regrowth0","wardzap1","kitbrew1","guessstone0","seedbrew0",
            "regrowth1","wardzap0","earthheal0","visiondrink1","kitbrew0","floor","mine",
            "earthtrap0","kitstones1","kitseeds0","kitvision1","earthtrap1"};
    static final String[] EARTH_ALCHEMY = {"earthheal0","kitbrew1","detectstone0","guessstone1","seedbrew0",
            "earthheal1","kitbrew0","visiondrink1","mapread0","wornaugment1","floor","mine"};
    static final String[] RUNE_READING = {"detectstone0","guessstone1","fearstone0","seedbrew1","mapread0","cauldron1",
            "detectstone1","guessstone0","visiondrink1","bloodzap0","wornaugment1","maprecall0","floor","mine"};
    static final String[] RUNE_EFFECTS = {"fearstone0","fearstone1","visiondrink0","visiondrink1",
            "corruptzap0","corruptzap1","maprecall0","mapread1","seedbrew1","exoticbrew0","floor","mine"};
    static final String[] SEED_ALCHEMY = {"seedbrew0","seedbrew1","exoticbrew0","exoticbrew1","bloodzap0","bloodzap1",
            "healing","stasishold0","stasisrelease1","trinitymindraycast0","mine"};
    static final String[] CAULDRON = {"cauldron0", "cauldron1", "gaswait0", "gaswait1",
            "stasishold0", "stasisrelease1", "scrolltarget0", "scrollapply1", "readlullaby1", "floor", "mine"};

    static final String[] ORIGINAL_ITEMS = {"bowthrowBlooming0","bowthrowElastic1","bowthrowLucky0","bowthrowUnstable1",
            "bowthrowCorrupting0","bowthrowGrim1","readlullaby0","recalllullaby1","trinitybloomhistory0",
            "stasishold1","stasisrelease0","scrolltarget1","scrollapply0","floor","mine"};

    static final String[] STASIS_WARP = {"stasisrank0","stasishold1","stasisrelease0","warppropose1","warpreturn0",
            "scrolltarget1","scrollapply0","bowthrow1","rayblast0","lifelink1","food","floor","mine"};
    static final String[] ENCHANTMENT = {"scrollread0","scrollread1","scrolltarget0","scrolltarget1","scrollapply0",
            "scrollabort1","eagleview0","eagleview1","remoteplace0","rayblast1","ninjalog1",
            "divineshield1","lifelink0","beamingray1","bowthrow0","spark1","hallow0","feint1","food","dart","floor","mine"};

    static final String[] CACHE_GROWTH = {"cacheinvest0","cacheinvest1","trinityblockhistory0","trinityblockhistory1",
            "strikekinetic0","strikekinetic1","strikebloom0","strikebloom1","readrecharge0","readrecharge1","recallrecharge0","recallrecharge1","food","floor"};

    static final String[] SELECTORS = {"intuition0","intuition1","recallid0","recallid1",
            "trinityselect0","trinityselect1","trinitymindselect0","trinitymindselect1",
            "trinityspiritselect0","trinityspiritselect1","trinity0","trinity1",
            "trinitymind0","trinitymind1","trinityspirit0","trinityspirit1"};
    static final String[] SEAL_ARTS = {"sealdetach0","sealattach1","sealkeep0","sealtransfer1","rationthrow0","challenge1",
            "elestrike0","feint1","ascendform0","trinity1","trinitymind0","trinityspirit1","lightally0","lightorder1",
            "monkflurry0","monkdash1","monkdragonkick0","monkmeditate1","intuition0","bless1","recallid0","spark1","floor","mine"};
    static final String[] FROST_SENSES = {"iceimbue0", "ice1", "iceblast0", "icevolley1", "markdeath0", "clone1",
            "orderclone0", "stance1", "guardshield0", "lightshield1", "divinesense0", "sunray1",
            "radiance0", "smite1", "swap0", "monkfocus1", "floor", "mine"};

    static String stageClass(String stage,int seat) {
        if (stage==null) return seat==0 && Boolean.getBoolean("stability.rogue")?"ROGUE":seat==0?"MAGE":"HUNTRESS";
        if (stage.matches("(scrollread|scrolltarget|scrollapply|scrollabort|eagleview)[01]")) return "HUNTRESS";
        if (com.shatteredpixel.shatteredpixeldungeon.BowEffectsTest.isThrowFixture(stage)) return "HUNTRESS";
        if (stage.matches("(readlullaby|recalllullaby|trinitybloomhistory)[01]")) return "CLERIC";
        if (stage.startsWith("mapread") || stage.startsWith("maprecall")) return "CLERIC";
        if (stage.matches("(earthhold|earthfree|wardhold|wardfree)[01]")) return "CLERIC";
        if (stage.startsWith("stasis") || stage.startsWith("trinitymindward") || stage.startsWith("trinitymindgrow") || stage.startsWith("trinitymindearth") || stage.startsWith("trinitymindray")) return "CLERIC";
        if (stage.startsWith("warppropose") || stage.startsWith("warpreturn")) return "MAGE";
        if (stage.startsWith("ninjalog")) return "ROGUE";
        if (stage.startsWith("cacheinvest")) return seat == stage.charAt(stage.length()-1)-'0' ? "ROGUE" : "MAGE";
        if (stage.matches("(remoteplace|rayblast|warpwraith|hornhit|spark|ice|iceimbue|iceblast|icevolley|imbue|volley)[01]")) return "MAGE";
        if (stage.matches("prisonitem(katana|runic|furyaxe|dagger|assassin|scythe|dirk|sickle|stance[a-z]+|combo[a-z]+|blow[a-z]+|reach[a-z]+)[01]")) return "DUELIST";
        if (stage.matches("(swordcleave|strikekinetic|strikebloom|strikeblock|strikeshock|strikevenom|heroicenergy|challenge|elestrike|feint|monkflurry|monkdash|monkdragonkick|monkmeditate|swap|monkfocus|stance|guardshield|lunge|spike|charged)[01]")) return "DUELIST";
        if (stage.matches("(beamingray|lifelink|divineshield|bookward|paladinheal|paladinaura|prayer|hallow|wall|holylance|cleanse|trinitymindmissilehistory|trinityblockhistory|readrecharge|recallrecharge|trinitybodyhistory|trinitymindhistory|trinityspirithistory|trinityfirehistory|trinity|trinityselect|trinitymind|trinitymindselect|trinityspirit|trinityspiritselect|lightally|lightorder|ascendform|intuition|bless|recallid|radiance|smite|divinesense|sunray|lightshield|light|ward|blessweapon)[01]")) return "CLERIC";
        if (stage.matches("(bowstone|bowrank|bowthrow|poisontip|scoutshot|hawk|direct)[01]") || stage.startsWith("blades")) return "HUNTRESS";
        if (stage.matches("(cloakring|packedcloak|markdeath|clone|orderclone|cloak|ambush|freerun|smoke)[01]")) return "ROGUE";
        if (stage.startsWith("beacon") || stage.startsWith("recall") || stage.startsWith("battery")) return "MAGE";
        return "WARRIOR";
    }

    static VaultPublicRoute.Input arrange(String stage) {
        CoopSession room=Dungeon.coop;
        Hero h=room.hero(room.activeSeat());
        int cell=h.pos;
        String verb;
        switch(stage) {
        case "gaswait0": case "gaswait1": {
            int seat = stage.charAt(stage.length()-1)-'0';
            Hero caster = room.hero(seat);
            var wand = new com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfCorrosion();
            wand.onZap(caster, new com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica(
                    caster.pos, caster.pos, com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica.STOP_TARGET));
            return new VaultPublicRoute.Input("WAIT",0,0);
        }
        case "floor-return":
            com.shatteredpixel.shatteredpixeldungeon.SewerDepthTest.gate(room,true);
            cell=Dungeon.level.entrance();
            SewerSpecialActorTest.atGate(room,cell);
            verb="TRAVEL";
            break;
        case "floor":
            cell=Dungeon.level.getTransition(LevelTransition.Type.REGULAR_EXIT).cell();
            SewerSpecialActorTest.atGate(room,cell);
            if (furnish!=null) provision(room);
            verb="TRAVEL";
            break;
        case "mine":
        case "timed-mine":
            cell=MiningBranchTest.prepareBoundary(room,"gnoll-enter");
            if (stage.equals("timed-mine")) {
                Hero sleeper=room.hero(0), summoner=room.hero(1);
                TimekeepersHourglass glass=new TimekeepersHourglass();
                assertNull(sleeper.belongings.artifact);
                sleeper.belongings.artifact=glass;
                room.ownership.claim(glass,room.player(0));
                glass.activate(sleeper);
                WandOfWarding wand=new WandOfWarding();
                wand.identify(false);
                assertTrue(wand.collect(summoner.belongings.backpack));
                room.ownership.claim(wand,room.player(1));
                if (Boolean.getBoolean("stability.compound")) provision(room);
            }
            verb="TRAVEL";
            break;
        case "ringenergy": case "ringaccuracy":
            CoopMageTest.encounter(room, room.activeSeat());
            Item ring=stage.equals("ringenergy") ? new com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfEnergy()
                    : new com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfAccuracy();
            ring.upgrade().identify(false);
            com.shatteredpixel.shatteredpixeldungeon.MultiAlchemyTest.pick(room,room.activeSeat(),ring);
            verb="EQUIP"; cell=0;
            break;
        case "dart": case "healing": case "food":
            cell=CoopMageTest.encounter(room,room.activeSeat()).pos;
            if (!stage.equals("food")) {
                Item item=stage.equals("dart")?new Dart():new PotionOfHealing();
                item.identify();
                if(item instanceof Dart) item.quantity(4);
                assertTrue(item.collect(h.belongings.backpack));
                room.ownership.claim(item,room.player(room.activeSeat()));
            }
            verb=stage.equals("dart")?"THROW":stage.equals("healing")?"DRINK":"EAT";
            if(!stage.equals("dart")) cell=0;
            break;
        default:
            boolean paired = stage.startsWith("paired-exotic");
            String nativeStage = paired ? "exoticbrew" + stage.charAt(stage.length()-1) : stage;
            StagedInput staged=PlayerGrowthTest.stage(room,nativeStage);
            if (paired) {
                int peer = 1-room.activeSeat();
                Item second = new com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfUpgrade();
                assertTrue(second.collect(room.hero(peer).belongings.backpack));
                room.ownership.claim(second,room.player(peer));
                room.observe(peer);
            }
            verb=staged.verb;
            cell=staged.cell;
        }
        return new VaultPublicRoute.Input(verb,cell,0);
    }

    static VaultPublicRoute.Input fromView(PublicDungeon view,VaultPublicRoute.Input staged,String stage) {
        String verb=staged.action;
        if (stage!=null && stage.startsWith("prisonitemshot") && verb.equals("THROW")) {
            long id=view.belongings.stream().filter(it -> it.kind.equals("MISSILE") && view.actions(it).contains(verb)).findFirst().orElseThrow().id;
            return new VaultPublicRoute.Input(verb,staged.cell,id);
        }
        if (stage!=null && stage.startsWith("prisonitemfuse") && verb.equals("THROW")) {
            long id=view.belongings.stream().filter(it->view.source.rows.containsKey("trialthrow"+it.id)
                    && view.actions(it).contains(verb)).findFirst().orElseThrow().id;
            return new VaultPublicRoute.Input(verb,staged.cell,id);
        }
        if (verb.equals("PICK_UP")) return new VaultPublicRoute.Input(verb,staged.cell,view.floor.get(staged.cell).id);
        if (verb.equals("SCROLL_TARGET")) return new VaultPublicRoute.Input(verb,staged.cell,
                view.belongings.stream().filter(it->it.slot.equals(stage!=null && stage.matches("readingmorph(art|spent).*")?"ARTIFACT":"WEAPON") && view.source.rows.containsKey("scrollgear"+it.id))
                        .findFirst().orElseThrow().id);
        long item=0;
        if (verb.equals("BREW_ALCHEMIZE") || verb.equals("BREW_ELEMENTAL")) {
            String marker = verb.equals("BREW_ALCHEMIZE") ? "alstone" : "embercost";
            item=view.belongings.stream().filter(it -> view.source.rows.containsKey(marker+it.id)).findFirst().orElseThrow().id;
        }
        if (verb.matches("(CASH|ENERGY)_(ALL|ONE)"))
            item=view.belongings.stream().filter(it -> view.actions(it).contains("ALCHEMIZE")).findFirst().orElseThrow().id;
        if (verb.startsWith("ROSE_")) item=view.belongings.stream()
                .filter(it -> view.actions(it).contains(verb)).findFirst().orElseThrow().id;
        if (verb.equals("EQUIP")) item=view.belongings.stream()
                .filter(it->(it.kind.equals("RING") || it.kind.equals("CHALICE")) && view.actions(it).contains(verb)).findFirst().orElseThrow().id;
        if (verb.equals("BREW_SEEDS") || verb.equals("BREW_ENCHANTMENT")) {
            String key=verb.equals("BREW_SEEDS") ? "brewseed" : "brewexotic";
            item=view.belongings.stream().filter(it->view.source.rows.containsKey(key+it.id)).findFirst().get().id;
        }
        if (verb.equals("BREW_CURSE") || verb.equals("BREW_PHASE") || verb.equals("BREW_GRAB") || verb.equals("BREW_RECYCLE") || verb.equals("BREW_BOMB") || verb.equals("BREW_INFUSION")) {
            String key = verb.equals("BREW_CURSE") ? "curseshard" : verb.equals("BREW_PHASE") ? "phasecost" : verb.equals("BREW_GRAB") ? "grabcost" : verb.equals("BREW_RECYCLE") ? "recyclecost" : verb.equals("BREW_BOMB") ? "basebomb" : "infusion";
            item=view.belongings.stream().filter(it->view.source.rows.containsKey(key+it.id)).findFirst().orElseThrow().id;
        }
        if (verb.equals("BREW_EXOTIC")) item=view.belongings.stream()
                .filter(it->view.source.rows.containsKey("exoticrecipe"+it.id)).findFirst().get().id;
        if (verb.equals("BREW_RUNESTONES")) item=view.belongings.stream()
                .filter(it->view.source.rows.containsKey("brew"+it.id)).findFirst().get().id;
        if (verb.equals("READ_SCROLL")) item=view.belongings.stream().filter(it->view.actions(it).contains(verb)).findFirst().get().id;
        if (verb.equals("ENCHANT_TARGET")) item=view.belongings.stream().filter(it->view.source.rows.containsKey("enchantgear"+it.id)).findFirst().get().id;
        if (verb.equals("SHOOT")) item=view.belongings.stream().filter(it->it.kind.equals("BOW")).findFirst().get().id;
        if (verb.matches("STASIS|BEAMING_RAY|LIFE_LINK|DIVINE_INTERVENTION|LAY_ON_HANDS|AURA_OF_PROTECTION|MNEMONIC_PRAYER|HALLOWED_GROUND|WALL_OF_LIGHT|HOLY_LANCE|CLEANSE|BODY_FORM|MIND_FORM|SPIRIT_FORM|BLESS|HOLY_INTUITION|RECALL_INSCRIPTION|SMITE|RADIANCE|DIVINE_SENSE|SUNRAY|SHIELD_OF_LIGHT|GUIDING_LIGHT|HOLY_WEAPON|HOLY_WARD")) item=view.belongings.stream().filter(it->view.actions(it).contains("CAST")).findFirst().get().id;
        if (verb.equals("TRINITY_MIND") || verb.equals("TRINITY_SPIRIT"))
            item=view.belongings.stream().filter(it->view.actions(it).contains("ARMOR_ABILITY")).findFirst().get().id;
        if (verb.equals("DETACH_SEAL") || verb.equals("AFFIX_SEAL") || verb.endsWith("_GLYPH")) {
            String visible=verb.equals("DETACH_SEAL") ? verb : "AFFIX_SEAL";
            item=view.belongings.stream().filter(it->view.actions(it).contains(visible)).findFirst().get().id;
        }
        if(Arrays.asList("CALL_ELEMENTAL","INSERT","CURSE_INFUSE","INFUSE","PHASE_SHIFT","GRAB","RECYCLE","BOOK_READ","BOOK_ADD","TIME_STASIS","TIP_DART","STEAL","CHAIN_CAST","ROOT_AIM","FEED_SEED","ROOT_SELF","SCRY","STORE_FOOD","SNACK","PRICK","DETECT_MAGIC","GUESS_ITEM","AUGMENT_GEAR","ENCHANT_BOW","READ_RECHARGING","READ_LULLABY","WEAPON_ABILITY","IMBUE","THROW","EAT","DRINK","ZAP","USE_CROWN","CLOAK","ARMOR_ABILITY").contains(verb)) {
            item=view.belongings.stream().filter(it->view.actions(it).contains(verb))
                    .filter(it->stage==null || !stage.startsWith("prisonitemdart") || it.kind.equals("DART"))
                    .filter(it->!verb.equals("THROW") || it.kind.equals("THROW_STONE") || it.kind.equals("DART") || it.kind.equals("SPIKE") || it.kind.equals("STONE") || it.kind.equals("FOOD") && view.heroClass.equals("WARRIOR"))
                    .findFirst().orElseThrow(()->new AssertionError("missing public action "+verb)).id;
        }
        return new VaultPublicRoute.Input(verb,staged.cell,item);
    }

    // Once inside the arranged branch, select both actions from the acting seat's public view.
    private VaultPublicRoute.Input mineInput(PublicDungeon view, int request) {
        for (PublicDungeon.Loot item : view.belongings) {
            if (!verbs.containsKey("TIME_STASIS") && view.actions(item).contains("TIME_STASIS"))
                return new VaultPublicRoute.Input("TIME_STASIS",0,item.id);
            if (verbs.containsKey("ZAP") || !view.actions(item).contains("ZAP")) continue;
            int cell=nearbyMineSpace(view);
            if (cell>=0) return new VaultPublicRoute.Input("ZAP",cell,item.id);
        }
        if (request%4==0) {
            int space=nearbyMineSpace(view);
            if (space>=0) return new VaultPublicRoute.Input("MOVE",space,0);
        }
        return new VaultPublicRoute.Input("WAIT",0,0);
    }

    // Isolated load fixture, installed once before the clients are released.
    // The public driver below has no reference back to the fixture or the live world.
    public static java.util.function.Consumer<CoopSession> furnish;
    // Opt-in combat load fixture. All staging ends before the first receipt.
    private static final boolean SKIRMISH=Boolean.getBoolean("stability.skirmish");
    // A separate fixture. Do not mix its damage, latency or action mix into the baseline.
    private static final boolean OVERLAP=Boolean.getBoolean("stability.transferCombat");
    private static final boolean TRAINING=Boolean.getBoolean("stability.insight");
    private static void provision(CoopSession room) {
        if (TRAINING) {
            // Issue the supplies once. All subsequent choices use the seat's public snapshot.
            for(Item i:new Item[]{new com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfStrength(),
                    new com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfIdentify().identify(false),
                    new com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfUpgrade().identify(false)}) {
                assertTrue(i.collect(room.hero(0).belongings.backpack));
                room.ownership.claim(i,room.player(0));
            }
        }
        if (OVERLAP) {
            assertTrue(SKIRMISH);
            var knives=new com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.ThrowingKnife();
            knives.identify(false);
            assertTrue(knives.collect(room.hero(0).belongings.backpack));
            room.ownership.claim(knives,room.player(0));
        }
        if (SKIRMISH) {
            room.hero(0).HT=room.hero(0).HP=1500;
            room.hero(1).HT=Integer.getInteger("stability.recoveryHealth",20);
            room.hero(1).HP=4;
            for(int i=0;i<4;i++) {
                var ankh=new com.shatteredpixel.shatteredpixeldungeon.items.Ankh();
                room.ownership.claim(ankh,room.player(1));
                assertTrue(ankh.collect(room.hero(1).belongings.backpack));
            }
        }
        Hero user=room.hero(1);
        var kit=new com.shatteredpixel.shatteredpixeldungeon.items.artifacts.AlchemistsToolkit();
        assertNull(user.belongings.artifact);
        kit.upgrade(10);
        kit.identify(false);
        user.belongings.artifact=kit;
        room.ownership.claim(kit,room.player(1));
        kit.activate(user);
        kit.charge(user,24);
        Dungeon.energy+=40;
        for (int i=0;i<2;i++) {
            int units=Integer.getInteger("stability.foodUnits",16);
            if(units<1 || units>128) throw new IllegalArgumentException("Starting ration count");
            var food=Boolean.getBoolean("stability.supplies")
                    ? (i==0?new com.shatteredpixel.shatteredpixeldungeon.items.food.ChargrilledMeat()
                           :new com.shatteredpixel.shatteredpixeldungeon.items.food.StewedMeat()).quantity(units)
                    : new com.shatteredpixel.shatteredpixeldungeon.items.food.Food().quantity(units);
            System.out.printf("SUPPLY seat=%d food=%s units=%d%n",i,food.getClass().getSimpleName(),units);
            if (Boolean.getBoolean("stability.startHungry"))
                room.hero(i).buff(com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Hunger.class).satisfy(-300);
            room.ownership.claim(food,room.player(i));
            assertTrue(food.collect(room.hero(i).belongings.backpack));
        }
        for (Item item:new Item[]{new com.shatteredpixel.shatteredpixeldungeon.plants.Firebloom.Seed().quantity(100),
                new com.shatteredpixel.shatteredpixeldungeon.items.stones.StoneOfBlink().quantity(10)}) {
            assertTrue(item.collect(user.belongings.backpack));
            room.ownership.claim(item,room.player(1));
        }
        if (Boolean.getBoolean("stability.partyCare")) {
            // Staged supplies, issued before the first network action only.
            for (int i=0;i<2;i++) {
                for (Item extra:new Item[]{new com.shatteredpixel.shatteredpixeldungeon.items.Ankh(),
                        new PotionOfHealing().identify(false).quantity(6)}) {
                    assertTrue(extra.collect(room.hero(i).belongings.backpack));
                    room.ownership.claim(extra,room.player(i));
                }
            }
        }
        var ring=new com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfEnergy();
        ring.identify(false);
        assertTrue(ring.collect(room.hero(0).belongings.backpack));
        room.ownership.claim(ring,room.player(0));
        // A shared key and chest left on the original floor, before it goes dormant.
        var origin=room.hero(0);
        boolean chest=false;
        int enemies=0;
        for (int offset : com.watabou.utils.PathFinder.NEIGHBOURS8) {
            int at=origin.pos+offset;
            if (!Dungeon.level.passable[at] || Actor.findChar(at)!=null || Dungeon.level.traps.get(at)!=null
                    || Dungeon.level.heaps.get(at)!=null || Dungeon.level.getTransition(at)!=null) continue;
            if(chest) {
                var rat=new com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat();
                if (SKIRMISH) rat.HT=rat.HP=OVERLAP ? Integer.getInteger("stability.targetHealth",650) : 430;
                rat.pos=at;
                com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene.add(rat);
                if (++enemies==2) break;
                continue;
            }
            Dungeon.level.drop(new com.shatteredpixel.shatteredpixeldungeon.items.food.Food(),at)
                    .type=com.shatteredpixel.shatteredpixeldungeon.items.Heap.Type.LOCKED_CHEST;
            com.shatteredpixel.shatteredpixeldungeon.journal.Notes.add(
                    new com.shatteredpixel.shatteredpixeldungeon.items.keys.GoldenKey(Dungeon.depth));
            chest=true;
        }
        assertTrue("Missing chest",chest);
        if (furnish!=null) furnish.accept(room);
        if (Boolean.getBoolean("stability.ember")) {
            // The first floor is about to go dormant. A pickup on return
            // must release this local, suspended effect through the wire.
            int cell=room.hero(0).pos;
            assertNull(Dungeon.level.heaps.get(cell));
            Dungeon.level.drop(new PotionOfCleansing().identify(false),cell);
            com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene.add(Blob.seed(cell,3,Freezing.class));
            int entrance=Dungeon.level.entrance();
            com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene.add(Blob.seed(entrance,3,SmokeScreen.class));
            for(int seat=0;seat<2;seat++) {
                Item drink=seat==0 ? new ElixirOfIcyTouch() : new ElixirOfFeatherFall();
                assertTrue(drink.identify(false).collect(room.hero(seat).belongings.backpack));
                room.ownership.claim(drink,room.player(seat));
            }
            System.out.println("EMBER seeded depth="+Dungeon.depth+" cell="+cell);
        }
    }

    private final java.util.Set<String> trialShots=new java.util.HashSet<>();
    private int swaps, casts, stases, attempts, shots;
    private final int[] nextCall = new int[2];
    private boolean triedRescue;
    private final java.util.Set<Integer> triedMeals=new java.util.HashSet<>();
    private int rescues;
    private VaultPublicRoute.Input activity(PublicDungeon v,int request) {
        if (Boolean.getBoolean("stability.partyCare")) {
            if ((!triedRescue || SKIRMISH && rescues<5) && v.ally>=0 && v.visible(v.ally)
                    && VaultPublicRoute.adjacent(v.pos,v.ally,v.width)
                    && "DOWNED".equals(v.source.rows.get("allylife"))) {
                triedRescue=true;
                rescues++;
                return new VaultPublicRoute.Input("REVIVE",v.ally,0);
            }
            if ((!SKIRMISH || v.hp>4 || rescues>=2) && v.hp*2<v.maxHp) for (var item:v.belongings) {
                if ("HEALING".equals(item.kind) && v.actions(item).contains("DRINK"))
                    return new VaultPublicRoute.Input("DRINK",v.pos,item.id);
            }
        }
        if (Boolean.getBoolean("stability.ember")) {
            if(v.depth==1 && v.floor.containsKey(v.pos) && request<160) {
                var heap=v.floor.get(v.pos);
                if(trialShots.add("pickup/"+heap.id))
                    return new VaultPublicRoute.Input("PICK_UP",v.pos,heap.id);
            }
            for(var i:v.belongings) if(i.kind.equals("POTION") && v.actions(i).contains("DRINK")
                    && (i.sprite==com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet.ELIXIR_ICY
                    || i.sprite==com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet.ELIXIR_FEATHER)
                    && trialShots.add("elixir/"+i.sprite)) {
                System.out.println("EMBER offered sprite="+i.sprite+" request="+request);
                return new VaultPublicRoute.Input("DRINK",0,i.id);
            }
        }
        if (Boolean.getBoolean("stability.startHungry")) {
            for (var food:v.belongings) {
                if (food.sprite!=com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet.STEAK
                        && food.sprite!=com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet.STEWED) continue;
                if (v.actions(food).contains("EAT") && triedMeals.add(food.sprite)) {
                    System.out.printf("MEAL n=%d type=%d count=%d%n",request,food.sprite,food.quantity);
                    return new VaultPublicRoute.Input("EAT",v.pos,food.id);
                }
            }
        }
        if(TRAINING && (!Boolean.getBoolean("stability.trainAfterRescue") || rescues>=2)) for(var source:v.belongings) {
            if ("strength".equals(v.source.rows.get("bottle"+source.id)) && v.actions(source).contains("DRINK"))
                return new VaultPublicRoute.Input("DRINK",0,source.id);
            if(!source.kind.matches("IDENTIFY|UPGRADE") || !v.actions(source).contains(source.kind)) continue;
            for(var target:v.belongings) {
                boolean wanted=source.kind.equals("IDENTIFY") ?
                        "unknown".equals(v.source.rows.get("bottle"+target.id)) : target.slot.equals("ARMOR");
                if(!wanted) continue;
                int selected=v.scrollTarget(target,source.kind);
                if(selected>0) return new VaultPublicRoute.Input(source.kind,selected,source.id);
            }
        }
        if(OVERLAP && shots<3 && rescues>=2) {
            for(int cell:new java.util.TreeSet<>(v.monsters.keySet())) {
                if(!v.visible(cell) || !VaultPublicRoute.Guide.enemy(v,cell)
                        || VaultPublicRoute.adjacent(v.pos,cell,v.width)) continue;
                for(var stack:v.belongings) if(stack.kind.equals("KNIFE") && v.actions(stack).contains("THROW")) {
                    if(Boolean.getBoolean("trial.clearThrows")
                            && !VaultPublicRoute.Guide.publicShot(v,v.pos,cell,false,v.ally)) {
                        System.out.printf("BLOCKED_LINE pos=%d target=%d depth=%d%n",v.pos,cell,v.depth);
                        continue;
                    }
                    if(!trialShots.add(v.depth+"/"+v.pos+"/"+cell)) continue;
                    shots++;
                    return new VaultPublicRoute.Input("THROW",cell,stack.id);
                }
            }
        }
        for(int p:v.monsters.keySet()) if(VaultPublicRoute.Guide.enemy(v,p)
                && VaultPublicRoute.adjacent(v.pos,p,v.width))
            return new VaultPublicRoute.Input("ATTACK",p,0);
        if (v.branch==0) for (int i=0;i<9;i++) {
            int p=v.pos+(i%3-1)+(i/3-1)*v.width;
            if (p!=v.pos && "LOCKED_CHEST".equals(v.source.rows.get("h"+p)))
                return new VaultPublicRoute.Input("OPEN",p,0);
        }
        if (v.buffs.contains(com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator.HUNGER)
                || v.buffs.contains(com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator.STARVATION)) {
            for (var it:v.belongings) if ("FOOD".equals(it.kind) && v.actions(it).contains("EAT"))
                return new VaultPublicRoute.Input("EAT",v.pos,it.id);
        }
        if (furnish!=null) {
            int reader=Integer.parseInt(v.source.rows.get("active"));
            if (request>=nextCall[reader]) {
                for (var stack:v.belongings) if (v.actions(stack).contains("CALL_ELEMENTAL")) {
                    for (var it:v.belongings) {
                        String reagent=v.source.rows.get("elementtarget"+it.id);
                        if (reagent!=null) {
                            nextCall[reader]=request+1;
                            return new VaultPublicRoute.Input("IMBUE",Integer.parseInt(reagent),stack.id);
                        }
                    }
                    nextCall[reader]=request+64;
                    return new VaultPublicRoute.Input("CALL_ELEMENTAL",0,stack.id);
                }
            }
        }
        long stone=0,spell=0;
        int ingredient=0;
        for(var it:v.belongings) {
            var verbs=v.actions(it);
            if ((stases==0 || request>=stases*80) && verbs.contains("TIME_STASIS")) {
                stases++;
                return new VaultPublicRoute.Input("TIME_STASIS",0,it.id);
            }
            if ((casts==0 || request>=casts*53) && verbs.contains("ZAP") && it.charges>0) {
                int cell=nearbyMineSpace(v);
                if (cell>=0) {
                    casts++;
                    return new VaultPublicRoute.Input("ZAP",cell,it.id);
                }
            }
            if (it.kind.equals("RING") && request>=swaps*17) {
                String action=it.slot.equals("BAG") ? "EQUIP" : "UNEQUIP";
                if (verbs.contains(action)) {
                    swaps++;
                    return new VaultPublicRoute.Input(action,0,it.id);
                }
            }
            if(v.source.rows.containsKey("alstone"+it.id)) stone=it.id;
            if(v.source.rows.containsKey("alseed"+it.id) && v.source.rows.containsKey("convert"+it.id))
                ingredient=Integer.parseInt(v.source.rows.get("convert"+it.id).split(",")[0]);
            if(verbs.contains("ALCHEMIZE")) spell=it.id;
        }
        if(ingredient!=0 && request>=attempts*13 && (stone!=0 || spell!=0)) {
            attempts++;
            return spell!=0 ? new VaultPublicRoute.Input("ENERGY_ONE",ingredient,spell)
                    : new VaultPublicRoute.Input("BREW_ALCHEMIZE",-1,stone);
        }
        return new VaultPublicRoute.Input("WAIT",v.pos,0);
    }

    private static int nearbyMineSpace(PublicDungeon view) {
        for (int dy=-1;dy<=1;dy++) for (int dx=-1;dx<=1;dx++) {
            int cell=view.pos+dx+dy*view.width;
            if (cell==view.pos || cell==view.ally || !view.visible(cell) || view.monsters.containsKey(cell)) continue;
            int terrain=view.terrain(cell);
            if (terrain==Terrain.EMPTY || terrain==Terrain.EMPTY_DECO || terrain==Terrain.EMPTY_SP) return cell;
        }
        return -1;
    }

    // Host-thread-only diagnostics. These records are never sent to the guide or a peer.
    private final Queue<FutureTask<String>> probes=new ConcurrentLinkedQueue<>();
    private static Object field(Object o,String key) throws ReflectiveOperationException {
        var f=o.getClass().getDeclaredField(key);
        f.setAccessible(true);
        return f.get(o);
    }

    private String probe(LanRoom room,int seat,VaultPublicRoute.Input move) throws Exception {
        var sample=new FutureTask<String>(() -> {
            Object sync=field(room,"sync");
            var view=(SeatProjection)field(((Object[])field(sync,"seats"))[seat],"view");
            Item item=view.resolve(move.item);
            var game=Dungeon.coop;
            Hero h=game.hero(seat);
            String reason="unresolved";
            int impact=-1;
            if (move.action.equals("THROW")) {
                // Do not call MissileWeapon.throwPos: shared enchantment may draw RNG.
                impact=new com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica(h.pos,move.cell,
                        com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica.PROJECTILE).collisionPos;
                if (item==null || !h.belongings.backpack.contains(item) || game.ownership.owner(item)!=game.player(seat))
                    reason="ownership.item";
                else if (!game.knowledge(h).visible(move.cell)) reason="sight.target";
                else if (CoopSession.basicMissile(item)) {
                    if(!game.missileLandingAllowed(h,move.cell)) reason="landing.target";
                    else if(impact!=move.cell && !h.hasTalent(Talent.SHARED_ENCHANTMENT)
                            && !((com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon)item).hasEnchant(
                                com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Projecting.class,h))
                        reason="path.obstructed";
                } else if(!game.knowledge(h).visible(impact)) reason="sight.impact";
                else if(!CoopSession.supportedLanding(impact)) reason="landing.impact";
                else if (item instanceof StoneOfFear || item instanceof StoneOfAggression || item instanceof StoneOfDeepSleep) {
                    // These runestones use Item.throwPos, including a nearer intercepted impact.
                    Char recipient=Actor.findChar(impact);
                    if (recipient==game.hero(1-seat)) reason="policy.peer";
                    else if (recipient!=null && (!(recipient instanceof Mob) || !CoopSession.basicMob(recipient)
                            || recipient.alignment!=Char.Alignment.ENEMY)) reason="policy.recipient";
                }
            }
            if (move.action.equals("MOVE")) {
                int cell=move.cell;
                var level=Dungeon.level;
                var heap=level.heaps.get(cell);
                var safe=CoopSession.class.getDeclaredMethod("safeFloor",int.class,boolean.class);
                safe.setAccessible(true);
                if (!view.current.rows.containsKey("t"+cell)) reason="sight.tile";
                else if (!level.insideMap(cell) || !level.adjacent(h.pos,cell)) reason="path.distance";
                else if (!(boolean)safe.invoke(game,cell,true)) reason="landing.terrain";
                else if (Actor.findChar(cell)!=null) reason="landing.occupied";
                else if (h.rooted) reason="state.rooted";
                else if (heap!=null && !heap.type.name().matches("HEAP|FOR_SALE")) reason="landing.heap";
            }
            if (move.action.equals("PICK_UP")) {
                var heap=Dungeon.level.heaps.get(h.pos);
                if (item==null) reason="ownership.handle";
                else if (move.cell!=h.pos || heap==null || heap.hidden || heap.peek()!=item) reason="state.heap";
                else if (game.ownership.owner(item)!=0 && game.ownership.owner(item)!=game.player(seat))
                    reason="ownership.peer";
                else if (item instanceof Key && (Dungeon.branch!=0 || ((Key)item).depth!=Dungeon.depth))
                    reason="policy.keyFloor";
                else if (item.getClass().getSimpleName().matches("Guidebook|GuidePage|Stylus"))
                    reason="policy.unsupported";
                else if (!h.belongings.backpack.canHold(item)) reason="state.capacity";
            }
            String state="version="+view.current.version+" turn="+game.turn()+" time="+Actor.now()
                    +" delay="+h.cooldown()+" pos="+h.pos+" qty="+(item==null?0:item.quantity())
                    +" hp="+h.HP+" rng="+Arrays.hashCode(com.watabou.utils.Random.worldState());
            return "seed="+field(room,"seed")+" handle="+move.item+" type="+(item==null?"-":item.getClass().getSimpleName())
                    +" id="+(item==null || game.ownership.owner(item)==0?0:game.ownership.identity(item))
                    +" impact="+impact+" diagnostic="+reason+" "+state;
        });
        probes.add(sample);
        return sample.get(5,TimeUnit.SECONDS);
    }

    void play(LanRoom room,InetSocketAddress addr,int budget,String stage,CompletableFuture<VaultPublicRoute.Input> ready) throws Exception {
        LanClient[] clients={LanClient.synchronizedGame(addr),LanClient.synchronizedGame(addr)};
        try {
            SeatCredential[] keys={SeatCredential.generate(),SeatCredential.generate()};
            DisplayReplica[] images=new DisplayReplica[2];
            SeatActions[] actions=new SeatActions[2];
            VaultPublicRoute.Guide[] guides={new VaultPublicRoute.Guide(),new VaultPublicRoute.Guide()};
            Set<String> stalledThrows=new HashSet<>();
            UUID epoch=null;
            for(int i=0;i<2;i++) {
                assertTrue(clients[i].request(i==0?room.hostJoinCommand():"JOIN").startsWith("JOINED "));
                UUID seated=UUID.fromString(keys[i].enroll(clients[i]).split(" ")[1]);
                if(i==0) epoch=seated; else assertEquals(epoch,seated);
                assertEquals("OK",clients[i].request("SELECT "+(normalRoster==null ? stageClass(stage,i) : normalRoster[i])));
                images[i]=new DisplayReplica(room.session,i);
                actions[i]=new SeatActions(room.session,i,i+1);
            }
            for(LanClient c:clients)c.request("READY 1");
            assertEquals("GAME_STARTED",clients[0].request("START"));
            if (normalRoster!=null) {
                for (int role=0;role<2;role++) {
                    images[role].refresh(clients[role]);
                    PublicDungeon view=new PublicDungeon(images[role].image());
                    assertEquals(normalRoster[role],view.heroClass);
                    SeatQuickslots shortcuts=SeatQuickslots.defaults(view);
                    if ("DUELIST".equals(view.heroClass)) {
                        assertEquals("WEAPON_ABILITY",PublicDungeon.shortcutAction(shortcuts.item(0,view)));
                        assertEquals(view.offered,view.actions(shortcuts.item(0,view)).contains("WEAPON_ABILITY"));
                        assertEquals("SPIKE",shortcuts.item(1,view).kind);
                        assertEquals(2,shortcuts.item(1,view).quantity);
                    }
                    if ("CLERIC".equals(view.heroClass)) {
                        assertEquals("CAST",PublicDungeon.shortcutAction(shortcuts.item(0,view)));
                        assertEquals(view.offered,view.actions(shortcuts.item(0,view)).contains("CAST"));
                        assertEquals(3,shortcuts.item(0,view).charges);
                    }
                }
            }
            sockets("connected",addr.getPort());
            VaultPublicRoute.Input first=stage==null?null:ready.get(90,TimeUnit.SECONDS);
            int seat=0;
            long stop=System.nanoTime()+Long.getLong("stability.durationSeconds",1800L)*1_000_000_000L;
            for(int n=0;n<budget;n++) {
                if(SKIRMISH && System.nanoTime()>=stop) break;
                int pause=Integer.getInteger("stability.thinkMillis",0);
                if(SKIRMISH && pause>0) Thread.sleep(pause); // Outside timed request and persistence path.
                if((n==0 && first!=null) || n==15 || n%100==99) {
                    clients[1].close();
                    clients[1]=LanClient.synchronizedGame(addr);
                    assertTrue(keys[1].reconnect(clients[1],epoch,1,2).startsWith("RESUMED "));
                    images[1].confirmReconnect(clients[1]);
                    images[0].confirmReconnect(clients[0]);
                    rejoins++;
                    if(n==15 || n==0) sockets("reconnected",addr.getPort());
                }
                images[seat].refresh(clients[seat]);
                int active=Integer.parseInt(images[seat].image().rows.get("active"));
                if(active<0) {
                    System.out.printf("NO_OFFER n=%d stage=%s%n",n,stage);
                    break;
                }
                if(seat!=active) {
                    seat=active;
                    images[seat].refresh(clients[seat]);
                }
                PublicDungeon v=new PublicDungeon(images[seat].image());
                if (Boolean.getBoolean("stability.traceAllies")) {
                    for (int cell:v.monsters.keySet()) {
                        String kind=v.monsters.get(cell);
                        if (kind.matches("Ward|EarthGuardian|Lotus|LightAlly|ShadowAlly|HawkAlly|AfterImage|NinjaLog|GhostHero|MirrorImage|PrismaticImage")
                                || v.source.rows.containsKey("friendly"+cell)) {
                            System.out.printf("ALLY room=%s n=%d seat=%d kind=%s enemy=%b cell=%d%n",
                                    stage,n,seat,kind,VaultPublicRoute.Guide.enemy(v,cell),cell);
                        }
                    }
                }
                boolean roundTrips=furnish!=null && "floor".equals(stage);
                boolean compound=Boolean.getBoolean("stability.compound") && ("timed-mine".equals(stage) || roundTrips);
                boolean warp=v.source.rows.containsKey("warpdestination");
                boolean returning=compound && v.stair>=0 && n>=1
                        && (v.branch==1 || roundTrips && n%(TRAINING?28:60)==1);
                if(!v.consent && (returning || warp || n==0 && first!=null && first.action.equals("TRAVEL"))) {
                    int other=1-seat;
                    images[other].refresh(clients[other]);
                    SeatActions.Pending consent=actions[other].prepare(images[other].image(),"CONSENT",warp || returning ? v.stair : first.cell,0);
                    long began=System.nanoTime();
                    assertTrue(consent.submit(clients[other]).endsWith(" APPLIED"));
                    record("CONSENT",began);
                    images[seat].refresh(clients[seat]);
                    v=new PublicDungeon(images[seat].image());
                }
                VaultPublicRoute.Input move;
                if (v.source.rows.containsKey("passage")) {
                    seat=1-active;
                    images[seat].refresh(clients[seat]);
                    v=new PublicDungeon(images[seat].image());
                    move=new VaultPublicRoute.Input("PASSAGE_ACCEPT",Integer.parseInt(v.source.rows.get("passage")),0);
                } else if ((returning || warp) && v.consent) move=new VaultPublicRoute.Input("TRAVEL",v.stair,0);
                else if (n==0 && first!=null) move=fromView(v,first,stage);
                else if (compound) move=activity(v,n);
                else if ("timed-mine".equals(stage) && v.branch==1) move=mineInput(v,n);
                else move=input(v,guides[seat]);
                if (compound && Boolean.getBoolean("stability.partyCare") && (n<24 || n%100==0 || !move.action.equals("WAIT"))) {
                    System.out.printf("OFFER n=%d seat=%d cell=%d hp=%d/%d peer=%s visible=%s verb=%s%n",n,
                            seat,v.pos,v.hp,v.maxHp,v.source.rows.get("allylife"),v.monsters,move.action);
                }
                final PublicDungeon selected=v;
                SeatActions.Pending action=move.action.equals("BREW_SEEDS")
                        ? actions[seat].prepare(v.source,move.action,move.cell,move.item+"_"+move.item+"_"+move.item)
                        : move.action.matches("BREW_(BOMB|CURSE|ALCHEMIZE)")
                        ? actions[seat].prepare(v.source,move.action,move.cell,move.item+"_"+v.belongings.stream()
                                .filter(it->selected.source.rows.containsKey((move.action.equals("BREW_CURSE")?"cursepage":move.action.equals("BREW_ALCHEMIZE")?"alseed":"enhance")+it.id)).findFirst().orElseThrow().id)
                        : actions[seat].prepare(v.source,move.action,move.cell,move.item);
                String competing = null;
                int peer = 1-seat;
                if (n==0 && stage!=null && stage.startsWith("paired-exotic")) {
                    images[peer].refresh(clients[peer]);
                    PublicDungeon other = new PublicDungeon(images[peer].image());
                    assertEquals(v.source.version,other.source.version);
                    assertEquals("6",v.source.rows.get("cauldron"+move.cell));
                    assertEquals("6",other.source.rows.get("cauldron"+move.cell));
                    VaultPublicRoute.Input selection=fromView(other,first,stage);
                    assertThrows(IllegalStateException.class, () -> actions[peer].prepare(other.source,selection.action,selection.cell,selection.item));
                    String actor=other.source.rows.get("self").split(",",2)[0];
                    competing="DO_"+epoch+" "+(peer+1)+" "+peer+" "+actor+" "+actions[peer].allocate()
                            +" "+other.source.version+" "+other.source.rows.get("turn")+" "+selection.action+" "+selection.cell+" "+selection.item;
                }
                boolean diagnose=Boolean.getBoolean("stability.probe") &&
                        (move.action.equals("THROW") || move.action.equals("PICK_UP") || move.action.equals("MOVE"));
                String before=diagnose?probe(room,seat,move):"";
                // Hold the first full page across the peer's commit. Use an independent
                // replica, and refuse a transparent fallback to a newer full image.
                String pendingPage=OVERLAP && compound && n%31!=2 &&
                        (n%17==0 || move.action.matches("TRAVEL|REVIVE|THROW|BREW_ALCHEMIZE"))
                        ? clients[peer].request("SYNC 0 NEW") : null;
                long start=System.nanoTime();
                CompletableFuture<Long> refresh=null;
                if(compound && n%31==2) {
                    refresh=CompletableFuture.supplyAsync(()->{
                        try {
                            images[peer].refresh(clients[peer]);
                            return images[peer].image().version;
                        } catch(Exception failure) {throw new IllegalStateException(failure);}
                    });
                }
                String receipt=action.submit(clients[seat]);
                if(pendingPage!=null) {
                    DisplayReplica snapshot=new DisplayReplica(room.session,peer);
                    int[] pages={0},bytes={0};
                    snapshot.refresh(req->{
                        String part;
                        if(pages[0]==0) {
                            assertEquals("SYNC 0 NEW",req);
                            part=pendingPage;
                        } else {
                            assertTrue(req.startsWith("PAGE "));
                            part=clients[peer].request(req);
                        }
                        pages[0]++;
                        bytes[0]+=part.split(" ",6)[5].length();
                        return part;
                    });
                    assertEquals(0,snapshot.resyncCount());
                    assertEquals(v.source.version,snapshot.image().version);
                    assertTrue(bytes[0]<=StateImage.MAX_BYTES);
                    snapshot.refresh(clients[peer]);
                    assertEquals(v.source.version+(receipt.endsWith(" APPLIED")?1:0),snapshot.image().version);
                    System.out.printf("PAGES n=%d seat=%d action=%s old=%d new=%d parts=%d chars=%d%n",
                            n,peer,move.action,v.source.version,snapshot.image().version,pages[0],bytes[0]);
                    snapshot.close();
                }
                if(refresh!=null) {
                    long version=refresh.get();
                    assertTrue(version==v.source.version || version==v.source.version+1);
                    System.out.printf("PEER n=%d actorVersion=%d snapshotVersion=%d%n", n,v.source.version,version);
                }
                if(move.action.equals("PASSAGE_ACCEPT")) {
                    assertTrue(receipt,receipt.endsWith(" APPLIED"));
                    assertEquals(receipt,action.submit(clients[seat]));
                    duplicates++;
                    images[seat].refresh(clients[seat]);
                    assertEquals(1,new PublicDungeon(images[seat].image()).depth);
                }
                if(n==0 && first!=null) assertTrue(stage+" "+receipt,receipt.endsWith(" APPLIED"));
                if (competing!=null) {
                    String result=clients[peer].request(competing);
                    assertTrue(result,result.endsWith(" REJECT_VERSION") || result.startsWith("REJECT_VERSION"));
                    assertEquals(receipt,action.submit(clients[seat]));
                    images[peer].refresh(clients[peer]);
                    PublicDungeon after = new PublicDungeon(images[peer].image());
                    assertEquals("0",after.source.rows.get("cauldron"+move.cell));
                    assertTrue(fromView(after,first,stage).item>0);
                    System.out.printf("PAID_RACE winner=%d initialEnergy=6 finalEnergy=0 preservedPeerScroll=true retry=%s%n",seat,result);
                }
                if(receipt.endsWith(" APPLIED") || receipt.endsWith(" PARTY_DEFEATED")) {
                    record(move.action,start);
                    if (diagnose && move.action.equals("THROW") && stalledThrows.remove(seat+"/"+move.item))
                        System.out.printf("RETRY_APPLIED stage=%s n=%d seat=%d handle=%d from=%d target=%d%n",
                                stage,n,seat,move.item,v.pos,move.cell);
                } else {
                    rejected++;
                    if (Boolean.getBoolean("stability.traceRejections")) {
                        String[] words = receipt.split(" ");
                        System.out.printf("REFUSED stage=%s n=%d seat=%d action=%s cell=%d pos=%d subject=%s result=%s%n",
                                stage,n,seat,move.action,move.cell,v.pos,v.monsters.get(move.cell),words[words.length-1]);
                    }
                    if(diagnose) {
                        if (move.action.equals("THROW")) stalledThrows.add(seat+"/"+move.item);
                        String after=probe(room,seat,move);
                        System.out.printf("PROBE stage=%s n=%d seat=%d action=%s target=%d requestVersion=%d before=[%s] after=[%s] same=%s%n",
                                stage,n,seat,move.action,move.cell,v.source.version,before,after,before.equals(after));
                    }
                    if(move.action.equals("THROW") && !Boolean.getBoolean("stability.legacyRetry"))
                        guides[seat].blockedShots.add(guides[seat].shotKey(move.item,v.pos,move.cell));
                    else if(move.item!=0) guides[seat].rejectedItems.add(move.item);
                    if(move.action.equals("MOVE")) guides[seat].blocked.add(move.cell);
                    if(move.action.equals("OPEN")) guides[seat].rejectedChests.add(move.cell);
                    if(move.action.equals("REVIVE")) guides[seat].reviveDenied=true;
                }
                if(n%67==0 && receipt.endsWith(" APPLIED")) {
                    assertEquals(receipt,action.submit(clients[seat]));
                    duplicates++;
                }
            }
        } finally {
            for(LanClient client:clients) client.close();
        }
    }

    void room(File root,int seed,int budget,String stage) throws Exception {
        InetAddress loop=InetAddress.getLoopbackAddress();
        ExecutorService worker=Executors.newSingleThreadExecutor();
        sockets("beforeRoom",0);
        try(LanRoom room=LanRoom.persistentGame(loop,0,0,seed,new CoopSaves(root))) {
            sockets("listen",room.tcpPort());
            InetSocketAddress address=new InetSocketAddress(loop,room.tcpPort());
            CompletableFuture<VaultPublicRoute.Input> ready=new CompletableFuture<>();
            Future<?> run=worker.submit(()-> {play(room,address,budget,stage,ready);return null;});
            long opened = System.nanoTime();
            int appliedBefore = latencies.size();
            boolean profile = Boolean.getBoolean("stability.profileRoom");
            int peakActors = 0;
            long observedTurn = -1;
            boolean sawWard=false, sawStasis=false;
            while(!run.isDone()) {
                room.pump();
                for (FutureTask<String> probe; (probe=probes.poll())!=null;) probe.run();
                if (profile && Dungeon.coop!=null && observedTurn!=Dungeon.coop.turn() && Dungeon.coop.turn()%250==0)
                    System.out.printf("TREND seconds=%.3f turn=%d heap=%d actors=%d%n",
                            (System.nanoTime()-opened)/1e9,Dungeon.coop.turn(),usedHeap(),Actor.all().size());
                if (profile && Dungeon.coop != null && observedTurn != Dungeon.coop.turn()) {
                    if (Boolean.getBoolean("stability.gcSamples") && Dungeon.coop.turn()%1000==0) {
                        if (Boolean.getBoolean("stability.intervals")) {
                            var ice=Dungeon.level.blobs.get(com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Freezing.class);
                            System.out.printf("SAMPLE_HP turn=%d hp=%d/%d freezeVolume=%d%n",
                                    Dungeon.coop.turn(),Dungeon.coop.hero(0).HP,Dungeon.coop.hero(1).HP,
                                    ice==null?0:ice.volume);
                            sockets("active",0);
                        }
                        long beforeGC=usedHeap();
                        System.gc();
                        System.out.printf("GC_SAMPLE turn=%d seconds=%.3f before=%d after=%d%n",
                                Dungeon.coop.turn(),(System.nanoTime()-opened)/1e9,beforeGC,usedHeap());
                    }
                    if (Boolean.getBoolean("stability.ember") && (Dungeon.coop.turn()<160 || Dungeon.coop.turn()%500==0)) {
                        var ice=Dungeon.level.blobs.get(Freezing.class);
                        System.out.printf("EMBER turn=%d depth=%d kinds=%d remaining=%d%n",Dungeon.coop.turn(),Dungeon.depth,
                                Dungeon.level.blobs.size(),ice==null ? 0 : ice.volume);
                    }
                    observedTurn = Dungeon.coop.turn();
                    peakActors = Math.max(peakActors, Actor.all().size());
                    if ("timed-mine".equals(stage)) {
                        sawStasis |= Dungeon.coop.hero(0).buff(TimekeepersHourglass.timeStasis.class)!=null;
                        for (var mob : Dungeon.level.mobs)
                            if (mob instanceof WandOfWarding.Ward && ((WandOfWarding.Ward)mob).belongsTo(Dungeon.coop.hero(1)))
                                sawWard=true;
                    }
                }
                if(stage!=null && !ready.isDone() && room.state()==LanRoom.State.IN_GAME) {
                    try {
                        VaultPublicRoute.Input first=arrange(stage);
                        room.save();
                        ready.complete(first);
                    } catch(Throwable error) {
                        ready.completeExceptionally(error);
                        throw error;
                    }
                }
                Thread.sleep(1);
            }
            run.get();
            if (profile && Dungeon.coop != null) {
                if (Boolean.getBoolean("stability.compound")) {
                    System.out.printf("TERMINAL depth=%d branch=%d partyDefeated=%b reason=%s hp=%d/%d%n",
                            Dungeon.depth,Dungeon.branch,Dungeon.coop.defeated(),Dungeon.coop.stopReason(),
                            Dungeon.coop.hero(0).HP,Dungeon.coop.hero(1).HP);
                }
                // Preserve the engine fault before asking for a checkpoint. A stopped
                // room has no new committed boundary and must never count as success.
                if (Dungeon.coop.stopped()) {
                    for (var heap : Dungeon.level.heaps.valueList()) {
                        if (!heap.supportsFreezing()) {
                            for (var item : heap.items)
                                System.out.println("FAULT_UNSAFE_HEAP candidate="+heap.pos+" type="+item.getClass().getSimpleName());
                        }
                    }
                    throw new IllegalStateException("Room stopped: "+Dungeon.coop.stopReason());
                }
                long elapsed = System.nanoTime()-opened;
                com.watabou.utils.Bundle snapshot = Dungeon.coop.checkpoint();
                int parked = snapshot.contains("parked") ? 1 : snapshot.contains("dormant")
                        ? snapshot.getBundle("dormant").getKeys().size() : 0;
                if ("timed-mine".equals(stage) || snapshot.contains("dormant") && parked>0) {
                    var records=snapshot.getBundle("dormant");
                    int largest=0;
                    for (String key:records.getKeys()) {
                        int bytes=records.getBundle(key).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
                        largest=Math.max(largest,bytes);
                    }
                    assertTrue("Dormant record size",largest>0 && largest<=1_500_000);
                    if ("timed-mine".equals(stage)) {
                        System.out.printf("MINE_BRANCH ward=%s stasis=%s dormant=%d largestDormantUtf8=%d%n",sawWard,sawStasis,parked,largest);
                        assertTrue("Expected the native Ward, wearer stasis and departing floor",sawWard && sawStasis && parked>0);
                    } else {
                        System.out.printf("DORMANT stage=%s count=%d largestDormantUtf8=%d%n",stage,parked,largest);
                    }
                }
                System.out.printf(Locale.ROOT,
                        "ACTIVE stage=%s applied=%d seconds=%.3f actionsPerSecond=%.3f actorsNow=%d peakActorsAtTurn=%d dormantAtEnd=%d%n",
                        stage,latencies.size()-appliedBefore,elapsed/1e9,(latencies.size()-appliedBefore)*1e9/elapsed,
                        Actor.all().size(),peakActors,parked);
            }
            long start=System.nanoTime();
            room.saveAndClose();
            saveNanos=System.nanoTime()-start;
            if (profile || "timed-mine".equals(stage)) {
                try (Stream<Path> saved=Files.walk(root.toPath())) {
                    long largest=saved.filter(p -> p.getFileName().toString().matches("g[0-9]+"))
                            .mapToLong(p -> p.toFile().length()-36).max().orElseThrow();
                    assertTrue("Persisted generation payload size",largest>0 && largest<=CoopSaves.LIMIT);
                    System.out.println(("timed-mine".equals(stage) ? "MINE_BRANCH" : "SAVES")
                            + " largestRetainedGenerationPayloadBytes="+largest);
                }
            }
            closed.add(new WeakReference<>(room));
        } finally {
            sockets("closed",0);
            worker.shutdownNow();
            assertTrue(worker.awaitTermination(10,TimeUnit.SECONDS));
            if(Boolean.getBoolean("stability.sockets")) {
                Thread.sleep(500);
                sockets("settled",0);
            }
        }
    }

    static long usedHeap() {
        Runtime r=Runtime.getRuntime();
        return r.totalMemory()-r.freeMemory();
    }
    static long quantile(List<Long> values,double q) {
        return values.isEmpty()?0:values.get((int)Math.ceil(values.size()*q)-1)/1000;
    }
    void observe(File root,int index) throws Exception {
        long before=usedHeap();
        System.gc();
        Thread.sleep(100);
        Set<Thread> live=Thread.getAllStackTraces().keySet();
        long workers=live.stream().filter(t->t.getName().equals("spd-lan-io")).count();
        long descriptors,sockets;
        try(Stream<Path> fd=Files.list(Paths.get("/proc/self/fd"))) {
            List<Path> paths=new ArrayList<>();
            fd.forEach(paths::add);descriptors=paths.size();
            sockets=paths.stream().filter(f->{try{return Files.readSymbolicLink(f).toString().startsWith("socket:");}
                catch(java.io.IOException e){return false;}}).count();
        }
        long bytes;
        try(Stream<Path> disk=Files.walk(root.toPath())) {
            bytes=disk.filter(Files::isRegularFile).mapToLong(f->f.toFile().length()).sum();
        }
        List<Long> sorted=new ArrayList<>(latencies);
        Collections.sort(sorted);
        System.out.println("MAX_ACTION_US "+(sorted.isEmpty()?0:sorted.get(sorted.size()-1)/1000));
        System.out.printf("ROOM %d applied=%d verbs=%s rejected=%d duplicates=%d rejoins=%d heap=%d postGC=%d actors=%d threads=%d lanWorkers=%d fd=%d sockets=%d retainedRooms=%d cumulativeSaveBytes=%d lastSaveUs=%d actionUs=%d/%d/%d%n",
            index,latencies.size(),verbs,rejected,duplicates,rejoins,before,usedHeap(),Actor.all().size(),live.size(),workers,descriptors,sockets,
            closed.stream().filter(ref->ref.get()!=null).count(),bytes,saveNanos/1000,quantile(sorted,.5),quantile(sorted,.95),quantile(sorted,.99));
    }
    public static void main(String[] args) throws Exception {
        sockets("jvm",0);
        if (Boolean.getBoolean("stability.sockets")) {
            // Separate JVM NIO initialization from game and network setup.
            try(var probe=java.nio.channels.Selector.open()) { sockets("selector",0); }
            sockets("selectorClosed",0);
            if(Boolean.getBoolean("stability.socketControl")) {
                // No game, network peer, broadcast, bind or external traffic.
                Class.forName("sun.nio.ch.FileDispatcherImpl");
                sockets("fileDispatcher",0);
                Class.forName("sun.nio.ch.SocketDispatcher");
                sockets("socketDispatcher",0);
                try(var socket=java.nio.channels.SocketChannel.open()) { sockets("localUnbound",0); }
                sockets("channelClosed",0);
                try(var socket=java.nio.channels.ServerSocketChannel.open()) { sockets("serverUnbound",0); }
                sockets("serverClosed",0);
                return;
            }
        }
        ImpVaultTest fixture=new ImpVaultTest();
        fixture.temporary.create();fixture.startBackend();
        if (Boolean.getBoolean("stability.completedIntro")) {
            SPDSettings.intro(false);
            System.out.println("INTRO completed="+!SPDSettings.intro());
        }
        try {
            MixedRoomStability trial=new MixedRoomStability();
            if (Boolean.getBoolean("stability.newRosters")) {
                String[] classes={"WARRIOR","MAGE","HUNTRESS","ROGUE","DUELIST","CLERIC"};
                int count=0;
                for (int host=0;host<classes.length;host++) for (int guest=0;guest<classes.length;guest++) {
                    if (host<4 && guest<4) continue;
                    trial.normalRoster=new String[]{classes[host],classes[guest]};
                    trial.room(fixture.temporary.getRoot(),570+count%12,Integer.parseInt(args[1]),null);
                    trial.observe(fixture.temporary.getRoot(),++count);
                    System.out.println("ROSTER "+classes[host]+"/"+classes[guest]+" normal admission, starting shortcuts and guest reauthentication");
                }
                return;
            }
            // Replay a single fixture with its original seed and roster from the mixed workload.
            int firstRoom = Integer.getInteger("stability.firstRoom",1);
            if (firstRoom<1 || firstRoom>Integer.parseInt(args[0])) throw new IllegalArgumentException("firstRoom");
            for(int i=firstRoom-1;i<Integer.parseInt(args[0]);i++) {
                String stage=Boolean.getBoolean("stability.sealArts") ? SEAL_ARTS[i%SEAL_ARTS.length] : Boolean.getBoolean("stability.frostSenses") ? FROST_SENSES[i%FROST_SENSES.length] : Boolean.getBoolean("stability.wandArts") ? WAND_ARTS[i%WAND_ARTS.length] : Boolean.getBoolean("stability.growth")?GROWTH[i%GROWTH.length]:null;
                if (Boolean.getBoolean("stability.selectors")) stage = SELECTORS[i % SELECTORS.length];
                if (Boolean.getBoolean("stability.discoveries")) stage = DISCOVERIES[i % DISCOVERIES.length];
                if (Boolean.getBoolean("stability.tierGrowth")) stage = TIER_GROWTH[i % TIER_GROWTH.length];
                if (Boolean.getBoolean("stability.cacheGrowth")) stage = CACHE_GROWTH[i % CACHE_GROWTH.length];
                if (Boolean.getBoolean("stability.sharedGrowth")) stage = SHARED_GROWTH[i % SHARED_GROWTH.length];
                if (Boolean.getBoolean("stability.enchantment")) stage = ENCHANTMENT[i % ENCHANTMENT.length];
                if (Boolean.getBoolean("stability.originalItems")) stage = ORIGINAL_ITEMS[i % ORIGINAL_ITEMS.length];
                if (Boolean.getBoolean("stability.stasisWarp")) stage = STASIS_WARP[i % STASIS_WARP.length];
                if (Boolean.getBoolean("stability.paidRace")) stage = "paired-exotic"+(i%2);
                if (Boolean.getBoolean("stability.prisonEquipment")) stage = PRISON_EQUIPMENT[i % PRISON_EQUIPMENT.length];
                if (Boolean.getBoolean("stability.passage")) stage = PASSAGE[i % PASSAGE.length];
                if (Boolean.getBoolean("stability.rations")) stage = RATIONS[i % RATIONS.length];
                if (Boolean.getBoolean("stability.rally")) stage = FIELD[i % FIELD.length];
                if (Boolean.getBoolean("stability.locks")) stage = LOCKS[i % LOCKS.length];
                if (Boolean.getBoolean("stability.recycle")) stage = RECYCLE[i % RECYCLE.length];
                if (Boolean.getBoolean("stability.key")) stage = KEY[i % KEY.length];
                if (Boolean.getBoolean("stability.fuses")) stage = FUSES[i % FUSES.length];
                if (Boolean.getBoolean("stability.armband")) stage = ARMBAND[i % ARMBAND.length];
                if (Boolean.getBoolean("stability.reading")) stage = READING[i % READING.length];
                if (Boolean.getBoolean("stability.spellbook")) stage = SPELLBOOK[i % SPELLBOOK.length];
                if (Boolean.getBoolean("stability.rose")) stage = ROSE[i % ROSE.length];
                if (Boolean.getBoolean("stability.hornForesight")) stage=HORN_FORESIGHT[i % HORN_FORESIGHT.length];
                if (Boolean.getBoolean("stability.ringEffects")) stage=RING_EFFECTS[i % RING_EFFECTS.length];
                if (Boolean.getBoolean("stability.poweredSummons")) stage=SUMMONS_AND_RINGS[i % SUMMONS_AND_RINGS.length];
                if (Boolean.getBoolean("stability.wandGarden")) stage = WAND_GARDEN[i % WAND_GARDEN.length];
                if (Boolean.getBoolean("stability.earthAlchemy")) stage = EARTH_ALCHEMY[i % EARTH_ALCHEMY.length];
                if (Boolean.getBoolean("stability.runeReading")) stage = RUNE_READING[i % RUNE_READING.length];
                if (Boolean.getBoolean("stability.runeEffects")) stage = RUNE_EFFECTS[i % RUNE_EFFECTS.length];
                if (Boolean.getBoolean("stability.seedAlchemy")) stage = SEED_ALCHEMY[i % SEED_ALCHEMY.length];
                if (Boolean.getBoolean("stability.cauldron")) stage = CAULDRON[i % CAULDRON.length];
                if (Boolean.getBoolean("stability.timedMine")) {
                    assertEquals("Use a single arranged room for this workload",1,Integer.parseInt(args[0]));
                    assertTrue("This workload measures actual Actors and dormant floors",Boolean.getBoolean("stability.profileRoom"));
                    stage="timed-mine";
                }
                int seed="mine".equals(stage) || "timed-mine".equals(stage) ? 571 : 570+i%12;
                if (stage!=null && (stage.startsWith("readingpass") || stage.startsWith("prisonitemfuse"))) seed=572;
                if ((Boolean.getBoolean("stability.rations") || Boolean.getBoolean("stability.rally")) && !"mine".equals(stage)) seed=572;
                if (furnish!=null && Boolean.getBoolean("stability.marketStairs")) {
                    seed=572;
                    stage="floor";
                }
                trial.room(fixture.temporary.getRoot(),seed,Integer.parseInt(args[1]),stage);
                trial.observe(fixture.temporary.getRoot(),i+1);
            }
            for (Map.Entry<String,List<Long>> entry:trial.latencyByVerb.entrySet()) {
                List<Long> samples=entry.getValue();
                Collections.sort(samples);
                System.out.printf("ACTION_US %s n=%d median=%d p95=%d p99=%d%n",entry.getKey(),samples.size(),
                        quantile(samples,.5),quantile(samples,.95),quantile(samples,.99));
            }
        } finally {fixture.stopBackend();fixture.temporary.delete();sockets("cleanup",0);}
    }
}
