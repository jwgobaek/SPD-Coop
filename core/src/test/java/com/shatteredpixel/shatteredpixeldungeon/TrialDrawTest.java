package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfHealing;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfHaste;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfShielding;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.*;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.UnstableSpell;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Dagger;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import org.junit.Test;

import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

public class TrialDrawTest extends HeadlessDungeon {
    @Test public void manualChoiceIsNeverOfferedInProduction() {
        try (var g=SkeletonInsertTest.room()) {
            var spell=new UnstableSpell();
            assertTrue(spell.collect(g.hero(g.activeSeat()).belongings.backpack));
            assertFalse(step(g,READ_SCROLL,0,spell));
            assertEquals(1,spell.quantity());
        }
    }

    // Locate a test stream by drawing the native candidates, never by replacing the result.
    static long stream(CoopSession g,int seat,Class<?> wanted) {
        for (long seed=0;seed<4096;seed++) {
            Random.pushGenerator(seed);
            try {
                if (UnstableSpell.drawForRoom(g.hero(seat)).getClass()==wanted) return seed;
            } finally { Random.popGenerator(); }
        }
        throw new AssertionError("No legal draw for "+wanted);
    }

    static void cast(CoopSession g,int seat,Item spell,Class<?> wanted) {
        assertTrue(CoopReading.canCastSpell(g,g.hero(seat),spell));
        long seed=stream(g,seat,wanted);
        Random.pushGenerator(seed);
        try {
            assertTrue(step(g,READ_SCROLL,0,spell));
        } finally { Random.popGenerator(); }
    }

    private void cycle(Class<?> wanted, boolean cancel, int quantity) {
        for(int seat=0;seat<2;seat++) {
            Bundle saved;
            String key;
            long turn;
            try (var g=SkeletonInsertTest.room()) {
                g.beginElementalTrial();
                var h=g.hero(seat);
                var spell=new UnstableSpell().quantity(quantity);
                assertTrue(spell.collect(h.belongings.backpack));
                Item target=wanted==ScrollOfRemoveCurse.class ? new Dagger() : wanted==ScrollOfIdentify.class ? new PotionOfHaste() : new PotionOfHealing();
                if (target instanceof Dagger) target.cursed=target.cursedKnown=true;
                assertTrue(target.collect(h.belongings.backpack));
                SewerBeeTest.offer(g,seat);
                turn=g.turn();
                assertEquals(0,h.visibleEnemies());
                cast(g,seat,spell,wanted);
                key=g.reading(seat).key(false);
                assertTrue(key.endsWith(wanted.getSimpleName().toLowerCase(java.util.Locale.ROOT)));
                assertNull(g.reading(1-seat));
                assertFalse(step(g,WAIT,0,null));
                assertFalse(step(g,SCROLL_TARGET,0,g.hero(1-seat).belongings.weapon));
                assertFalse(step(g,READ_SCROLL,0,spell));
                assertEquals(turn,g.turn());
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                var h=g.hero(seat);
                assertEquals(key,g.reading(seat).key(false));
                var spare=h.belongings.getItem(UnstableSpell.class);
                assertEquals(quantity-1,spare==null?0:spare.quantity());
                Item target=wanted==ScrollOfRemoveCurse.class?h.belongings.getItem(Dagger.class):wanted==ScrollOfIdentify.class?h.belongings.getItem(PotionOfHaste.class):h.belongings.getItem(PotionOfHealing.class);
                assertNotNull(target);
                if(cancel) {
                    assertTrue(step(g,SCROLL_CANCEL,0,null));
                    assertTrue(h.belongings.contains(target));
                } else {
                    assertTrue(g.reading(seat).accepts(g,h,target));
                    assertTrue(step(g,SCROLL_TARGET,0,target));
                    if (target instanceof Dagger) assertFalse(target.cursed);
                    else if (wanted==ScrollOfTransmutation.class) assertNotNull(h.belongings.getItem(PotionOfShielding.class));
                    else assertTrue(target.isIdentified());
                }
                assertEquals(turn+1,g.turn());
                assertNull(g.reading(seat));
                assertFalse(step(g,SCROLL_CANCEL,0,null));
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                assertNull(g.reading(seat));
                var spare=g.hero(seat).belongings.getItem(UnstableSpell.class);
                assertEquals(quantity-1,spare==null?0:spare.quantity());
                assertTrue(step(g,WAIT,0,null));
            }
        }
    }
    @Test public void cancelAfterReopenKeepsOneSpentUnit() { cycle(ScrollOfIdentify.class,true,2); }
    @Test public void identifyAfterReopen() { cycle(ScrollOfIdentify.class,false,1); }
    @Test public void removeCurseAfterReopen() { cycle(ScrollOfRemoveCurse.class,false,2); }
    @Test public void transmuteAfterReopen() { cycle(ScrollOfTransmutation.class,false,1); }
}
