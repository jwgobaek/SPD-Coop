package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.*;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.ClothArmor;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.SkeletonKey;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.Ring;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfEnergy;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.MissileWeapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.ThrowingKnife;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.ThrowingStone;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.ThrowingSpike;
import com.shatteredpixel.shatteredpixeldungeon.items.food.Food;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTransmutation;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Dagger;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.HeavyBoomerang;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.HeavyBoomerang.CircleBack;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition;
import com.watabou.utils.Bundle;
import java.nio.file.*;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.SkeletonKey.KeyReplacementTracker;
import com.shatteredpixel.shatteredpixeldungeon.items.keys.CrystalKey;
import com.shatteredpixel.shatteredpixeldungeon.items.keys.GoldenKey;
import com.shatteredpixel.shatteredpixeldungeon.journal.Notes;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static org.junit.Assert.*;

/** Isolated branch travel and physical swap boundaries. No lobby admission changes. */
public final class KeyTransferChecks extends HeadlessDungeon {
    static void writeMine(int seat,Path out) throws Exception {
        try (var game=CavesInteriorTest.open(570)) {
            MiningBranchTest.prepareEntrance(game,570);
            int gate=Dungeon.level.getTransition(LevelTransition.Type.BRANCH_EXIT).cell();
            var throwAction=UpperThrowTest.stage(game,seat,"return");
            var hero=game.hero(seat);
            var missile=hero.belongings.getItem(HeavyBoomerang.class);
            long item=game.ownership.identity(missile);
            assertTrue(step(game,THROW,throwAction.cell,missile));
            var flight=hero.buff(CircleBack.class);
            assertNotNull(flight);
            int actor=flight.id();
            int home=flight.returnPos();
            MiningBranchTest.atBranchGate(game,gate);
            CoopFloorsTest.cross(game);
            assertEquals(1,Dungeon.branch);
            assertFalse(flight.onCurrentFloor());
            int remaining=flight.turnsLeft();
            for(int i=0;i<8;i++) assertTrue(step(game,WAIT,0,null));
            assertEquals(remaining,flight.turnsLeft());
            try(var stream=Files.newOutputStream(out,StandardOpenOption.CREATE_NEW)) {
                assertTrue(Bundle.write(game.checkpoint(),stream));
            }
            Files.writeString(Path.of(out+".txt"),actor+" "+item+" "+home+" "+remaining+" "+hero.id()+"\n",
                    StandardOpenOption.CREATE_NEW);
        }
    }

    static void readMine(int seat,Path out) throws Exception {
        var values=Files.readString(Path.of(out+".txt")).trim().split(" ");
        long item=Long.parseLong(values[1]);
        int home=Integer.parseInt(values[2]);
        try(var input=Files.newInputStream(out);var game=CoopSession.restore(Bundle.read(input))) {
            var hero=game.hero(seat);
            var flight=hero.buff(CircleBack.class);
            assertEquals(1,Dungeon.branch);
            assertEquals(Integer.parseInt(values[0]),flight.id());
            assertEquals(item,game.ownership.identity(flight.projectile()));
            assertEquals(game.player(seat),game.ownership.owner(flight.projectile()));
            assertEquals(home,flight.returnPos());
            assertEquals(Integer.parseInt(values[3]),flight.turnsLeft());
            assertEquals(Integer.parseInt(values[4]),hero.id());
            assertTrue(flight.matches(hero));
            assertFalse(flight.onCurrentFloor());
            MiningBranchTest.atBranchGate(game,Dungeon.level.getTransition(LevelTransition.Type.BRANCH_ENTRANCE).cell());
            CoopFloorsTest.cross(game);
            assertEquals(0,Dungeon.branch);
            UpperThrowTest.settle(game,hero);
            var returned=Dungeon.level.heaps.get(home).items.stream()
                    .filter(it -> game.ownership.identity(it)==item).findFirst().orElseThrow();
            assertFalse(game.ownership.allowed(returned,game.player(1-seat)));
            assertTrue(returned instanceof HeavyBoomerang);
            assertNull(hero.buff(CircleBack.class));
            game.checkpoint();
            System.out.printf("MINE seat=%d buff=%d item=%d home=%d remaining=%s returned%n",
                    seat,flight.id(),item,home,values[3]);
        }
    }

    static Item find(CoopSession game,int seat,long id) {
        for(Item it:game.hero(seat).belongings)
            if(game.ownership.identity(it)==id) return it;
        return null;
    }

