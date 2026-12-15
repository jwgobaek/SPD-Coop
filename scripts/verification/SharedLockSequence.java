package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.SkeletonKey;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.SkeletonKey.KeyReplacementTracker;
import com.shatteredpixel.shatteredpixeldungeon.items.food.Food;
import com.shatteredpixel.shatteredpixeldungeon.items.keys.*;
import com.shatteredpixel.shatteredpixeldungeon.journal.Notes;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.watabou.utils.Bundle;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

/** Two staged relics. The shared count is recomputed from actual unopened locks at each turn. */
public final class SharedLockSequence extends HeadlessDungeon {
    private static Key key(int cost,int depth) {
        return cost==1 ? new IronKey(depth) : cost==2 ? new GoldenKey(depth) : new CrystalKey(depth);
    }

    private static int count(KeyReplacementTracker t,int cost) {
        return (cost==1 ? t.ironKeysNeeded : cost==2 ? t.goldenKeysNeeded : t.crystalKeysNeeded)[Dungeon.depth];
    }

    static void run(int first,int cost) throws Exception {
        int other=1-first;
        Bundle saved;
        int initial;
        int[] tracker=new int[2];
        long[] ids=new long[2];
        try(var game=SkeletonInsertTest.room()) {
            CoopMageTest.encounter(game,first);
            SkeletonKey[] worn=new SkeletonKey[2];
            int[] lock=new int[2];
            for (int i : new int[]{first,other}) {
                SewerBeeTest.offer(game,i);
                worn[i]=SkeletonInsertTest.equip(game,i,6);
                ids[i]=game.ownership.identity(worn[i]);
                lock[i]=game.hero(i).pos+1;
                if(cost==1) Level.set(lock[i],Terrain.LOCKED_DOOR);
                else Dungeon.level.drop(new Food(),lock[i]).type=cost==2 ? Heap.Type.LOCKED_CHEST : Heap.Type.CRYSTAL_CHEST;
            }
            assertNotEquals(ids[first],ids[other]);
            var census=new KeyReplacementTracker();
            census.setupKeysForDepth();
            initial=count(census,cost);
            assertTrue(initial>=2);
            Notes.add(key(cost,2));
            for(int i=0;i<initial;i++) Notes.add(key(cost,1));
            for (int i : new int[]{first,other}) {
                SewerBeeTest.offer(game,i);
                game.observe(i);
                int partner=worn[1-i].charges();
                assertFalse(step(game,INSERT,lock[i],worn[1-i]));
                assertEquals(6,worn[i].charges());
                assertTrue(step(game,INSERT,lock[i],worn[i]));
                assertEquals(partner,worn[1-i].charges());
                assertEquals(6-cost,worn[i].charges());
                if(cost==1) assertEquals(Terrain.DOOR,Dungeon.level.map[lock[i]]);
                else assertEquals(Heap.Type.HEAP,Dungeon.level.heaps.get(lock[i]).type);
                var t=KeyReplacementTracker.forLocks(game.hero(i));
                tracker[i]=t.id();
                int remaining=initial-(i==first?1:2);
                assertEquals(remaining,count(t,cost));
                assertEquals(remaining,Notes.keyCount(key(cost,1)));
                assertEquals(1,Notes.keyCount(key(cost,2)));
            }
            assertNotEquals(tracker[first],tracker[other]);
            saved=game.checkpoint();
        }
        try(var game=CoopSession.restore(saved)) {
            for(int i=0;i<2;i++) {
                var hero=game.hero(i);
                var t=KeyReplacementTracker.forLocks(hero);
                assertEquals(tracker[i],t.id());
                assertEquals(initial-2,count(t,cost));
                var item=hero.belongings.getItem(SkeletonKey.class);
                assertTrue(item.isEquipped(hero));
                assertEquals(ids[i],game.ownership.identity(item));
                assertEquals(game.player(i),game.ownership.owner(item));
                assertEquals(6-cost,item.charges());
            }
            assertEquals(initial-2,Notes.keyCount(key(cost,1)));
            assertEquals(1,Notes.keyCount(key(cost,2)));
            assertTrue(step(game,WAIT,0,null));
            System.out.printf("PASS first=%d cost=%d trackers=%d/%d locks=%d->%d otherDepth=1%n",
                    first,cost,tracker[0],tracker[1],initial,initial-2);
        }
    }
    public static void main(String[] args) throws Exception {
        var backend=new SharedLockSequence();
        backend.temporary.create();
        backend.startBackend();
        try { for(int first=0;first<2;first++) for(int cost:new int[]{1,2,5}) run(first,cost); }
        finally { backend.stopBackend(); backend.temporary.delete(); }
    }
}
