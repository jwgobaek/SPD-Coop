package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.BeaconOfReturning;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.ReclaimTrap;
import com.shatteredpixel.shatteredpixeldungeon.lan.BuildRevision;
import com.watabou.utils.Bundle;
import java.nio.file.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static org.junit.Assert.*;

/** Compile separately against the watch writer and the reader. */
public final class Legacy65 extends HeadlessDungeon {
    private static void check(Path dir,boolean write,int seat,String name) throws Exception {
        if (name.startsWith("body")) {
            Legacy60.run(dir,write,seat,name);
            return;
        }
        Path file=dir.resolve(name+"-"+seat+".bundle"), expected=Path.of(file+".txt");
        Bundle image=null;
        if (!write) try (var in=Files.newInputStream(file)) { image=Bundle.read(in); }
        boolean spin=name.equals("stanceflail");
        var kind=spin ? HeroClass.DUELIST : HeroClass.WARRIOR;
        try (var g=write ? CoopSession.open(572,11,kind) : CoopSession.restore(image)) {
            if (write) g.join(22,kind);
            var hero=g.hero(seat);
            String facts;
            if (spin) {
                if (write) {
                    var request=WeaponFamilyTest.stage(g,seat,name);
                    assertTrue(step(g,WEAPON_ABILITY,request.cell,hero.belongings.weapon));
                }
                assertTrue(WeaponFamilyTest.published(g,seat,name));
                facts=WeaponFamilyTest.signature(g,seat);
            } else {
                boolean trap=name.equals("alarm");
                if (write) WatchSpellFixture.prepare(g,seat,name);
                var item=trap ? hero.belongings.getItem(ReclaimTrap.class) : hero.belongings.getItem(BeaconOfReturning.class);
                assertNotNull(item);
                if (write) assertTrue(step(g,trap ? RECLAIM : MARK_BEACON,trap ? hero.pos+1 : 0,item));
                var marker=hero.buff(BeaconOfReturning.BeaconTracker.class);
                var alarm=hero.buff(ReclaimTrap.ReclaimedTrap.class);
                assertEquals(trap,alarm!=null);
                assertEquals(!trap,marker!=null);
                assertNull(g.hero(1-seat).buff(BeaconOfReturning.BeaconTracker.class));
                assertNull(g.hero(1-seat).buff(ReclaimTrap.ReclaimedTrap.class));
                assertEquals(g.playerOf(hero),g.ownership.owner(item));
                facts=g.ownership.identity(item)+"/"+item.quantity()+"/"+(trap ? Integer.toString(alarm.id()) :
                        marker.id()+"/"+marker.returnDepth+"/"+marker.returnBranch+"/"+marker.returnPos);
            }
            facts=g.turn()+"/"+g.activeSeat()+"/"+facts;
            if (write) {
                try (var out=Files.newOutputStream(file,StandardOpenOption.CREATE_NEW)) {
                    assertTrue(Bundle.write(g.checkpoint(),out));
                }
                Files.writeString(expected,facts,StandardOpenOption.CREATE_NEW);
            } else {
                assertEquals(Files.readString(expected),facts);
                assertTrue(step(g,WAIT,0,null));
                g.validateActorGraph();
                g.checkpoint();
            }
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length!=2 || !args[0].matches("write|read")) throw new IllegalArgumentException("write|read directory");
        boolean write=args[0].equals("write");
        if (write) assertEquals("7c2087f36edd",BuildRevision.ID);
        System.out.println("ENGINE_BUILD "+BuildRevision.ID);
        var env=new Legacy65();
        env.temporary.create();
        env.startBackend();
        try {
            for (String name:new String[]{"bodyAFFECTION","bodySTONE","stanceflail","mark","alarm"}) {
                for (int seat=0;seat<2;seat++) {
                    check(Path.of(args[1]),write,seat,name);
                    System.out.println("VERIFIED65 "+name+" seat="+seat);
                }
            }
        } finally { env.stopBackend();env.temporary.delete(); }
    }
}
