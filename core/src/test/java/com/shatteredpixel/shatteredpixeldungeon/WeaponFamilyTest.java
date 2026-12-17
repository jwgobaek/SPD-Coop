package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Daze;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTransmutation;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Blocking;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.*;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import org.junit.Test;
import java.util.HashSet;
import java.util.Set;
import static org.junit.Assert.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;

public class WeaponFamilyTest extends HeadlessDungeon {
    static final String[] TYPES={"blowcudgel","blowaxe","blowmace","blowbattle","blowhammer","reachspear","reachglaive"};

    static MeleeWeapon weapon(String feature) {
        switch (feature.replace("prisonitem","").replaceAll("[01]$","")) {
            case "stanceflail": return new Flail();
            case "stancewhip": return new Whip();
            case "katana": return new Katana();
            case "runic": return new RunicBlade();
            case "furyaxe": return new Greataxe();
            case "combogloves": return new Gloves();
            case "combosai": return new Sai();
            case "combogauntlet": return new Gauntlet();
            case "stancedance": return new Scimitar();
            case "stanceguard": return new Greatshield();
            case "blowcudgel": return new Cudgel();
            case "blowaxe": return new HandAxe();
            case "blowmace": return new Mace();
            case "blowbattle": return new BattleAxe();
            case "blowhammer": return new WarHammer();
            case "reachspear": return new Spear();
            case "reachglaive": return new Glaive();
            default: throw new IllegalArgumentException(feature);
        }
    }

    private static final String[] COMBO={"combogloves","combosai","combogauntlet"};

    @Test public void comboUsesOnlyTheEquippedOwnersChargeAndTarget() throws Exception {
        verifySkills(COMBO);
    }

    @Test public void ordinaryHitsPersistUntilTheOwnersComboStrike() throws Exception {
        for(String type:COMBO) for(int seat=0;seat<2;seat++) {
            Bundle saved;
            int actor;
            try(var g=open()) {
                var request=stage(g,seat,type);
                var hero=g.hero(seat);
                var w=(MeleeWeapon)hero.belongings.weapon;
                assertEquals(w.delayFactor(hero),hero.attackDelay(),0.001f);
                assertEquals(1,w.reachFactor(hero));
                var rat=Actor.findChar(request.cell);
                assertTrue(w.accuracyFactor(hero,rat)>0);
                for(int n=0;n<10 && hero.buff(Sai.ComboStrikeTracker.class)==null;n++) {
                    assertTrue(step(g,ATTACK,request.cell,null));
                    SewerBeeTest.offer(g,seat);
                }
                assertTrue(rat.HP<rat.HT);
                var tracker=hero.buff(Sai.ComboStrikeTracker.class);
                assertNotNull(tracker);
                assertEquals(1,tracker.hits);
                actor=tracker.id();
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                var hero=g.hero(seat);
                var tracker=hero.buff(Sai.ComboStrikeTracker.class);
                assertEquals(actor,tracker.id());
                assertEquals(1,tracker.hits);
                var weapon=hero.belongings.weapon;
                assertFalse(step(g,WEAPON_ABILITY,g.hero(1-seat).pos,weapon));
                assertSame(tracker,hero.buff(Sai.ComboStrikeTracker.class));
                var rat=Actor.findChar(hero.pos+1);
                int hp=rat.HP;
                assertTrue(step(g,WEAPON_ABILITY,rat.pos,weapon));
                assertTrue(rat.HP<hp);
                assertFalse(Actor.all().contains(tracker));
                assertNull(g.hero(1-seat).buff(Sai.ComboStrikeTracker.class));
            }
        }
    }

    @Test public void katanaUsesNativeLungeFromTwoCells() throws Exception {
        verifySkills(new String[]{"katana"});
        for(int seat=0;seat<2;seat++) try (var g=open()) {
            var input=stage(g,seat,"katana");
            var h=g.hero(seat);
            var original=h.pos;
            var record=signature(g,seat);
            assertFalse(step(g,WEAPON_ABILITY,h.pos+1,h.belongings.weapon));
            assertEquals(record,signature(g,seat));
            assertTrue(step(g,WEAPON_ABILITY,input.cell,h.belongings.weapon));
            assertEquals(original+1,h.pos);
        }
    }

