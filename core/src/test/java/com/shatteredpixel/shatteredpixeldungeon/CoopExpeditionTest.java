package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Hunger;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.WellFed;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.WildEnergy;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.CursedWand;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfFrost;
import com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica;
import com.watabou.utils.Bundle;
import org.junit.Test;

import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static org.junit.Assert.*;

public class CoopExpeditionTest extends HeadlessDungeon {
    private void waitForTicks(CoopSession g) {
        for (int i=0; i<16; i++) assertTrue(step(g,CoopSession.Action.WAIT,0,null));
    }

    @Test public void hostTutorialPreferenceDoesNotSuspendEitherPlayerAcrossReopen() {
        boolean original=SPDSettings.intro();
        try {
            for (boolean setting : new boolean[]{true,false}) {
                SPDSettings.intro(setting);
                Bundle saved;
                int[] levels=new int[2];
                try (var game=CoopSession.open(1105,11,HeroClass.ROGUE)) {
                    game.join(22,HeroClass.CLERIC);
                    waitForTicks(game);
                    for (int i=0;i<2;i++) {
                        levels[i]=game.hero(i).buff(Hunger.class).hunger();
                        assertTrue(levels[i]>0);
                    }
                    saved=game.checkpoint();
                    assertEquals(setting,SPDSettings.intro());
                }
                SPDSettings.intro(!setting);
                try (var game=CoopSession.restore(saved)) {
                    waitForTicks(game);
                    for (int i=0;i<2;i++) assertTrue(game.hero(i).buff(Hunger.class).hunger()>levels[i]);
                    assertEquals(!setting,SPDSettings.intro());
                }
            }
        } finally { SPDSettings.intro(original); }
    }

    @Test public void lockedLevelAndWellFedStillPauseHunger() {
        try (var game=SkeletonInsertTest.room()) {
            var h=game.hero(0);
            var hunger=h.buff(Hunger.class);
            int start=hunger.hunger();
            Dungeon.level.locked=true;
            waitForTicks(game);
            assertEquals(start,hunger.hunger());
            Dungeon.level.locked=false;
            Buff.affect(h,WellFed.class).extend(40);
            waitForTicks(game);
            assertEquals(start,hunger.hunger());
            Buff.detach(h,WellFed.class);
            waitForTicks(game);
            assertTrue(hunger.hunger()>start);
        }
    }

    @Test public void spellIsNotAWandAndTheTwoSeatsAreNotInterchangeable() {
        try (var g=SkeletonInsertTest.room()) {
            var wand=new CursedWand.RandomWand();
            var morph=new CursedWand.RandomTransmogrify();
            for (int i=0;i<2;i++) {
                var h=g.hero(i);
                var spell=new WildEnergy();
                assertTrue(spell.collect(h.belongings.backpack));
                g.ownership.claim(spell,g.player(i));
                var ray=new Ballistica(h.pos,g.hero(1-i).pos,Ballistica.MAGIC_BOLT);
                for (boolean positive : new boolean[]{true,false}) {
                    assertTrue(wand.valid(new WandOfFrost(),h,ray,positive));
                    assertFalse(wand.valid(spell,h,ray,positive));
                    assertFalse(wand.valid(null,h,ray,positive));
                    assertFalse(morph.valid(null,h,ray,false));
                    assertEquals(positive || i==0,morph.valid(spell,h,ray,positive));
                }
            }
        }
    }

    @Test public void nativeTransmogrifyDropsOneCursedPhysicalItemWithNoScene() {
        long id;
        Bundle saved;
        int cell;
        try (var g=SkeletonInsertTest.room()) {
            var h=g.hero(0);
            cell=h.pos;
            var spell=new WildEnergy();
            assertTrue(spell.collect(h.belongings.backpack));
            g.ownership.claim(spell,g.player(0));
            long old=g.ownership.identity(spell);
            var ray=new Ballistica(cell,g.hero(1).pos,Ballistica.MAGIC_BOLT);
            var morph=new CursedWand.RandomTransmogrify();
            assertTrue(morph.valid(spell,h,ray,false));
            assertTrue(morph.effect(spell,h,ray,false));
            assertFalse(h.belongings.contains(spell));
            assertFalse(morph.valid(spell,h,ray,false));
            Item result=Dungeon.level.heaps.get(cell).peek();
            assertTrue(result.cursed && result.cursedKnown);
            assertEquals(0,g.ownership.owner(result));
            id=g.ownership.identity(result);
            assertNotEquals(old,id);
            saved=g.checkpoint();
        }
        try (var g=CoopSession.restore(saved)) {
            var heap=Dungeon.level.heaps.get(cell);
            assertEquals(1,heap.size());
            assertEquals(id,g.ownership.identity(heap.peek()));
            assertTrue(heap.peek().cursed && heap.peek().cursedKnown);
            assertTrue(step(g,CoopSession.Action.WAIT,0,null));
        }
    }
}
