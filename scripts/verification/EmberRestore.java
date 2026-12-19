package com.shatteredpixel.shatteredpixeldungeon.lan;

import com.shatteredpixel.shatteredpixeldungeon.CoopSession;
import com.shatteredpixel.shatteredpixeldungeon.ImpVaultTest;
import com.watabou.utils.Bundle;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;
import static org.junit.Assert.*;

/** Open a normal checkpoint with two fresh replicas, then reconnect with no local cache.
 * This checks the RoomSync boundary. It is distinct from TCP host crash recovery. */
public final class EmberRestore {
    private static PublicDungeon sync(UUID id, RoomSync room, int seat) throws Exception {
        DisplayReplica replica = new DisplayReplica(id,seat);
        replica.refresh(command -> {
            String[] f=command.split(" ");
            return "SYNC".equals(f[0]) ? room.sync(seat,Long.parseLong(f[1]),f[2])
                    : room.part(seat,Long.parseLong(f[1]),Integer.parseInt(f[2]));
        });
        return new PublicDungeon(replica.image());
    }

    private static java.io.PrintWriter stages;
    private static int[][] old=new int[2][];
    private static String path;

    private static void heaps(CoopSession game,String name,String stage,int seat) {
        if (!name.matches(".*/(29-blocked|30-declined|30-withdrawn)-0[.]bundle")) return;
        var map=game.knowledge(game.hero(seat));
        for(var h:Dungeon.level.heaps.valueList()){
            int at=h.pos;
            System.out.printf("HEAP\t%s\t%s\t%d\t%d\t%s\t%d\t%b\t%b\t%b\t%b\t%d\t%d\t%s%n",
                    name,stage,seat,at,h.type,h.items.size(),h.seen,map.visible(at),map.visited(at),
                    map.mapped(at),Dungeon.level.map[at],map.terrain(at),h.items.stream().map(i->i.getClass().getSimpleName())
                        .collect(java.util.stream.Collectors.joining(",")));
        }
    }

    // Injected only into the separately compiled migration probe. Never call id() here.
    public static void capture(CoopSession g, int seat, int stage) {
        if (path==null) return;
        var k=g.knowledge(g.hero(seat));
        int count=k.length(), visited=0, mapped=0, visible=0, updated=0, unseen=0;
        int[] cells=new int[count];
        for(int i=0;i<count;i++) {
            if(k.visited(i)) visited++;
            if(k.mapped(i)) mapped++;
            if(k.visible(i)) visible++;
            cells[i]=k.terrain(i);
            if(stage>1 && old[seat][i]!=cells[i]) {
                updated++;
                if(!k.visible(i) && !k.sensed(i)) unseen++;
            }
        }
        heaps(g,path,"S"+stage,seat);
        old[seat]=cells;
        stages.printf("%s\t%d\tS%d\t%d\t%d\t%d\t%d\t%d\t%d%n",path,seat,stage,
                visited,mapped,visible,updated,unseen,java.util.Arrays.hashCode(cells));
    }

    private static void save(Path dir,String name,Bundle checkpoint) throws Exception {
        Path p=dir.resolve(name);
        Files.createDirectories(p.getParent());
        try(var out=Files.newOutputStream(p, StandardOpenOption.CREATE_NEW)) {
            assertTrue(Bundle.write(checkpoint,out));
        }
    }

    private static void frames(UUID id,RoomSync room,CoopSession g) throws Exception {
        for(int i=0;i<2;i++) {
            var v=sync(id,room,i);
            var memory=g.knowledge(g.hero(i));
            var partner=g.hero(1-i);
            if(v.ally>=0) {
                assertEquals(partner.pos,v.ally);
                assertTrue(memory.visible(v.ally) && partner.invisible<=0);
            }
            for(int c=0;c<memory.length();c++) {
                assertEquals(memory.visible(c),v.visible(c));
                if(v.visible(c)) assertEquals(memory.terrain(c),v.terrain(c));
            }
            for(int c:v.floor.keySet()) assertTrue(memory.visible(c));
            for(int c:v.monsters.keySet()) assertTrue(memory.visible(c));
        }
    }

