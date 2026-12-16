package com.shatteredpixel.shatteredpixeldungeon.items.spells;

import com.shatteredpixel.shatteredpixeldungeon.*;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.*;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.*;
import com.shatteredpixel.shatteredpixeldungeon.levels.*;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.AlarmTrap;
import com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.watabou.utils.Bundle;
import java.util.*;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.CursedWand;
import com.watabou.utils.Random;
import org.junit.Test;
import static org.junit.Assert.*;

/** Isolated native phases. No room action, scene picker, render callback or cross-floor return. */
public final class FieldSpellBoundaries extends HeadlessDungeon {
    private static CoopSession room(){
        CoopSession g=CoopSession.open(575,11,HeroClass.WARRIOR);
        g.join(22,HeroClass.WARRIOR);
        return g;
    }

    // Headless view sink. The native hero, buff, timing, trap and inventory logic still runs.
    private static void prepare(Hero h, Spell item) {
        assertTrue(item.quantity(2).collect(h.belongings.backpack));
        h.sprite = new CharSprite() {
            @Override public void operate(int cell) {}
        };
        h.sprite.visible=false;
    }

    public static final class Capture extends ReclaimTrap {
        void target(Hero h, int pos) {
            curItem=this;
            curUser=h;
            affectTarget(new Ballistica(h.pos,pos,Ballistica.PROJECTILE),h);
        }
    }

    public static final class Recharge extends WildEnergy {
        void afterZap(Hero h) {
            curItem=this;
            curUser=h;
            affectTarget(null,h);
        }
    }

    @Test public void beaconMarkOnly() {
        for(int seat=0;seat<2;seat++) try(var g=room()) {
            Hero h=g.hero(seat);
            var spell=new BeaconOfReturning();
            prepare(h,spell);
            float before=h.cooldown();
            spell.onCast(h);
            var mark=h.buff(BeaconOfReturning.BeaconTracker.class);
            assertNotNull(mark);
            assertNull(g.hero(1-seat).buff(BeaconOfReturning.BeaconTracker.class));
            Bundle data=new Bundle();
            mark.storeInBundle(data);
            var copy=new BeaconOfReturning.BeaconTracker();
            copy.restoreFromBundle(data);
            assertEquals(Dungeon.depth,copy.returnDepth);
            assertEquals(Dungeon.branch,copy.returnBranch);
            assertEquals(h.pos,copy.returnPos);
            assertEquals(2,spell.quantity());
            assertEquals(before+1,h.cooldown(),0.001);
            System.out.printf("MARK seat=%d cell=%d saved=%d cost=0 time=1%n",seat,h.pos,copy.returnPos);
        }
    }

    @Test public void trapCaptureAndRelease() {
        for(int seat=0;seat<2;seat++) try(var g=room()) {
            Hero h=g.hero(seat);
            var rat=CoopMageTest.encounter(g,seat);
            var spell=new Capture();
            prepare(h,spell);
            int cell=h.pos+1;
            Level.set(cell,Terrain.TRAP);
            var trap=Dungeon.level.setTrap(new AlarmTrap(),cell).reveal();
            float before=h.cooldown();
            spell.target(h,cell);
            assertEquals(before+1,h.cooldown(),0.001);
            assertFalse(trap.active);
            assertEquals(2,spell.quantity());
            assertNotNull(h.buff(ReclaimTrap.ReclaimedTrap.class));
            assertNull(g.hero(1-seat).buff(ReclaimTrap.ReclaimedTrap.class));
            var held=h.buff(ReclaimTrap.ReclaimedTrap.class);
            Bundle capture=new Bundle();
            held.storeInBundle(capture);
            held.detach();
            var restored=new ReclaimTrap.ReclaimedTrap();
            restored.restoreFromBundle(capture);
            assertTrue(restored.attachTo(h));
            spell.target(h,cell+1);
            assertNull(h.buff(ReclaimTrap.ReclaimedTrap.class));
            assertEquals(before+2,h.cooldown(),0.001);
            assertEquals(1,spell.quantity());
            Bundle data=new Bundle();
            rat.storeInBundle(data);
            assertEquals(cell+1,data.getInt("target"));
            System.out.printf("ALARM seat=%d consumed=0+1 time=1+1 beckoned=%d%n",seat,data.getInt("target"));
        }
    }

    @Test public void wildRechargeOnly() {
        for(int seat=0;seat<2;seat++) try(var g=room()) {
            Hero h=g.hero(seat);
            var spell=new Recharge();
            prepare(h,spell);
            float before=h.cooldown();
            spell.afterZap(h);
            for(Class<? extends Buff> type : List.of(ArtifactRecharge.class,Recharging.class)) {
                assertNotNull(h.buff(type));
                assertNull(g.hero(1-seat).buff(type));
            }
            assertEquals(1,spell.quantity());
            assertEquals(before+1,h.cooldown(),0.001);
            System.out.printf("RECHARGE seat=%d consumed=1 time=1 zap=NOT_RUN%n",seat);
        }
    }

    private static Object table(String name) throws ReflectiveOperationException {
        var field=UnstableSpell.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }

    @Test public void unstableOriginalPools() throws ReflectiveOperationException {
        Map<?,?> weights=(Map<?,?>)table("scrollChances");
        Set<?> peaceful=(Set<?>)table("nonCombatScrolls"), fighting=(Set<?>)table("combatScrolls");
        Set<Object> merged=new HashSet<>(peaceful);
        merged.addAll(fighting);
        assertEquals(11,weights.size());
        assertEquals(weights.keySet(),merged);
        assertEquals(7,peaceful.size());
        assertEquals(7,fighting.size());
        for (var entry: weights.entrySet()) {
            Class<?> kind=(Class<?>)entry.getKey();
            float expected=kind==ScrollOfIdentify.class ? 3 : kind==ScrollOfTransmutation.class ? 1 : 2;
            assertEquals(expected,(Float)entry.getValue(),0f);
            System.out.printf("POOL %s weight=%.0f quiet=%b combat=%b%n",kind.getSimpleName(),
                    expected,peaceful.contains(kind),fighting.contains(kind));
        }
    }

    @Test public void beaconReturnsToEmptyMark() throws Exception {
        var back=BeaconOfReturning.class.getDeclaredMethod("returnBeacon", Hero.class);
        back.setAccessible(true);
        for(int seat=0;seat<2;seat++) try(var g=room()) {
            var h=g.hero(seat);
            var spell=new BeaconOfReturning();
            prepare(h,spell);
            spell.talentChance=0;
            int dest=h.pos;
            int peer=g.hero(1-seat).pos;
            float before=h.cooldown();
            spell.onCast(h);
            Bundle saved=new Bundle();
            var mark=h.buff(BeaconOfReturning.BeaconTracker.class);
            mark.storeInBundle(saved);
            mark.detach();
            var copy=new BeaconOfReturning.BeaconTracker();
            copy.restoreFromBundle(saved);
            assertTrue(copy.attachTo(h));
            for (int off:com.watabou.utils.PathFinder.NEIGHBOURS8) {
                int at=dest+off;
                if (Dungeon.level.passable[at] && com.shatteredpixel.shatteredpixeldungeon.actors.Actor.findChar(at)==null
                        && Dungeon.level.traps.get(at)==null && Dungeon.level.plants.get(at)==null) {
                    h.pos=at;
                    break;
                }
            }
            assertNotEquals(dest,h.pos);
            back.invoke(spell,h);
            assertEquals(dest,h.pos);
            assertEquals(1,spell.quantity());
            assertEquals(before+2,h.cooldown(),0.001);
            assertEquals(peer,g.hero(1-seat).pos);
            assertSame(copy,h.buff(BeaconOfReturning.BeaconTracker.class));
            System.out.printf("BEACON seat=%d same-floor=%d consume=1 clock=2%n",seat,dest);
        }
    }

    public static final class NativeScroll extends UnstableSpell {
        void cast(Hero h) {
            curItem=this;
            curUser=h;
            onCast(h);
            assertEquals(ScrollOfRecharging.class,curItem.getClass());
        }
    }

    // Fixture seeds only. Survey all draws in a fixed range and preserve the full table.
    // Do not install a filter in the casting path or redraw an active room candidate.
    @Test public void oneNativeOutcomeEach() throws Exception {
        HashMap<Class<? extends Scroll>,Float> pool=(HashMap<Class<? extends Scroll>,Float>)table("scrollChances");
        for(int seat=0;seat<2;seat++) try(var g=room()) {
            Hero h=g.hero(seat);
            var spell=new NativeScroll();
            prepare(h,spell);
            var wild=new Recharge();
            prepare(h,wild);
            var bolt=new Ballistica(h.pos,h.pos+1,Ballistica.PROJECTILE);
            int scroll=-1, zap=-1;
            Set<Class<?>> seen=new HashSet<>(), effects=new HashSet<>();
            for(int seed=0;seed<512;seed++) {
                Random.pushGenerator(seed*1000003L);
                try {
                    var draw=Random.chances(pool);
                    seen.add(draw);
                    if (draw==ScrollOfRecharging.class && scroll<0) scroll=seed;
                } finally { Random.popGenerator(); }
                Random.pushGenerator(seed*1000003L);
                try {
                    var draw=CursedWand.randomValidEffect(wild,h,bolt,false);
                    effects.add(draw.getClass());
                    if (draw instanceof CursedWand.SpawnRegrowth && zap<0) zap=seed;
                } finally { Random.popGenerator(); }
            }
            assertEquals(pool.keySet(),seen);
            assertTrue(scroll>=0 && zap>=0);
            float clock=h.cooldown();
            Random.pushGenerator(scroll*1000003L);
            try { spell.cast(h); } finally { Random.popGenerator(); }
            assertEquals(1,spell.quantity());
            assertNotNull(h.buff(Recharging.class));
            assertNull(g.hero(1-seat).buff(Recharging.class));
            assertEquals(clock+1,h.cooldown(),0.001);
            Random.pushGenerator(zap*1000003L);
            try {
                var actual=CursedWand.randomValidEffect(wild,h,bolt,false);
                assertTrue(actual instanceof CursedWand.SpawnRegrowth);
                assertTrue(actual.effect(wild,h,bolt,false));
                wild.afterZap(h);
            } finally { Random.popGenerator(); }
            assertEquals(1,wild.quantity());
            assertEquals(clock+2,h.cooldown(),0.001);
            assertNotNull(h.buff(ArtifactRecharge.class));
            assertNull(g.hero(1-seat).buff(ArtifactRecharge.class));
            System.out.printf("FIXTURE seat=%d pool=%d scroll=%d effect=Recharging validCurses=%d zap=%d effect=SpawnRegrowth%n",
                seat,seen.size(),scroll,effects.size(),zap);
        }
    }
}
