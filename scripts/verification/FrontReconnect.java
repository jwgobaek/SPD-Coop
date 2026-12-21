package com.shatteredpixel.shatteredpixeldungeon.lan;

import com.shatteredpixel.shatteredpixeldungeon.CoopSession;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.ImpVaultTest;
import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.watabou.utils.Bundle;

import java.io.DataInputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.Assert.*;

/** Test classpath only. The host and the two-seat client run in separate JVMs.
 * The client sees the fixed three inputs and public replicas, never the engine checkpoint. */
public final class FrontReconnect {
    private static final InetAddress LOOP = InetAddress.getLoopbackAddress();

    public static void main(String[] args) throws Exception {
        assertTrue(LOOP.isLoopbackAddress());
        Path dir=Path.of(args[1]);
        if ("client".equals(args[0])) {
            new Client(dir).run(args[2]);
            return;
        }
        ImpVaultTest backend=new ImpVaultTest();
        backend.temporary.create();
        backend.startBackend();
        try {
            SPDSettings.intro(false);
            if ("prepare".equals(args[0])) prepare(dir,Path.of(args[2]));
            else if ("host".equals(args[0]) || "host-save".equals(args[0]))
                serve(dir, "host-save".equals(args[0]));
            else throw new IllegalArgumentException("mode");
        } finally {
            backend.stopBackend();
            backend.temporary.delete();
        }
    }

    // The campaign has an engine bundle but no TCP identities or persistent room ledger.
    // Create those once in a private scratch directory. Copy the unmodified engine into it.
    private static void prepare(Path dir,Path checkpoint) throws Exception {
        UUID session=UUID.randomUUID(), epoch=UUID.randomUUID();
        Bundle envelope=new Bundle();
        envelope.put("locked",true);
        envelope.put("epoch",epoch.toString());
        try (var in=Files.newInputStream(checkpoint); CoopSession game=CoopSession.restore(Bundle.read(in))) {
            assertEquals(1105,Dungeon.seed);
            assertEquals(0,Dungeon.challenges);
            assertEquals(8,Dungeon.depth);
            assertEquals(0,Dungeon.branch);
            assertEquals(1,game.activeSeat());
            assertEquals(20,game.hero(0).HP);
            assertEquals(11,game.hero(1).HP);
            for (int i=0;i<2;i++) {
                assertEquals(i+1,game.player(i));
                Path ticket=dir.resolve("private"+i);
                try (var out=Files.newOutputStream(ticket,StandardOpenOption.CREATE_NEW)) {
                    SeatCredential.generate().writePrivate(out);
                }
                try (var key=new DataInputStream(Files.newInputStream(ticket))) {
                    envelope.put("key"+i,key.readUTF()); // Only the public verifier goes in the host slot.
                }
            }
            envelope.put("sync",new RoomSync(session,game).checkpoint());
        }
        try (var in=Files.newInputStream(checkpoint);
             var slot=new CoopSaves(dir.toFile()).open(session)) {
            envelope.put("engine",Bundle.read(in));
            slot.publish(envelope,false);
        }
        RestartHost.write(dir,"session",session.toString());
        RestartHost.write(dir,"epoch",epoch.toString());
    }

    private static void serve(Path dir,boolean saveOnStop) throws Exception {
        UUID id=UUID.fromString(RestartHost.read(dir,"session"));
        Path room=dir.resolve("coop-saves-v1").resolve(id.toString());
        Path copies=Files.createDirectories(dir.resolve("published"));
        CoopSaves saves=new CoopSaves(dir.toFile(),stage->{
            if (!stage.equals("AFTER_HEAD")) return;
            long number;
            try (var in=new DataInputStream(Files.newInputStream(room.resolve("HEAD")))) {
                number=in.readLong();
            }
            Files.copy(room.resolve("g"+number),copies.resolve("g"+number));
            System.out.println("PUBLISHED "+number);
        });
        try (LanRoom host=LanRoom.resume(LOOP,0,0,saves,id,false)) {
            assertEquals(LanRoom.State.PAUSED,host.state());
            assertFalse(SPDSettings.intro());
            assertTrue(host.tcpPort()>0);
            System.out.printf("HOST pid=%d build=%s loopback=%s%n",ProcessHandle.current().pid(),BuildRevision.ID,LOOP.getHostAddress());
            RestartHost.write(dir,"endpoint",Integer.toString(host.tcpPort()));
            Files.createFile(dir.resolve("ready"));
            long deadline=System.nanoTime()+60_000_000_000L;
            while (!Files.exists(dir.resolve("stop"))) {
                host.pump();
                assertNull(host.failure());
                assertTrue("client deadline",System.nanoTime()<deadline);
                Thread.sleep(2);
            }
            if (saveOnStop) {
                assertEquals(LanRoom.State.IN_GAME,host.state());
                host.saveAndClose();
                assertEquals(LanRoom.State.CLOSED,host.state());
                assertNull(host.failure());
                System.out.println("SAVED_AND_CLOSED");
            }
        }
    }

    private static final class Client {
        final Path dir;
        final UUID session,epoch;
        final LanClient[] sockets=new LanClient[2];
        final DisplayReplica[] replicas=new DisplayReplica[2];
        final SeatActions[] actions=new SeatActions[2];
        final SeatCredential[] keys=new SeatCredential[2];

        Client(Path dir) throws Exception {
            this.dir=dir;
            session=UUID.fromString(RestartHost.read(dir,"session"));
            epoch=UUID.fromString(RestartHost.read(dir,"epoch"));
            for (int s=0;s<2;s++) {
                try (var in=Files.newInputStream(dir.resolve("private"+s))) {
                    keys[s]=SeatCredential.readPrivate(in);
                }
            }
        }

