package com.shatteredpixel.shatteredpixeldungeon.lan;

import com.shatteredpixel.shatteredpixeldungeon.CoopSession;
import com.shatteredpixel.shatteredpixeldungeon.HeadlessDungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import org.junit.Test;
import java.util.UUID;
import static org.junit.Assert.*;

/** Force an action between the first and second pages of a peer's full refresh. */
public final class TransferOverlapTest extends HeadlessDungeon {
    private static void waitOne(RoomSync sync) {
        CoopSession game=sync.game;
        int s=game.activeSeat();
        String command="T 0 0 DO "+game.player(s)+" "+s+" "+game.hero(s).id()+" "+
                (sync.highest(s)+1)+" "+sync.version+" "+game.turn()+" WAIT 0 0";
        String result=sync.action(s,command.split(" "));
        assertTrue(result,result.endsWith(" APPLIED"));
    }
    @Test public void overlapOnStaleBase() throws Exception {
        for (int seat=0;seat<2;seat++) try (var room=CoopSession.open(572,11,HeroClass.WARRIOR)) {
            room.join(22,HeroClass.WARRIOR);
            final int peer=seat;
            UUID id=UUID.randomUUID();
            RoomSync sync=new RoomSync(id,room);
            DisplayReplica replica=new DisplayReplica(id,peer);
            boolean[] busy={false};
            int[] interruptions={0};
            DisplayReplica.Exchange channel=request->{
                String[] tokens=request.split(" ");
                if (tokens[0].equals("SYNC")) {
                    String response=sync.sync(peer,Long.parseLong(tokens[1]),tokens[2]);
                    return response;
                }
                assertEquals("PAGE",tokens[0]);
                if (busy[0] && interruptions[0]==0) {
                    assertNotEquals(peer,room.activeSeat());
                    waitOne(sync);
                    interruptions[0]++;
                }
                String response=sync.part(peer,Long.parseLong(tokens[1]),Integer.parseInt(tokens[2]));
                return response;
            };
            replica.refresh(channel);
            waitOne(sync);
            waitOne(sync);
            for(int n=0;n<8 && room.activeSeat()==peer;n++) waitOne(sync);
            busy[0]=true;
            long previous=sync.version;
            replica.refresh(channel);
            assertEquals(1,interruptions[0]);
            assertEquals(previous,replica.image().version);
            replica.refresh(channel);
            assertEquals(sync.version,replica.image().version);
            String first=sync.sync(peer,0,"NEW");
            long token=Long.parseLong(first.split(" ")[1]);
            sync.sync(peer,0,"NEW");
            assertEquals("ERROR TRANSFER",sync.part(peer,token,1));
            long valid=Long.parseLong(sync.sync(peer,0,"NEW").split(" ")[1]);
            sync.connectionBoundary(UUID.randomUUID(),true);
            assertEquals("ERROR TRANSFER",sync.part(peer,valid,1));
        }
    }

    @Test public void fullAndDeltaOutliveSeveralCommitsWithoutGrantingStaleActions() throws Exception {
        try (var game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
            game.join(22,HeroClass.WARRIOR);
            UUID id=UUID.randomUUID();
            RoomSync sync=new RoomSync(id,game);
            DisplayReplica guest=new DisplayReplica(id,1);
            guest.refresh(req->{
                String[] p=req.split(" ");
                return p[0].equals("SYNC") ? sync.sync(1,0,"NEW")
                        : sync.part(1,Long.parseLong(p[1]),Integer.parseInt(p[2]));
            });
            waitOne(sync);
            long base=sync.version;
            String[] first={sync.sync(0,0,"NEW"),sync.sync(1,guest.image().version,guest.image().checksum)};
            assertTrue(first[0].contains(" S|"));
            assertTrue(first[1].contains(" D|"));
            for(int n=0;n<4;n++) waitOne(sync);
            for(int seat=0;seat<2;seat++) {
                String[] p=first[seat].split(" ",6);
                long token=Long.parseLong(p[1]);
                int count=Integer.parseInt(p[3]);
                assertEquals("ERROR TRANSFER",sync.part(seat,token+1,0));
                assertEquals("ERROR PART",sync.part(seat,token,-1));
                assertEquals("ERROR PART",sync.part(seat,token,count));
                String last=sync.part(seat,token,count-1);
                assertEquals(first[seat],sync.part(seat,token,0));
                assertEquals(last,sync.part(seat,token,count-1));
                DisplayReplica.Assembly assembled=new DisplayReplica.Assembly();
                for(int n=0;n<count;n++) assertEquals(n+1==count,assembled.append(sync.part(seat,token,n)));
                assertTrue(assembled.finish().contains("|"+id+"|"+seat+"|"));
                assertEquals("ERROR TRANSFER",sync.part(1-seat,token,0));
            }
            int s=game.activeSeat();
            String stale="T 0 0 DO "+game.player(s)+" "+s+" "+game.hero(s).id()+" "+
                    (sync.highest(s)+1)+" "+base+" "+game.turn()+" WAIT 0 0";
            assertTrue(sync.action(s,stale.split(" ")).endsWith(" REJECT_VERSION"));
            sync.expirePages(System.nanoTime()+5000000000L);
            for(int i=0;i<2;i++) assertEquals("ERROR TRANSFER",sync.part(i,Long.parseLong(first[i].split(" ")[1]),0));
            long token=Long.parseLong(sync.sync(0,0,"NEW").split(" ")[1]);
            sync.peerDisconnected();
            assertEquals("ERROR TRANSFER",sync.part(0,token,0));
        }
    }
}
