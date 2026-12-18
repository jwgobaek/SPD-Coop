package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.*;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.*;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Bundle;
import java.util.*;
import java.io.*;
import java.nio.file.*;
import static org.junit.Assert.*;

/** Restore exactly the same staged parent before each physical read. No engine instrumentation. */
public final class ResidentOrderSurvey extends HeadlessDungeon {
    private static void write(Path dest,Bundle data) throws IOException {
        try(var stream=Files.newOutputStream(dest,StandardOpenOption.CREATE_NEW)) {
            assertTrue(Bundle.write(data,stream));
        }
    }
    private static void check(Path dest,Class<? extends Scroll> type,int seat) throws Exception {
        Path dir=Files.createDirectory(dest.resolve(type.getSimpleName()+"-"+seat));
        Path parent=dir.resolve("before.bundle");
        // The starting save is generated only once, then used read-only by e.g. a diagnostic overlay.
        var original=System.getProperty("survey.parent");
        if(original==null) {
            try(var g=CoopSession.open(572,11,HeroClass.ROGUE)) {
                g.join(22,HeroClass.CLERIC);
                CoopMageTest.encounter(g,seat);
                for(int dx:new int[]{-3,-1}) {
                    var rat=new Rat();
                    rat.HT=rat.HP=200;
                    rat.pos=g.hero(seat).pos+dx;
                    GameScene.add(rat,2000);
                }
                SewerBeeTest.offer(g,seat);
                g.observe(seat);
                MultiAlchemyTest.pick(g,seat,type.getDeclaredConstructor().newInstance().identify());
                write(parent,g.checkpoint());
            }
        } else {
            Files.copy(Path.of(original).resolve(dir.getFileName()).resolve("before.bundle"),parent);
        }
        var observed=new HashSet<String>();
        int trials=Integer.getInteger("survey.count",12);
        if (trials < 1) throw new IllegalArgumentException("survey.count");
        for(int i=0;i<trials;i++) try(var in=Files.newInputStream(parent); var g=CoopSession.restore(Bundle.read(in))) {
            var page=g.hero(seat).belongings.getItem(type);
            assertNotNull(page);
            assertTrue(type.getName(),CoopFloorsTest.step(g,type==ScrollOfLullaby.class?CoopSession.Action.READ_LULLABY:CoopSession.Action.READ_SCROLL,0,page));
            assertNull(g.hero(seat).belongings.getItem(type));
            // Persist first, then inspect already serialized fields. Never request a lazy ID.
            Bundle state=g.checkpoint();
            write(dir.resolve(i+".bundle"),state);
            var ids=new TreeMap<Integer,String>();
            for(var m:Dungeon.level.mobs) {
                var values=new TreeMap<String,Integer>();
                for(Buff b:m.buffs()) {
                    Bundle fields=new Bundle();
                    b.storeInBundle(fields);
                    values.put(b.getClass().getSimpleName(),fields.getInt("id"));
                }
                assertFalse(values.isEmpty());
                ids.put(m.pos,values.toString());
            }
            // Psionic Blast kills all three non-resistant rats. Their item/experience effects remain in the full save.
            if(type==ScrollOfPsionicBlast.class) assertTrue(ids.isEmpty());
            else assertEquals(3,ids.size());
            observed.add(ids.toString());
        }
        System.out.printf("SURVEY %s seat=%d outcomes=%d trials=%d%n",type.getSimpleName(),seat,observed.size(),trials);
    }

    public static void main(String[] args) throws Exception {
        var fixture=new ResidentOrderSurvey();
        fixture.temporary.create();
        fixture.startBackend();
        try {
            for(var scroll:List.of(ScrollOfRetribution.class,ScrollOfTerror.class,ScrollOfRage.class,
                    ScrollOfLullaby.class,ScrollOfDread.class,ScrollOfPsionicBlast.class)) {
                for(int seat=0;seat<2;seat++) check(Path.of(args[0]),scroll,seat);
            }
        } finally {
            fixture.stopBackend();
            fixture.temporary.delete();
        }
    }
}
