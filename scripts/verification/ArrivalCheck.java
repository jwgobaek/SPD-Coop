package com.shatteredpixel.shatteredpixeldungeon.lan;

import com.shatteredpixel.shatteredpixeldungeon.CoopSession;
import com.shatteredpixel.shatteredpixeldungeon.ImpVaultTest;
import com.watabou.utils.Bundle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;
import static org.junit.Assert.*;

/** Open a normal checkpoint with two fresh replicas, then reconnect with no local cache.
 * This checks the RoomSync boundary. It is distinct from TCP host crash recovery. */
public final class ArrivalCheck {
    private static PublicDungeon sync(UUID id, RoomSync room, int seat) throws Exception {
        DisplayReplica replica = new DisplayReplica(id,seat);
        replica.refresh(command -> {
            String[] f=command.split(" ");
            return "SYNC".equals(f[0]) ? room.sync(seat,Long.parseLong(f[1]),f[2])
                    : room.part(seat,Long.parseLong(f[1]),Integer.parseInt(f[2]));
        });
        return new PublicDungeon(replica.image());
    }

    public static void main(String[] args) throws Exception {
        if (args.length!=4 || !BuildRevision.ID.equals(args[0].substring(0,12)))
            throw new IllegalArgumentException("engine checkpoint expectedDepth out");
        ImpVaultTest backend=new ImpVaultTest();
        backend.temporary.create();
        backend.startBackend();
        if (Boolean.getBoolean("trial.completedIntro"))
            com.shatteredpixel.shatteredpixeldungeon.SPDSettings.intro(false);
        UUID id=UUID.randomUUID();
        try (var in=Files.newInputStream(Path.of(args[1]));
             CoopSession game=CoopSession.restore(Bundle.read(in))) {
            RoomSync room=new RoomSync(id,game);
            int actor=-1;
            for(int i=0;i<2;i++) {
                PublicDungeon view=sync(id,room,i);
                assertTrue(view.hp>0);
                assertEquals(Integer.parseInt(args[2]),view.depth);
                assertEquals(view.hp,game.hero(i).HP);
                assertEquals(view.pos,game.hero(i).pos);
                if(view.offered) actor=i;
                System.out.printf("seat=%d depth=%d pos=%d hp=%d offered=%s%n",i,view.depth,view.pos,view.hp,view.offered);
            }
            assertTrue(actor>=0);
            var v=sync(id,room,actor);
            String[] request={"","","","",Long.toString(game.player(actor)),Integer.toString(actor),
                    v.source.rows.get("self").split(",")[0],"1",Long.toString(v.source.version),
                    v.source.rows.get("turn"),"WAIT","0","0"};
            String receipt=room.action(actor,request);
            assertTrue(receipt.endsWith(" APPLIED"));
            assertEquals(receipt,room.action(actor,request));
            for(int i=0;i<2;i++) assertEquals(v.source.version+1,sync(id,room,i).source.version);
            try(var stream=Files.newOutputStream(Path.of(args[3]),StandardOpenOption.CREATE_NEW)) {
                assertTrue(Bundle.write(game.checkpoint(),stream));
            }
            System.out.println("WAIT APPLIED once, both independent replicas refreshed, restored build "+BuildRevision.ID);
        } finally {
            backend.stopBackend();
            backend.temporary.delete();
        }
    }
}
