package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Burning;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Sheep;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.CursedWand;
import com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica;
import com.watabou.utils.Bundle;
import org.junit.Test;
import static org.junit.Assert.*;

/** Exercise synchronous impact paths without a GameScene, as in ChaosElemental.meleeProc. */
public class ChaosImpactTest extends HeadlessDungeon {
    @Test public void polymorphRegistersOneReplacementOnTheServer() {
        for(int seat=0;seat<2;seat++) {
            Bundle saved;
            int pos, old;
            try(var g=SkeletonInsertTest.room()) {
                var rat=CoopMageTest.encounter(g,seat);
                old=rat.id();
                pos=rat.pos;
                var h=g.hero(seat);
                var effect=new CursedWand.SheepPolymorph();
                assertFalse(effect.valid(null,h,new Ballistica(h.pos,g.hero(1-seat).pos,Ballistica.STOP_TARGET),false));
                assertTrue(effect.effect(null,h,new Ballistica(h.pos,pos,Ballistica.STOP_TARGET),false));
                assertFalse(Dungeon.level.mobs.contains(rat));
                assertTrue(Actor.findChar(pos) instanceof Sheep);
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                assertNull(Actor.findById(old));
                assertTrue(Actor.findChar(pos) instanceof Sheep);
                assertEquals(1,Dungeon.level.mobs.stream().filter(m->m.pos==pos).count());
                g.validateActorGraph();
            }
        }
    }

    @Test public void isolatedFireBallAppliesOriginalDamageAndBurningWithoutParticles() {
        for(int seat=0;seat<2;seat++) {
            Bundle saved;
            int pos;
            try(var g=SkeletonInsertTest.room()) {
                var rat=CoopMageTest.encounter(g,seat);
                pos=rat.pos;
                var h=g.hero(seat);
                // Positive-only is a native selector branch. This is not a player action.
                new CursedWand.FireBall().effect(null,h,new Ballistica(h.pos,pos,Ballistica.STOP_TARGET),true);
                assertTrue(rat.HP<rat.HT);
                assertNotNull(rat.buff(Burning.class));
                assertNull(h.buff(Burning.class));
                assertNull(g.hero(1-seat).buff(Burning.class));
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                assertNotNull(Actor.findChar(pos).buff(Burning.class));
                g.validateActorGraph();
            }
        }
    }
}
