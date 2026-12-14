package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.SkeletonKey;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.SkeletonKey.*;
import com.shatteredpixel.shatteredpixeldungeon.items.keys.IronKey;
import com.shatteredpixel.shatteredpixeldungeon.items.food.Food;
import com.shatteredpixel.shatteredpixeldungeon.journal.Notes;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.watabou.utils.Bundle;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;

public class SkeletonInsertTest extends HeadlessDungeon {
    static CoopSession room() {
        var game=CoopSession.open(572,11,HeroClass.WARRIOR);
        game.join(22,HeroClass.WARRIOR);
        return game;
    }

    static SkeletonKey equip(CoopSession g,int seat,int rank) {
        var key = new SkeletonKey();
        key.upgrade(rank);
        MultiAlchemyTest.pick(g,seat,key);
        assertTrue(step(g,EQUIP,0,key));
        SewerBeeTest.offer(g,seat);
        while (key.charges()<key.capacity()) key.charge(g.hero(seat),1);
        return key;
    }

    static StagedInput stage(CoopSession g,int seat) {
        CoopMageTest.encounter(g,seat);
        equip(g,seat,0);
        int cell=g.hero(seat).pos+1;
        Level.set(cell,Terrain.LOCKED_DOOR);
        g.observe(seat);
        return new StagedInput(g,"INSERT",cell);
    }

    static boolean published(CoopSession g,int seat) {
        var h=g.hero(seat);
        var key=h.belongings.getItem(SkeletonKey.class);
        return key!=null && key.isEquipped(h) && g.ownership.owner(key)==g.player(seat)
                && key.charges()==2 && h.buff(KeyReplacementTracker.class)!=null
                && Dungeon.level.map[h.pos+1]==Terrain.DOOR && h.buff(keyRecharge.class)!=null;
    }

    static String signature(CoopSession g,int seat) {
        var h=g.hero(seat);
        var key=h.belongings.getItem(SkeletonKey.class);
        Bundle state=new Bundle();
        key.storeInBundle(state);
        return g.turn()+"/"+g.ownership.identity(key)+"/"+key.charges()+"/"+h.buff(keyRecharge.class).id()+"/"+state.getInt("exp");
    }

    @Test public void physicalDoorsPersonalMenuAndCostSurviveRestore() throws Exception {
        for(int seat=0;seat<2;seat++) {
            Bundle saved;
            String before;
            try(var g=room()) {
                var action=stage(g,seat);
                var h=g.hero(seat);
                var key=h.belongings.getItem(SkeletonKey.class);
                var view=ProjectionChecks.decodedSeat(g,seat);
                assertTrue(view.belongings.stream().anyMatch(i->i.sprite==key.image() && i.charges==3
                        && i.capacity==3 && view.actions(i).contains("INSERT")));
                assertFalse(ProjectionChecks.decodedSeat(g,1-seat).belongings.stream().anyMatch(i->i.sprite==key.image()));
                assertFalse(step(g,INSERT,h.pos,key));
                Dungeon.level.locked=true;
                assertFalse(step(g,INSERT,action.cell,key));
                Dungeon.level.locked=false;
                assertTrue(step(g,INSERT,action.cell,key));
                assertTrue(published(g,seat));
                before=signature(g,seat);
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                assertTrue(published(g,seat));
                assertEquals(before,signature(g,seat));
                var h=g.hero(seat);
                var key=h.belongings.getItem(SkeletonKey.class);
                SewerBeeTest.offer(g,1-seat);
                assertFalse(step(g,INSERT,h.pos+1,key));
                SewerBeeTest.offer(g,seat);
                assertTrue(step(g,INSERT,h.pos+1,key));
                assertEquals(Terrain.HERO_LKD_DR,Dungeon.level.map[h.pos+1]);
                assertEquals(0,key.charges());
                assertEquals(1,key.level());
                SewerBeeTest.offer(g,seat);
                assertTrue(step(g,INSERT,h.pos+1,key));
                assertEquals(0,key.charges());
                assertEquals(Terrain.DOOR,Dungeon.level.map[h.pos+1]);
                SewerBeeTest.offer(g,seat);
                assertFalse(step(g,INSERT,h.pos+1,key));
                assertTrue(step(g,UNEQUIP,0,key));
                assertNull(h.buff(keyRecharge.class));
            }
        }
    }

