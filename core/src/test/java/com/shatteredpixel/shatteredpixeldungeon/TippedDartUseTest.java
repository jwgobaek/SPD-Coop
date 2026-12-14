package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.*;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.Ankh;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Crossbow;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.darts.*;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.shatteredpixel.shatteredpixeldungeon.plants.*;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import org.junit.Test;
import java.util.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static org.junit.Assert.*;

public class TippedDartUseTest extends HeadlessDungeon {
    private CoopSession open() {
        var g=CoopSession.open(572,11,HeroClass.DUELIST);
        g.join(22,HeroClass.DUELIST);
        return g;
    }

    static Plant.Seed seed(String feature) {
        if (feature.contains("cold")) return new Icecap.Seed();
        if (feature.contains("stun")) return new Earthroot.Seed();
        if (feature.contains("shock")) return new Stormvine.Seed();
        if (feature.contains("poison")) return new Sorrowmoss.Seed();
        if (feature.contains("blind")) return new Blindweed.Seed();
        throw new IllegalArgumentException(feature);
    }

    static StagedInput stage(CoopSession game,int seat,String feature) {
        Rat rat=CoopMageTest.encounter(game,seat);
        Hero hero=game.hero(seat);
        Dart dart=new Dart();
        dart.quantity(2);
        Plant.Seed seed=seed(feature);
        MultiAlchemyTest.pick(game,seat,dart);
        MultiAlchemyTest.pick(game,seat,seed);
        int index=RoseCompanionTest.index(hero,seed);
        if (feature.contains("craft")) return new StagedInput(game,"TIP_DART",index);
        assertTrue(step(game,TIP_DART,index,dart));
        SewerBeeTest.offer(game,seat);
        hero.STR=hero.belongings.getItem(TippedDart.class).STRReq();
        // Control native hit and miss separately. The original Focus dodge beats surprise.
        Buff.prolong(hero, Invisibility.class, 5f);
        return new StagedInput(game,"THROW",rat.pos);
    }

    static boolean published(CoopSession game,int seat,String feature) {
        var hero=game.hero(seat);
        var tip=hero.belongings.getItem(TippedDart.class);
        if (tip==null || game.ownership.owner(tip)!=game.player(seat) || tip.quantity()!=(feature.contains("craft")?2:1)
                || hero.belongings.getItem(seed(feature).getClass())!=null
                || tip.getClass()!=TippedDart.types.get(seed(feature).getClass())) return false;
        if (feature.contains("craft")) return true;
        var rat=(Rat)Actor.findChar(hero.pos+3);
        // Native Rat DR can absorb all direct damage. An embedded shaft and the specific proc prove a hit.
        if (rat==null || rat.HP>rat.HT || rat.buff(PinCushion.class)==null) return false;
        var shaft=rat.buff(PinCushion.class).getStuckItems().get(0);
        if (shaft.getClass()!=Dart.class || game.ownership.owner(shaft)!=game.player(seat)) return false;
        if (feature.contains("cold")) return rat.buff(Chill.class)!=null;
        if (feature.contains("stun")) return rat.buff(Paralysis.class)!=null;
        if (feature.contains("blind")) return rat.buff(Blindness.class)!=null;
        if (feature.contains("poison")) return rat.buff(Poison.class)!=null;
        return feature.contains("shock") && rat.HT-rat.HP>=5;
    }

    static String signature(CoopSession game,int seat) {
        var hero=game.hero(seat);
        var rat=Actor.findChar(hero.pos+3);
        var darts=hero.belongings.getItem(Dart.class);
        var stuck=rat.buff(PinCushion.class);
        return game.turn()+"/"+hero.id()+"/"+game.ownership.identity(darts)+"/"+darts.quantity()+"/"+
                darts.getClass().getSimpleName()+"/"+rat.id()+"/"+rat.HP+"/"+(stuck==null ? 0 :
                game.ownership.identity(stuck.getStuckItems().get(0)));
    }