    // Exercise the exact application code with a detached real scroll, bypassing only
    // the public selector (which still rejects all artifacts).
    static void rose(int seat,boolean obstructed,boolean exhausted) throws Exception {
        var advance=CoopSession.class.getDeclaredMethod("advance");
        advance.setAccessible(true);
        Bundle saved;
        long source,blade,plate,page;
        try (var game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
            game.join(22,HeroClass.WARRIOR);
            CoopMageTest.encounter(game,seat);
            RoseCompanionTest.completeQuestFixture();
            var owner=game.hero(seat);
            var rose=new DriedRose();
            var weapon=new Dagger();
            var armor=new ClothArmor();
            var scroll=new ScrollOfTransmutation();
            for(Item it:new Item[]{rose,weapon,armor,scroll})
                MultiAlchemyTest.pick(game,seat,it.identify());
            source=game.ownership.identity(rose);
            blade=game.ownership.identity(weapon);
            plate=game.ownership.identity(armor);
            page=game.ownership.identity(scroll);
            assertTrue(rose.changeOutfit(owner,true,weapon));
            assertTrue(rose.changeOutfit(owner,false,armor));
            if (exhausted) {
                // Drain the native pool, without editing its weights. Give the
                // real rose two subitems and fill the remaining backpack.
                while (Generator.randomArtifact()!=null) {}
                rose.transferUpgrade(10);
                assertEquals(10,rose.visiblyUpgraded());
                rose.cursed=true;
                while (new Ankh().collect(owner.belongings.backpack)) {}
                assertFalse(owner.belongings.backpack.canHold(new Ankh()));
            }
            if (obstructed) Dungeon.level.drop(new Food(),owner.pos);
            assertFalse(CoopTransmutation.accepts(owner,rose,false));
            assertEquals(!obstructed,rose.readyForTransmutation());
            assertSame(scroll,scroll.detach(owner.belongings.backpack));
            float before=owner.cooldown();
            int charges=rose.charges();
            CoopTransmutation.apply(game,owner,rose,scroll);
            assertEquals(before+1,owner.cooldown(),0.0001f);
            assertEquals(obstructed,owner.belongings.backpack.contains(scroll));
            if(obstructed) {
                assertSame(weapon,rose.ghostWeapon());
                assertSame(armor,rose.ghostArmor());
                assertEquals(charges,rose.charges());
            }
            advance.invoke(game);
            saved=game.checkpoint();
        }
        try(var game=CoopSession.restore(saved)) {
            Item result=find(game,seat,source);
            assertNotNull(result);
            assertEquals(game.player(seat),game.ownership.owner(result));
            if (exhausted) {
                assertNull(Generator.randomArtifact());
                assertTrue(result.cursed);
                assertEquals(obstructed ? 10 : 2,result.trueLevel());
                if (!obstructed) assertTrue(result instanceof Ring);
            }
            var heap=Dungeon.level.heaps.get(game.hero(seat).pos);
            if (obstructed) {
                var rose=(DriedRose)result;
                assertEquals(blade,game.ownership.identity(rose.ghostWeapon()));
                assertEquals(plate,game.ownership.identity(rose.ghostArmor()));
                assertTrue(find(game,seat,page) instanceof ScrollOfTransmutation);
                assertEquals(1,heap.items.size());
                assertTrue(heap.peek() instanceof Food);
            } else {
                assertNull(find(game,seat,page));
                assertEquals(2,heap.items.size());
                for (Item gear:heap.items) {
                    assertEquals(gear instanceof Dagger ? blade : plate,game.ownership.identity(gear));
                    assertFalse(game.ownership.allowed(gear,game.player(1-seat)));
                }
            }
            assertNull(find(game,seat,blade));
            assertNull(find(game,seat,plate));
            System.out.printf("ISOLATED_ROSE seat=%d obstructed=%b exhausted=%b page=%d result=%s source=%d gear=%d/%d%n",
                    seat,obstructed,exhausted,page,result.getClass().getSimpleName(),source,blade,plate);
        }
    }

    static float fraction(SkeletonKey key) {
        var state=new Bundle();
        key.storeInBundle(state);
        return state.getFloat("partialcharge");
    }

