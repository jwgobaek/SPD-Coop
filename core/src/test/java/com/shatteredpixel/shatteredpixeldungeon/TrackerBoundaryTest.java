package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.SkeletonKey;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.SkeletonKey.KeyReplacementTracker;
import com.shatteredpixel.shatteredpixeldungeon.items.keys.*;
import com.shatteredpixel.shatteredpixeldungeon.journal.Notes;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.watabou.utils.Bundle;
import org.junit.Test;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

public class TrackerBoundaryTest extends HeadlessDungeon {
    private static Bundle old() {
        Bundle b=new Bundle();
        new KeyReplacementTracker().storeInBundle(b);
        int[] counts=new int[26];
        counts[1]=1;
        counts[25]=5;
        for(String key:new String[]{"iron_needed","golden_needed","crystal_needed"}) b.put(key,counts);
        return b;
    }

    @Test public void oldTriplesArePaddedOnceAndDamagedRecordsRejected() {
        KeyReplacementTracker t=new KeyReplacementTracker();
        t.restoreFromBundle(old());
        for(int[] counts:new int[][]{t.ironKeysNeeded,t.goldenKeysNeeded,t.crystalKeysNeeded}) {
            assertEquals(27,counts.length);
            assertEquals(1,counts[1]);
            assertEquals(5,counts[25]);
            assertEquals(-1,counts[26]);
        }
        for(int length:new int[]{0,25,26,27,28}) {
            Bundle b=old();
            int[] values=new int[length];
            if(length==26) values[1]=-2;
            b.put("golden_needed",values);
            reject(b);
        }
        reject(new Bundle());
        Bundle excessive=old();
        int[] counts=new int[26];
        counts[25]=Integer.MAX_VALUE;
        excessive.put("iron_needed",counts);
        reject(excessive);
    }

    private static void reject(Bundle b) {
        try { new KeyReplacementTracker().restoreFromBundle(b); fail("Bad tracker accepted"); }
        catch(IllegalArgumentException expected) { }
    }

    @Test public void sharedIronPickupsRecountActualLocksForEitherSeat() {
        for(int seat=0;seat<2;seat++) try(var g=SkeletonInsertTest.room()) {
            var input=SkeletonInsertTest.stage(g,seat);
            var key=g.hero(seat).belongings.getItem(SkeletonKey.class);
            assertTrue(step(g,INSERT,input.cell,key));
            var t=g.hero(seat).buff(KeyReplacementTracker.class);
            assertSame(t,KeyReplacementTracker.forLocks(g.hero(1-seat)));
            int needed=t.ironKeysNeeded[1];
            Level.set(input.cell,Terrain.LOCKED_DOOR);
            MultiAlchemyTest.pick(g,1-seat,new IronKey(1));
            assertEquals(needed+1,t.ironKeysNeeded[1]);
            assertEquals(1,Notes.keyCount(new IronKey(1)));
            assertEquals(2,key.charges());
            assertNull(g.hero(1-seat).buff(SkeletonKey.keyRecharge.class));
            Notes.add(new IronKey(2));
            Level.set(input.cell,Terrain.DOOR);
            MultiAlchemyTest.pick(g,1-seat,new IronKey(1));
            assertEquals(Math.min(needed,2),Notes.keyCount(new IronKey(1)));
            assertEquals(1,Notes.keyCount(new IronKey(2)));
        }
    }

    @Test public void mineAndVaultCannotRetireMainFloorKeys() {
        for(boolean mine:new boolean[]{true,false}) try(var g=CavesInteriorTest.open(mine?570:572)) {
            if(mine) {
                MiningBranchTest.prepareEntrance(g,570);
                MiningBranchTest.atBranchGate(g,Dungeon.level.getTransition(
                        com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition.Type.BRANCH_EXIT).cell());
            } else ImpVaultTest.entrance(g);
            var t=Buff.affect(g.hero(0),KeyReplacementTracker.class);
            int floor=Dungeon.depth;
            t.ironKeysNeeded[floor]=0;
            Notes.add(new IronKey(floor));
            CoopFloorsTest.cross(g);
            assertNotEquals(0,Dungeon.branch);
            assertEquals(floor,Dungeon.depth);
            assertNull(KeyReplacementTracker.forLocks(g.hero(1)));
            t.processExcessKeys();
            t.clearDepth();
            t.processIronLockOpened();
            assertEquals(0,t.ironKeysNeeded[floor]);
            assertEquals(1,Notes.keyCount(new IronKey(floor)));
        }
    }

    @Test public void trackerSurvivesAmuletFloorSaveAndAscent() {
        Bundle saved;
        int actor;
        try(var g=CavesInteriorTest.open(578)) {
            var t=Buff.affect(g.hero(0),KeyReplacementTracker.class);
            actor=t.id();
            YogArenaTest.prepareBoundary(g,"return25");
            assertEquals(26,Dungeon.depth);
            assertSame(t,KeyReplacementTracker.forLocks(g.hero(1)));
            assertEquals(0,t.ironKeysNeeded[26]);
            saved=g.checkpoint();
        }
        try(var g=CoopSession.restore(saved)) {
            var t=g.hero(0).buff(KeyReplacementTracker.class);
            assertEquals(actor,t.id());
            assertEquals(0,t.ironKeysNeeded[26]);
            CoopFloorsTest.cross(g);
            assertEquals(25,Dungeon.depth);
            assertSame(t,KeyReplacementTracker.forLocks(g.hero(1)));
            SewerSpecialActorTest.atGate(g,Dungeon.level.entrance());
            int owner=g.amuletOwner();
            assertTrue(g.chooseAscent(owner));
            assertTrue(g.chooseAscent(1-owner));
            CoopFloorsTest.cross(g);
            assertEquals(24,Dungeon.depth);
            assertSame(t,KeyReplacementTracker.forLocks(g.hero(1)));
            assertTrue(t.crystalKeysNeeded[24]>=0);
        }
    }
}