    @Test public void spinSurvivesAndIsSpentOnceByTheCorrectAttacker() throws Exception {
        for(int seat=0;seat<2;seat++) {
            Bundle data;
            try(var g=open()) {
                stage(g,seat,"stanceflail");
                var hero=g.hero(seat);
                var pool=hero.buff(MeleeWeapon.Charger.class);
                int old=pool.charges;
                assertTrue(step(g,WEAPON_ABILITY,hero.pos,hero.belongings.weapon()));
                assertEquals(old-1,pool.charges);
                assertTrue(published(g,seat,"stanceflail"));
                data=g.checkpoint();
            }
            try(var g=CoopSession.restore(data)) {
                var hero=g.hero(seat);
                var pool=hero.buff(MeleeWeapon.Charger.class);
                int old=pool.charges;
                for(int i=2;i<=3;i++) {
                    SewerBeeTest.offer(g,seat);
                    assertTrue(step(g,WEAPON_ABILITY,hero.pos,hero.belongings.weapon()));
                    assertEquals(i,hero.buff(Flail.SpinAbilityTracker.class).spins);
                }
                SewerBeeTest.offer(g,seat);
                assertFalse(step(g,WEAPON_ABILITY,hero.pos,hero.belongings.weapon()));
                assertEquals(old,pool.charges);
                assertNull(g.hero(1-seat).buff(Flail.SpinAbilityTracker.class));
                var foe=Actor.findChar(hero.pos+1);
                assertTrue(step(g,ATTACK,foe.pos,null));
                assertTrue(foe.HT-foe.HP>=22);
                assertNull(hero.buff(Flail.SpinAbilityTracker.class));
                g.checkpoint();
            }
        }
    }

    @Test public void whipUsesOneChargeAndOnlyReachesVisibleEnemies() throws Exception {
        for(int seat=0;seat<2;seat++) {
            Bundle state;
            String outcome;
            try (var g=open()) {
                stage(g,seat,"stancewhip");
                var hero=g.hero(seat);
                var whip=hero.belongings.weapon();
                var pool=hero.buff(MeleeWeapon.Charger.class);
                int old=pool.charges;
                var peer=g.hero(1-seat);
                var hp=peer.HP;
                assertFalse(step(g,WEAPON_ABILITY,hero.pos+1,whip));
                assertFalse(step(g,WEAPON_ABILITY,hero.pos,peer.belongings.weapon()));
                assertEquals(old,pool.charges);
                assertTrue(step(g,WEAPON_ABILITY,hero.pos,whip));
                assertEquals(old-1,pool.charges);
                assertTrue(published(g,seat,"stancewhip"));
                assertNull(hero.belongings.abilityWeapon);
                assertEquals(hp,peer.HP);
                outcome=signature(g,seat);
                state=g.checkpoint();
            }
            try (var g=CoopSession.restore(state)) {
                assertEquals(outcome,signature(g,seat));
            }
        }
    }

    private CoopSession open() {
        var game=CoopSession.open(572,11,HeroClass.DUELIST);
        game.join(22,HeroClass.DUELIST);
        return game;
    }

    static StagedInput stage(CoopSession game, int seat, String feature) {
        var rat=CoopMageTest.encounter(game,seat);
        var hero=game.hero(seat);
        hero.STR=20;
        var weapon=weapon(feature);
        weapon.identify(false);
        MultiAlchemyTest.pick(game,seat,weapon);
        assertTrue(step(game,EQUIP,0,weapon));
        SewerBeeTest.offer(game,seat);
        if (weapon instanceof Greataxe) hero.HP=(hero.HT-1)/2;
        rat.pos=hero.pos+(feature.contains("reach") || weapon instanceof Katana ?2:1);
        game.observe(seat);
        return new StagedInput(game,"WEAPON_ABILITY",feature.contains("stance")?hero.pos:rat.pos);
    }