    static void energy(int seat) {
        try (var game=SkeletonInsertTest.room()) {
            var input=SkeletonInsertTest.stage(game,seat);
            var owner=game.hero(seat);
            var key=owner.belongings.getItem(SkeletonKey.class);
            assertTrue(step(game,INSERT,input.cell,key));
            var ring=new RingOfEnergy();
            MultiAlchemyTest.pick(game,seat,ring.upgrade().identify());
            assertTrue(step(game,EQUIP,0,ring));
            SewerBeeTest.offer(game,seat);
            float bonus=RingOfEnergy.artifactChargeMultiplier(owner);
            assertTrue(bonus>1);
            assertEquals(1,RingOfEnergy.artifactChargeMultiplier(game.hero(1-seat)),0);
            float before=fraction(key);
            var buff=owner.buff(SkeletonKey.keyRecharge.class);
            assertSame(owner,buff.target);
            assertEquals(1,key.capacity()-key.charges());
            assertTrue(buff.act());
            assertEquals(bonus/(120f-7.5f),fraction(key)-before,0.000001f);
            int unknown=-1;
            var memory=game.knowledge(owner);
            for(int cell=0;cell<Dungeon.level.length();cell++) {
                if (Dungeon.level.insideMap(cell) && !memory.visited(cell) && !memory.mapped(cell)) {
                    unknown=cell;
                    break;
                }
            }
            assertTrue(unknown>=0);
            assertFalse(step(game,INSERT,unknown,key));
            System.out.printf("OWNER_RECHARGE seat=%d buff=%d multiplier=%.4f gain=%.7f unseen=refused%n",
                    seat,buff.id(),bonus,fraction(key)-before);
        }
    }

    static void lowTier(int seat) {
        for (var item:new MissileWeapon[]{new ThrowingStone(),new ThrowingSpike(),new ThrowingKnife()}) {
            Bundle state;
            long id;
            try (var game=SkeletonInsertTest.room()) {
                var rat=CoopMageTest.encounter(game,seat);
                UpperThrowTest.arm(game,seat,(MissileWeapon)item.identify(),1);
                id=game.ownership.identity(item);
                assertTrue(step(game,THROW,rat.pos,item));
                assertTrue(rat.HP<rat.HT);
                assertEquals(game.player(seat),game.ownership.owner(item));
                assertEquals(id,game.ownership.identity(item));
                assertTrue(item.durabilityLeft()<100);
                state=game.checkpoint();
            }
            try(var game=CoopSession.restore(state)) {
                assertNull(find(game,1-seat,id));
                game.checkpoint();
                System.out.printf("LOW_TIER seat=%d class=%s item=%d wear=%.4f%n",
                        seat,item.getClass().getSimpleName(),id,item.durabilityLeft());
            }
        }
    }

    // Test the original journal callback independently. This does not unlock
    // a public pickup verb for keys outside the cooperative pickup allowlist.
    static void locks(int seat, boolean crystal) {
        Bundle saved;
        int n=0, debt, trackerId;
        try (var game=SkeletonInsertTest.room()) {
            CoopMageTest.encounter(game,seat);
            var key=SkeletonInsertTest.equip(game,seat,6);
            var holder=game.hero(seat);
            int cell=holder.pos+1;
            Heap.Type lock=crystal ? Heap.Type.CRYSTAL_CHEST : Heap.Type.LOCKED_CHEST;
            Dungeon.level.drop(new Food(),cell).type=lock;
            Dungeon.level.drop(new Food(),holder.pos-1).type=lock;
            for (Heap heap:Dungeon.level.heaps.valueList()) if (heap.type==lock) n++;
            if (crystal) for(int tile:Dungeon.level.map) if (tile==Terrain.CRYSTAL_DOOR) n++;
            assertTrue(n>=2);
            for(int i=0;i<n;i++) Notes.add(crystal?new CrystalKey(Dungeon.depth):new GoldenKey(Dungeon.depth));
            var note=crystal?new CrystalKey(Dungeon.depth):new GoldenKey(Dungeon.depth);
            assertEquals(n,Notes.keyCount(note));
            assertTrue(step(game,INSERT,cell,key));
            debt=Notes.keyCount(note);
            assertEquals(n-1,debt);
            assertEquals(6-(crystal?5:2),key.charges());
            trackerId=holder.buff(KeyReplacementTracker.class).id();
            saved=game.checkpoint();
        }
        try (var game=CoopSession.restore(saved)) {
            var peer=game.hero(1-seat);
            var extra=crystal?new CrystalKey(Dungeon.depth):new GoldenKey(Dungeon.depth);
            assertEquals(debt,Notes.keyCount(extra));
            assertNull(peer.buff(KeyReplacementTracker.class));
            assertEquals(trackerId,KeyReplacementTracker.forLocks(peer).id());
            SewerBeeTest.offer(game,1-seat);
            assertTrue(extra.doPickUp(peer,peer.pos));
            assertEquals(debt,Notes.keyCount(extra));
            assertNull(peer.buff(KeyReplacementTracker.class));
            System.out.printf("KEY_CALLBACK seat=%d crystal=%s locks=%d remaining=%d peerSurplus=discarded tracker=%d%n",
                    seat, crystal,n,debt,trackerId);
        }
    }

