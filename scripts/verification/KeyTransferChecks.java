package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.*;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.ClothArmor;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.SkeletonKey;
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
    static void rose(int seat,boolean obstructed) throws Exception {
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
            System.out.printf("ISOLATED_ROSE seat=%d obstructed=%b page=%d result=%s source=%d gear=%d/%d%n",
                    seat,obstructed,page,result.getClass().getSimpleName(),source,blade,plate);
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

    public static void main(String[] args) throws Exception {
        var f=new KeyTransferChecks();
        f.temporary.create();
        f.startBackend();
        try {
            for(int seat=0;seat<2;seat++) {
                var out=Path.of(args[1],"mine-flight-"+seat+".bundle");
                switch (args[0]) {
                    case "energy": energy(seat); break;
                    case "low": lowTier(seat); break;
                    case "rose": rose(seat,false); rose(seat,true); break;
                    case "write": writeMine(seat,out); break;
                    case "read": readMine(seat,out); break;
                    default: throw new IllegalArgumentException(args[0]);
                }
            }
        } finally { f.stopBackend(); f.temporary.delete(); }
    }
}
