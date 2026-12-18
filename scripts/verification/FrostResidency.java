package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Blob;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Freezing;
import com.shatteredpixel.shatteredpixeldungeon.items.food.FrozenCarpaccio;
import com.shatteredpixel.shatteredpixeldungeon.items.food.MysteryMeat;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfCleansing;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Bundle;
import java.io.ByteArrayOutputStream;
import org.junit.Test;

import static org.junit.Assert.*;

/** Arranged late arrivals. Elapsed samples include the whole WAIT, not just the heap check. */
public final class FrostResidency extends HeadlessDungeon {
    private static void advance(CoopSession room, int actions) {
        for (int i=0;i<actions;i++)
            assertTrue(CoopFloorsTest.step(room,CoopSession.Action.WAIT,0,null));
    }

    private static void check(int[] cells, long[] ids, CoopSession room) {
        Freezing ice=(Freezing)Dungeon.level.blobs.get(Freezing.class);
        assertEquals(3*cells.length,ice.volume);
        for (int i=0;i<cells.length;i++) {
            assertEquals(3,ice.cur[cells[i]]);
            var heap=Dungeon.level.heaps.get(cells[i]);
            assertEquals(1,heap.items.size());
            assertTrue(heap.peek() instanceof PotionOfCleansing);
            assertEquals(ids[i],room.ownership.identity(heap.peek()));
        }
        room.validateActorGraph();
    }

    @Test public void deferredCellsSurviveAnInactiveFloorAndRecoverIndependently() throws Exception {
        Bundle save;
        int[] cells=new int[8];
        long[] ids=new long[cells.length];
        try(var game=SkeletonInsertTest.room()) {
            int center=CoopMageTest.encounter(game,0).pos-3;
            for(int i=0;i<cells.length;i++) {
                int cell=cells[i]=center-Dungeon.level.width()+i-4;
                assertNull(Dungeon.level.heaps.get(cell));
                GameScene.add(Blob.seed(cell,3,Freezing.class));
                Dungeon.level.drop(new PotionOfCleansing(),cell);
            }
            save=game.checkpoint();
            for(int i=0;i<cells.length;i++)
                ids[i]=game.ownership.identity(Dungeon.level.heaps.get(cells[i]).peek());
        }
        for(int pass=1;pass<=6;pass++) try(var game=CoopSession.restore(save)) {
            long start=System.nanoTime();
            advance(game,80);
            long micros=(System.nanoTime()-start)/1000;
            check(cells,ids,game);
            save=game.checkpoint();
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            assertTrue(Bundle.write(save,bytes));
            System.gc();
            Runtime rt=Runtime.getRuntime();
            System.out.printf("HELD waits=%d cells=%d volume=24 blockUs=%d save=%d heap=%d%n",
                    pass*80,cells.length,micros,bytes.size(),rt.totalMemory()-rt.freeMemory());
        }
        try(var game=CoopSession.restore(save)) {
            SewerDepthTest.gate(game,true);
            assertEquals(2,Dungeon.depth);
            save=game.checkpoint();
        }
        try(var game=CoopSession.restore(save)) {
            SewerDepthTest.gate(game,false);
            assertEquals(1,Dungeon.depth);
            check(cells,ids,game);
            var heap=Dungeon.level.heaps.get(cells[0]);
            var blocker=heap.peek();
            heap.remove(blocker);
            Dungeon.level.drop(blocker,cells[0]+Dungeon.level.width());
            Dungeon.level.drop(new MysteryMeat(),cells[0]);
            advance(game,15);
            assertTrue(Dungeon.level.heaps.get(cells[0]).peek() instanceof FrozenCarpaccio);
            var ice=(Freezing)Dungeon.level.blobs.get(Freezing.class);
            assertEquals(0,ice.cur[cells[0]]);
            assertEquals(21,ice.volume);
            for(int i=1;i<cells.length;i++) assertEquals(3,ice.cur[cells[i]]);
            assertEquals(ids[0],game.ownership.identity(blocker));
            save=game.checkpoint();
        }
        try(var game=CoopSession.restore(save)) {
            advance(game,5);
            assertEquals(21,((Freezing)Dungeon.level.blobs.get(Freezing.class)).volume);
            assertTrue(Dungeon.level.heaps.get(cells[0]).peek() instanceof FrozenCarpaccio);
        }
        assertTrue(Actor.all().isEmpty());
    }

    @Test public void aReplacementBlockerHoldsTheOriginalMeatUntilTheLastRemoval() throws Exception {
        int pos;
        long oldId, nextId;
        Bundle save;
        try(var g=SkeletonInsertTest.room()) {
            pos=CoopMageTest.encounter(g,0).pos-3;
            assertNull(Dungeon.level.heaps.get(pos));
            GameScene.add(Blob.seed(pos,3,Freezing.class));
            var first=new PotionOfCleansing();
            Dungeon.level.drop(first,pos);
            g.checkpoint();
            oldId=g.ownership.identity(first);
            advance(g,6);
            var meat=new MysteryMeat();
            Dungeon.level.drop(meat,pos);
            advance(g,10);
            var heap=Dungeon.level.heaps.get(pos);
            assertTrue(heap.items.contains(meat));
            assertTrue(heap.items.contains(first));
            heap.remove(first);
            Dungeon.level.drop(first,pos+Dungeon.level.width());
            var second=new PotionOfCleansing();
            Dungeon.level.drop(second,pos);
            save=g.checkpoint();
            nextId=g.ownership.identity(second);
            assertNotEquals(oldId,nextId);
            assertEquals(oldId,g.ownership.identity(first));
        }
        try(var g=CoopSession.restore(save)) {
            advance(g,60);
            var heap=Dungeon.level.heaps.get(pos);
            var next=heap.items.stream().filter(PotionOfCleansing.class::isInstance).findFirst().orElseThrow();
            assertEquals(nextId,g.ownership.identity(next));
            assertEquals(3,((Freezing)Dungeon.level.blobs.get(Freezing.class)).cur[pos]);
            assertEquals(2,heap.items.size());
            heap.remove(next);
            Dungeon.level.drop(next,pos-Dungeon.level.width());
            advance(g,20);
            assertEquals(1,heap.items.size());
            assertTrue(heap.peek() instanceof FrozenCarpaccio);
            assertEquals(0,((Freezing)Dungeon.level.blobs.get(Freezing.class)).volume);
            save=g.checkpoint();
        }
        try(var g=CoopSession.restore(save)) {
            advance(g,4);
            assertEquals(1,Dungeon.level.heaps.get(pos).items.size());
            assertTrue(Dungeon.level.heaps.get(pos).peek() instanceof FrozenCarpaccio);
            System.out.printf("REPLACED pos=%d old=%d new=%d volume=0 frozen=1%n",pos,oldId,nextId);
        }
        assertTrue(Actor.all().isEmpty());
    }
}
