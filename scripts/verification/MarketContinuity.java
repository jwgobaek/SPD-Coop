package com.shatteredpixel.shatteredpixeldungeon.lan;

import com.shatteredpixel.shatteredpixeldungeon.CoopSession;
import com.shatteredpixel.shatteredpixeldungeon.ImpVaultTest;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.watabou.utils.Bundle;
import java.nio.file.*;
import java.util.*;
import static org.junit.Assert.*;

/** New projection of the same campaign. Replay only a market slice with unambiguous public targets. */
public final class MarketContinuity {
    private static PublicDungeon view(DisplayReplica replica, RoomSync room, int seat) throws Exception {
        replica.refresh(command -> {
            String[] f=command.split(" ");
            return f[0].equals("SYNC") ? room.sync(seat,Long.parseLong(f[1]),f[2])
                    : room.part(seat,Long.parseLong(f[1]),Integer.parseInt(f[2]));
        });
        return new PublicDungeon(replica.image());
    }

    private static boolean food(int sprite) {
        return sprite==ItemSpriteSheet.RATION || sprite==ItemSpriteSheet.OVERPRICED;
    }

    private static String bind(PublicDungeon v,String verb,int cell,String handle) {
        if (verb.equals("BUY")) {
            assertEquals(v.pos,cell);
            assertTrue(v.visible(cell));
            assertTrue(food(Integer.parseInt(v.source.rows.get("sale"+cell))));
            String[] quote=v.source.rows.get("quote"+cell).split(",");
            assertEquals("1",quote[3]);
            return quote[0];
        }
        if (verb.equals("EAT")) {
            List<Long> choices=new ArrayList<>();
            for (var it:v.belongings)
                if (food(it.sprite) && v.actions(it).contains("EAT")) choices.add(it.id);
            assertEquals(1,choices.size());
            return Long.toString(choices.get(0));
        }
        assertTrue(verb.equals("WAIT") || verb.equals("MOVE"));
        assertEquals("0",handle);
        return "0";
    }

    public static void main(String[] args) throws Exception {
        Path file=Path.of(args[0]),ledger=Path.of(args[1]),out=Path.of(args[4]);
        assertEquals(args[5],BuildRevision.ID);
        int start=Integer.parseInt(args[2]),end=Integer.parseInt(args[3]);
        var rows=Files.readAllLines(ledger);
        ImpVaultTest fixture=new ImpVaultTest();
        fixture.temporary.create();
        fixture.startBackend();
        try (var stream=Files.newInputStream(file);var game=CoopSession.restore(Bundle.read(stream))) {
            UUID id=UUID.randomUUID();
            var room=new RoomSync(id,game);
            DisplayReplica[] seats={new DisplayReplica(id,0),new DisplayReplica(id,1)};
            long[] seq={0,0};
            for(int n=start;n<end;n++){
                var f=rows.get(n).split("\t",-1);
                int who=Integer.parseInt(f[0]);
                var v=view(seats[who],room,who);
                assertEquals(f[3],v.source.rows.get("turn"));
                assertTrue(v.offered);
                String pick=bind(v,f[4],Integer.parseInt(f[5]),f[6]);
                String[] request={"","","","",Long.toString(game.player(who)),f[0],
                    v.source.rows.get("self").split(",")[0],Long.toString(++seq[who]),Long.toString(v.source.version),
                    f[3],f[4],f[5],pick};
                String receipt=room.action(who,request);
                assertEquals("APPLIED",f[7]);
                assertTrue(receipt,receipt.endsWith(" "+f[7]));
                assertEquals(receipt,room.action(who,request));
                var next=view(seats[who],room,who);
                assertEquals(v.source.version+1,next.source.version);
                System.out.printf("OK n=%d seat=%d verb=%s old=%s alias=%s turn=%s v=%d gold=%s receipt=%s%n",
                        n,who,f[4],f[6],pick,f[3],next.source.version,next.source.rows.get("gold"),receipt);
            }
            try (var output=Files.newOutputStream(out,StandardOpenOption.CREATE_NEW)) {
                assertTrue(Bundle.write(game.checkpoint(),output));
            }
        } finally { fixture.stopBackend();fixture.temporary.delete(); }
    }
}
