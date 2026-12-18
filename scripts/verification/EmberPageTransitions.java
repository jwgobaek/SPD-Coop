package com.shatteredpixel.shatteredpixeldungeon.lan;

import com.shatteredpixel.shatteredpixeldungeon.CoopSession;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.HeadlessDungeon;
import com.shatteredpixel.shatteredpixeldungeon.TenguArenaTest;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.levels.PrisonBossLevel;
import com.watabou.utils.Bundle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import static org.junit.Assert.*;

/** Staged boss transitions in RoomSync. No game credentials or LAN tickets leave the process. */
public final class EmberPageTransitions extends HeadlessDungeon {
    private static void checkActors(CoopSession game) throws Exception {
        var check=CoopSession.class.getDeclaredMethod("validateActorGraph");
        check.setAccessible(true);
        check.invoke(game);
    }
    private static String state() {
        return ((PrisonBossLevel) Dungeon.level).state().name();
    }
    private static String command(RoomSync sync, int seat, String verb, int target) {
        var game=sync.game;
        return "T 0 0 DO "+game.player(seat)+" "+seat+" "+game.hero(seat).id()+" "+
                (sync.highest(seat)+1)+" "+sync.version+" "+game.turn()+" "+verb+" "+target+" 0";
    }
    private static void boundary(String phase,String expected,Path dir) throws Exception {
        UUID id=UUID.randomUUID();
        Bundle history=null;
        String[] result={null};
        int[] count={0};
        String request="";
        int seat=-1;
        long turn=0;
        Path file=dir.resolve(phase+".bundle");
        try (var game=CoopSession.open(578,11,HeroClass.WARRIOR)) {
            game.join(22,HeroClass.HUNTRESS);
            int cell=TenguArenaTest.prepareSocket(game,phase);
            boolean fight=phase.equals("kill") || phase.equals("pause");
            for(int attempt=0;attempt<80 && !state().equals(expected);attempt++) {
                if(fight) TenguArenaTest.lineUp(game);
                RoomSync sync=new RoomSync(id,game);
                String prior=state();
                long old=sync.version;
                int actor=game.activeSeat(),peer=1-actor;
                String action=command(sync,actor,fight?"ATTACK":"MOVE",cell);
                DisplayReplica replica=new DisplayReplica(id,peer);
                result[0]=null;
                DisplayReplica.Exchange channel=query->{
                    String[] parts=query.split(" ");
                    if(parts[0].equals("SYNC"))
                        return sync.sync(peer,Long.parseLong(parts[1]),parts[2]);
                    assertEquals("PAGE",parts[0]);
                    if(result[0]==null) {
                        result[0]=sync.action(actor,action.split(" "));
                        assertTrue(result[0],result[0].endsWith(" APPLIED"));
                        count[0]++;
                    }
                    return sync.part(peer,Long.parseLong(parts[1]),Integer.parseInt(parts[2]));
                };
                replica.refresh(channel);
                assertNotNull(result[0]);
                assertEquals(old,replica.image().version);
                assertEquals(old+1,sync.version);
                replica.refresh(channel);
                assertEquals(sync.version,replica.image().version);
                if(!prior.equals(state())) {
                    assertEquals(expected,state());
                    checkActors(game);
                    history=sync.checkpoint();
                    request=action;
                    turn=game.turn();
                    seat=actor;
                    try(var os=Files.newOutputStream(file,java.nio.file.StandardOpenOption.CREATE_NEW)){
                        assertTrue(Bundle.write(game.checkpoint(),os));
                    }
                    System.out.println("PAGES "+prior+" "+state()+" seat="+actor+" interruptions="+count[0]);
                }
            }
            assertNotNull(history);
        }
        try(var in=Files.newInputStream(file); var game=CoopSession.restore(Bundle.read(in))) {
            var sync=new RoomSync(id,game);
            sync.restore(history,UUID.randomUUID());
            assertEquals(expected,state());
            long version=sync.version;
            assertEquals(result[0],sync.action(seat,request.split(" ")));
            assertEquals(turn,game.turn());
            assertEquals(version,sync.version);
            int actor=game.activeSeat();
            String receipt=sync.action(actor,command(sync,actor,"WAIT",0).split(" "));
            assertTrue(receipt,receipt.endsWith(" APPLIED"));
            assertEquals(version+1,sync.version);
            checkActors(game);
            System.out.println("RESTORED "+expected+" unchanged duplicate, next WAIT applied");
        }
    }
    public static void main(String[] args) throws Exception {
        var test=new EmberPageTransitions();
        test.temporary.create();
        test.startBackend();
        try {
            Path out=Path.of(args[0]);
            boundary("enter","FIGHT_START",out);
            boundary("pause","FIGHT_PAUSE",out);
            boundary("arena","FIGHT_ARENA",out);
            boundary("kill","WON",out);
        } finally {
            test.stopBackend();
            test.temporary.delete();
        }
    }
}