    static boolean published(CoopSession game,int seat,String feature) {
        var hero=game.hero(seat);
        if (feature.contains("stanceflail"))
            return hero.belongings.weapon instanceof Flail && hero.buff(Flail.SpinAbilityTracker.class)!=null
                    && hero.buff(Flail.SpinAbilityTracker.class).spins==1;
        if (feature.contains("stancewhip")) {
            var rat=Actor.findChar(hero.pos+1);
            return rat instanceof Rat && rat.HP<rat.HT && hero.belongings.weapon instanceof Whip
                    && game.ownership.owner(hero.belongings.weapon)==game.player(seat);
        }
        if (feature.contains("stance")) {
            Class<? extends com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff> effect=
                    feature.contains("dance")?Scimitar.SwordDance.class:RoundShield.GuardTracker.class;
            return hero.buff(effect)!=null && game.hero(1-seat).buff(effect)==null
                    && hero.belongings.weapon.getClass()==weapon(feature).getClass()
                    && game.ownership.owner(hero.belongings.weapon)==game.player(seat);
        }
        boolean reach=feature.contains("reach");
        var target=Actor.findChar(hero.pos+(reach?3:1));
        return target instanceof Rat && target.HP<target.HT && (reach || feature.contains("katana") && hero.belongings.weapon instanceof Katana || feature.contains("runic") && hero.buff(RunicBlade.RunicSlashTracker.class)==null || feature.contains("furyaxe") || feature.contains("combo") || target.buff(Daze.class)!=null)
                && hero.belongings.weapon.getClass()==weapon(feature).getClass()
                && game.ownership.owner(hero.belongings.weapon)==game.player(seat);
    }

    static String signature(CoopSession game,int seat) {
        var hero=game.hero(seat);
        var pool=hero.buff(MeleeWeapon.Charger.class);
        var rat=Dungeon.level.mobs.stream().filter(m->m instanceof Rat).findFirst().orElseThrow();
        return game.turn()+"/"+hero.id()+"/"+game.ownership.identity(hero.belongings.weapon)+"/"+
                pool.charges+"/"+pool.partialCharge+"/"+rat.id()+"/"+rat.pos+"/"+rat.HP;
    }

    @Test public void bothOwnersStrikeWithDazeOrOneCellKnockbackAndRetainTheSamePool() throws Exception {
        verifySkills(TYPES);
    }

    @Test public void swordDanceAndGreatshieldGuardUseOnlyTheWearersCharge() throws Exception {
        verifySkills(new String[]{"stancedance","stanceguard"});
    }

    @Test public void greataxeRequiresLessThanHalfHealthAndUsesNativeCharge() throws Exception {
        verifySkills(new String[]{"furyaxe"});
        for (int seat=0;seat<2;seat++) try(var game=open()) {
            var input=stage(game,seat,"furyaxe");
            var h=game.hero(seat);
            h.HP=(h.HT+1)/2;
            String before=signature(game,seat);
            assertFalse(step(game,WEAPON_ABILITY,input.cell,h.belongings.weapon));
            assertEquals(before,signature(game,seat));
        }
    }

    @Test public void runicSlashUsesTheEquippedBladeAndExpiresOnHit() throws Exception {
        verifySkills(new String[]{"runic"});
        for (int seat=0;seat<2;seat++) try(var g=open()) {
            var request=stage(g,seat,"runic");
            var h=g.hero(seat);
            var blade=(RunicBlade)h.belongings.weapon;
            var target=Actor.findChar(request.cell);
            var pool=h.buff(MeleeWeapon.Charger.class);
            int charges=pool.charges;
            target.pos+=2;
            g.observe(seat);
            long[] rng=Random.worldState();
            assertFalse(step(g,WEAPON_ABILITY,target.pos,blade));
            assertNull(h.buff(RunicBlade.RunicSlashTracker.class));
            assertEquals(charges,pool.charges);
            assertArrayEquals(rng,Random.worldState());
            target.pos=request.cell;
            g.observe(seat);
            blade.enchant(new Blocking());
            float at=Actor.now()+h.cooldown(),delay=h.attackDelay();
            assertTrue(step(g,WEAPON_ABILITY,request.cell,blade));
            assertEquals(at+delay,Actor.now()+h.cooldown(),0.001f);
            assertTrue(published(g,seat,"runic"));
            assertNull(h.belongings.abilityWeapon);
        }
    }

