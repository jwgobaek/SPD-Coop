package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.PinCushion;
import com.shatteredpixel.shatteredpixeldungeon.items.*;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.TelekineticGrab;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.*;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.watabou.utils.Bundle;
import org.junit.Test;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.MultiAlchemyTest.pick;
import static org.junit.Assert.*;

public class RemoteGrabTest extends HeadlessDungeon {
    static StagedInput stage(CoopSession g,int seat,String feature) {
        int cell=KeyAlchemyTest.station(g,seat,feature.contains("kit"));
        pick(g,seat,new EnergyCrystal().quantity(4));
        var h=g.hero(seat);
        var metal=new LiquidMetal();
        pick(g,seat,metal.quantity(11));
        if(!feature.contains("cast") && !feature.contains("pins")) return new StagedInput(g,"BREW_GRAB",cell);
        assertTrue(step(g,BREW_GRAB,cell,metal));
        SewerBeeTest.offer(g,seat);
        int landing=h.pos-2;
        if(feature.contains("pins")) {
            landing=h.pos-3;
            Actor.findChar(h.pos+3).pos=landing;
            var pins=Buff.affect(Actor.findChar(landing),PinCushion.class);
            for(var projectile:new MissileWeapon[]{new ThrowingSpear(),new Javelin()}) {
                g.ownership.claim(projectile,g.player(seat));
                pins.stick(projectile);
            }
        } else {
            Dungeon.level.drop(new Javelin(),landing);
            Dungeon.level.drop(new ThrowingSpear(),landing);
        }
        g.observe(seat);
        return new StagedInput(g,"GRAB",landing);
    }

    static boolean published(CoopSession g,int seat,String feature) {
        var h=g.hero(seat);
        var spell=h.belongings.getItem(TelekineticGrab.class);
        boolean cast=feature.contains("cast") || feature.contains("pins");
        var spear=h.belongings.getItem(ThrowingSpear.class);
        var jav=h.belongings.getItem(Javelin.class);
        return spell!=null && spell.quantity()==(cast?7:8) && g.ownership.owner(spell)==g.player(seat)
                && h.belongings.getItem(LiquidMetal.class).quantity()==1
                && Dungeon.energy==(feature.contains("kit")?2:0)
                && (!cast || spear!=null && jav!=null && g.ownership.owner(spear)==g.player(seat)
                    && g.ownership.owner(jav)==g.player(seat) && Dungeon.level.heaps.get(h.pos-2)==null
                    && (!feature.contains("pins") || Actor.findChar(h.pos-3).buff(PinCushion.class)==null));
    }

    static String signature(CoopSession g,int seat) {
        String s=g.turn()+"/"+Dungeon.energy;
        for (Item it:g.hero(seat).belongings)
            if(it instanceof MissileWeapon || it instanceof LiquidMetal || it instanceof TelekineticGrab)
                s+="/"+it.getClass().getSimpleName()+":"+g.ownership.identity(it)+":"+it.quantity();
        return s;
    }

    @Test public void originalRecipeBothPaymentsAndTwoTargetsSurviveRestore() throws Exception {
        for(int seat=0;seat<2;seat++) for(String feature:new String[]{"grab","grabkit","grabcast","grabpins"}) {
            Bundle saved;
            String original;
            try(var g=SkeletonInsertTest.room()) {
                var input=stage(g,seat,feature);
                var h=g.hero(seat);
                var view=ProjectionChecks.decodedSeat(g,seat);
                if(input.verb.equals("GRAB")) {
                    var spell=h.belongings.getItem(TelekineticGrab.class);
                    assertTrue(view.belongings.stream().anyMatch(i->view.actions(i).contains("GRAB")));
                    assertFalse(step(g,GRAB,g.hero(1-seat).pos,spell));
                    float start=h.cooldown()+Actor.now();
                    assertTrue(feature,step(g,GRAB,input.cell,spell));
                    assertEquals(start+1,h.cooldown()+Actor.now(),0.001f);
                } else {
                    assertTrue(view.source.rows.keySet().stream().anyMatch(k->k.startsWith("grabcost")));
                    assertTrue(step(g,BREW_GRAB,input.cell,h.belongings.getItem(LiquidMetal.class)));
                }
                assertTrue(feature,published(g,seat,feature));
                original=signature(g,seat);
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                assertTrue(published(g,seat,feature));
                assertEquals(original,signature(g,seat));
                assertTrue(step(g,WAIT,0,null));
            }
        }
    }

    @Test public void peerOwnedUnitRejectsWholeBatchBeforePickup() {
        for(int seat=0;seat<2;seat++) for(String feature:new String[]{"grabpins","grabcast"})
            try(var g=SkeletonInsertTest.room()) {
                var input=stage(g,seat,feature);
                var other=new Tomahawk();
                g.ownership.claim(other,g.player(1-seat));
                if(feature.contains("pins")) Actor.findChar(input.cell).buff(PinCushion.class).stick(other);
                else Dungeon.level.drop(other,input.cell);
                var h=g.hero(seat);
                var spell=h.belongings.getItem(TelekineticGrab.class);
                long turn=g.turn();
                assertFalse(step(g,GRAB,input.cell,spell));
                assertEquals(8,spell.quantity());
                assertNull(h.belongings.getItem(ThrowingSpear.class));
                assertEquals(turn,g.turn());
                assertEquals(g.player(1-seat),g.ownership.owner(other));
            }
    }

    @Test public void fullBagConsumesOneSpellAndPreservesMissiles() {
        for(int seat=0;seat<2;seat++) for(String feature:new String[]{"grabpins","grabcast"})
            try(var g=SkeletonInsertTest.room()) {
                var input=stage(g,seat,feature);
                var h=g.hero(seat);
                while(new Ankh().collect(h.belongings.backpack)) {}
                var spell=h.belongings.getItem(TelekineticGrab.class);
                assertTrue(feature,step(g,GRAB,input.cell,spell));
                assertEquals(7,spell.quantity());
                var heap=Dungeon.level.heaps.get(input.cell);
                if(feature.contains("pins")) {
                    assertEquals(1,Actor.findChar(input.cell).buff(PinCushion.class).getStuckItems().size());
                    assertEquals(g.player(seat),g.ownership.owner(heap.peek()));
                } else assertEquals(2,heap.items.size());
                g.checkpoint();
            }
    }
}
