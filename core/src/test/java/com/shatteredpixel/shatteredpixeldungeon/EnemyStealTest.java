package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.*;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Albino;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Swarm;
import com.shatteredpixel.shatteredpixeldungeon.items.Ankh;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.MasterThievesArmband;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.MasterThievesArmband.*;
import com.shatteredpixel.shatteredpixeldungeon.items.food.MysteryMeat;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfHealing;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;

public class EnemyStealTest extends HeadlessDungeon {
    static MasterThievesArmband equip(CoopSession game,int seat) {
        MasterThievesArmband band=new MasterThievesArmband();
        MultiAlchemyTest.pick(game,seat,band);
        assertTrue(step(game,EQUIP,0,band));
        SewerBeeTest.offer(game,seat);
        band.charge(game.hero(seat),35);
        return band;
    }

    static StagedInput stage(CoopSession game,int seat,boolean full) {
        CoopMageTest.encounter(game,seat);
        Hero hero=game.hero(seat);
        equip(game,seat);
        if(full) while(new Ankh().collect(hero.belongings.backpack)) {}
        Albino target=new Albino();
        target.pos=hero.pos+1;
        GameScene.add(target,2000);
        game.observe(seat);
        return new StagedInput(game,"STEAL",target.pos);
    }

    static Item loot(Hero hero) {
        Item meat=hero.belongings.getItem(MysteryMeat.class);
        if (meat!=null) return meat;
        var heap=Dungeon.level.heaps.get(hero.pos);
        return heap==null ? null : heap.peek();
    }

    static boolean published(CoopSession game,int seat,boolean full) {
        Hero hero=game.hero(seat);
        var band=hero.belongings.getItem(MasterThievesArmband.class);
        var mob=Actor.findChar(hero.pos+1);
        Item meat=loot(hero);
        return band.charges()==2 && game.ownership.owner(band)==game.player(seat)
                && mob instanceof Albino && mob.buff(Blindness.class)!=null && mob.buff(Cripple.class)!=null
                && mob.buff(StolenTracker.class)!=null && mob.buff(StolenTracker.class).itemWasStolen()
                && meat instanceof MysteryMeat && meat.quantity()==1 && game.ownership.owner(meat)==game.player(seat)
                && game.ownership.identity(meat)>0 && hero.belongings.backpack.contains(meat)!=full
                && game.hero(1-seat).belongings.getItem(MysteryMeat.class)==null;
    }

    static String signature(CoopSession game,int seat) {
        Hero hero=game.hero(seat);
        var band=hero.belongings.getItem(MasterThievesArmband.class);
        Bundle state=new Bundle();
        band.storeInBundle(state);
        Item reward=loot(hero);
        return game.turn()+"/"+hero.id()+"/"+game.ownership.identity(band)+"/"+band.charges()+"/"+
                state.getInt("exp")+"/"+hero.buff(Thievery.class).id()+"/"+(reward==null?0:game.ownership.identity(reward));
    }

    private CoopSession open() {
        var game=CoopSession.open(572,11,HeroClass.WARRIOR);
        game.join(22,HeroClass.WARRIOR);
        return game;
    }

    @Test public void nativeRewardIsUniqueAcrossSeatsSaveAndKill() throws Exception {
        for(int seat=0;seat<2;seat++) {
            Bundle save;
            long id;
            try(var game=open()) {
                CoopMageTest.encounter(game,seat);
                var peer=equip(game,1-seat);
                var band=equip(game,seat);
                Hero hero=game.hero(seat);
                Albino rat=new Albino();
                rat.pos=hero.pos+1;
                GameScene.add(rat,2000);
                game.observe(seat);
                var view=ProjectionChecks.decodedSeat(game,seat);
                assertTrue(view.belongings.stream().anyMatch(i->i.kind.equals("ARMBAND") && i.charges==3 && view.actions(i).contains("STEAL")));
                assertFalse(step(game,STEAL,rat.pos,peer));
                assertTrue(step(game,STEAL,rat.pos,band));
                assertTrue(published(game,seat,false));
                assertEquals(3,peer.charges());
                id=game.ownership.identity(loot(hero));
                save=game.checkpoint();
            }
            try(var game=CoopSession.restore(save)) {
                assertTrue(published(game,seat,false));
                var hero=game.hero(seat);
                assertEquals(id,game.ownership.identity(loot(hero)));
                SewerBeeTest.offer(game,1-seat);
                var band=game.hero(1-seat).belongings.getItem(MasterThievesArmband.class);
                assertTrue(step(game,STEAL,hero.pos+1,band));
                assertEquals(2,band.charges());
                assertNull(game.hero(1-seat).belongings.getItem(MysteryMeat.class));
                var enemy=(Albino)Actor.findChar(hero.pos+1);
                enemy.damage(999,hero);
                assertFalse(enemy.isAlive());
                var heap=Dungeon.level.heaps.get(hero.pos+1);
                assertTrue(heap==null || heap.items.stream().noneMatch(i->i instanceof MysteryMeat));
                assertEquals(1,loot(hero).quantity());
            }
        }
    }