    private void verifySkills(String[] features) throws Exception {
        for(String feature:features) for(int seat=0;seat<2;seat++) {
            Bundle state;
            String signature;
            try(var game=open()) {
                var request=stage(game,seat,feature);
                var hero=game.hero(seat);
                var item=(MeleeWeapon)hero.belongings.weapon;
                var peer=game.hero(1-seat);
                var pool=hero.buff(MeleeWeapon.Charger.class);
                var own=pool.charges;
                var theirs=peer.buff(MeleeWeapon.Charger.class).charges;
                assertFalse(step(game,WEAPON_ABILITY,peer.pos,item));
                assertFalse(step(game,WEAPON_ABILITY,request.cell,peer.belongings.weapon));
                hero.STR=item.STRReq()-1;
                assertFalse(step(game,WEAPON_ABILITY,request.cell,item));
                hero.STR=20;
                assertEquals(own,pool.charges);
                var view=ProjectionChecks.decodedSeat(game,seat);
                assertTrue(view.belongings.stream().anyMatch(i->i.slot.equals("WEAPON") && view.actions(i).contains("WEAPON_ABILITY")));
                assertTrue(feature,step(game,WEAPON_ABILITY,request.cell,item));
                assertTrue(feature,published(game,seat,feature));
                assertEquals(own-1,pool.charges);
                assertEquals(theirs,peer.buff(MeleeWeapon.Charger.class).charges);
                signature=signature(game,seat);
                state=game.checkpoint();
            }
            try(var game=CoopSession.restore(state)) {
                assertTrue(feature,published(game,seat,feature));
                assertEquals(signature,signature(game,seat));
                assertTrue(step(game,WAIT,0,null));
            }
        }
    }

    @Test public void ordinaryAttacksUseNativeReachDelayAccuracyAndEquippedOwner() throws Exception {
        for(String feature:TYPES) for(int seat=0;seat<2;seat++) try(var game=open()) {
            var request=stage(game,seat,feature);
            var hero=game.hero(seat);
            var weapon=(MeleeWeapon)hero.belongings.weapon;
            var rat=Actor.findChar(request.cell);
            assertEquals(feature.contains("reach")?2:1,weapon.reachFactor(hero));
            assertEquals(weapon.reachFactor(hero),CoopSession.attackReach(hero));
            assertEquals(weapon.delayFactor(hero),hero.attackDelay(),0.001f);
            assertTrue(weapon.accuracyFactor(hero,rat)>0);
            assertTrue(hero.canAttack(rat));
            int pool=hero.buff(MeleeWeapon.Charger.class).charges;
            assertTrue(feature,step(game,ATTACK,rat.pos,null));
            assertTrue(feature,rat.HP<rat.HT);
            assertEquals(pool,hero.buff(MeleeWeapon.Charger.class).charges);
        }
    }

    @Test public void spikeRejectsAdjacentAndUnsafePushBeforeCost() {
        for(int seat=0;seat<2;seat++) try(var game=open()) {
            var req=stage(game,seat,"reachspear");
            var hero=game.hero(seat);
            var weapon=hero.belongings.weapon;
            var rat=Actor.findChar(req.cell);
            int start=hero.buff(MeleeWeapon.Charger.class).charges;
            rat.pos=hero.pos+1;
            assertFalse(step(game,WEAPON_ABILITY,rat.pos,weapon));
            rat.pos=req.cell;
            Level.set(req.cell+1,Terrain.CHASM);
            assertFalse(step(game,WEAPON_ABILITY,rat.pos,weapon));
            assertEquals(rat.HT,rat.HP);
            assertEquals(start,hero.buff(MeleeWeapon.Charger.class).charges);
        }
    }

