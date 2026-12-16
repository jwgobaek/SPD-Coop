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
import org.junit.Test;
import static org.junit.Assert.*;

/** Isolated native phases. No room action, scene picker, random zap or cross-floor return. */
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
}
