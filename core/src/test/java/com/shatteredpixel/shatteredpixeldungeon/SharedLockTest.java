package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.SkeletonKey;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.SkeletonKey.KeyReplacementTracker;
import com.shatteredpixel.shatteredpixeldungeon.items.food.Food;
import com.shatteredpixel.shatteredpixeldungeon.items.keys.*;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Dagger;
import com.shatteredpixel.shatteredpixeldungeon.journal.Notes;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.watabou.utils.Bundle;
import org.junit.Test;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

public class SharedLockTest extends HeadlessDungeon {
    static Key key(String mode,int depth) {
        return mode.contains("gold") ? new GoldenKey(depth) : new CrystalKey(depth);
    }

    static StagedInput stage(CoopSession g,int seat,String mode) {
        CoopMageTest.encounter(g,seat);
        SewerBeeTest.offer(g,seat);
        int pos=g.hero(seat).pos;
        int cell=pos+1;
        boolean door=mode.contains("door");
        if (door) Level.set(cell,Terrain.CRYSTAL_DOOR);
        else Dungeon.level.drop(new Food(),cell).type=mode.contains("gold")
                ? Heap.Type.LOCKED_CHEST : Heap.Type.CRYSTAL_CHEST;
        boolean collect=mode.contains("pick");
        Key item=key(mode,1);
        if (collect) Dungeon.level.drop(item,pos);
        else if (mode.contains("link")) {
            // Real PICK_UP by the partner before handing the next offered action to the UI.
            Dungeon.level.drop(new Food(),pos-1).type=mode.contains("gold")
                    ? Heap.Type.LOCKED_CHEST : Heap.Type.CRYSTAL_CHEST;
            MultiAlchemyTest.pick(g,1-seat,item);
            assertEquals(1,Notes.keyCount(key(mode,1)));
            SewerBeeTest.offer(g,seat);
        } else Notes.add(item);
        g.observe(seat);
        return new StagedInput(g,collect?"PICK_UP":door?"UNLOCK":"OPEN",collect?pos:cell);
    }

    static boolean published(CoopSession g,int seat,String mode) {
        int pos=g.hero(seat).pos;
        boolean collect=mode.contains("pick");
        if (Notes.keyCount(key(mode,1))!=(collect?1:0)) return false;
        if (collect) return Dungeon.level.heaps.get(pos)==null;
        if (mode.contains("link") && Dungeon.level.heaps.get(pos-1).type!=
                (mode.contains("gold") ? Heap.Type.LOCKED_CHEST : Heap.Type.CRYSTAL_CHEST)) return false;
        if (mode.contains("door")) return Dungeon.level.map[pos+1]==Terrain.EMPTY;
        Heap heap=Dungeon.level.heaps.get(pos+1);
        return heap!=null && heap.type==Heap.Type.HEAP && heap.peek() instanceof Food;
    }

    static String signature(CoopSession g,int seat) {
        int pos=g.hero(seat).pos;
        Heap heap=Dungeon.level.heaps.get(pos+1);
        return g.turn()+"/"+Notes.keyCount(new GoldenKey(1))+"/"+Notes.keyCount(new CrystalKey(1))
                +"/"+Dungeon.level.map[pos+1]+"/"+(heap==null?"-":heap.type+"/"+g.ownership.identity(heap.peek()));
    }

    @Test public void cursedDistractionSpendsTimeWithoutUsingTheSharedKey() throws Exception {
        for(int seat=0;seat<2;seat++) for(String type:new String[]{"gold","crystal","door"}) {
            int distracted=0;
            for (int seed=572;seed<580 && distracted==0;seed++) {
                try(var g=CoopSession.open(seed,11,com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass.WARRIOR)) {
                    g.join(22,com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass.WARRIOR);
                    var input=stage(g,seat,type);
                    var key=SkeletonInsertTest.equip(g,seat,0);
                    key.cursed=true;
                    var h=g.hero(seat);
                    int charges=key.charges();
                    float start=com.shatteredpixel.shatteredpixeldungeon.actors.Actor.now()+h.cooldown();
                    assertTrue(step(g,type.equals("door")?UNLOCK:OPEN,input.cell,null));
                    if (Notes.keyCount(key(type,1))==0) {
                        assertTrue(published(g,seat,type));
                        continue;
                    }
                    assertEquals(start+2*Key.TIME_TO_UNLOCK,
                            com.shatteredpixel.shatteredpixeldungeon.actors.Actor.now()+h.cooldown(),0.001f);
                    assertEquals(charges,key.charges());
                    if (type.equals("door")) assertEquals(Terrain.CRYSTAL_DOOR,Dungeon.level.map[input.cell]);
                    else assertNotEquals(Heap.Type.HEAP,Dungeon.level.heaps.get(input.cell).type);
                    assertEquals(1,Notes.keyCount(key(type,1)));
                    distracted++;
                    g.checkpoint();
                }
            }
            assertEquals(1,distracted);
        }
    }

