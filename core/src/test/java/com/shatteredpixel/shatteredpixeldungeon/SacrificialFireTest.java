package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Blob;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.SacrificialFire;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Dagger;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Bundle;
import org.junit.Test;

import static org.junit.Assert.*;

public class SacrificialFireTest extends HeadlessDungeon {
    @Test public void markedDeathUpdatesTheFireWithoutAnEmitter() {
        try (var game = SkeletonInsertTest.room()) {
            var victim = CoopMageTest.encounter(game, 0);
            int cell = victim.pos - 1;
            var fire = Blob.seed(cell, 100, SacrificialFire.class);
            GameScene.add(fire);
            Buff.prolong(victim, SacrificialFire.Marked.class, SacrificialFire.Marked.DURATION);
            victim.damage(victim.HP, game.hero(0));
            int spent = 100 - fire.volume;
            assertTrue(spent == 2 * (1 + victim.EXP) || spent == 3 * (1 + victim.EXP));
            assertEquals(fire.volume, fire.cur[cell]);
            assertNull(Dungeon.level.heaps.get(cell));
        }
    }

    @Test public void finalSacrificeDropsOneRestorablePrizeWithoutASprite() {
        Bundle saved;
        int cell;
        long id;
        try (var game = SkeletonInsertTest.room()) {
            var victim = CoopMageTest.encounter(game, 1);
            cell = victim.pos - 1;
            var fire = Blob.seed(cell, 1, SacrificialFire.class);
            GameScene.add(fire);
            var prize = new Dagger();
            fire.setPrize(prize);
            Buff.prolong(victim, SacrificialFire.Marked.class, SacrificialFire.Marked.DURATION);
            victim.damage(victim.HP, game.hero(1));
            assertEquals(0, fire.volume);
            assertSame(prize, Dungeon.level.heaps.get(cell).peek());
            id = game.ownership.identity(prize);
            saved = game.checkpoint();
        }
        try (var game = CoopSession.restore(saved)) {
            var heap = Dungeon.level.heaps.get(cell);
            assertEquals(1, heap.items.size());
            assertTrue(heap.peek() instanceof Dagger);
            assertEquals(id, game.ownership.identity(heap.peek()));
        }
    }
}
