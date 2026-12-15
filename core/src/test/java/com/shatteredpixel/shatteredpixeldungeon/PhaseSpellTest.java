package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Paralysis;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.EnergyCrystal;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTeleportation;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.PhaseShift;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import org.junit.Test;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.MultiAlchemyTest.pick;
import static org.junit.Assert.*;

public class PhaseSpellTest extends HeadlessDungeon {
    static StagedInput stage(CoopSession g,int seat,String feature) {
        int cell=KeyAlchemyTest.station(g,seat,feature.contains("kit"));
        pick(g,seat,new EnergyCrystal().quantity(4));
        var page=new ScrollOfTeleportation();
        pick(g,seat,page.identify());
        if (!feature.contains("cast")) return new StagedInput(g,"BREW_PHASE",cell);
        assertTrue(step(g,BREW_PHASE,cell,page));
        SewerBeeTest.offer(g,seat);
        int origin=g.hero(seat).pos;
        Actor.findChar(origin+3).pos=origin-3;
        g.observe(seat);
        return new StagedInput(g,"PHASE_SHIFT",origin-3);
    }

    static boolean published(CoopSession g,int seat,String feature) {
        var h=g.hero(seat);
        var spell=h.belongings.getItem(PhaseShift.class);
        boolean cast=feature.contains("cast");
        return spell!=null && spell.quantity()==(cast?5:6) && g.ownership.owner(spell)==g.player(seat)
                && h.belongings.getItem(ScrollOfTeleportation.class)==null
                && Dungeon.energy==(feature.contains("kit")?2:0)
                && (!cast || Dungeon.level.mobs.stream().anyMatch(m -> m instanceof Rat
                && m.pos!=h.pos-3 && m.buff(Paralysis.class)!=null));
    }

    static String signature(CoopSession g,int seat) {
        var spell=g.hero(seat).belongings.getItem(PhaseShift.class);
        var rat=Dungeon.level.mobs.stream().filter(m->m instanceof Rat).findFirst().orElseThrow();
        var paralysis=rat.buff(Paralysis.class);
        return g.turn()+"/"+Dungeon.energy+"/"+g.ownership.identity(spell)+"/"+spell.quantity()+"/"+
                rat.id()+"/"+rat.pos+"/"+(paralysis==null?"-":paralysis.id()+"/"+paralysis.cooldown());
    }

    @Test public void brewAndCastAsEitherOwnerConsumeOnceAndRestore() throws Exception {
        for(int seat=0;seat<2;seat++) for(String mode:new String[]{"phase","phasekit","phasecast"}) {
            Bundle saved;
            String sig;
            try(var g=SkeletonInsertTest.room()) {
                var input=stage(g,seat,mode);
                var h=g.hero(seat);
                var v=ProjectionChecks.decodedSeat(g,seat);
                if (mode.contains("cast")) {
                    var spell=h.belongings.getItem(PhaseShift.class);
                    assertTrue(v.belongings.stream().anyMatch(i -> v.actions(i).contains("PHASE_SHIFT")));
                    long[] rng=Random.worldState();
                    assertFalse(step(g,PHASE_SHIFT,g.hero(1-seat).pos,spell));
                    assertFalse(step(g,PHASE_SHIFT,h.pos,spell));
                    Dungeon.level.locked=true;
                    assertFalse(step(g,PHASE_SHIFT,input.cell,spell));
                    Dungeon.level.locked=false;
                    assertEquals(6,spell.quantity());
                    assertArrayEquals(rng,Random.worldState());
                    float at=Actor.now()+h.cooldown();
                    assertTrue(step(g,PHASE_SHIFT,input.cell,spell));
                    assertEquals(at+1,Actor.now()+h.cooldown(),0.001f);
                } else {
                    assertTrue(v.source.rows.keySet().stream().anyMatch(k -> k.startsWith("phasecost")));
                    var page=h.belongings.getItem(ScrollOfTeleportation.class);
                    assertTrue(step(g,BREW_PHASE,input.cell,page));
                    if (mode.contains("kit")) assertEquals(0,CoopAlchemy.portable(g,h).availableEnergy());
                }
                assertTrue(published(g,seat,mode));
                sig=signature(g,seat);
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                assertTrue(published(g,seat,mode));
                assertEquals(sig,signature(g,seat));
                assertTrue(step(g,WAIT,0,null));
            }
        }
    }