    private static void check(String name,Path input, Path root) throws Exception {
        UUID id=UUID.randomUUID();
        Bundle ledger;
        String[] request;
        String receipt;
        int seat;
        String key=Path.of(name).getFileName().toString();
        boolean legacy=name.startsWith("legacy/migration/");
        String verb="WAIT";
        int cell=0;
        path=name;
        try(var in=Files.newInputStream(input.resolve(name));var g=CoopSession.restore(Bundle.read(in))) {
            path=null;
            g.validateActorGraph();
            RoomSync room=new RoomSync(id,g);
            frames(id,room,g);
            for(int i=0;i<2;i++) heaps(g,name,"S5",i);
            save(root.resolve("S5"),name,g.checkpoint());
            seat=g.activeSeat();
            if(legacy) {
                if(key.startsWith("24-")) verb="ENCHANT_CHOOSE";
                if(key.startsWith("26-")) {
                    verb="CANCEL_TRAVEL";
                    cell=g.hero(seat).pos;
                    seat=1-seat;
                }
                if(key.startsWith("29-")) {
                    if(key.matches("29-(choice|blocked|single)-.*")) verb="BOOK_CHOOSE";
                    else if(key.startsWith("29-song")) {
                        verb="SCROLL_AIM";
                        cell=g.hero(seat).pos+3;
                    } else verb="SCROLL_CANCEL";
                }
                if(key.startsWith("30-")) {
                    if(key.startsWith("30-pending")) {
                        verb="PASSAGE_ACCEPT";
                        cell=1;
                        seat=1-seat;
                    } else verb="BOOK_CHOOSE";
                }
            }
            var v=sync(id,room,seat);
            request=new String[]{"","","","",Long.toString(g.player(seat)),Integer.toString(seat),
                    v.source.rows.get("self").split(",")[0],"1",Long.toString(v.source.version),
                    v.source.rows.get("turn"),verb,Integer.toString(cell),"0"};
            receipt=room.action(seat,request);
            assertTrue(verb+" "+receipt,receipt.endsWith(" APPLIED"));
            for(int i=0;i<2;i++) heaps(g,name,"S6",i);
            save(root.resolve("S7"),name,g.checkpoint());
            ledger=room.checkpoint();
        }
        path=null;
        try(var in=Files.newInputStream(root.resolve("S7").resolve(name));var g=CoopSession.restore(Bundle.read(in))) {
            RoomSync room=new RoomSync(id,g);
            room.restore(ledger,UUID.randomUUID());
            frames(id,room,g);
            long turn=g.turn();
            assertEquals(receipt,room.action(seat,request));
            assertEquals(turn,g.turn());
            for(int i=0;i<2;i++) heaps(g,name,"S8",i);
            save(root.resolve("S8"),name,g.checkpoint());
            System.out.println("RESUME\t"+name+"\t"+verb+"\t"+receipt);
        }
    }

    public static void main(String[] args) throws Exception {
        if(args.length!=4 || !BuildRevision.ID.equals(args[0].substring(0,12)))
            throw new IllegalArgumentException("revision input.txt source out");
        Path out=Files.createDirectory(Path.of(args[3]));
        var backend=new ImpVaultTest();
        backend.temporary.create();
        backend.startBackend();
        int errors=0;
        try(var report=new java.io.PrintWriter(out.resolve("stages.tsv").toFile())) {
            stages=report;
            report.println("source\tseat\tphase\tvisited\tmapped\tvisible\tupdated\tunseen\tterrainHash");
            for(String name:Files.readAllLines(Path.of(args[1]))) {
                if(Path.of(name).isAbsolute() || Path.of(name).normalize().startsWith("..") || !name.endsWith(".bundle"))
                    throw new IllegalArgumentException(name);
                try { check(name,Path.of(args[2]),out); }
                catch(Exception|AssertionError e) {
                    path=null;
                    System.err.println("FAILED "+name);
                    e.printStackTrace();
                    errors++;
                }
            }
            assertEquals(0,errors);
        } finally { backend.stopBackend(); backend.temporary.delete(); }
    }
}