    @Test public void fiveNativeRecipesKeepSplitStackAndRecoverableShaftOnBothSeats() throws Exception {
        for(String type:List.of("cold","stun","shock","blind","poison")) for(int seat=0;seat<2;seat++) {
            Bundle save;
            String signature;
            try(var game=open()) {
                var action=stage(game,seat,type);
                Hero hero=game.hero(seat);
                var tip=hero.belongings.getItem(TippedDart.class);
                var id=game.ownership.identity(tip);
                var peer=game.hero(1-seat);
                assertFalse(step(game,THROW,peer.pos,tip));
                assertTrue(step(game,THROW,action.cell,tip));
                var hit=Actor.findChar(action.cell);
                assertTrue(type+" "+seat+" "+hero.pos+" "+(hit==null?"gone":hit.HP+" "+hit.buffs())+" "+tip.quantity()+" "+game.ownership.owner(tip),published(game,seat,type));
                assertEquals(id,game.ownership.identity(tip));
                signature=signature(game,seat);
                save=game.checkpoint();
            }
            try(var game=CoopSession.restore(save)) {
                assertEquals(signature,signature(game,seat));
                assertTrue(published(game,seat,type));
                var hero=game.hero(seat);
                Rat rat=(Rat)Actor.findChar(hero.pos+3);
                var shaft=rat.buff(PinCushion.class).getStuckItems().get(0);
                long id=game.ownership.identity(shaft);
                assertNotEquals(game.ownership.identity(hero.belongings.getItem(TippedDart.class)),id);
                rat.die(hero);
                assertTrue(Dungeon.level.heaps.get(rat.pos).items.contains(shaft));
                assertFalse(game.ownership.allowed(shaft,game.player(1-seat)));
                hero.pos=rat.pos;
                SewerBeeTest.offer(game,seat);
                assertTrue(step(game,PICK_UP,rat.pos,shaft));
                assertEquals(id,game.ownership.identity(shaft));
                assertTrue(hero.belongings.contains(shaft));
                SewerBeeTest.offer(game,seat);
                var view=ProjectionChecks.decodedSeat(game,seat);
                assertEquals(1,view.belongings.stream().filter(i->view.actions(i).contains("THROW") && i.kind.equals("DART") && i.sprite==shaft.image()).count());
            }
        }
    }

    @Test public void oneSeedOrWholeStackNeverUsesPeersSeedOrDuplicatesOddUnits() throws Exception {
        for(int seat=0;seat<2;seat++) for(int count:new int[]{1,2,3,4,5,7}) try(var game=open()) {
            CoopMageTest.encounter(game,seat);
            var hero=game.hero(seat);
            var darts=new Dart().quantity(count);
            var seed=new Icecap.Seed().quantity(3);
            Item hostile=new Firebloom.Seed();
            var other=new Icecap.Seed();
            MultiAlchemyTest.pick(game,1-seat,other);
            MultiAlchemyTest.pick(game,seat,hostile);
            MultiAlchemyTest.pick(game,seat,darts);
            MultiAlchemyTest.pick(game,seat,seed);
            var view=ProjectionChecks.decodedSeat(game,seat);
            assertEquals(1,view.source.rows.keySet().stream().filter(k->k.startsWith("tipseed")).count());
            assertTrue(view.belongings.stream().anyMatch(i->view.actions(i).contains("TIP_DART")));
            int index=RoseCompanionTest.index(hero,seed);
            var rng=Random.worldState();
            assertFalse(step(game,TIP_DART,index,other));
            assertFalse(step(game,TIP_DART,RoseCompanionTest.index(hero,hostile),darts));
            assertFalse(step(game,TIP_DART,0,darts));
            if(count<=2) assertFalse(step(game,TIP_ALL,index,darts));
            assertArrayEquals(rng,Random.worldState());
            int energy=Dungeon.energy;
            assertTrue(step(game,count>2?TIP_ALL:TIP_DART,index,darts));
            assertEquals(energy,Dungeon.energy);
            assertEquals(Math.min(6,count),hero.belongings.getItem(ChillingDart.class).quantity());
            assertEquals(Math.max(0,count-6),hero.belongings.contains(darts)?darts.quantity():0);
            assertEquals(Math.max(0,3-(count+1)/2),hero.belongings.contains(seed)?seed.quantity():0);
            assertTrue(game.hero(1-seat).belongings.contains(other));
            assertEquals(1,other.quantity());
        }
    }