    @Test public void noDestinationStillConsumesAnAttemptButUnsafeReentryDoesNot() {
        for(int seat=0;seat<2;seat++) try(var g=SkeletonInsertTest.room()) {
            var input=stage(g,seat,"phasecast");
            var h=g.hero(seat);
            var spell=h.belongings.getItem(PhaseShift.class);
            var rat=Actor.findChar(input.cell);
            var level=(com.shatteredpixel.shatteredpixeldungeon.levels.RegularLevel)Dungeon.level;
            var cells=level.possibleRespawns(rat,h.fieldOfView);
            assertFalse(cells.isEmpty());
            int empty=cells.get(0);
            var plant=new com.shatteredpixel.shatteredpixeldungeon.plants.Fadeleaf();
            plant.pos=empty;
            level.plants.put(empty,plant);
            long[] rng=Random.worldState();
            long turn=g.turn();
            assertFalse(step(g,PHASE_SHIFT,input.cell,spell));
            assertArrayEquals(rng,Random.worldState());
            assertEquals(6,spell.quantity());
            assertEquals(turn,g.turn());
            level.plants.remove(empty);
            // Remove every native respawn candidate. The singleton cast still runs
            // the original capped room draws, so it must pay and may not retry.
            for (int pos:cells) level.passable[pos]=false;
            assertTrue(level.possibleRespawns(rat,h.fieldOfView).isEmpty());
            float at=Actor.now()+h.cooldown();
            assertTrue(step(g,PHASE_SHIFT,input.cell,spell));
            assertEquals(at+1,Actor.now()+h.cooldown(),0.001f);
            assertFalse(java.util.Arrays.equals(rng,Random.worldState()));
            assertSame(rat,Actor.findChar(input.cell));
            assertNull(rat.buff(Paralysis.class));
            assertEquals(5,spell.quantity());
        }
    }

    @Test public void unidentifiedIngredientIsNotAnIdentificationOracle() throws Exception {
        for(int seat=0;seat<2;seat++) try(var g=SkeletonInsertTest.room()) {
            int pot=KeyAlchemyTest.station(g,seat,false);
            pick(g,seat,new EnergyCrystal().quantity(4));
            var page=new ScrollOfTeleportation();
            pick(g,seat,page);
            var view=ProjectionChecks.decodedSeat(g,seat);
            assertFalse(view.source.rows.keySet().stream().anyMatch(k->k.startsWith("phasecost")));
            long[] rng=Random.worldState();
            assertFalse(step(g,BREW_PHASE,pot,page));
            assertArrayEquals(rng,Random.worldState());
            assertEquals(10,Dungeon.energy);
            assertFalse(page.isKnown());
            assertTrue(g.hero(seat).belongings.contains(page));
        }
    }

    @Test public void insufficientEnergyAndImmuneCasterRefuseWithoutConsumption() throws Exception {
        for(int seat=0;seat<2;seat++) try(var g=SkeletonInsertTest.room()) {
            var input=stage(g,seat,"phase");
            var h=g.hero(seat);
            var page=h.belongings.getItem(ScrollOfTeleportation.class);
            Dungeon.energy=9;
            assertFalse(step(g,BREW_PHASE,input.cell,page));
            assertEquals(9,Dungeon.energy);
            assertTrue(h.belongings.contains(page));
            var spell=new PhaseShift();
            pick(g,seat,spell);
            Buff.affect(h,MagicImmune.class,5f);
            assertFalse(step(g,PHASE_SHIFT,h.pos+3,spell));
            assertTrue(h.belongings.contains(spell));
        }
    }
}
