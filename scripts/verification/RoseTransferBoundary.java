package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.Stasis;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.ClothArmor;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.HolyTome;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTransmutation;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Dagger;
import com.watabou.utils.Bundle;

import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static org.junit.Assert.*;

/** The original conversion must not discard a summon or its nested gear. No public artifact conversion. */
public final class RoseTransferBoundary extends HeadlessDungeon {
    private static void blocked(CoopSession game,int seat,DriedRose rose) {
        var owner=game.hero(seat);
        long[] rng=game.checkpoint().getLongArray("random");
        assertTrue(rng.length>0);
        int charge=rose.charges();
        var weapon=rose.ghostWeapon();
        var armor=rose.ghostArmor();
        assertNotNull(weapon);
        assertNotNull(armor);
        assertFalse(CoopTransmutation.accepts(owner,rose,false));
        assertNull(ScrollOfTransmutation.changeItem(rose));
        assertSame(weapon,rose.ghostWeapon());
        assertSame(armor,rose.ghostArmor());
        assertEquals(game.player(seat),game.ownership.owner(weapon));
        assertEquals(game.player(seat),game.ownership.owner(armor));
        for(int i=0;i<2;i++) {
            var pack=game.hero(i).belongings.backpack;
            assertFalse(pack.contains(weapon));
            assertFalse(pack.contains(armor));
        }
        assertEquals(charge,rose.charges());
        assertArrayEquals(rng,game.checkpoint().getLongArray("random"));
    }

    // Native floor transfers carry a living ghost along. Exercise a retained record defensively
    // without inserting a second real Actor or modifying any campaign save.
    @SuppressWarnings("unchecked")
    private static void parkedRecord(CoopSession game,int seat,DriedRose rose,Bundle image) {
        var hero=game.hero(seat);
        long source=game.ownership.identity(rose);
        var raw=image.getBundleArray("mobs")[0];
        assertEquals(source,raw.getLong("source_rose"));
        assertEquals(hero.id(),raw.getInt("summoner"));
        var saved=new Bundle();
        saved.put("level",image);
        try {
            var field=CoopFloors.class.getDeclaredField("dormant");
            field.setAccessible(true);
            var floors=(java.util.Map<Integer,Bundle>)field.get(game.stairs);
            assertTrue(floors.isEmpty());
            floors.put(2,saved);
            try {
                var rng=com.watabou.utils.Random.worldState();
                var blade=rose.ghostWeapon();
                var armor=rose.ghostArmor();
                assertTrue(game.stairs.hasParkedGhost(hero,source));
                assertFalse(game.stairs.hasParkedGhost(hero,source+1));
                assertThrows(IllegalStateException.class,()->game.stairs.hasParkedGhost(game.hero(1-seat),source));
                assertNull(ScrollOfTransmutation.changeItem(rose));
                assertSame(blade,rose.ghostWeapon());
                assertSame(armor,rose.ghostArmor());
                assertNull(Dungeon.level.heaps.get(hero.pos));
                assertArrayEquals(rng,com.watabou.utils.Random.worldState());
                System.out.printf("ISOLATED_RETAINED_RECORD seat=%d rose=%d ghost=%d%n",seat,source,raw.getInt("id"));
            } finally { floors.remove(2); }
        } catch(ReflectiveOperationException ex) { throw new AssertionError(ex); }
    }

