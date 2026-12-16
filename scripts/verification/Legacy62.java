package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Bandit;
import com.shatteredpixel.shatteredpixeldungeon.items.food.Food;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfMight;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfRemoveCurse;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.CurseInfusion;
import com.watabou.utils.Bundle;
import java.nio.file.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static org.junit.Assert.*;

/** Compile first against b0a89abd07ce for write, then against the reader, in distinct JVMs. */
public final class Legacy62 extends HeadlessDungeon {
    private static void run(Path dir,boolean write,int seat,String feature) throws Exception {
        if (feature.startsWith("body")) {
            Legacy60.run(dir,write,seat,feature);
            return;
        }
        if (feature.equals("banditaway")) {
            Legacy61.run(dir,write,seat,feature);
            return;
        }
        Path file=dir.resolve(feature+"-"+seat+".bundle"), expected=Path.of(file+".txt");
        Bundle saved=null;
        if (!write) try(var in=Files.newInputStream(file)) { saved=Bundle.read(in); }
        HeroClass kind=feature.equals("runic") ? HeroClass.DUELIST : HeroClass.WARRIOR;
        try(var g=write ? CoopSession.open(572,11,kind) : CoopSession.restore(saved)) {
            if(write) g.join(22,kind);
            var h=g.hero(seat);
            String signature;
            if (feature.equals("runic")) {
                if (write) {
                    var input=WeaponFamilyTest.stage(g,seat,feature);
                    assertTrue(step(g,WEAPON_ABILITY,input.cell,h.belongings.weapon));
                }
                assertTrue(WeaponFamilyTest.published(g,seat,feature));
                signature=WeaponFamilyTest.signature(g,seat);
            } else if (feature.startsWith("lock")) {
                if (write) {
                    var input=SharedLockTest.stage(g,seat,feature);
                    assertTrue(step(g,OPEN,input.cell,null));
                }
                assertTrue(SharedLockTest.published(g,seat,feature));
                signature=SharedLockTest.signature(g,seat);
            } else if (feature.equals("returned")) {
                if (write) {
                    Legacy61.bandit(g,seat,true);
                    SewerDepthTest.gate(g,false);
                    com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Thief thief=SewerSpecialActorTest.actor(Bandit.class);
                    var item=thief.item;
                    thief.die(h);
                    assertTrue(Dungeon.level.heaps.get(thief.pos).items.contains(item));
                }
                signature=null;
                for (var heap:Dungeon.level.heaps.valueList()) for (var item:heap.items)
                    if (item instanceof Food && g.ownership.owner(item)==g.player(seat)) {
                        assertNull(signature);
                        assertFalse(g.ownership.allowed(item,g.player(1-seat)));
                        signature=heap.pos+"/"+item.quantity()+"/"+g.ownership.identity(item);
                    }
                assertNotNull(signature);
            } else {
                boolean might=feature.equals("might");
                if (write) {
                    var input=CurseSpellTest.stage(g,seat,might?"cursecast":feature);
                    if (might) {
                        var ring=new RingOfMight();
                        MultiAlchemyTest.pick(g,seat,ring.upgrade(3).identify());
                        assertTrue(step(g,EQUIP,0,ring));
                        SewerBeeTest.offer(g,seat);
                        int before=h.HT;
                        assertTrue(step(g,CURSE_INFUSE,RoseCompanionTest.index(h,ring),h.belongings.getItem(CurseInfusion.class)));
                        assertTrue(h.HT<before);
                    } else if (feature.endsWith("cast")) {
                        assertTrue(step(g,CURSE_INFUSE,input.cell,h.belongings.getItem(CurseInfusion.class)));
                    } else assertTrue(CurseSpellTest.brew(g,seat,input.cell,h.belongings.getItem(ScrollOfRemoveCurse.class)));
                }
                signature=CurseSpellTest.signature(g,seat);
                if (might) {
                    var ring=h.belongings.getItem(RingOfMight.class);
                    assertTrue(ring.cursed && ring.isEquipped(h));
                    assertTrue(h.HP<=h.HT);
                    signature+="/"+g.ownership.identity(ring)+"/"+h.HP+"/"+h.HT+"/"+g.hero(1-seat).HT;
                } else assertTrue(CurseSpellTest.published(g,seat,feature));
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
        var backend=new Legacy62();
        backend.temporary.create();
        backend.startBackend();
        try {
            for (var name:new String[]{"curse","cursekit","cursecast","might","runic","locklinkgold","locklinkcrystal",
                    "bodyCAMOUFLAGE","bodyVISCOSITY","banditaway","returned"}) for(int seat=0;seat<2;seat++) {
                run(Path.of(args[1]),args[0].equals("write"),seat,name);
                System.out.println("VERIFIED62 "+name+" seat="+seat);
            }
        } finally { backend.stopBackend();backend.temporary.delete(); }
    }
}
