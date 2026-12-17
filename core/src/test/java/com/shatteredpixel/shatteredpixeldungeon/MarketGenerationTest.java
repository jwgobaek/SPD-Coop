package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Belongings;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.*;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.Shuriken;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.darts.Dart;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.special.ShopRoom;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.MissileWeapon.UpgradedSetTracker;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Kinetic;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.shatteredpixel.shatteredpixeldungeon.Dungeon.LimitedDrops.*;

public class MarketGenerationTest extends HeadlessDungeon {
    private static class NativeShop extends ShopRoom {
        static Bag choose(Belongings pack) { return ChooseBag(pack); }
    }

    @Test public void insertionOrderForTiesUniqueLeaderAndExhaustion() {
        try (var g=SkeletonInsertTest.room()) {
            var pack=new Belongings(g.hero(0));
            VELVET_POUCH.count=SCROLL_HOLDER.count=POTION_BANDOLIER.count=MAGICAL_HOLSTER.count=0;
            assertTrue(NativeShop.choose(pack) instanceof VelvetPouch);
            assertTrue(NativeShop.choose(pack) instanceof ScrollHolder);
            assertEquals(1,SCROLL_HOLDER.count);
            assertFalse(POTION_BANDOLIER.dropped());
            assertFalse(MAGICAL_HOLSTER.dropped());
            assertTrue(NativeShop.choose(pack) instanceof PotionBandolier);
            assertTrue(NativeShop.choose(pack) instanceof MagicalHolster);
            assertNull(NativeShop.choose(pack));
        }
    }

    @Test public void physicalRegistrationIgnoresPreviewsAndWorldRandom() {
        Bundle state;
        try (var g=SkeletonInsertTest.room()) { state=g.checkpoint(); }
        long key=0;
        for(int i=0;i<3;i++) try (var g=CoopSession.restore(state)) {
            var before=Random.worldState();
            long sequence=g.ownership.sequence();
            var a=new Shuriken();
            for(int j=0;j<i;j++) new Shuriken().virtual();
            assertEquals(sequence,g.ownership.sequence());
            assertEquals(sequence+1,g.ownership.identity(a));
            if(i==0) key=a.setID;
            assertEquals(key,a.setID);
            var b=new Shuriken();
            g.ownership.identity(b);
            assertNotEquals(a.setID,b.setID);
            assertFalse(a.isSimilar(b));
            var unit=(Shuriken)a.split(1);
            assertEquals(a.setID,unit.setID);
            assertNotEquals(g.ownership.identity(a),g.ownership.identity(unit));
            assertTrue(a.isSimilar(unit));
            a.merge(unit);
            assertEquals(a.defaultQuantity(),a.quantity());
            var dart=new Dart();
            g.ownership.identity(dart);
            assertEquals(0,dart.setID);
            assertArrayEquals(before,Random.worldState());
        }
    }

    @Test public void generatedHistoryWaitsForPhysicalBinding() {
        Bundle saved;
        long key;
        try (var g=SkeletonInsertTest.room()) {
            var preview=new Shuriken();
            preview.enchant(new Kinetic());
            var tracker=g.hero(0).buff(UpgradedSetTracker.class);
            assertFalse(tracker.appliedEnchants.containsKey(preview.setID));
            var item=new Shuriken();
            long temporary=item.setID;
            item.upgrade();
            item.enchant(new Kinetic());
            var before=Random.worldState();
            g.ownership.claim(item,g.player(0));
            key=item.setID;
            assertTrue(item.collect(g.hero(0).belongings.backpack));
            assertArrayEquals(before,Random.worldState());
            assertFalse(tracker.appliedEnchants.containsKey(temporary));
            assertFalse(tracker.levelThresholds.containsKey(temporary));
            assertEquals(Kinetic.class,tracker.appliedEnchants.get(key));
            assertEquals(Integer.valueOf(1),tracker.levelThresholds.get(key));
            saved=g.checkpoint();
        }
        try (var g=CoopSession.restore(saved)) {
            var hero=g.hero(0);
            var item=hero.belongings.getItem(Shuriken.class);
            var tracker=hero.buff(UpgradedSetTracker.class);
            assertEquals(key,item.setID);
            assertEquals(Kinetic.class,tracker.appliedEnchants.get(key));
            assertEquals(Integer.valueOf(1),tracker.levelThresholds.get(key));
            item.enchant(null);
            assertFalse(tracker.appliedEnchants.containsKey(key));
        }
    }

    @Test public void randomEffectsAndCancelledEnchantmentsNeverLeaveProvisionalKeys() {
        try (var g=SkeletonInsertTest.room()) {
            int marked=0;
            Random.pushGenerator(1105);
            try {
                for (int i=0;i<32;i++) {
                    var item=new Shuriken();
                    long provisional=item.setID;
                    item.random();
                    if (i==0) {
                        item.enchant(new Kinetic());
                        item.enchant(null);
                    }
                    g.ownership.identity(item);
                    var tracker=g.hero(0).buff(UpgradedSetTracker.class);
                    assertFalse(tracker.appliedEnchants.containsKey(provisional));
                    if (item.enchantment==null) assertFalse(tracker.appliedEnchants.containsKey(item.setID));
                    else {
                        marked++;
                        assertEquals(item.enchantment.getClass(),tracker.appliedEnchants.get(item.setID));
                    }
                }
            } finally {
                Random.popGenerator();
            }
            assertTrue(marked>0);
        }
    }

    @Test public void persistedKeysAndLegacyDefaultNeverReassigned() {
        try(var g=SkeletonInsertTest.room()) {
            Bundle b=new Bundle();
            new Shuriken().storeInBundle(b);
            for(long id:new long[]{0L,5678L,-423456789012345678L}) {
                var old=new Shuriken();
                b.put("set_id",id);
                old.restoreFromBundle(b);
                g.ownership.identity(old);
                assertEquals(id,old.setID);
            }
            b.remove("set_id");
            var legacy=new Shuriken();
            legacy.restoreFromBundle(b);
            g.ownership.identity(legacy);
            assertEquals("Shuriken".hashCode(),legacy.setID);
        }
    }

    @Test public void nestedDormantReservationAvoidsCollisionWithoutCreatingActors() {
        Bundle state;
        try (var g=SkeletonInsertTest.room()) { state=g.checkpoint(); }
        long conflict;
        try (var g=CoopSession.restore(state)) {
            var temporary=new Shuriken();
            g.ownership.identity(temporary);
            conflict=temporary.setID;
        }
        try (var g=CoopSession.restore(state)) {
            var archive=new Bundle();
            var item=new Shuriken();
            item.setID=conflict;
            archive.put("items",java.util.Collections.singletonList(item));
            g.ownership.reserveSets(archive);
            var next=new Shuriken();
            g.ownership.identity(next);
            assertNotEquals(conflict,next.setID);
        }
    }
}
