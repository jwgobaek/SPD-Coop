package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.lan.CoopController;
import com.shatteredpixel.shatteredpixeldungeon.lan.CoopController.Frame;
import com.shatteredpixel.shatteredpixeldungeon.lan.CoopController.Page;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Predicate;
import org.junit.Test;
import static org.junit.Assert.*;

/** One seat in one JVM. Only rendezvous and assertions use files outside its private profile. */
public class FirstSession extends HeadlessDungeon {
    private final int seat = Integer.getInteger("check.seat");
    private final boolean host = seat == 0;
    private final boolean resume = Boolean.getBoolean("check.resume");
    private final Path sync = Path.of(System.getProperty("check.sync"));
    private final Path profile = sync.resolveSibling(Integer.toString(seat));
    private CoopController client;

    private Frame await(String step, Predicate<Frame> condition) throws Exception {
        long deadline = System.nanoTime() + 8_000_000_000L;
        while (System.nanoTime() < deadline) {
            Frame f = client.frame();
            if (!client.busy() || f.page == Page.CLOSED) {
                if (condition.test(f)) return f;
                if (f.page == Page.DISCONNECTED || f.page == Page.EPOCH) break;
            }
            Thread.sleep(10);
        }
        throw new AssertionError("seat " + seat + " " + step + " " + client.frame().page + " " + client.frame().notice);
    }

    private void publish(String name, String value) throws Exception {
        Path file = sync.resolve(name);
        Files.move(Files.writeString(sync.resolve(name+".tmp"), value), file);
    }

    private String receive(String name) throws Exception {
        Path file = sync.resolve(name);
        await(name, f -> Files.exists(file));
        return Files.readString(file);
    }

    private void connect() throws Exception {
        client.saved(!host);
        Frame menu = await("list", f -> f.page == (host ? Page.SAVES : Page.TICKETS));
        assertEquals(resume ? 1 : 0, menu.list.size());
        if (!resume) {
            client.menu();
            await("menu", f -> f.page == Page.MENU);
        }
        if (host) {
            if (resume) {
                var save = menu.list.get(0);
                assertNotNull(save.current);
                assertEquals(1, save.current.depth);
                assertEquals("WARRIOR", save.current.hostClass);
                assertEquals("HUNTRESS", save.current.guestClass);
                client.resume(save.id, false);
            } else client.host();
            Frame room = await("open", f -> resume ? f.image != null &&
                    "RECONNECTING".equals(f.image.rows.get("reason")) : f.page == Page.LOBBY);
            if (resume) {
                assertFalse(room.dungeon.offered);
                assertEquals(menu.list.get(0).current.turn, turn(room));
            }
            publish("port", room.address.substring(room.address.lastIndexOf(':')+1));
        } else {
            String address = "127.0.0.1:" + Integer.parseInt(receive("port"));
            Path previous = profile.resolve("direct-address");
            if (resume) {
                var entry = menu.list.get(0);
                assertEquals(Files.readString(previous), entry.address);
                client.reconnect(entry.id, address);
            } else {
                Files.writeString(previous, address);
                client.join(address, null);
            }
        }
        if (resume) return;
        assertEquals(seat, await("join", f -> f.page == Page.LOBBY).seat);
        String role = host ? "WARRIOR" : "HUNTRESS";
        client.select(role);
        await("class", f -> f.roster.contains(":"+role+":0"));
        client.ready(true);
        await("ready", f -> f.roster.startsWith("LOBBY READY "));
        if (host) {
            receive("ready");
            client.start();
        } else publish("ready", "");
    }

    private static long turn(Frame f) {
        return Long.parseLong(f.image.rows.get("turn"));
    }

    private Frame playing(long minimum) throws Exception {
        Frame f = await("play", v -> v.page == Page.GAME && v.dungeon != null &&
                "IN_GAME".equals(v.image.rows.get("status")) && turn(v) >= minimum);
        assertEquals(seat, f.seat);
        assertEquals(seat, f.image.seat);
        assertEquals(1, f.dungeon.depth);
        assertEquals(host ? "WARRIOR" : "HUNTRESS", f.dungeon.heroClass);
        assertEquals(1, f.dungeon.level);
        assertFalse(f.dungeon.belongings.isEmpty());
        assertEquals(0, f.pending);
        return f;
    }

    private void agree(String step, Frame f) throws Exception {
        String shared = f.session+" "+turn(f)+" "+f.image.version+" "+f.image.rows.get("active");
        publish(step+seat, shared);
        assertTrue("seats disagree at "+step, shared.equals(receive(step+(1-seat))));
    }

    private String state(Frame f) {
        var r = f.image.rows;
        assertNotNull(r.get("epoch"));
        String inventory = f.dungeon.belongings.stream()
                .map(i -> i.slot+"/"+i.kind+"/"+i.sprite+"/"+i.quantity+"/"+i.upgrade+"/"+i.charges)
                .sorted().collect(java.util.stream.Collectors.joining(","));
        return f.session+" "+r.get("epoch")+" "+turn(f)+" "+r.get("active")+" "+r.get("self")
                +" "+f.lastAction+" "+inventory;
    }

    @Test public void firstSession() throws Exception {
        Path storage = profile.resolve("multiplayer");
        assertEquals(resume, Files.exists(storage));
        if (!resume) assertTrue("expected fresh preferences", SPDSettings.intro());
        client = new CoopController(storage.toFile(), null,
                InetAddress.getByName("127.0.0.1"), 0, 0);
        try {
            connect();
            Frame start = playing(0);
            Path checkpoint = profile.resolve("before-close");
            if (resume) assertTrue("seat changed on resume", state(start).equals(Files.readString(checkpoint)));
            else {
                assertEquals(1, turn(start));
                assertEquals(start.dungeon.maxHp, start.dungeon.hp);
                assertEquals(0, start.dungeon.experience);
            }
            assertEquals(resume ? 1 : 0, start.lastAction);
            agree("start", start);
            Frame current = start;
            for (int i=1; i<=2; i++) {
                boolean mine = current.dungeon.offered;
                if (mine) assertTrue(client.act(current.image, "WAIT", 0, 0));
                current = playing(turn(start)+i);
                assertEquals(turn(start)+i, turn(current));
                assertEquals(start.image.version+i, current.image.version);
                assertNotEquals(mine, current.dungeon.offered);
                if (mine) {
                    assertEquals("APPLIED", current.lastResult);
                    assertEquals(start.lastAction+1, current.lastAction);
                    assertEquals(current.lastAction+",WAIT,APPLIED", current.image.rows.get("receipt"));
                }
                agree("action"+i, current);
            }
            assertEquals(start.lastAction+1, current.lastAction);
            if (!resume) Files.writeString(checkpoint, state(current));
            System.out.printf("seat=%d resume=%s turn=%d->%d version=%d->%d WAIT=%d APPLIED%n",
                    seat,resume,turn(start),turn(current),start.image.version,current.image.version,current.lastAction);
            if (host) {
                receive("guestDone");
                client.leave(true);
                await("save", f -> f.page == Page.MENU && "SAVED".equals(f.notice));
                System.out.println("SAVED");
            } else {
                publish("guestDone", "");
                await("host closed", f -> f.page == Page.DISCONNECTED);
            }
        } finally {
            client.shutdown();
            await("closed", f -> f.page == Page.CLOSED);
        }
    }
}
