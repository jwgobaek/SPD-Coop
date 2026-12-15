package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.SkeletonKey;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfUpgrade;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.MagicalInfusion;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.HeavyBoomerang;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.HeavyBoomerang.CircleBack;
import com.watabou.utils.Bundle;
import java.nio.file.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static org.junit.Assert.*;

/** Compile separately against the c976310 writer and the candidate reader. */
public final class Legacy59 extends HeadlessDungeon {
    private static void run(Path dir,boolean write,int seat,String name) throws Exception {
        boolean spirit=name.startsWith("spirit");
        String ring=spirit?name.substring(6):"HASTE";
        System.setProperty("spd.selector.history","true");
        System.setProperty("spd.selector.spirit",ring);
        Path file=dir.resolve(name+"-"+seat+".bundle");
        Path binding=Path.of(file+".txt");
        String signature;
        try(var g=write ? (spirit?CoopSession.open(572,11,HeroClass.CLERIC):SkeletonInsertTest.room())
                         : read(file)) {
            if(write && spirit) g.join(22,HeroClass.CLERIC);
            var hero=g.hero(seat);
            if (name.equals("insert")) {
                if(write) {
                    var input=SkeletonInsertTest.stage(g,seat);
                    assertTrue(step(g,INSERT,input.cell,hero.belongings.getItem(SkeletonKey.class)));
                }
                assertTrue(SkeletonInsertTest.published(g,seat));
                var tracker=hero.buff(SkeletonKey.KeyReplacementTracker.class);
                signature=SkeletonInsertTest.signature(g,seat)+" "+tracker.id()+" "+tracker.ironKeysNeeded[Dungeon.depth];
            } else if (name.startsWith("fusion")) {
                if(write) {
                    var input=KeyAlchemyTest.stage(g,seat,name);
                    assertTrue(step(g,valueOf(input.verb),input.cell,name.equals("fusion")?
                            hero.belongings.getItem(ScrollOfUpgrade.class):hero.belongings.getItem(MagicalInfusion.class)));
                }
                assertTrue(KeyAlchemyTest.published(g,seat,name));
                signature=g.ownership.identity(KeyAlchemyTest.output(g,seat,name))+" "+Dungeon.energy;
            } else if(spirit) {
                if(write) {
                    var rat=CoopMageTest.encounter(g,seat);
                    SewerBeeTest.offer(g,seat);
                    var input=SealArtsTest.stage(g,"trinityspirit",seat,rat);
                    assertTrue(step(g,TRINITY_SPIRIT,input.cell,hero.belongings.armor()));
                }
                assertTrue(SealArtsTest.published(g,"trinityspirit",seat));
                signature=ring+" "+hero.id();
            } else {
                boolean parked=name.equals("parked");
                if(write) {
                    var input=UpperThrowTest.stage(g,seat,"return");
                    assertTrue(step(g,THROW,input.cell,hero.belongings.getItem(HeavyBoomerang.class)));
                    if(parked) SewerBeeTest.cross(g,Dungeon.level.exit());
                }
                var buff=hero.buff(CircleBack.class);
                assertEquals(!parked,buff.onCurrentFloor());
                long id=g.ownership.identity(buff.projectile());
                int home=buff.returnPos();
                signature=buff.id()+" "+id+" "+home+" "+buff.turnsLeft();
                if(!write) {
                    if(parked) SewerBeeTest.cross(g,Dungeon.level.entrance());
                    UpperThrowTest.settle(g,hero);
                    Item result=parked?Dungeon.level.heaps.get(home).peek():hero.belongings.getItem(HeavyBoomerang.class);
                    assertEquals(id,g.ownership.identity(result));
                    assertEquals(g.player(seat),g.ownership.owner(result));
                }
            }
            if(write) {
                try(var out=Files.newOutputStream(file,StandardOpenOption.CREATE_NEW)) {
                    assertTrue(Bundle.write(g.checkpoint(),out));
                }
                Files.writeString(binding,signature,StandardOpenOption.CREATE_NEW);
            } else {
                assertEquals(Files.readString(binding),signature);
                assertTrue(step(g,WAIT,0,null));
                g.checkpoint();
            }
            System.out.println((write?"WRITE ":"PASS ")+name+" seat="+seat+" "+signature);
        }
    }
    private static CoopSession read(Path path) throws Exception {
        try(var in=Files.newInputStream(path)) {return CoopSession.restore(Bundle.read(in));}
    }
    public static void main(String[] args) throws Exception {
        var f=new Legacy59();
        f.temporary.create();
        f.startBackend();
        try {
            for (String name:new String[]{"insert","flight","parked","fusion","fusioncast",
                    "spiritFORCE","spiritSHARPSHOOTING","spiritWEALTH"})
                for(int seat=0;seat<2;seat++) run(Path.of(args[1]),"write".equals(args[0]),seat,name);
        } finally {f.stopBackend();f.temporary.delete();}
    }
}