    @Test public void focusedEnemyDodgesWithoutTriggeringEffectOrWearingTheRecoveredTip() {
        for(int seat=0;seat<2;seat++) try(var game=open()) {
            var input=stage(game,seat,"cold");
            Hero hero=game.hero(seat);
            var rat=(Rat)Actor.findChar(input.cell);
            Buff.affect(rat,MonkEnergy.MonkAbility.Focus.FocusBuff.class);
            var tip=hero.belongings.getItem(ChillingDart.class);
            long id=game.ownership.identity(tip);
            float durability=tip.durabilityLeft();
            assertTrue(step(game,THROW,rat.pos,tip));
            assertEquals(rat.HT, rat.HP);
            assertNull(rat.buff(Chill.class));
            assertNull(rat.buff(PinCushion.class));
            assertEquals(1,tip.quantity());
            var missed=(ChillingDart)Dungeon.level.heaps.get(rat.pos).peek();
            assertEquals(1,missed.quantity());
            assertEquals(durability,missed.durabilityLeft(),0f);
            assertEquals(game.player(seat),game.ownership.owner(missed));
            assertNotEquals(id,game.ownership.identity(missed));
        }
    }

    @Test public void chargedShotKeepsTipAndAppliesNativeChillOnlyToEnemies() {
        for(int seat=0;seat<2;seat++) try(var game=open()) {
            Rat rat=CoopMageTest.encounter(game,seat);
            var hero=game.hero(seat);
            hero.STR=20;
            var bow=new Crossbow();
            bow.identify(false);
            MultiAlchemyTest.pick(game,seat,bow);
            assertTrue(step(game,EQUIP,0,bow));
            var tip=new ChillingDart().quantity(1);
            MultiAlchemyTest.pick(game,seat,tip);
            var neighbor=new Rat();
            neighbor.pos=rat.pos+Dungeon.level.width();
            GameScene.add(neighbor,2000);
            assertTrue(step(game,WEAPON_ABILITY,hero.pos,bow));
            SewerBeeTest.offer(game,seat);
            assertNotNull(hero.buff(Crossbow.ChargedShot.class));
            Buff.prolong(hero, Invisibility.class, 5f);
            assertTrue(step(game,THROW,rat.pos,tip));
            assertNotNull(rat.buff(Chill.class));
            assertNotNull(neighbor.buff(Chill.class));
            assertNull(hero.buff(Crossbow.ChargedShot.class));
            assertNull(hero.buff(Chill.class));
            assertNull(game.hero(1-seat).buff(Chill.class));
            var stuck=rat.buff(PinCushion.class).getStuckItems().get(0);
            assertTrue(stuck instanceof ChillingDart);
            assertEquals(game.ownership.identity(tip),game.ownership.identity(stuck));
            assertTrue(((Dart)stuck).durabilityLeft()>0);
            assertTrue(((Dart)stuck).durabilityLeft()<100);
        }
    }

    @Test public void splitAtCapacityReturnsOnlyTheWearersTippedDartsToFloor() {
        for(int seat=0;seat<2;seat++) try(var game=open()) {
            CoopMageTest.encounter(game,seat);
            var hero=game.hero(seat);
            var darts=new Dart().quantity(4);
            var seed=new Stormvine.Seed().quantity(2);
            MultiAlchemyTest.pick(game,seat,darts);
            MultiAlchemyTest.pick(game,seat,seed);
            while(new Ankh().collect(hero.belongings.backpack)) {}
            assertTrue(step(game,TIP_DART,RoseCompanionTest.index(hero,seed),darts));
            var result=Dungeon.level.heaps.get(hero.pos).peek();
            assertTrue(result instanceof ShockingDart);
            assertEquals(game.player(seat),game.ownership.owner(result));
            assertEquals(2,result.quantity());
            assertEquals(2,darts.quantity());
            assertEquals(1,seed.quantity());
        }
    }
}
