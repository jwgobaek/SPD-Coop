package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Blob;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Freezing;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Frost;
import com.shatteredpixel.shatteredpixeldungeon.items.food.MysteryMeat;
import com.shatteredpixel.shatteredpixeldungeon.items.food.FrozenCarpaccio;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfCleansing;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Bundle;
import org.junit.Test;
import static org.junit.Assert.*;

public class DeferredFrostTest extends HeadlessDungeon {
    private void ticks(CoopSession game) {
        for (int i=0;i<5;i++)
            assertTrue(CoopFloorsTest.step(game,CoopSession.Action.WAIT,0,null));
    }

    @Test public void lateHeapDefersOnlyItsCellAndSurvivesTwoLoads() {
        for (int seat=0;seat<2;seat++) {
            Bundle save;
            int cell;
            long id;
            try(var game=SkeletonInsertTest.room()) {
                cell=CoopMageTest.encounter(game,seat).pos;
                GameScene.add(Blob.seed(cell-1,2,Freezing.class));
                Blob.seed(cell,3,Freezing.class);
                Dungeon.level.drop(new MysteryMeat(),cell-1);
                var food=new MysteryMeat();
                game.ownership.claim(food,game.player(1-seat));
                id=game.ownership.identity(food);
                Dungeon.level.drop(food,cell);
                Dungeon.level.drop(new PotionOfCleansing(),cell);
                save=game.checkpoint();
            }
            for(int pass=0;pass<2;pass++) try(var game=CoopSession.restore(save)) {
                ticks(game);
                assertTrue(Dungeon.level.heaps.get(cell-1).items.getFirst() instanceof FrozenCarpaccio);
                var ice=(Freezing)Dungeon.level.blobs.get(Freezing.class);
                assertEquals(3,ice.cur[cell]);
                assertNull(Actor.findChar(cell).buff(Frost.class));
                assertEquals(2,Dungeon.level.heaps.get(cell).items.size());
                save=game.checkpoint();
            }
            try(var game=CoopSession.restore(save)) {
                var heap=Dungeon.level.heaps.get(cell);
                var blocker=heap.items.stream().filter(i->i instanceof PotionOfCleansing).findFirst().orElseThrow();
                heap.remove(blocker);
                Dungeon.level.drop(blocker,cell-2);
                ticks(game);
                assertEquals(1,heap.items.size());
                var converted=heap.items.getFirst();
                assertTrue(converted instanceof FrozenCarpaccio);
                assertEquals(id,game.ownership.identity(converted));
                assertEquals(game.player(1-seat),game.ownership.owner(converted));
                assertTrue(Dungeon.level.heaps.get(cell-2).items.contains(blocker));
                game.validateActorGraph();
            }
        }
    }

    @Test public void persistentHeapDoesNotAccumulateDurationOrFreezeTheRoom() {
        Bundle save;
        int cell;
        try(var game=SkeletonInsertTest.room()) {
            cell=CoopMageTest.encounter(game,0).pos-2;
            GameScene.add(Blob.seed(cell,3,Freezing.class));
            Dungeon.level.drop(new PotionOfCleansing(),cell);
            save=game.checkpoint();
        }
        for(int pass=0;pass<4;pass++) try(var game=CoopSession.restore(save)) {
            var ice=(Freezing)Dungeon.level.blobs.get(Freezing.class);
            for(int i=0;i<25;i++) {
                ticks(game);
                assertEquals(3,ice.cur[cell]);
                assertEquals(3,ice.volume);
                assertEquals(1,Dungeon.level.heaps.get(cell).items.size());
            }
            save=game.checkpoint();
        }
        try(var game=CoopSession.restore(save)) {
            var heap=Dungeon.level.heaps.get(cell);
            var potion=heap.items.getFirst();
            heap.remove(potion);
            Dungeon.level.drop(potion,cell-1);
            Dungeon.level.drop(new MysteryMeat(),cell);
            // WAIT advances a seat, not necessarily the blob clock. Allow both seats to yield for each unit of remaining duration.
            ticks(game);
            ticks(game);
            ticks(game);
            assertEquals(0,((Freezing)Dungeon.level.blobs.get(Freezing.class)).volume);
            assertTrue(Dungeon.level.heaps.get(cell).peek() instanceof FrozenCarpaccio);
            assertSame(potion,Dungeon.level.heaps.get(cell-1).peek());
            game.validateActorGraph();
        }
    }
}
