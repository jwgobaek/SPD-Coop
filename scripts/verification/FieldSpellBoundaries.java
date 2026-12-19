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
        static Object chosen() { return curItem; }
        void cast(Hero h) {
            cast(h,ScrollOfRecharging.class);
        }

        void cast(Hero h,Class<?> expected) {
            curItem=this;
            curUser=h;
            onCast(h);
            assertEquals(expected,curItem.getClass());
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

    // Scan a fixed, independent seed range before each isolated experiment.
    // The chosen cast goes through the native draw, without filtering any candidate.
    private static long sample(java.util.function.Supplier<Class<?>> draw,Class<?> wanted) {
        for (long seed=0;seed<4096;seed++) {
            Random.pushGenerator(seed*1000003L);
            try {
                if (draw.get()==wanted) return seed*1000003L;
            } finally { Random.popGenerator(); }
        }
        throw new AssertionError(wanted);
    }

    @Test public void wildEnergyImmediateEffectsAndCallerCharge() {
        for (int seat=0;seat<2;seat++) for (Class<?> outcome:List.of(CursedWand.SelfOoze.class,
                CursedWand.Alarm.class,CursedWand.MassInvuln.class)) try (var g=room()) {
            Hero h=g.hero(seat), other=g.hero(1-seat);
            var rat=CoopMageTest.encounter(g,seat);
            var wild=new Recharge();
            prepare(h,wild);
            var bolt=new Ballistica(h.pos,rat.pos,Ballistica.PROJECTILE);
            long seed=sample(()->{
                if(h==Dungeon.hero) Random.Float(); // native WondrousResin gate, no resin equipped
                return CursedWand.randomValidEffect(wild,h,bolt,false).getClass();
            },outcome);
            float before=h.cooldown();
            Random.pushGenerator(seed);
            try {
                CursedWand.cursedZap(wild,h,bolt,()->wild.afterZap(h));
            } finally { Random.popGenerator(); }
            assertEquals(before+1,h.cooldown(),0.001);
            assertEquals(1,wild.quantity());
            assertNotNull(h.buff(ArtifactRecharge.class));
            assertNotNull(h.buff(Recharging.class));
            assertNull(other.buff(ArtifactRecharge.class));
            assertNull(other.buff(Recharging.class));
            if (outcome==CursedWand.SelfOoze.class) {
                assertNotNull(h.buff(Ooze.class));
                assertNotNull(other.buff(Ooze.class));
                assertNull(rat.buff(Ooze.class));
            } else if (outcome==CursedWand.Alarm.class) {
                Bundle data=new Bundle();
                rat.storeInBundle(data);
                assertEquals(h.pos,data.getInt("target"));
            } else {
                for (var ch:List.of(h,other,rat)) {
                    assertNotNull(ch.buff(Invulnerability.class));
                    assertNotNull(ch.buff(Bless.class));
                }
            }
            System.out.printf("ISOLATED wild seat=%d seed=%d effect=%s consumed=1 time=1%n",seat,seed,outcome.getSimpleName());
        }
    }

    @Test public void unstableCombatAndActualReader() throws Exception {
        var pool=(HashMap<Class<? extends Scroll>,Float>)table("scrollChances");
        for(int seat=0;seat<2;seat++) for(Class<?> outcome:List.of(ScrollOfTerror.class,
                ScrollOfRetribution.class,ScrollOfLullaby.class,ScrollOfRage.class)) try(var g=room()) {
            Hero h=g.hero(seat), other=g.hero(1-seat);
            var rat=CoopMageTest.encounter(g,seat);
            g.observe(seat);
            h.fieldOfView=new boolean[Dungeon.level.length()];
            Dungeon.level.updateDirectSight(h,h.fieldOfView);
            h.checkVisibleMobs();
            assertEquals(1,h.visibleEnemies());
            var spell=new NativeScroll();
            prepare(h,spell);
            float before=h.cooldown();
            long seed=sample(()->Random.chances(pool),outcome);
            Random.pushGenerator(seed);
            try { spell.cast(h,outcome); } finally { Random.popGenerator(); }
            assertEquals(1,spell.quantity());
            assertEquals(before+1,h.cooldown(),0.001);
            if(outcome==ScrollOfTerror.class) {
                assertEquals(h.id(),rat.buff(Terror.class).object);
                assertNull(other.buff(Terror.class));
            } else if(outcome==ScrollOfRetribution.class) {
                assertTrue(rat.HP<rat.HT);
                assertNotNull(rat.buff(Blindness.class));
                assertNotNull(h.buff(Weakness.class));
                assertNull(other.buff(Weakness.class));
            } else if(outcome==ScrollOfRage.class) {
                assertNotNull(rat.buff(Amok.class));
                assertNull(other.buff(Amok.class));
                assertNull(h.buff(Amok.class));
            } else {
                assertNotNull(rat.buff(Drowsy.class));
                assertNotNull(h.buff(Drowsy.class));
                assertNull(other.buff(Drowsy.class));
            }
            System.out.printf("ISOLATED unstable seat=%d seed=%d effect=%s consumed=1 time=1%n",seat,seed,outcome.getSimpleName());
        }
    }

    // Exercise the native draw and hit without the scene-bound missile animation.
    // This does not authorize environmental or collateral damage in a shared room.
    @Test public void wildImpactWithoutScene() {
        for (int seat=0;seat<2;seat++) for (Class<?> outcome : List.of(CursedWand.BurnAndFreeze.class,
                CursedWand.RandomGas.class, CursedWand.Levitate.class)) try (var g=room()) {
            var h=g.hero(seat);
            var other=g.hero(1-seat);
            var rat=CoopMageTest.encounter(g,seat);
            var wild=new Recharge();
            prepare(h,wild);
            var bolt=new Ballistica(h.pos,rat.pos,Ballistica.PROJECTILE);
            assertEquals(rat.pos,(int)bolt.collisionPos);
            long seed=sample(()->CursedWand.randomValidEffect(wild,h,bolt,false).getClass(),outcome);
            float before=h.cooldown();
            Random.pushGenerator(seed);
            try {
                var actual=CursedWand.randomValidEffect(wild,h,bolt,false);
                assertEquals(outcome,actual.getClass());
                assertTrue(actual.effect(wild,h,bolt,false));
                wild.afterZap(h);
            } finally { Random.popGenerator(); }
            if(outcome==CursedWand.BurnAndFreeze.class) {
                assertTrue(h.buff(Frost.class)!=null && rat.buff(Burning.class)!=null
                        || h.buff(Burning.class)!=null && rat.buff(Frost.class)!=null);
            } else if(outcome==CursedWand.Levitate.class) {
                assertNotNull(rat.buff(Levitation.class));
            } else {
                assertTrue(Dungeon.level.blobs.values().stream().anyMatch(b->
                        b.getClass().getSimpleName().matches("(Confusion|Toxic|Paralytic)Gas") && b.cur[rat.pos]>0));
            }
            assertEquals(1,wild.quantity());
            assertEquals(before+1,h.cooldown(),0.001);
            assertNotNull(h.buff(ArtifactRecharge.class));
            assertNotNull(h.buff(Recharging.class));
            for(var type:List.of(Burning.class,Frost.class,Levitation.class,ArtifactRecharge.class,Recharging.class))
                assertNull(other.buff(type));
            System.out.printf("IMPACT seat=%d seed=%d effect=%s consumed=1 time=1 FX=omitted%n",seat,seed,outcome.getSimpleName());
        }
    }

    // Seed search is only for isolated effect coverage. The actual draw and the
    // built-in eligibility filters still run in the unmodified game.
    private static void impact(Class<?> outcome,int seat) {
        try (var g=room()) {
            var h=g.hero(seat);
            var other=g.hero(1-seat);
            var rat=CoopMageTest.encounter(g,seat);
            rat.HP=rat.HT=100;
            int hp=h.HP,peer=other.HP;
            var wild=new Recharge();
            prepare(h,wild);
            var bolt=new Ballistica(h.pos,rat.pos,Ballistica.PROJECTILE);
            assertEquals(rat.pos,(int)bolt.collisionPos);
            long seed=sample(()->CursedWand.randomValidEffect(wild,h,bolt,false).getClass(),outcome);
            float before=h.cooldown();
            Random.pushGenerator(seed);
            try {
                var actual=CursedWand.randomValidEffect(wild,h,bolt,false);
                assertEquals(outcome,actual.getClass());
                assertTrue(actual.effect(wild,h,bolt,false));
                wild.afterZap(h);
            } finally { Random.popGenerator(); }

            assertEquals(1,wild.quantity());
            assertEquals(before+1,h.cooldown(),0.001);
            assertNotNull(h.buff(ArtifactRecharge.class));
            assertNotNull(h.buff(Recharging.class));
            assertNull(other.buff(ArtifactRecharge.class));
            if (outcome==CursedWand.LightningBolt.class) {
                // Electricity affects both 3x3 areas. The peer gets the native
                // lightning recharge, not the caster-only artifact charge.
                assertNotNull(other.buff(Recharging.class));
                assertNotNull(other.buff(Paralysis.class));
                assertTrue(other.HP<peer);
            } else assertNull(other.buff(Recharging.class));
            if (outcome==CursedWand.Bubbles.class) {
                assertEquals(100,rat.HP);
                assertEquals(hp,h.HP);
            } else if (outcome==CursedWand.HealthTransfer.class) {
                assertTrue(rat.HP<100 ^ h.HP<hp);
            } else if (outcome==CursedWand.RandomAreaEffect.class) {
                assertTrue(Dungeon.level.blobs.values().stream().anyMatch(blob->
                        blob.getClass().getSimpleName().matches("Freezing|Fire|Electricity") && blob.cur[rat.pos]>0));
            } else if (outcome==CursedWand.RandomPlant.class) {
                assertNotNull(Dungeon.level.plants.get(rat.pos));
            } else if (outcome==CursedWand.LightningBolt.class || outcome==CursedWand.Explosion.class) {
                assertTrue(rat.HP<100);
            } else if (outcome==CursedWand.MassInvuln.class) {
                assertNotNull(h.buff(Invulnerability.class));
                assertNotNull(other.buff(Invulnerability.class));
                assertNotNull(rat.buff(Invulnerability.class));
            } else if (outcome==CursedWand.SummonSheep.class) {
                assertTrue(Dungeon.level.mobs.stream().anyMatch(m->m.getClass().getSimpleName().equals("Sheep")));
            } else if (outcome==CursedWand.CurseEquipment.class) {
                assertTrue(h.belongings.weapon.cursed || h.belongings.armor.cursed);
            } else throw new AssertionError(outcome);
            System.out.printf("IMPACT seat=%d seed=%d effect=%s consumed=1 time=1 FX=omitted userLoss=%d peerLoss=%d targetLoss=%d%n",
                    seat,seed,outcome.getSimpleName(),hp-h.HP,peer-other.HP,100-rat.HP);
        }
    }

    private static void scroll(Class<?> expected,int seat) throws Exception {
        var pool=(HashMap<Class<? extends Scroll>,Float>)table("scrollChances");
        try(var g=room()) {
            Hero h=g.hero(seat), other=g.hero(1-seat);
            boolean battle=expected!=ScrollOfMagicMapping.class;
            if (battle) CoopMageTest.encounter(g,seat);
            g.observe(seat);
            h.fieldOfView=new boolean[Dungeon.level.length()];
            Dungeon.level.updateDirectSight(h,h.fieldOfView);
            h.checkVisibleMobs();
            assertEquals(battle,h.visibleEnemies()>0);
            var spell=new NativeScroll();
            prepare(h,spell);
            float before=h.cooldown();
            int pos=h.pos,peer=other.pos;
            var beforePeer=new BitSet();
            for(int i=0;i<Dungeon.level.length();i++) if(g.knowledge(other).mapped(i)) beforePeer.set(i);
            long seed=sample(()->Random.chances(pool),expected);
            Random.pushGenerator(seed);
            try { spell.cast(h,expected); } finally { Random.popGenerator(); }
            assertEquals(1,spell.quantity());
            assertEquals(before+1,h.cooldown(),0.001);
            assertEquals(peer,other.pos);
            if (expected==ScrollOfMirrorImage.class) {
                assertTrue(Dungeon.level.mobs.stream().anyMatch(m->m.getClass().getSimpleName().equals("MirrorImage")));
            } else if (expected==ScrollOfTeleportation.class) assertNotEquals(pos,h.pos);
            else if(expected==ScrollOfMagicMapping.class) {
                int count=0;
                for(int i=0;i<Dungeon.level.length();i++) {
                    assertEquals(beforePeer.get(i),g.knowledge(other).mapped(i));
                    if(g.knowledge(h).mapped(i)) count++;
                }
                assertTrue(count>0);
            } else throw new AssertionError(expected);
            System.out.printf("ISOLATED unstable seat=%d seed=%d effect=%s consumed=1 time=1%n",seat,seed,expected.getSimpleName());
        }
    }
    @Test public void nativeArea() { for(int seat=0;seat<2;seat++) impact(CursedWand.RandomAreaEffect.class,seat); }
    @Test public void nativeBubbles() throws Exception { for(int seat=0;seat<2;seat++) impact(CursedWand.Bubbles.class,seat); }
    @Test public void nativeHealthTransfer() throws Exception { for(int seat=0;seat<2;seat++) impact(CursedWand.HealthTransfer.class,seat); }
    @Test public void nativeRandomPlant() throws Exception { for(int seat=0;seat<2;seat++) impact(CursedWand.RandomPlant.class,seat); }
    @Test public void nativeLightningBolt() throws Exception { for(int seat=0;seat<2;seat++) impact(CursedWand.LightningBolt.class,seat); }
    @Test public void nativeExplosion() throws Exception { for(int seat=0;seat<2;seat++) impact(CursedWand.Explosion.class,seat); }
    @Test public void nativeMassInvuln() throws Exception { for(int seat=0;seat<2;seat++) impact(CursedWand.MassInvuln.class,seat); }
    @Test public void nativeSummonSheep() throws Exception { for(int seat=0;seat<2;seat++) impact(CursedWand.SummonSheep.class,seat); }
    @Test public void nativeCurseEquipment() throws Exception { for(int seat=0;seat<2;seat++) impact(CursedWand.CurseEquipment.class,seat); }
    @Test public void nativeMirrorImage() throws Exception { for(int seat=0;seat<2;seat++) scroll(ScrollOfMirrorImage.class,seat); }
    @Test public void nativeMagicMapping() throws Exception { for(int seat=0;seat<2;seat++) scroll(ScrollOfMagicMapping.class,seat); }
    @Test public void nativeTeleportation() throws Exception { for(int seat=0;seat<2;seat++) scroll(ScrollOfTeleportation.class,seat); }

    // Each invocation gets its own disposable backend. Never replay these choices in a campaign.
    public static void main(String[] args) throws Exception {
        FieldSpellBoundaries harness=new FieldSpellBoundaries();
        harness.temporary.create();
        harness.startBackend();
        try {
            int seat=Integer.parseInt(args[1]);
            if (args[0].startsWith("ScrollOf")) surveySelector(args[0],seat);
            else surveyEffect(args[0],seat);
        } finally {
            harness.stopBackend();
            harness.temporary.delete();
        }
    }

    // Save the isolated graph with its fixture type still present. This is
    // not a claim that the spell is exposed as a transaction on the wire.
    private static void roundTrip(CoopSession g, int seat, String name, Class<? extends Spell> type) throws Exception {
        int hp=g.hero(seat).HP, other=g.hero(1-seat).HP;
        var bytes=new java.io.ByteArrayOutputStream();
        assertTrue(Bundle.write(g.checkpoint(),bytes));
        g.close();
        try(var copy=CoopSession.restore(Bundle.read(new java.io.ByteArrayInputStream(bytes.toByteArray())))) {
            assertEquals(hp,copy.hero(seat).HP);
            assertEquals(other,copy.hero(1-seat).HP);
            boolean morph=name.equals("RandomTransmogrify");
            if (morph) {
                assertNull(copy.hero(seat).belongings.getItem(type));
                var item=Dungeon.level.heaps.get(copy.hero(seat).pos).peek();
                assertTrue(item.cursed && item.cursedKnown);
                assertEquals(0,copy.ownership.owner(item));
                System.out.printf("RESTORED_DROP %s item=%s id=%d%n",name,item.getClass().getSimpleName(),copy.ownership.identity(item));
            } else assertEquals(1,copy.hero(seat).belongings.getItem(type).quantity());
            assertNull(copy.hero(1-seat).belongings.getItem(type));
            if(type==Recharge.class) {
                assertNotNull(copy.hero(seat).buff(ArtifactRecharge.class));
                assertNotNull(copy.hero(seat).buff(Recharging.class));
                if(name.equals("FireBall")) assertTrue(Dungeon.level.mobs.stream().anyMatch(m->m.buff(Burning.class)!=null));
                if(name.equals("SheepPolymorph")) assertTrue(Dungeon.level.mobs.stream().anyMatch(m->m.getClass().getSimpleName().equals("Sheep")));
            }
            if(name.equals("ScrollOfRemoveCurse")) assertFalse(copy.hero(seat).belongings.weapon.cursed);
            if(name.equals("ScrollOfIdentify"))
                assertTrue(copy.hero(seat).belongings.getItem(com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfStrength.class).isIdentified());
            System.out.printf("RESTORED %s seat=%d bytes=%d owner=%d peer=0 hp=%d/%d%n",name,seat,bytes.size(),morph?0:1,hp,other);
        }
    }

    private static void surveySelector(String name,int seat) throws Exception {
        Class<?> expected=Class.forName(Scroll.class.getPackageName()+"."+name);
        var pool=(HashMap<Class<? extends Scroll>,Float>)table("scrollChances");
        var g=room();
        try {
            // These are out-of-band native phase probes. Leave the input
            // offer on the peer before advancing the fixture caster clock.
            if(Boolean.getBoolean("survey.restore") && g.activeSeat()==seat)
                assertTrue(g.act(g.player(seat),g.turn(),CoopSession.Action.WAIT,0,null));
            if(Boolean.getBoolean("survey.restore")) assertNotEquals(seat,g.activeSeat());
            Hero h=g.hero(seat), peer=g.hero(1-seat);
            g.observe(seat);
            h.fieldOfView=new boolean[Dungeon.level.length()];
            Dungeon.level.updateDirectSight(h,h.fieldOfView);
            h.checkVisibleMobs();
            assertEquals(0,h.visibleEnemies());
            var spell=new NativeScroll();
            prepare(h,spell);
            float before=h.cooldown();
            int peerHP=peer.HP;
            long seed=sample(()->Random.chances(pool),expected);
            Random.pushGenerator(seed);
            try { spell.cast(h,expected); } finally { Random.popGenerator(); }
            assertEquals(1,spell.quantity());
            var fld=InventoryScroll.class.getDeclaredField("itemSelector");
            fld.setAccessible(true);
            var selected=(InventoryScroll)NativeScroll.chosen();
            var picker=(com.shatteredpixel.shatteredpixeldungeon.windows.WndBag.ItemSelector)fld.get(selected);
            if(expected==ScrollOfRemoveCurse.class) {
                var weapon=h.belongings.weapon;
                weapon.cursed=true;
                assertTrue(picker.itemSelectable(weapon));
                assertTrue(ScrollOfRemoveCurse.uncurse(h,weapon));
                assertFalse(weapon.cursed);
            } else {
                var target=new com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfStrength();
                assertTrue(target.collect(h.belongings.backpack));
                assertTrue(picker.itemSelectable(target));
                if(expected==ScrollOfIdentify.class) {
                    assertFalse(target.isIdentified());
                    ScrollOfIdentify.IDItem(target);
                    assertTrue(target.isIdentified());
                } else {
                    var result=ScrollOfTransmutation.changeItem(target);
                    assertNotNull(result);
                    assertNotEquals(result.getClass(),target.getClass());
                }
            }
            selected.finishReading(h);
            assertEquals(before+1,h.cooldown(),0.001);
            assertEquals(peerHP,peer.HP);
            System.out.printf("NATIVE_PART %s seat=%d seed=%d cost=1 time=1 selector=eligible FX_and_UI_callback=omitted%n", name,seat,seed);
            if(Boolean.getBoolean("survey.restore")) roundTrip(g,seat,name,NativeScroll.class);
        } finally { if(Dungeon.coop==g) g.close(); }
    }

    private static void surveyEffect(String name,int seat) throws Exception {
        Class<?> outcome=Class.forName(CursedWand.class.getName()+"$"+name);
        var g=room();
        try {
            // These are out-of-band native phase probes. Leave the input
            // offer on the peer before advancing the fixture caster clock.
            if(Boolean.getBoolean("survey.restore") && g.activeSeat()==seat)
                assertTrue(g.act(g.player(seat),g.turn(),CoopSession.Action.WAIT,0,null));
            if(Boolean.getBoolean("survey.restore")) assertNotEquals(seat,g.activeSeat());
            Hero h=g.hero(seat), peer=g.hero(1-seat);
            var rat=CoopMageTest.encounter(g,seat);
            rat.HP=rat.HT=100;
            int hp=h.HP, peerHP=peer.HP, first=h.pos, start=rat.pos, count=Dungeon.level.mobs.size();
            Recharge wild=new Recharge();
            prepare(h,wild);
            var bolt=new Ballistica(h.pos,rat.pos,Ballistica.PROJECTILE);
            assertEquals(rat.pos,(int)bolt.collisionPos);
            if(name.equals("Geyser")) assertFalse(Dungeon.level.water[start]);
            if(!((CursedWand.CursedEffect)outcome.getDeclaredConstructor().newInstance()).valid(wild,h,bolt,false)) {
                System.out.printf("INELIGIBLE %s seat=%d%n",name,seat);
                return;
            }
            long seed=sample(()->CursedWand.randomValidEffect(wild,h,bolt,false).getClass(),outcome);
            float before=h.cooldown();
            Random.pushGenerator(seed);
            try {
                var actual=CursedWand.randomValidEffect(wild,h,bolt,false);
                assertEquals(outcome,actual.getClass());
                System.out.printf("SELECTED %s seat=%d seed=%d%n",name,seat,seed);
                // Match cursedZap's callback. A false result (notably FireBall)
                // does not suppress afterZap. Scene FX are still out of scope.
                boolean status=actual.effect(wild,h,bolt,false);
                System.out.printf("EFFECT %s returned=%s%n",name,status);
                if(name.equals("AbortRetryFail")) assertFalse(status);
                wild.afterZap(h);
            } finally { Random.popGenerator(); }
            assertEquals(1,wild.quantity());
            assertEquals(before+1,h.cooldown(),0.001);
            assertNotNull(h.buff(ArtifactRecharge.class));
            assertNotNull(h.buff(Recharging.class));
            assertNull(peer.buff(ArtifactRecharge.class));
            if(name.equals("LightningBolt")) {
                assertNotNull(peer.buff(Recharging.class));
                assertNotNull(peer.buff(Paralysis.class));
                assertTrue(peer.HP<peerHP);
            } else assertNull(peer.buff(Recharging.class));
            System.out.printf("OBSERVED %s seat=%d userLoss=%d peerLoss=%d targetLoss=%d casterDelta=%d ratDelta=%d countDelta=%d%n",
                    name,seat,hp-h.HP,peerHP-peer.HP,100-rat.HP,h.pos-first,rat.pos-start,Dungeon.level.mobs.size()-count);
            switch(name) {
                case "RandomTransmogrify":
                    // The native transform detaches one before the zap callback detaches another.
                    assertNull(h.belongings.getItem(Recharge.class));
                    var item=Dungeon.level.heaps.get(h.pos).peek();
                    assertTrue(item.cursed && item.cursedKnown);
                    System.out.printf("DROPPED %s item=%s level=%d%n",name,item.getClass().getSimpleName(),item.trueLevel());
                    break;
                case "AbortRetryFail": assertEquals(hp,h.HP); assertEquals(peerHP,peer.HP); break;
                case "HeroShapeShift": assertNotNull(h.buff(HeroDisguise.class)); break;
                case "Petrify": assertNotNull(h.buff(TimeStasis.class)); break;
                case "RandomTeleport": assertTrue(first!=h.pos || start!=rat.pos); break;
                case "InterFloorTeleport": assertNotEquals(first,h.pos); break; // depth one fallback
                case "SpawnGoldenMimic": assertTrue(Dungeon.level.mobs.stream().anyMatch(m->m.getClass().getSimpleName().equals("GoldenMimic"))); break;
                case "SheepPolymorph":
                    assertFalse(Dungeon.level.mobs.contains(rat));
                    assertTrue(Dungeon.level.mobs.stream().anyMatch(m->m.pos==start && m.getClass().getSimpleName().equals("Sheep")));
                    break;
                case "FireBall":
                    assertNotNull(rat.buff(Burning.class));
                    assertTrue(rat.HP<100);
                    break;
                case "ConeOfColors":
                    // No scene cone here. Cover the native single victim fallback.
                    assertTrue(rat.HP<100);
                    assertTrue(rat.buff(Burning.class)!=null || rat.buff(Frost.class)!=null ||
                            rat.buff(Poison.class)!=null || rat.buff(Ooze.class)!=null || rat.buff(Paralysis.class)!=null);
                    break;
                case "SummonMonsters": assertTrue(Dungeon.level.mobs.size()>count); break;
                case "LightningBolt": assertTrue(rat.HP<100); break;
                case "Geyser": assertTrue(Dungeon.level.water[start]); break;
                case "ForestFire":
                    assertTrue(Dungeon.level.blobs.keySet().stream().anyMatch(c->c.getSimpleName().equals("Regrowth")));
                    assertTrue(Dungeon.level.blobs.keySet().stream().anyMatch(c->c.getSimpleName().equals("Fire")));
                    break;
                case "GravityChaos": assertNotNull(h.buff(GravityChaosTracker.class)); break;
                case "SuperNova": assertNotNull(Dungeon.hero.buff(SuperNovaTracker.class)); break;
                case "SinkHole": assertNotNull(Dungeon.hero.buff(com.shatteredpixel.shatteredpixeldungeon.levels.traps.PitfallTrap.DelayedPit.class)); break;
                default: return;
            }
            System.out.printf("NATIVE_PART %s seat=%d seed=%d cost=%d time=1 FX=omitted primaryCaster=%s%n",name,seat,seed,name.equals("RandomTransmogrify")?2:1,h==Dungeon.hero);
            if(Boolean.getBoolean("survey.restore")) roundTrip(g,seat,name,Recharge.class);
        } finally { if(Dungeon.coop==g) g.close(); }
    }
}