    @Test public void fullPackPreservesWearersFloorRewardAndRechargeIdentity() {
        for(int seat=0;seat<2;seat++) {
            Bundle save;
            String signature;
            try(var game=open()) {
                var input=stage(game,seat,true);
                var hero=game.hero(seat);
                assertTrue(step(game,STEAL,input.cell,hero.belongings.getItem(MasterThievesArmband.class)));
                assertTrue(published(game,seat,true));
                signature=signature(game,seat);
                save=game.checkpoint();
            }
            try(var game=CoopSession.restore(save)) {
                assertTrue(published(game,seat,true));
                assertEquals(signature,signature(game,seat));
                var hero=game.hero(seat);
                var meat=loot(hero);
                assertFalse(game.ownership.allowed(meat,game.player(1-seat)));
                hero.belongings.getItem(Ankh.class).detachAll(hero.belongings.backpack);
                SewerBeeTest.offer(game,seat);
                assertTrue(step(game,PICK_UP,hero.pos,meat));
                assertSame(meat,loot(hero));
            }
        }
    }

    @Test public void hostileTargetAndWearerAreCheckedBeforeRandomnessOrCost() {
        for(int seat=0;seat<2;seat++) try(var game=open()) {
            var input=stage(game,seat,false);
            Hero hero=game.hero(seat);
            var band=hero.belongings.getItem(MasterThievesArmband.class);
            var target=Actor.findChar(input.cell);
            long[] random=Random.worldState();
            long turn=game.turn();
            for(int cell:new int[]{hero.pos,game.hero(1-seat).pos,hero.pos+3,hero.pos-1,-1,Integer.MAX_VALUE})
                assertFalse(step(game,STEAL,cell,band));
            target.invisible++;
            assertFalse(step(game,STEAL,target.pos,band));
            target.invisible--;
            band.cursed=true;
            assertFalse(step(game,STEAL,target.pos,band));
            band.cursed=false;
            Buff.affect(hero,MagicImmune.class,5);
            assertFalse(step(game,STEAL,target.pos,band));
            assertEquals(3,band.charges());
            assertEquals(turn,game.turn());
            assertArrayEquals(random,Random.worldState());
            assertNull(target.buff(StolenTracker.class));
            Buff.detach(hero,MagicImmune.class);
            assertTrue(step(game,UNEQUIP,0,band));
            SewerBeeTest.offer(game,seat);
            assertFalse(step(game,STEAL,target.pos,band));
        }
    }

    @Test public void swarmConsumesOneActionAtNativeOddsAndTracksBothOutcomes() {
        for(int seat=0;seat<2;seat++) for(int mode=0;mode<3;mode++) try(var game=open()) {
            CoopMageTest.encounter(game,seat);
            var band=equip(game,seat);
            Hero hero=game.hero(seat);
            Swarm swarm=new Swarm();
            swarm.pos=hero.pos+1;
            GameScene.add(swarm,2000);
            hero.lvl=mode==2 ? swarm.maxLvl+3 : swarm.maxLvl;
            game.hero(1-seat).lvl=mode==2 ? 1 : swarm.maxLvl+3;
            game.observe(seat);
            int before=Dungeon.LimitedDrops.SWARM_HP.count;
            Random.pushGenerator(mode==1?0:11);
            try {assertTrue(step(game,STEAL,swarm.pos,band));}
            finally {Random.popGenerator();}
            assertEquals(2,band.charges());
            assertNotNull(swarm.buff(Blindness.class));
            assertEquals(before+(mode==0?1:0),Dungeon.LimitedDrops.SWARM_HP.count);
            assertEquals(mode==0,hero.belongings.getItem(PotionOfHealing.class)!=null);
            if(mode==2) assertNull(swarm.buff(StolenTracker.class));
            else assertEquals(mode==0,swarm.buff(StolenTracker.class).itemWasStolen());
        }
    }
}