    @Test public void tierTwoHasEveryWeightedOutcomeWithoutFilteringTheDraw() throws Exception {
        verifyCategory(Generator.Category.WEP_T2,6);
    }

    @Test public void upperTiersKeepEveryWeightedOutcomeAndRealCombat() throws Exception {
        verifyCategory(Generator.Category.WEP_T3,6);
        verifyCategory(Generator.Category.WEP_T4,7);
        verifyCategory(Generator.Category.WEP_T5,7);
    }

    private void verifyCategory(Generator.Category category,int count) throws Exception {
        Set<Class<?>> expected=new HashSet<>();
        for (int i=0;i<category.classes.length;i++) if(category.defaultProbs[i]>0) expected.add(category.classes[i]);
        assertEquals(count,expected.size());
        for(int seat=0;seat<2;seat++) {
            Set<Class<?>> seen=new HashSet<>();
            for(int seed=0;seed<80 && !seen.equals(expected);seed++) {
                Bundle save;
                long id;
                Class<?> result;
                try(var game=open()) {
                    if (category==Generator.Category.WEP_T2) stage(game,seat,seed%2==0?"reachspear":"blowaxe");
                    else {
                        CoopMageTest.encounter(game,seat);
                        game.hero(seat).STR=20;
                        var weapon=(MeleeWeapon)category.classes[seed%2].getDeclaredConstructor().newInstance();
                        weapon.identify(false);
                        MultiAlchemyTest.pick(game,seat,weapon);
                        assertTrue(step(game,EQUIP,0,weapon));
                        SewerBeeTest.offer(game,seat);
                    }
                    var hero=game.hero(seat);
                    var original=(MeleeWeapon)hero.belongings.weapon;
                    original.upgrade();
                    original.augment=Weapon.Augment.SPEED;
                    original.enchantment=new Blocking();
                    id=game.ownership.identity(original);
                    var page=new ScrollOfTransmutation();
                    page.identify();
                    MultiAlchemyTest.pick(game,seat,page);
                    assertTrue(step(game,READ_SCROLL,0,page));
                    Random.pushGenerator(seed);
                    try {assertTrue(step(game,SCROLL_TARGET,0,original));}
                    finally {Random.popGenerator();}
                    var current=(MeleeWeapon)hero.belongings.weapon;
                    result=current.getClass();
                    assertNotEquals(original.getClass(),result);
                    assertTrue(expected.contains(result));
                    assertEquals(id,game.ownership.identity(current));
                    assertEquals(1,current.trueLevel());
                    assertEquals(Weapon.Augment.SPEED,current.augment);
                    assertTrue(current.enchantment instanceof Blocking);
                    assertNull(game.carrierOf(original));
                    seen.add(result);
                    save=game.checkpoint();
                }
                try(var game=CoopSession.restore(save)) {
                    var hero=game.hero(seat);
                    assertEquals(id,game.ownership.identity(hero.belongings.weapon));
                    assertEquals(result,hero.belongings.weapon.getClass());
                    assertEquals(game.player(seat),game.ownership.owner(hero.belongings.weapon));
                    SewerBeeTest.offer(game,seat);
                    var view=ProjectionChecks.decodedSeat(game,seat);
                    assertTrue(view.belongings.stream().anyMatch(i->i.slot.equals("WEAPON") && i.kind.equals("MELEE")));
                    var rat=Dungeon.level.mobs.stream().filter(m->m instanceof Rat).findFirst().orElseThrow();
                    rat.pos=hero.pos+1;
                    game.observe(seat);
                    assertTrue(step(game,ATTACK,rat.pos,null));
                    if (result==Flail.class) {
                        // Flails cannot surprise. Use fresh attacks against the delayed training rat on a miss.
                        for(int n=0;n<10 && rat.HP==rat.HT;n++) {
                            SewerBeeTest.offer(game,seat);
                            assertTrue(step(game,ATTACK,rat.pos,null));
                        }
                    }
                    assertTrue(result.getName(),rat.HP<rat.HT);
                    game.checkpoint();
                }
            }
            assertEquals(expected,seen);
        }
    }
}
