package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.Alchemize;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.SummonElemental;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.Shuriken;
import com.watabou.utils.Bundle;
import java.nio.file.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static org.junit.Assert.*;

/** Compile first against ebc177b2475b for write, then against the reader, in distinct JVMs. */
public final class Legacy63 extends HeadlessDungeon {
    private static void run(Path dir,boolean write,int seat,String feature) throws Exception {
        if (feature.startsWith("body")) {
            Legacy60.run(dir,write,seat,feature);
            return;
        }
        Path file=dir.resolve(feature+"-"+seat+".bundle"), expected=Path.of(file+".txt");
        Bundle saved=null;
        if (!write) try(var in=Files.newInputStream(file)) { saved=Bundle.read(in); }
        HeroClass kind=feature.equals("katana") ? HeroClass.DUELIST : HeroClass.WARRIOR;
        try(var g=write ? CoopSession.open(572,11,kind) : CoopSession.restore(saved)) {
            if(write) g.join(22,kind);
            var h=g.hero(seat);
            String signature;
            if (feature.equals("katana")) {
                if (write) {
                    var input=WeaponFamilyTest.stage(g,seat,feature);
                    assertTrue(step(g,WEAPON_ABILITY,input.cell,h.belongings.weapon));
                }
                assertTrue(WeaponFamilyTest.published(g,seat,feature));
                signature=WeaponFamilyTest.signature(g,seat);
            } else if (feature.equals("sets")) {
                if (write) {
                    MultiAlchemyTest.pick(g,seat,new Shuriken());
                    MultiAlchemyTest.pick(g,seat,new Shuriken());
                }
                var sets=new java.util.TreeMap<Long, Long>();
                for(var item:h.belongings) if (item instanceof Shuriken)
                    sets.put(((Shuriken)item).setID,g.ownership.identity(item));
                assertEquals(2,sets.size());
                signature=sets.toString();
            } else {
                if (write) {
                    var input=FieldSpellTest.stage(g,seat,feature);
                    if (feature.equals("mint")) assertTrue(FieldSpellTest.brew(g,seat,input.cell,seat==1));
                    else if (feature.startsWith("mint"))
                        assertTrue(step(g,CoopSession.Action.valueOf(input.verb),input.cell,h.belongings.getItem(Alchemize.class)));
                    else assertTrue(step(g,CALL_ELEMENTAL,0,h.belongings.getItem(SummonElemental.class)));
                }
                assertTrue(FieldSpellTest.published(g,seat,feature));
                // Compare the original native item IDs, not the evolving diagnostic string.
                var spell=feature.startsWith("mint") ? h.belongings.getItem(Alchemize.class) : h.belongings.getItem(SummonElemental.class);
                signature=g.ownership.identity(spell)+"/"+spell.quantity()+"/"+Dungeon.gold+"/"+Dungeon.energy;
                if (feature.startsWith("ember")) {
                    var pet=FieldSpellTest.pet(g,seat);
                    signature+="/"+pet.id()+"/"+pet.HP+"/"+pet.pos;
                }
            }
            signature=g.turn()+"/"+g.activeSeat()+"/"+signature;
            if(write) {
                try(var out=Files.newOutputStream(file,StandardOpenOption.CREATE_NEW)) {
                    assertTrue(Bundle.write(g.checkpoint(),out));
                }
                Files.writeString(expected,signature,StandardOpenOption.CREATE_NEW);
            } else {
                assertEquals(Files.readString(expected),signature);
                assertTrue(step(g,WAIT,0,null));
                g.checkpoint();
            }
        }
    }

    public static void main(String[] args) throws Exception {
        if(args.length!=2 || !args[0].matches("write|read")) throw new IllegalArgumentException("write|read directory");
        var backend=new Legacy63();
        backend.temporary.create();
        backend.startBackend();
        try {
            for (var name:new String[]{"mint","mintone","mintall","mintenergy","mintbatch","embercall","emberrecall",
                    "bodyENTANGLEMENT","bodyTHORNS","katana","sets"}) for(int seat=0;seat<2;seat++) {
                run(Path.of(args[1]),args[0].equals("write"),seat,name);
                System.out.println("VERIFIED63 "+name+" seat="+seat);
            }
        } finally { backend.stopBackend();backend.temporary.delete(); }
    }
}
