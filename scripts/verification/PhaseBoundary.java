package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Paralysis;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTeleportation;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.PhaseShift;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.shatteredpixel.shatteredpixeldungeon.levels.RegularLevel;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.GatewayTrap;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.TeleportationTrap;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.Trap;
import com.watabou.utils.Random;
import java.util.Set;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

/** Isolated fixture, independent of the campaign. Diagnostic FoV comparisons never direct a player. */
public final class PhaseBoundary extends HeadlessDungeon {
    @SuppressWarnings("unchecked")
    private static void run(int seat, boolean immune) throws Exception {
        var field=Char.class.getDeclaredField("immunities");
        field.setAccessible(true);
        String after;
        com.watabou.utils.Bundle state;
        try(var game=SkeletonInsertTest.room()) {
            var input=PhaseSpellTest.stage(game,seat,"phasecast");
            var owner=game.hero(seat);
            var other=game.hero(1-seat);
            var rat=Actor.findChar(input.cell);
            var spell=owner.belongings.getItem(PhaseShift.class);
            var level=(RegularLevel)Dungeon.level;
            var pool=level.possibleRespawns(rat,owner.fieldOfView);
            int remote=pool.stream().filter(c->CoopSession.supportedLanding(c)
                    && level.distance(owner.pos,c)>9 && level.traps.get(c)==null && level.plants.get(c)==null
                    && pool.stream().anyMatch(p->level.adjacent(c,p))).findFirst().orElseThrow();
            other.pos=remote;
            // A fixture placement bypasses the usual turn. Refresh both original actor views
            // as on full restore, as well as each seat's independent display knowledge.
            level.updateFieldOfView(owner,owner.fieldOfView);
            level.updateFieldOfView(other,other.fieldOfView);
            game.observe(1-seat);
            game.observe(seat);
            var from=ProjectionChecks.decodedSeat(game,seat);
            var to=ProjectionChecks.decodedSeat(game,1-seat);
            assertEquals(-1,from.ally);
            assertFalse(from.visible(remote));
            assertTrue(to.visible(remote));
            assertFalse(to.visible(input.cell));
            var candidates=level.possibleRespawns(rat,owner.fieldOfView);
            assertFalse(candidates.contains(remote));
            int near=candidates.stream().filter(p->level.adjacent(p,remote) && to.visible(p)
                    && level.traps.get(p)==null && level.plants.get(p)==null).findFirst().orElseThrow();
            assertFalse(from.visible(near));
            assertFalse(level.possibleRespawns(rat,other.fieldOfView).contains(near));
            var before=Random.worldState();
            String signature=PhaseSpellTest.signature(game,seat);
            for(Trap trap:new Trap[]{new TeleportationTrap(),new GatewayTrap()}) {
                trap.set(near);
                assertTrue(trap.active);
                level.traps.put(near,trap);
                assertFalse(step(game,PHASE_SHIFT,input.cell,spell));
                assertArrayEquals(before,Random.worldState());
                assertEquals(signature,PhaseSpellTest.signature(game,seat));
                level.traps.remove(near);
            }
            Set<Class<?>> effects=(Set<Class<?>>)field.get(rat);
            if (immune) assertTrue(effects.add(ScrollOfTeleportation.class));
            float at=Actor.now()+owner.cooldown();
            assertTrue(step(game,PHASE_SHIFT,input.cell,spell));
            assertEquals(at+1,Actor.now()+owner.cooldown(),0.001f);
            assertEquals(5,spell.quantity());
            assertEquals(remote,other.pos);
            assertSame(other,Actor.findChar(remote));
            if (immune) {
                assertEquals(input.cell,rat.pos);
                assertNull(rat.buff(Paralysis.class));
                assertTrue(effects.remove(ScrollOfTeleportation.class));
            } else {
                assertTrue(candidates.contains(rat.pos));
                assertNotNull(rat.buff(Paralysis.class));
            }
            after=PhaseSpellTest.signature(game,seat);
            state=game.checkpoint();
            System.out.printf("PLACEMENT phase seat=%d immune=%b candidates=%d occupiedExcluded=%d nearPeer=%d%n",
                    seat,immune,candidates.size(),remote,near);
        }
        try(var restored=CoopSession.restore(state)) {
            assertEquals(after,PhaseSpellTest.signature(restored,seat));
            assertTrue(step(restored,WAIT,0,null));
            System.out.printf("PASS phase seat=%d immune=%b%n",seat,immune);
        }
    }

    public static void main(String[] args) throws Exception {
        var test=new PhaseBoundary();
        test.temporary.create();
        test.startBackend();
        try {
            for(int seat=0;seat<2;seat++) for(boolean immune:new boolean[]{false,true}) run(seat,immune);
        } finally {
            test.stopBackend();
            test.temporary.delete();
        }
    }
}