    @Test public void crystalAndGoldLeaveTheRealChestAndUseTheRightBudget() throws Exception {
        for(int seat=0;seat<2;seat++) for(int cost:new int[]{2,5}) try(var g=room()){
            CoopMageTest.encounter(g,seat);
            var key=equip(g,seat,6);
            assertEquals(6,key.capacity());
            int cell=g.hero(seat).pos+1;
            var chest=Dungeon.level.drop(new Food(),cell);
            chest.type=cost==2 ? Heap.Type.LOCKED_CHEST : Heap.Type.CRYSTAL_CHEST;
            assertTrue(step(g,INSERT,cell,key));
            assertEquals(Heap.Type.HEAP,chest.type);
            assertEquals(6-cost,key.charges());
            assertTrue(chest.peek() instanceof Food);
            var tracker=g.hero(seat).buff(KeyReplacementTracker.class);
            assertNotNull(tracker);
            assertNull(g.hero(1-seat).buff(KeyReplacementTracker.class));
            g.checkpoint();
        }
    }

    @Test public void forbiddenDoorPushAndTemporaryWall() throws Exception {
        for(int seat=0;seat<2;seat++) {
            Bundle saved;
            int cell;
            try(var g=room()) {
                var rat=CoopMageTest.encounter(g,seat);
                var key=equip(g,seat,10);
                var h=g.hero(seat);
                cell=h.pos+1;
                Level.set(cell,Terrain.LOCKED_EXIT);
                assertFalse(step(g,INSERT,cell,key));
                Level.set(cell,Terrain.CRYSTAL_DOOR);
                key.cursed=true;
                assertFalse(step(g,INSERT,cell,key));
                key.cursed=false;
                Buff.affect(h,MagicImmune.class);
                assertFalse(step(g,INSERT,cell,key));
                Buff.detach(h,MagicImmune.class);
                assertTrue(step(g,INSERT,cell,key));
                assertEquals(Terrain.EMPTY,Dungeon.level.map[cell]);
                assertEquals(3,key.charges());
                SewerBeeTest.offer(g,seat);
                Level.set(cell,Terrain.OPEN_DOOR);
                int other=g.hero(1-seat).pos;
                Level.set(other,Terrain.OPEN_DOOR);
                assertFalse(step(g,INSERT,other,key));
                rat.pos=cell;
                rat.rooted=true;
                assertFalse(step(g,INSERT,cell,key));
                rat.rooted=false;
                assertTrue(step(g,INSERT,cell,key));
                assertEquals(cell+1,rat.pos);
                assertEquals(Terrain.HERO_LKD_DR,Dungeon.level.map[cell]);
                SewerBeeTest.offer(g,seat);
                while (key.charges()<key.capacity()) key.charge(h,1);
                assertTrue(step(g,INSERT,h.pos-1,key));
                assertTrue(Dungeon.level.solid[h.pos-1]);
                assertTrue(ProjectionChecks.decodedSeat(g,seat).source.rows.containsKey("keywall"+(h.pos-1)));
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                assertTrue(Dungeon.level.solid[cell-2]);
                for(int i=0;i<26;i++) assertTrue(step(g,WAIT,0,null));
                assertFalse(Dungeon.level.solid[cell-2]);
            }
        }
    }

    @Test public void sharedIronKeysAreReconciledFromTheRemainingLocks() {
        for(int seat=0;seat<2;seat++) try(var g=room()) {
            var input=stage(g,seat);
            var h=g.hero(seat);
            Level.set(h.pos-1,Terrain.LOCKED_DOOR);
            var real=new IronKey(Dungeon.depth);
            Notes.add(real);
            assertTrue(step(g,INSERT,input.cell,h.belongings.getItem(SkeletonKey.class)));
            assertEquals(1,Notes.keyCount(real));
            SewerBeeTest.offer(g,seat);
            assertTrue(step(g,UNLOCK,h.pos-1,null));
            assertEquals(0,Notes.keyCount(real));
            assertEquals(Terrain.DOOR,Dungeon.level.map[h.pos-1]);
        }
    }
}
