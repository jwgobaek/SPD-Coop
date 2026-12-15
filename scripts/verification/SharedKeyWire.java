package com.shatteredpixel.shatteredpixeldungeon.lan;

import com.shatteredpixel.shatteredpixeldungeon.*;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.SkeletonKey.KeyReplacementTracker;
import com.shatteredpixel.shatteredpixeldungeon.items.keys.*;
import com.shatteredpixel.shatteredpixeldungeon.journal.Notes;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import static org.junit.Assert.*;
import java.util.UUID;

/** Public seat handle plus real RoomSync request, without a TCP transport or a UI. */
public final class SharedKeyWire extends HeadlessDungeon {
    static void run(int seat,int type) throws Exception {
        try (var game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
            game.join(22,HeroClass.WARRIOR);
            CoopMageTest.encounter(game,seat);
            for (int i=0;i<10 && game.activeSeat()!=seat;i++)
                assertTrue(CoopFloorsTest.step(game,CoopSession.Action.WAIT,0,null));
            assertEquals(seat,game.activeSeat());
            var other=game.hero(1-seat);
            var tracker=Buff.affect(other,KeyReplacementTracker.class);
            int pos=game.hero(seat).pos;
            if (type==1) Dungeon.level.drop(new com.shatteredpixel.shatteredpixeldungeon.items.food.Food(),pos-1).type=
                    com.shatteredpixel.shatteredpixeldungeon.items.Heap.Type.LOCKED_CHEST;
            else Level.set(pos-1,type==0 ? Terrain.LOCKED_DOOR : Terrain.CRYSTAL_DOOR);
            var item=type==0 ? new IronKey(1) : type==1 ? new GoldenKey(1) : new CrystalKey(1);
            Dungeon.level.drop(item,pos);
            game.observe(seat);
            var uuid=UUID.randomUUID();
            var room=new RoomSync(uuid,game);
            var replica=new DisplayReplica(uuid,seat);
            replica.refresh(command -> {
                String[] f=command.split(" ");
                return f[0].equals("SYNC") ? room.sync(seat,Long.parseLong(f[1]),f[2])
                        : room.part(seat,Long.parseLong(f[1]),Integer.parseInt(f[2]));
            });
            var view=new PublicDungeon(replica.image());
            var visible=view.floor.get(pos);
            assertNotNull(visible);
            int before=Notes.keyCount(item);
            String[] fields={"","","","",Long.toString(game.player(seat)),Integer.toString(seat),
                    view.source.rows.get("self").split(",")[0],"1",Long.toString(view.source.version),
                    view.source.rows.get("turn"),"PICK_UP",Integer.toString(pos),Long.toString(visible.id)};
            String response=room.action(seat,fields);
            String status=response.substring(response.lastIndexOf(' ')+1);
            System.out.printf("WIRE_PICK_UP %s seat=%d handle=%d result=%s before=%d after=%d%n",
                    item.getClass().getSimpleName(),seat,visible.id,status,before,Notes.keyCount(item));
            assertEquals(response,room.action(seat,fields));
            assertEquals("APPLIED",status);
            assertEquals(before+1,Notes.keyCount(item));
            assertSame(tracker,KeyReplacementTracker.forLocks(game.hero(seat)));
            game.checkpoint();
        }
    }
    public static void main(String[] args) throws Exception {
        var f=new SharedKeyWire();
        f.temporary.create();
        f.startBackend();
        try { for (int seat=0;seat<2;seat++) for(int type=0;type<3;type++) run(seat,type); }
        finally { f.stopBackend(); f.temporary.delete(); }
    }
}
