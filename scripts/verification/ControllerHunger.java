package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Hunger;
import com.shatteredpixel.shatteredpixeldungeon.lan.CoopController;
import java.io.File;
import java.net.InetAddress;
import java.util.UUID;
import java.util.function.Predicate;
import org.junit.Test;
import static org.junit.Assert.*;

/** Run in a dedicated headless test JVM. Never reuse a player's preferences or LAN profile. */
public class ControllerHunger extends HeadlessDungeon {
    private static CoopController.Frame until(CoopController c, Predicate<CoopController.Frame> match)
            throws InterruptedException {
        long end=System.nanoTime()+8000000000L;
        while(System.nanoTime()<end) {
            if(!c.busy()) {
                CoopController.Frame frame=c.frame();
                if(match.test(frame)) return frame;
                assertNotEquals(frame.notice,CoopController.Page.DISCONNECTED,frame.page);
            }
            Thread.sleep(5);
        }
        throw new AssertionError(c.frame().page+" "+c.frame().notice);
    }

    private static void stop(CoopController c) throws InterruptedException {
        c.shutdown();
        for(int i=0;i<1500 && c.frame().page!=CoopController.Page.CLOSED;i++) Thread.sleep(5);
        assertEquals(CoopController.Page.CLOSED,c.frame().page);
    }

    private static int[] clocks() {
        return new int[]{Dungeon.coop.hero(0).buff(Hunger.class).hunger(),
                Dungeon.coop.hero(1).buff(Hunger.class).hunger()};
    }

    private static void walkClock(CoopController h,CoopController g,boolean intro,boolean resumed)
            throws Exception {
        int[] start=clocks();
        for(int i=0;i<8;i++) {
            var host=until(h,f->f.image!=null && f.dungeon!=null);
            int seat=Integer.parseInt(host.image.rows.get("active"));
            CoopController c=seat==0?h:g;
            var turn=until(c,f->f.image!=null && f.image.version==host.image.version
                    && f.dungeon!=null && f.dungeon.offered);
            assertTrue(c.act(turn.image,"WAIT",0,0));
            until(c,f->f.image!=null && f.image.version>turn.image.version && "APPLIED".equals(f.lastResult));
            until(h,f->f.image!=null && f.image.version>turn.image.version);
        }
        int[] after=clocks();
        assertEquals(intro,SPDSettings.intro());
        System.out.printf("CLOCK intro=%s resumed=%s start=%d/%d end=%d/%d%n",intro,resumed,
                start[0],start[1],after[0],after[1]);
        boolean frozen=Boolean.getBoolean("historical.frozen") && intro;
        for(int i=0;i<2;i++) {
            if(frozen) assertEquals(start[i],after[i]);
            else assertTrue(after[i]>start[i]);
        }
    }

    @Test public void controllerStartAndColdResume() throws Exception {
        boolean old=SPDSettings.intro();
        boolean intro=Boolean.getBoolean("trial.controllerIntro");
        InetAddress loop=InetAddress.getLoopbackAddress();
        File hr=temporary.newFolder(),gr=temporary.newFolder();
        CoopController h=new CoopController(hr,null,loop,0,0,new java.util.Random(){
            @Override public long nextLong(){return 1105L;}
        });
        CoopController g=new CoopController(gr,null,loop,0,0);
        try {
            SPDSettings.intro(intro);
            h.host();
            var lobby=until(h,f->f.page==CoopController.Page.LOBBY);
            UUID id=lobby.session;
            g.join("127.0.0.1:"+lobby.address.split(":")[1],id);
            until(g,f->f.page==CoopController.Page.LOBBY);
            h.select("ROGUE");
            g.select("CLERIC");
            until(h,f->f.roster.contains("CLERIC") && f.roster.contains("ROGUE"));
            until(g,f->f.roster.contains("CLERIC"));
            h.ready(true);
            g.ready(true);
            until(h,f->f.roster.startsWith("LOBBY READY"));
            h.start();
            until(h,f->f.dungeon!=null);
            until(g,f->f.dungeon!=null);
            walkClock(h,g,intro,false);
            int[] before=clocks();
            h.leave(true);
            until(h,f->f.page==CoopController.Page.MENU && "SAVED".equals(f.notice));
            stop(g);
            stop(h);
            SPDSettings.intro(!intro);
            h=new CoopController(hr,null,loop,0,0);
            g=new CoopController(gr,null,loop,0,0);
            h.saved(false);
            until(h,f->f.page==CoopController.Page.SAVES);
            h.resume(id,false);
            var resume=until(h,f->f.image!=null);
            g.reconnect(id,"127.0.0.1:"+resume.address.split(":")[1]);
            var joined=until(g,f->f.image!=null && "IN_GAME".equals(f.image.rows.get("status")));
            // Reauthentication publishes a newer offer. A cached host frame can still
            // be the pre-join image, whose version the guest will never see.
            long hostVersion=h.frame().image.version;
            System.out.printf("JOIN host=%d guest=%d%n",hostVersion,joined.image.version);
            var settled=until(h,f->f.image!=null && f.image.version==joined.image.version
                    && f.dungeon!=null && "IN_GAME".equals(f.image.rows.get("status")));
            assertEquals(joined.image.rows.get("active"),settled.image.rows.get("active"));
            assertArrayEquals(before,clocks());
            walkClock(h,g,!intro,true);
        } finally {
            try {stop(g);stop(h);} finally {SPDSettings.intro(old);}
        }
    }
}
