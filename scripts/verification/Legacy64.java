package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.lan.BuildRevision;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.SummonElemental;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.Shuriken;
import com.watabou.utils.Bundle;
import java.nio.file.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static org.junit.Assert.*;

/** Compile separately on each side. Never pass a current writer off as a historical one. */
public final class Legacy64 extends HeadlessDungeon {
    static void check(Path dir,boolean write,int seat,String name) throws Exception {
        if(name.startsWith("body")) {
            Legacy60.run(dir,write,seat,name);
            return;
        }
        Path file=dir.resolve(name+"-"+seat+".bundle"),expected=Path.of(file+".txt");
        Bundle image=null;
        if(!write) try(var in=Files.newInputStream(file)){image=Bundle.read(in);}
        boolean lash=name.equals("stancewhip");
        HeroClass kind=lash ? HeroClass.DUELIST : HeroClass.WARRIOR;
        try(var g=write ? CoopSession.open(572,11,kind) : CoopSession.restore(image)) {
            if(write) g.join(22,kind);
            var hero=g.hero(seat);
            String facts;
            if(name.equals("sets")) {
                if(write) for(int i=0;i<2;i++) MultiAlchemyTest.pick(g,seat,new Shuriken());
                var ids=new java.util.TreeMap<Long,Long>();
                for(var item:hero.belongings) if(item instanceof Shuriken)
                    ids.put(((Shuriken)item).setID,g.ownership.identity(item));
                assertEquals(2,ids.size());
                facts=ids.toString();
            } else if(lash) {
                if(write) {
                    var request=WeaponFamilyTest.stage(g,seat,name);
                    assertTrue(step(g,WEAPON_ABILITY,request.cell,hero.belongings.weapon));
                }
                assertTrue(WeaponFamilyTest.published(g,seat,name));
                facts=WeaponFamilyTest.signature(g,seat);
            } else {
                if(write) {
                    var spell=ElementCasualtyTest.spawn(g,seat,name);
                    var mob=ElementBindingTest.pet(g,seat);
                    if(name.endsWith("lost")) mob.die(hero);
                    if(name.endsWith("recall")) {
                        SewerBeeTest.offer(g,seat);
                        assertTrue(step(g,CALL_ELEMENTAL,0,spell));
                        assertSame(mob,ElementBindingTest.pet(g,seat));
                    }
                }
                var spell=hero.belongings.getItem(SummonElemental.class);
                assertEquals(5,spell.quantity());
                facts=g.ownership.identity(spell)+"/"+spell.image();
                if(name.endsWith("lost")) {
                    for(var mob:Dungeon.level.mobs) assertNotSame(hero,CoopSession.summonerOf(mob));
                } else {
                    var mob=ElementBindingTest.pet(g,seat);
                    facts+="/"+mob.getClass().getSimpleName()+"/"+mob.id()+"/"+mob.HP+"/"+mob.pos;
                }
            }
            facts=g.turn()+"/"+g.activeSeat()+"/"+facts;
            if(write) {
                try(var out=Files.newOutputStream(file,StandardOpenOption.CREATE_NEW)) {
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
        if(args.length!=2 || !args[0].matches("write|read")) throw new IllegalArgumentException("write|read directory");
        boolean write=args[0].equals("write");
        if(write) assertEquals("14370111721e",BuildRevision.ID);
        System.out.println("ENGINE_BUILD "+BuildRevision.ID);
        var env=new Legacy64();
        env.temporary.create();
        env.startBackend();
        try {
            for(var name:new String[]{"sets","bodyPOTENTIAL","stancewhip","fire","ice","shock","chaos","icerecall","icelost"})
                for(int seat=0;seat<2;seat++) {
                    check(Path.of(args[1]),write,seat,name);
                    System.out.println("VERIFIED64 "+name+" seat="+seat);
                }
        } finally {env.stopBackend();env.temporary.delete();}
    }
}