        void connect(int seat,long expectedHigh) throws Exception {
            int port=Integer.parseInt(RestartHost.read(dir,"endpoint"));
            LanClient socket=sockets[seat]=LanClient.synchronizedGame(new InetSocketAddress(LOOP,port));
            assertEquals(session.toString(),socket.session);
            String reply=keys[seat].reconnect(socket,epoch,seat,seat+1);
            assertTrue("seat resume",reply.startsWith("RESUMED "+seat+" "+(seat+1)+" "));
            long high=Long.parseLong(reply.split(" ")[4]);
            assertEquals(expectedHigh,high);
            actions[seat]=new SeatActions(session,seat,seat+1,high);
            replicas[seat]=new DisplayReplica(session,seat);
            System.out.println("AUTH seat="+seat+" high="+high);
        }

        StateImage view(int seat) { return replicas[seat].image(); }

        void snapshot(String label,int seat,boolean paused) throws Exception {
            StateImage image=view(seat);
            assertEquals(session,image.session);
            assertEquals(seat,image.seat);
            assertEquals(epoch.toString(),image.rows.get("epoch"));
            assertEquals(paused?"PAUSED":"IN_GAME",image.rows.get("status"));
            if (paused) assertEquals("RECONNECTING",image.rows.get("reason"));
            List<String> rows=new ArrayList<>();
            rows.add("_room="+StateImage.hash(session.toString()));
            rows.add("_version="+image.version);
            rows.add("_checksum="+image.checksum);
            image.rows.forEach((k,v)->rows.add(k+"="+(k.equals("epoch")?StateImage.hash(v):v)));
            Files.write(dir.resolve(label+"-"+seat+".rows"),rows,StandardOpenOption.CREATE_NEW);
        }

        void refresh(String label) throws Exception {
            for (int s=0;s<2;s++) {
                replicas[s].refresh(sockets[s]);
                snapshot(label,s,false);
            }
            assertEquals(view(0).version,view(1).version);
            for (String field:new String[]{"turn","active","floor"})
                assertEquals(view(0).rows.get(field),view(1).rows.get(field));
        }

        void confirm(String label) throws Exception {
            for (int s=0;s<2;s++) {
                replicas[s].confirmReconnect(sockets[s]);
                snapshot(label+"-paused",s,true);
            }
            refresh(label);
        }

        void reconnectCleric() throws Exception {
            sockets[1].close();
            replicas[1].close();
            assertFalse(sockets[1].isOpen());
            long deadline=System.nanoTime()+5_000_000_000L;
            do {
                replicas[0].refresh(sockets[0]);
                if ("PAUSED".equals(view(0).rows.get("status"))) break;
                Thread.sleep(5);
            } while (System.nanoTime()<deadline);
            snapshot("disconnect",0,true);
            connect(1,1);
            confirm("rejoined");
        }

        // Keep the original immutable Pending and credentials in the client JVM.
        // The runner checks the published generation before telling the host to close.
        void awaitRestart(String applied) throws Exception {
            assertEquals(5,new PublicDungeon(view(1)).hp);
            RestartHost.write(dir,"first-receipt",applied);
            Files.createFile(dir.resolve("first-ack"));
            long deadline=System.nanoTime()+40_000_000_000L;
            while (!Files.exists(dir.resolve("restarted"))) {
                assertTrue("host restart deadline",System.nanoTime()<deadline);
                Thread.sleep(10);
            }
            for (int s=0;s<2;s++) {
                sockets[s].close();
                replicas[s].close();
                connect(s,s==0 ? 0 : 1);
            }
            confirm("rejoined");
        }

        void run(String mode) throws Exception {
            System.out.printf("CLIENT pid=%d build=%s mode=%s%n",ProcessHandle.current().pid(),BuildRevision.ID,mode);
            List<String> rows=Files.readAllLines(dir.resolve("moves.tsv"));
            assertEquals(3,rows.size());
            try {
                connect(0,0);
                connect(1,0);
                confirm("119");
                for (int i=0;i<3;i++) {
                    String label=Integer.toString(120+i);
                    String[] f=rows.get(i).split("\t");
                    int seat=i==1?0:1;
                    assertEquals(8,f.length);
                    assertEquals(seat,Integer.parseInt(f[0]));
                    assertEquals("MOVE",f[4]);
                    assertEquals("0",f[6]);
                    assertEquals("APPLIED",f[7]);
                    StateImage before=view(seat);
                    assertEquals(f[3],before.rows.get("turn"));
                    SeatActions.Pending pending=actions[seat].prepare(before,f[4],Integer.parseInt(f[5]),0);
                    String applied=pending.submit(sockets[seat]);
                    assertTrue("move receipt",applied.endsWith(" APPLIED"));
                    System.out.println("APPLY "+label+" "+applied);
                    refresh(label);
                    assertEquals(before.version+1,view(seat).version);
                    if (i==0 && mode.equals("resume")) reconnectCleric();
                    if (i==0 && mode.equals("restart")) awaitRestart(applied);
                    if (i!=1) {
                        String[] checks={view(0).checksum,view(1).checksum};
                        String duplicate=pending.submit(sockets[seat]);
                        assertEquals(applied,duplicate);
                        String lookup=sockets[seat].request("LOOKUP "+epoch+" "+pending.id);
                        assertEquals(applied,lookup);
                        System.out.println("LOOKUP "+label+" "+lookup);
                        System.out.println("REPEAT "+label+" "+duplicate);
                        refresh(label+"-repeat");
                        for (int s=0;s<2;s++) assertEquals(checks[s],view(s).checksum);
                    }
                }
            } finally {
                for (LanClient socket:sockets) if (socket!=null) socket.close();
            }
        }
    }
}