    @Test public void oneSharedKeyCannotOpenBothLocks() throws Exception {
        for(int seat=0;seat<2;seat++) for(String type:new String[]{"linkgold","linkcrystal"}) {
            Bundle saved;
            try(var g=SkeletonInsertTest.room()) {
                stage(g,seat,type);
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                int pos=g.hero(seat).pos;
                assertTrue(step(g,OPEN,pos+1,null));
                assertTrue(published(g,seat,type));
                SewerBeeTest.offer(g,seat);
                long before=g.turn();
                assertFalse(step(g,OPEN,pos-1,null));
                assertEquals(before,g.turn());
                for(int s=0;s<2;s++) assertNull(ProjectionChecks.decodedSeat(g,s).source.rows.get(
                        type.contains("gold")?"goldenkeys":"crystalkeys"));
                g.checkpoint();
            }
        }
    }

    @Test public void eitherPartnerCanSpendJournalKeysOnlyOnceAfterResume() throws Exception {
        for(int seat=0;seat<2;seat++) for(String type:new String[]{"gold","crystal","door"}) {
            Bundle saved;
            int cell;
            var action=type.equals("door")?UNLOCK:OPEN;
            String row=type.equals("gold")?"goldenkeys":"crystalkeys";
            try(var g=SkeletonInsertTest.room()) {
                stage(g,seat,"pick"+type);
                int pos=g.hero(seat).pos;
                cell=pos+1;
                var item=Dungeon.level.heaps.get(pos).peek();
                assertFalse(step(g,action,cell,null));
                Notes.add(key(type,2));
                assertFalse(step(g,action,cell,null));
                Buff.affect(g.hero(1-seat),KeyReplacementTracker.class);
                assertTrue(step(g,PICK_UP,pos,item));
                assertTrue(published(g,seat,"pick"+type));
                for (int i=0;i<2;i++) assertEquals("1",ProjectionChecks.decodedSeat(g,i).source.rows.get(row));
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                SewerBeeTest.offer(g,1-seat);
                assertTrue(step(g,action,cell,null));
                assertTrue(published(g,seat,type));
                assertEquals(1,Notes.keyCount(key(type,2)));
                assertNull(ProjectionChecks.decodedSeat(g,seat).source.rows.get(row));
                SewerBeeTest.offer(g,seat);
                assertFalse(step(g,action,cell,null));
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                assertTrue(published(g,seat,type));
                assertEquals(1,Notes.keyCount(key(type,2)));
            }
        }
    }

    @Test public void fullBagAndLockedChestDoNotRevealLootOrSpendArtifactCharge() throws Exception {
        for(int seat=0;seat<2;seat++) for(String type:new String[]{"pickgold","pickcrystal"})
            try(var g=SkeletonInsertTest.room()) {
                CoopMageTest.encounter(g,seat);
                var key=SkeletonInsertTest.equip(g,seat,0);
                stage(g,seat,type);
                var h=g.hero(seat);
                var bag=h.belongings.backpack;
                while (bag.canHold(new Dagger())) assertTrue(new Dagger().collect(bag));
                int size=bag.items.size();
                var v=ProjectionChecks.decodedSeat(g,seat);
                assertTrue(v.chest(h.pos+1));
                assertNull(v.floor.get(h.pos+1));
                assertTrue(step(g,PICK_UP,h.pos,Dungeon.level.heaps.get(h.pos).peek()));
                SewerBeeTest.offer(g,seat);
                assertTrue(step(g,OPEN,h.pos+1,null));
                assertEquals(3,key.charges());
                assertEquals(size,bag.items.size());
                g.checkpoint();
            }
    }

    @Test public void sameDepthBranchAndForeignDepthCannotUseMainFloorLedger() {
        for(int seat=0;seat<2;seat++) for(String mode:new String[]{"gold","crystal","door"})
            try(var g=SkeletonInsertTest.room()) {
                var input=stage(g,seat,mode);
                int pos=g.hero(seat).pos;
                Key other=key(mode,2);
                Dungeon.level.drop(other,pos);
                assertFalse(step(g,PICK_UP,pos,other));
                var before=signature(g,seat);
                for(int branch:new int[]{1,2}) {
                    Dungeon.branch=branch;
                    try {
                        assertFalse(step(g,CoopSession.Action.valueOf(input.verb),input.cell,null));
                        assertEquals(before,signature(g,seat));
                        assertSame(other,Dungeon.level.heaps.get(pos).peek());
                    } finally { Dungeon.branch=0; }
                }
            }
    }
}
