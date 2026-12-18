package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.shatteredpixel.shatteredpixeldungeon.lan.BuildRevision;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.food.Food;
import com.watabou.utils.Bundle;
import java.nio.file.*;
import static org.junit.Assert.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;

/** Test-only restore observer. Inject capture into a separately compiled reader, never into the APK. */
public final class SightStages extends HeadlessDungeon {
    private static Path output;

    private static void save(String name,Bundle b) throws Exception {
        try(var out=Files.newOutputStream(output.resolve(name+".bundle"),StandardOpenOption.CREATE_NEW)) {
            assertTrue(Bundle.write(b,out));
        }
    }

    public static void capture(CoopSession game,int seat,String stage) {
        if(output==null) return;
        var m=game.knowledge(game.hero(seat));
        var data=m.save();
        boolean[] visible=new boolean[m.length()];
        for(int i=0;i<visible.length;i++) visible[i]=m.visible(i);
        data.put("visible",visible);
        try { save(stage+"-"+seat,data); }
        catch(Exception e) { throw new AssertionError(e); }
    }

    private static void restore(Path source,Path dest) throws Exception {
        output=Files.createDirectory(dest);
        Path first=output.resolve("S4.bundle");
        try(var in=Files.newInputStream(source);var g=CoopSession.restore(Bundle.read(in))) {
            g.validateActorGraph();
            long turn=g.turn();
            save("beforeFrame",g.checkpoint());
            for(int i=0;i<2;i++) {
                var frame=ProjectionChecks.decodedSeat(g,i);
                var view=g.knowledge(g.hero(i));
                for(int pos=0;pos<view.length();pos++) assertEquals(view.visible(pos),frame.visible(pos));
                if(frame.ally>=0) assertTrue(view.visible(frame.ally));
                capture(g,i,"frame");
                System.out.printf("VIEW %s %d ally=%d monsters=%d offer=%s%n",
                        source.getFileName(),i,frame.ally,frame.monsters.size(),frame.offered);
            }
            assertEquals(turn,g.turn());
            save("S4",g.checkpoint());
            assertTrue(step(g,CoopSession.Action.WAIT,0,null));
            assertEquals(turn+1,g.turn());
            save("S5",g.checkpoint());
        }
        Path dir=output;
        output=null;
        try(var in=Files.newInputStream(first);var g=CoopSession.restore(Bundle.read(in))) {
            output=dir;
            save("S6",g.checkpoint());
            g.validateActorGraph();
        } finally {output=null;}
    }

    private static void fixtures(Path dest) throws Exception {
        output=dest;
        for(int seat=0;seat<2;seat++) {
            for(String op:new String[]{"grilled","stewed","frozen","phantom","pie",
                    "cast-THROWING_SPIKE","cast-THROWING_CLUB","cast-THROWING_SPEAR","cast-THROWING_HAMMER"}) {
                try(var g=CoopSession.open(572,11,HeroClass.CLERIC)) {
                    g.join(22,HeroClass.CLERIC);
                    var action=InsightFixture.stage(g,seat,op);
                    var bag=g.hero(seat).belongings;
                    var source=op.startsWith("cast-")?bag.armor():bag.getItem(Food.class);
                    if(!op.startsWith("cast-")) {
                        for(var item:bag) if(item instanceof Food && item.getClass()!=Food.class) source=item;
                        assertNotNull(source);
                        assertNotEquals(Food.class,source.getClass());
                    }
                    assertTrue(step(g,CoopSession.Action.valueOf(action.verb),action.cell,source));
                    save(op+"-"+seat,g.checkpoint());
                    System.out.println("WRITE "+source.getClass().getSimpleName()+" "+op+" "+seat);
                }
            }
        }
    }

    public static void main(String[] args) throws Exception {
        var env=new SightStages();
        env.temporary.create();
        env.startBackend();
        System.out.println("ENGINE_BUILD "+BuildRevision.ID);
        try {
            if(args[0].equals("write")) fixtures(Path.of(args[1]));
            else if(args[0].equals("read")) {
                try(var paths=Files.list(Path.of(args[1]))) {
                    for(var f:paths.filter(p->p.toString().endsWith(".bundle")).sorted().toArray(Path[]::new)) {
                        restore(f,Path.of(args[2]).resolve(f.getFileName().toString()));
                    }
                }
            } else throw new IllegalArgumentException("write or read");
        } finally {env.stopBackend();env.temporary.delete();}
    }
}