    static void experience(int seat) {
        try (var game=SkeletonInsertTest.room()) {
            CoopMageTest.encounter(game,seat);
            var key=SkeletonInsertTest.equip(game,seat,0);
            int total=0;
            for(int level=0;level<10;level++) {
                int stop=4+level;
                key.gainExp(stop-(level==0?0:1));
                total+=stop;
                assertEquals(level,key.level());
                key.gainExp(1);
                assertEquals(level+1,key.level());
                assertEquals(3+(level+1)/2,key.capacity());
            }
            key.gainExp(42);
            assertEquals(10,key.level());
            Bundle state=new Bundle();
            key.storeInBundle(state);
            assertEquals(1,state.getInt("exp"));
            System.out.printf("KEY_GROWTH seat=%d thresholdPlusOne=%d maxLevel=%d cap=%d%n",
                    seat,total+1,key.level(),key.capacity());
        }
    }

    /** Each rejection uses an independent copy of a real parked-floor save.
     * Do not write the deliberately invalid states back to the parent path. */
    static void flightBindings(int seat, Path file) throws Exception {
        for(String test:new String[]{"owner","caster","itemCollision","actor","stack",
                "clockZero","clockOverflow","depth","branch","origin","home","absent","outside","offBranch"}) {
            Bundle state;
            try(var in=Files.newInputStream(file)) { state=Bundle.read(in); }
            var host=state.getBundle("world").getBundle("hero");
            var guest=state.getBundle("guest");
            var holder=seat==0?host:guest;
            var other=seat==0?guest:host;
            var items=state.getBundle("items");
            int changed=0;
            for (Bundle buff:holder.getBundleArray("buffs")) if (buff.contains("coop_left")) {
                var row=items.getBundle("s"+seat+"_flight"+buff.getInt("id"));
                assertEquals(seat==0?11:22,row.getLong("owner"));
                assertEquals(holder.getInt("id"),buff.getInt("coop_thrower"));
                assertNotEquals(other.getInt("id"),buff.getInt("coop_thrower"));
                changed++;
                switch(test) {
                    case "owner": row.put("owner",seat==0?22L:11L); break;
                    case "caster": buff.put("coop_thrower",other.getInt("id")); break;
                    case "itemCollision":
                        var id=items.getBundle("s"+seat+"_0").getLong("id");
                        assertTrue(id>0 && id!=row.getLong("id"));
                        row.put("id",id);
                        break;
                    case "actor": buff.put("id",holder.getInt("id")); break;
                    case "stack":
                        row.put("quantity",2);
                        buff.getBundle("boomerang").put("quantity",2);
                        break;
                    case "clockZero": buff.put("coop_left",0); break;
                    case "clockOverflow": buff.put("coop_left",6); break;
                    case "absent": buff.put("return_depth",25); break;
                    case "outside": buff.put("return_pos",99999); break;
                    case "offBranch": buff.put("return_branch",2); break;
                    case "depth": buff.put("return_depth",0); break;
                    case "branch": buff.put("return_branch",-1); break;
                    case "origin": buff.put("thrown_pos",-1); break;
                    case "home": buff.put("return_pos",-1); break;
                    default: throw new AssertionError(test);
                }
            }
            assertEquals(1,changed);
            try (var bad=CoopSession.restore(state)) {
                fail("Accepted mismatched flight "+test);
            } catch (IllegalArgumentException | IllegalStateException expected) {
                System.out.println("REJECT_FLIGHT seat="+seat+" "+test+" "+expected);
            }
        }
        readMine(seat,file);
    }

    public static void main(String[] args) throws Exception {
        var f=new KeyTransferChecks();
        f.temporary.create();
        f.startBackend();
        try {
            for(int seat=0;seat<2;seat++) {
                var out=Path.of(args[1],"mine-flight-"+seat+".bundle");
                switch (args[0]) {
                    case "flight": flightBindings(seat,out); break;
                    case "locks": experience(seat); locks(seat,false); locks(seat,true); break;
                    case "energy": energy(seat); break;
                    case "low": lowTier(seat); break;
                    case "rose":
                        for (boolean empty:new boolean[]{false,true}) {
                            rose(seat,false,empty);
                            rose(seat,true,empty);
                        }
                        break;
                    case "write": writeMine(seat,out); break;
                    case "read": readMine(seat,out); break;
                    default: throw new IllegalArgumentException(args[0]);
                }
            }
        } finally { f.stopBackend(); f.temporary.delete(); }
    }
}
