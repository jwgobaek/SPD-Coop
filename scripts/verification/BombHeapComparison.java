package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.bombs.Bomb;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.food.SmallRation;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.watabou.utils.Bundle;
import static org.junit.Assert.*;

/** Exercise the game's original item callbacks under the headless scheduler, outside live verbs. */
public class BombHeapComparison extends HeadlessDungeon {
    private static void deploy(Bomb item,int cell) throws Exception {
        var flag=Bomb.class.getDeclaredField("lightingFuse");
        flag.setAccessible(true);
        var action=Bomb.class.getDeclaredMethod("onThrow",int.class);
        action.setAccessible(true);
        boolean before=flag.getBoolean(null);
        flag.setBoolean(null,true);
        try { action.invoke(item,cell); }
        finally { flag.setBoolean(null,before); }
    }

    static void isolated(int seat,boolean reload) throws Exception {
        int id, fuse, cell, ratId, door, other;
        float delay;
        Bundle saved;
        try(CoopSession game=CavesInteriorTest.open(572)) {
            Rat rat=CoopMageTest.encounter(game,seat);
            SewerBeeTest.offer(game,seat);
            ratId=rat.id();
            var owner=game.hero(seat);
            cell=rat.pos-1;
            door=cell-Dungeon.level.width();
            other=rat.pos+1;
            Level.set(door,Terrain.DOOR);
            var item=new Bomb();
            assertTrue(item.collect(owner.belongings.backpack));
            id=(int)game.ownership.identity(item);
            assertSame(item,item.detach(owner.belongings.backpack));
            game.ownership.claim(item,game.player(seat));
            deploy(item,cell);
            assertSame(item,Dungeon.level.heaps.get(cell).peek());
            fuse=item.fuse.id();
            delay=item.fuse.cooldown();
            assertEquals(2f,delay,0f);
            var second=new Bomb();
            Dungeon.level.drop(second,rat.pos);
            Dungeon.level.drop(new SmallRation(),other);
            if (!reload) {
                resolve(game,seat,cell,door,other,ratId,fuse);
                return;
            }
            // A transient Fuse isn't admitted by the production checkpoint graph.
            // Keep this a native item round trip. It must not be advertised as room recovery.
            IllegalStateException blocked=assertThrows(IllegalStateException.class,game::checkpoint);
            assertTrue(blocked.getMessage(),blocked.getMessage().contains("Bomb$Fuse"));
            saved=new Bundle();
            saved.put("item",item);
            var heap=Dungeon.level.heaps.get(cell);
            assertTrue(heap.items.remove(item));
            Actor.remove(item.fuse);
            var replacement=(Bomb)saved.get("item");
            assertNotSame(item,replacement);
            game.ownership.transform(item,replacement);
            heap.items.add(replacement);
            item=replacement;
            assertEquals(id,game.ownership.identity(item));
            assertEquals(game.player(seat),game.ownership.owner(item));
            System.out.printf("NATIVE round-trip seat=%d heap=%d id=%d roomCheckpoint=REJECTED%n",seat,cell,id);
            assertEquals(fuse,item.fuse.id());
            assertSame(item.fuse,Actor.findById(fuse));
            assertEquals(delay,item.fuse.cooldown(),0f);
            resolve(game,seat,cell,door,other,ratId,fuse);
        }
    }
    private static void resolve(CoopSession game,int seat,int cell,int door,int other,int ratId,int fuse) {
        int steps=0;
        Rat rat=(Rat)Actor.findById(ratId);
        int before=rat.HP;
        while(Actor.findById(fuse)!=null && steps++<12) SewerSpecialActorTest.waitOne(game);
        assertNull(Actor.findById(fuse));
        assertNull(Dungeon.level.heaps.get(cell));
        assertNull(Dungeon.level.heaps.get(rat.pos));
        assertNull(Dungeon.level.heaps.get(other));
        assertNotEquals(Terrain.DOOR,Dungeon.level.map[door]);
        assertTrue(rat.HP<before);
        System.out.printf("EXPLODED seat=%d fuse=%d steps=%d rat=%d->%d door=%d chain=true%n",
                seat,fuse,steps,before,rat.HP,Dungeon.level.map[door]);
    }

    public static void main(String[] args) throws Exception {
        var f=new BombHeapComparison();
        f.temporary.create();
        f.startBackend();
        try {
            for(boolean reload:new boolean[]{false,true}) for(int seat=0;seat<2;seat++) isolated(seat,reload);
        } finally { f.stopBackend(); f.temporary.delete(); }
    }
}
