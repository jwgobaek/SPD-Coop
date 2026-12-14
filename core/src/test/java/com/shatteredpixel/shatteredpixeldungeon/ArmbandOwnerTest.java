package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.EnhancedRings;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroSubClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.MasterThievesArmband;
import com.shatteredpixel.shatteredpixeldungeon.items.food.SmallRation;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Blindness;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Cripple;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Swarm;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfHealing;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.watabou.utils.Bundle;
import com.watabou.utils.Callback;
import com.watabou.utils.Random;
import org.junit.Test;

import static org.junit.Assert.*;

/** Isolated original success callback. This does not enable a shared shop action. */
public class ArmbandOwnerTest extends HeadlessDungeon {
    private static int charges(MasterThievesArmband band) {
        Bundle state=new Bundle();
        band.storeInBundle(state);
        return state.getInt("charge");
    }

    @Test public void shopProcAndPaymentBelongToTheWearer() {
        for (int seat=0;seat<2;seat++) {
            Bundle saved;
            long id;
            int recharge;
            try (var game=CoopSession.open(572,11,HeroClass.ROGUE)) {
                game.join(22,HeroClass.ROGUE);
                var owner=TierGrowthTest.prepare(game,seat,HeroSubClass.ASSASSIN,Talent.ENHANCED_RINGS,2);
                var band=new MasterThievesArmband();
                owner.belongings.misc=band;
                game.ownership.claim(band,game.player(seat));
                id=game.ownership.identity(band);
                band.activate(owner);
                band.charge(owner,35);
                var proc=owner.buff(MasterThievesArmband.Thievery.class);
                recharge=proc.id();
                assertSame(owner,proc.target);
                assertNull(owner.buff(EnhancedRings.class));
                assertTrue(proc.steal(new SmallRation()));
                assertEquals(2,charges(band));
                assertNotNull("wearer "+seat,owner.buff(EnhancedRings.class));
                assertNull(game.hero(1-seat).buff(EnhancedRings.class));
                saved=game.checkpoint();
            }
            try (var game=CoopSession.restore(saved)) {
                var owner=game.hero(seat);
                var band=owner.belongings.getItem(MasterThievesArmband.class);
                assertEquals(id,game.ownership.identity(band));
                assertEquals(2,charges(band));
                assertEquals(recharge,owner.buff(MasterThievesArmband.Thievery.class).id());
                assertSame(owner,owner.buff(MasterThievesArmband.Thievery.class).target);
                assertNotNull(owner.buff(EnhancedRings.class));
                assertNull(game.hero(1-seat).buff(EnhancedRings.class));
            }
        }
    }

    @Test public void enemyStealUsesWearersLevelAndRecordsOnlyOneRealDrop() {
        for (int seat=0; seat<2; seat++) for (int mode=0; mode<3; mode++) {
            Bundle saved;
            int swarmId;
            int originalDrops;
            boolean success=mode==0;
            try (var game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
                game.join(22,HeroClass.WARRIOR);
                CoopMageTest.encounter(game,seat);
                var hero=game.hero(seat);
                var band=new MasterThievesArmband();
                hero.belongings.artifact=band;
                game.ownership.claim(band,game.player(seat));
                band.activate(hero);
                band.charge(hero,35);
                Swarm swarm=new Swarm();
                swarm.pos=hero.pos+1;
                GameScene.add(swarm,2000);
                swarmId=swarm.id();
                hero.lvl=mode==2?swarm.maxLvl+3:swarm.maxLvl;
                game.hero(1-seat).lvl=mode==2?1:swarm.maxLvl+3;
                game.observe(seat);
                originalDrops=Dungeon.LimitedDrops.SWARM_HP.count;
                assertNull(hero.belongings.getItem(PotionOfHealing.class));
                // Complete the original targeter's animation synchronously, without GL.
                var sprite=hero.sprite;
                hero.sprite=new CharSprite() {
                    @Override public void attack(int cell, Callback finished) { finished.call(); }
                };
                try {
                    band.targeter.onSelect(game.hero(1-seat).pos);
                    assertEquals(3,charges(band));
                    Random.pushGenerator(mode==1 ? 0 : 11);
                    try { band.targeter.onSelect(swarm.pos); }
                    finally { Random.popGenerator(); }
                    assertEquals(2,charges(band));
                    assertNotNull(swarm.buff(Blindness.class));
                    assertNotNull(swarm.buff(Cripple.class));
                    if(mode<2) {
                        assertEquals(success,swarm.buff(MasterThievesArmband.StolenTracker.class).itemWasStolen());
                        band.targeter.onSelect(swarm.pos);
                        assertEquals(1,charges(band));
                    } else assertNull(swarm.buff(MasterThievesArmband.StolenTracker.class));
                } finally { hero.sprite=sprite; }
                assertEquals(originalDrops+(success?1:0),Dungeon.LimitedDrops.SWARM_HP.count);
                saved=game.checkpoint();
            }
            try (var game=CoopSession.restore(saved)) {
                Swarm swarm=(Swarm)Actor.findById(swarmId);
                assertNotNull(swarm.buff(Blindness.class));
                assertNotNull(swarm.buff(Cripple.class));
                var band=game.hero(seat).belongings.getItem(MasterThievesArmband.class);
                assertEquals(mode==2 ? 2 : 1,charges(band));
                assertEquals(mode==2 ? 0 : 1,band.level());
                assertEquals(originalDrops+(success?1:0),Dungeon.LimitedDrops.SWARM_HP.count);
                var potion=game.hero(seat).belongings.getItem(PotionOfHealing.class);
                assertEquals(success,potion!=null);
                assertNull(game.hero(1-seat).belongings.getItem(PotionOfHealing.class));
                if (mode==1) assertFalse(swarm.buff(MasterThievesArmband.StolenTracker.class).itemWasStolen());
                if(success) {
                    assertTrue(swarm.buff(MasterThievesArmband.StolenTracker.class).itemWasStolen());
                    assertEquals(1,potion.quantity());
                    assertEquals(game.player(seat),game.ownership.owner(potion));
                }
            }
        }
    }
}
