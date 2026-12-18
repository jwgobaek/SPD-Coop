package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.lan.BuildRevision;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfStrength;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfIdentify;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfUpgrade;
import com.watabou.utils.Bundle;
import java.nio.file.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static org.junit.Assert.*;

/** Compile with InsightFixture at the writer revision. Reopen in a separate reader JVM. */
public final class Legacy67 extends HeadlessDungeon {
    private static void write(Path dir,int seat,String op) throws Exception {
        try(var g=CoopSession.open(572,11,HeroClass.CLERIC)) {
            g.join(22,HeroClass.CLERIC);
            var action=InsightFixture.stage(g,seat,op);
            var bag=g.hero(seat).belongings;
            Item source;
            switch(op) {
                case "bottle": source=bag.getItem(ScrollOfIdentify.class); break;
                case "strength": source=bag.getItem(PotionOfStrength.class); break;
                case "forge": source=bag.getItem(ScrollOfUpgrade.class); break;
                default: source=bag.armor();
            }
            assertNotNull(source);
            assertTrue(step(g,CoopSession.Action.valueOf(action.verb),action.cell,source));
            if (op.equals("strength")) assertEquals(11,g.hero(seat).STR);
            if (op.equals("bottle")) assertTrue(bag.getItem(PotionOfStrength.class).isKnown());
            if (op.equals("forge")) assertEquals(1,bag.armor.trueLevel());
            save(dir.resolve(op+"-"+seat+".bundle"),g.checkpoint());
        }
    }
    private static void save(Path path,Bundle data) throws Exception {
        try(var out=Files.newOutputStream(path,StandardOpenOption.CREATE_NEW)) {
            assertTrue(Bundle.write(data,out));
        }
    }
    public static void main(String[] args) throws Exception {
        if(args.length!=2 || !args[0].matches("write|read")) throw new IllegalArgumentException("write|read dir");
        var dir=Path.of(args[1]);
        System.out.println("ENGINE_BUILD "+BuildRevision.ID);
        var env=new Legacy67();
        env.temporary.create();
        env.startBackend();
        try {
            if(args[0].equals("write")) {
                assertEquals("57dcac53b171",BuildRevision.ID);
                for(int s=0;s<2;s++)
                    for(String op:new String[]{"bottle","strength","forge","cast-THROWING_STONE","cast-THROWING_KNIFE","cast-CHALICE","cast-HORN"})
                        write(dir,s,op);
            } else {
                Path copies=Files.createDirectory(dir.resolve("roundtrip"));
                try(var files=Files.list(dir)) {
                    for(var f:files.filter(p->p.toString().endsWith(".bundle")).sorted().toArray(Path[]::new)) {
                        try(var in=Files.newInputStream(f);var g=CoopSession.restore(Bundle.read(in))) {
                            g.validateActorGraph();
                            save(copies.resolve(f.getFileName()),g.checkpoint());
                            assertTrue(step(g,CoopSession.Action.WAIT,0,null));
                            g.validateActorGraph();
                            g.checkpoint();
                            System.out.println("READ67 WAIT "+f.getFileName());
                        }
                    }
                }
            }
        } finally {env.stopBackend();env.temporary.delete();}
    }
}