    private static void compare(int seat) {
        var image=new Bundle();
        Bundle saved;
        long source, blade, plate;
        int actor;
        try (var game=CoopSession.open(572,11,HeroClass.CLERIC)) {
            game.join(22,HeroClass.CLERIC);
            RoseCompanionTest.stage(game,seat,"rosesummon");
            var owner=game.hero(seat);
            var rose=owner.belongings.getItem(DriedRose.class);
            assertTrue(rose.isEquipped(owner));
            var sword=new Dagger();
            var armor=new ClothArmor();
            MultiAlchemyTest.pick(game,seat,sword.identify());
            assertTrue(step(game,ROSE_WEAPON,RoseCompanionTest.index(owner,sword),rose));
            MultiAlchemyTest.pick(game,seat,armor.identify());
            assertTrue(step(game,ROSE_ARMOR,RoseCompanionTest.index(owner,armor),rose));
            source=game.ownership.identity(rose);
            blade=game.ownership.identity(sword);
            plate=game.ownership.identity(armor);
            blocked(game,seat,rose);
            SewerBeeTest.offer(game,seat);
            assertTrue(step(game,ROSE_SUMMON,0,rose));
            var ghost=rose.activeGhost(owner);
            actor=ghost.id();
            image.put("mobs",java.util.List.of(ghost));
            assertSame(sword,ghost.weapon());
            blocked(game,seat,rose);
            assertSame(ghost,Actor.findById(actor));
            PoweredWandSummonTest.empower(game,seat,ghost);
            PoweredWandSummonTest.hold(game,seat,ghost);
            blocked(game,seat,rose);
            saved=game.checkpoint();
        }
        try (var game=CoopSession.restore(saved)) {
            var owner=game.hero(seat);
            var rose=owner.belongings.getItem(DriedRose.class);
            assertEquals(actor,Stasis.getStasisAlly(owner).id());
            assertNull(Stasis.getStasisAlly(game.hero(1-seat)));
            assertNull(Actor.findById(actor));
            blocked(game,seat,rose);
            SewerBeeTest.offer(game,seat);
            var tome=owner.belongings.getItem(HolyTome.class);
            int charge=tome.charges();
            assertTrue(step(game,STASIS,owner.pos,tome));
            assertEquals(charge,tome.charges());
            var ghost=rose.activeGhost(owner);
            assertEquals(actor,ghost.id());
            assertSame(rose.ghostWeapon(),ghost.weapon());
            assertSame(owner,ghost.commander());
            ghost.damage(ghost.HT*10,SewerSpecialActorTest.actor(Rat.class));
            assertFalse(ghost.isAlive());
            assertNull(rose.activeGhost(owner));
            assertEquals(0,rose.charges());
            blocked(game,seat,rose);
            saved=game.checkpoint();
        }
        try (var game=CoopSession.restore(saved)) {
            var owner=game.hero(seat);
            var rose=owner.belongings.getItem(DriedRose.class);
            assertNull(rose.activeGhost(owner));
            assertNull(Actor.findById(actor));
            assertNull(Stasis.getStasisAlly(owner));
            assertEquals(0,rose.charges());
            assertEquals(source,game.ownership.identity(rose));
            assertEquals(blade,game.ownership.identity(rose.ghostWeapon()));
            assertEquals(plate,game.ownership.identity(rose.ghostArmor()));
            blocked(game,seat,rose);
            System.out.printf("PROTECTED seat=%d rose=%d gear=%d/%d actor=%d held/released/dead charge=%d%n",
                    seat,source,blade,plate,actor,rose.charges());
            // Let the native recharge tick clear the dead summon before attempting the isolated swap.
            for(int i=0;i<4;i++) assertTrue(step(game,WAIT,0,null));
            SewerBeeTest.offer(game,seat);
            assertTrue(step(game,UNEQUIP,0,rose));
            assertTrue(owner.belongings.backpack.contains(rose));
            assertFalse(CoopTransmutation.accepts(owner,rose,false));
            assertNull(Dungeon.level.heaps.get(owner.pos));
            parkedRecord(game,seat,rose,image);
            var replacement=ScrollOfTransmutation.changeItem(rose);
            assertNotNull(replacement);
            assertSame(rose,rose.detachAll(owner.belongings.backpack));
            game.ownership.transform(rose,replacement);
            assertTrue(replacement.collect(owner.belongings.backpack));
            saved=game.checkpoint();
        }
        try (var game=CoopSession.restore(saved)) {
            var owner=game.hero(seat);
            assertNull(Actor.findById(actor));
            int count=0;
            for (var item:owner.belongings) {
                assertFalse(item instanceof DriedRose);
                long id=game.ownership.identity(item);
                assertNotEquals(blade,id);
                assertNotEquals(plate,id);
                if(id==source) {
                    assertEquals(game.player(seat),game.ownership.owner(item));
                    count++;
                }
            }
            assertEquals(1,count);
            var items=Dungeon.level.heaps.get(owner.pos).items;
            assertEquals(2,items.size());
            assertTrue(items.stream().anyMatch(i->i instanceof Dagger && game.ownership.identity(i)==blade));
            assertTrue(items.stream().anyMatch(i->i instanceof ClothArmor && game.ownership.identity(i)==plate));
            for (var item:items) {
                assertEquals(game.player(seat),game.ownership.owner(item));
                assertFalse(game.ownership.allowed(item,game.player(1-seat)));
            }
            System.out.printf("RETURNED seat=%d replacement=%d gear=%d/%d after ghost death%n",seat,source,blade,plate);
        }
    }

    public static void main(String[] args) throws Exception {
        var test=new RoseTransferBoundary();
        test.temporary.create();
        test.startBackend();
        try { for(int seat=0;seat<2;seat++) compare(seat); }
        finally { test.stopBackend(); test.temporary.delete(); }
    }
}
