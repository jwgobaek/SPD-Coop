package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Freezing;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Chill;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Elemental;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfHealing;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfPurity;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfStrength;
import com.watabou.utils.Bundle;
import org.junit.Test;
import static org.junit.Assert.*;

/** Reproduce the native freeze boundary on a real heap. Only the last saved
 * image is reusable after unsupported effects. This is a diagnostic test. */
public final class FrostHeapBoundary extends HeadlessDungeon {
    @Test public void inspectNativeFreezeAndRecoverLastCheckpoint() {
        for (int seat=0;seat<2;seat++) for(int example=0;example<4;example++) {
            Bundle saved;
            int cell, actor;
            long id;
            try (var game=SkeletonInsertTest.room()) {
                ElementCasualtyTest.spawn(game,seat,"ice");
                assertTrue(ElementBindingTest.pet(game,seat) instanceof Elemental.FrostElemental);
                Rat enemy=(Rat)Dungeon.level.mobs.stream().filter(m->m instanceof Rat).findFirst().orElseThrow();
                cell=enemy.pos;
                actor=enemy.id();
                Potion item=example==0 ? new PotionOfHealing()
                        : example==1 ? new com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfCleansing()
                        : example==2 ? new PotionOfStrength() : new PotionOfPurity();
                var heap=Dungeon.level.drop(item,cell);
                assertEquals(cell,heap.pos);
                id=game.ownership.identity(item);
                assertEquals(example!=1,heap.supportsFreezing());
                saved=game.checkpoint();
                System.out.printf("FREEZE_SAMPLE seat=%d actor=%d class=%s allowed=%b%n",
                        seat,actor,item.getClass().getSimpleName(),heap.supportsFreezing());
            }
            try (var game=CoopSession.restore(saved)) {
                if (example!=1) {
                    Freezing.freeze(cell);
                    var heap=Dungeon.level.heaps.get(cell);
                    boolean present=heap!=null && heap.items.stream().anyMatch(i->game.ownership.identity(i)==id);
                    assertEquals(example==2,present);
                    game.checkpoint();
                } else {
                    try {
                        Freezing.freeze(cell);
                        fail("Unsafe shatter did not stop");
                    } catch(IllegalStateException expected) {
                        assertEquals("Unsupported frozen heap",expected.getMessage());
                    }
                    assertNull(((Rat)Actor.findById(actor)).buff(Chill.class));
                }
            }
            try (var game=CoopSession.restore(saved)) {
                assertNull(((Rat)Actor.findById(actor)).buff(Chill.class));
                assertTrue(Dungeon.level.heaps.get(cell).items.stream().anyMatch(i->game.ownership.identity(i)==id));
                assertSame(game.hero(seat),CoopSession.summonerOf(ElementBindingTest.pet(game,seat)));
                game.validateActorGraph();
            }
        }
    }
}
