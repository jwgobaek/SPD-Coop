package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.*;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.*;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfSharpshooting;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.SpiritBow;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Blocking;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Crossbow;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.darts.*;
import com.watabou.utils.Bundle;
import java.util.List;
import static org.junit.Assert.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;

/** Real hostile targets. Compare the five new tips with and without the owner's class/ring effects. */
public final class DartLoadouts extends HeadlessDungeon {
    private static TippedDart single(CoopSession game,int seat,String name) throws Exception {
        var type=TippedDart.types.get(TippedDartUseTest.seed(name).getClass());
        var tip=(TippedDart)type.getDeclaredConstructor().newInstance();
        tip.quantity(1).identify(false);
        MultiAlchemyTest.pick(game,seat,tip);
        return tip;
    }

    private static void durable(int seat,String name) throws Exception {
        long id;
        float expected;
        int target;
        Bundle save;
        try(var game=CoopSession.open(572,11,HeroClass.HUNTRESS)) {
            game.join(22,HeroClass.HUNTRESS);
            var rat=CoopMageTest.encounter(game,seat);
            target=rat.id();
            var hero=TierGrowthTest.prepare(game,seat,HeroSubClass.WARDEN,Talent.DURABLE_TIPS,3);
            var ring=new RingOfSharpshooting();
            ring.upgrade().identify(false);
            MultiAlchemyTest.pick(game,seat,ring);
            assertTrue(step(game,EQUIP,0,ring));
            var tip=single(game,seat,name);
            id=game.ownership.identity(tip);
            assertEquals(2,RingOfSharpshooting.levelDamageBonus(hero));
            assertEquals(0,RingOfSharpshooting.levelDamageBonus(game.hero(1-seat)));
            float uses=Math.round(4*RingOfSharpshooting.durabilityMultiplier(hero));
            assertTrue(uses>4);
            expected=name.equals("rot") ? 80f : 100f-(100f/uses+.001f);
            hero.STR=20;
            Buff.prolong(hero,Invisibility.class,5f);
            assertTrue(step(game,THROW,rat.pos,tip));
            var shaft=(TippedDart)rat.buff(PinCushion.class).getStuckItems().get(0);
            assertEquals(tip.getClass(),shaft.getClass());
            assertEquals(id,game.ownership.identity(shaft));
            assertEquals(expected,shaft.durabilityLeft(),.01f);
            save=game.checkpoint();
        }
        try(var game=CoopSession.restore(save)) {
            var rat=(Rat)Actor.findById(target);
            var item=(TippedDart)rat.buff(PinCushion.class).getStuckItems().get(0);
            assertEquals(id,game.ownership.identity(item));
            assertEquals(game.player(seat),game.ownership.owner(item));
            assertEquals(expected,item.durabilityLeft(),.01f);
            System.out.println("WARDEN seat="+seat+" name="+name+" id="+id+" remaining="+item.durabilityLeft());
        }
    }

    private static void charged(int seat) throws Exception {
        Bundle save;
        int target;
        try(var game=CoopSession.open(572,11,HeroClass.DUELIST)) {
            game.join(22,HeroClass.DUELIST);
            var rat=CoopMageTest.encounter(game,seat);
            target=rat.id();
            var hero=game.hero(seat);
            hero.STR=20;
            var crossbow=new Crossbow();
            crossbow.identify(false);
            MultiAlchemyTest.pick(game,seat,crossbow);
            assertTrue(step(game,EQUIP,0,crossbow));
            var tips=new java.util.ArrayList<TippedDart>();
            for(String name:List.of("clean","heal","haste","holy")) tips.add(single(game,seat,name));
            var rot=single(game,seat,"rot");
            assertTrue(step(game,WEAPON_ABILITY,hero.pos,crossbow));
            SewerBeeTest.offer(game,seat);
            var shot=hero.buff(Crossbow.ChargedShot.class);
            assertNotNull(shot);
            for(var tip:tips) {
                long turn=game.turn();
                assertFalse(step(game,THROW,rat.pos,tip));
                assertEquals(turn,game.turn());
                assertSame(shot,hero.buff(Crossbow.ChargedShot.class));
                assertEquals(1,tip.quantity());
                assertTrue(hero.belongings.backpack.contains(tip));
            }
            assertTrue(step(game,THROW,rat.pos,rot));
            assertNull(hero.buff(Crossbow.ChargedShot.class));
            assertSame(hero,rat.buff(Corrosion.class).caster());
            assertNull(game.hero(1-seat).buff(Corrosion.class));
            save=game.checkpoint();
        }
        try(var game=CoopSession.restore(save)) {
            var rat=(Rat)Actor.findById(target);
            assertSame(game.hero(seat),rat.buff(Corrosion.class).caster());
            assertNull(game.hero(1-seat).buff(Corrosion.class));
            System.out.println("CROSSBOW seat="+seat+" chargedShot=RotDart rejected=4");
        }
    }

    private static void enchant(int seat,boolean sharing) throws Exception {
        HeroClass role=sharing?HeroClass.HUNTRESS:HeroClass.DUELIST;
        Bundle result=null;
        int target;
        try(var game=CoopSession.open(572,11,role)) {
            game.join(22,role);
            var rat=CoopMageTest.encounter(game,seat);
            rat.HP=rat.HT=5000;
            target=rat.id();
            Hero hero=game.hero(seat);
            hero.STR=20;
            if (sharing) {
                TierGrowthTest.prepare(game,seat,HeroSubClass.SNIPER,Talent.SHARED_ENCHANTMENT,3);
                hero.belongings.getItem(SpiritBow.class).enchant(new Blocking());
            } else {
                var bow=new Crossbow();
                bow.enchant(new Blocking());
                bow.identify(false);
                MultiAlchemyTest.pick(game,seat,bow);
                assertTrue(step(game,EQUIP,0,bow));
            }
            var tip=new AdrenalineDart();
            tip.quantity(100);
            MultiAlchemyTest.pick(game,seat,tip);
            for(int attempt=1;attempt<=100;attempt++) {
                SewerBeeTest.offer(game,seat);
                Buff.prolong(hero,Invisibility.class,5f);
                assertTrue(step(game,THROW,rat.pos,tip));
                assertNotNull(rat.buff(Cripple.class));
                assertNull(game.hero(1-seat).buff(Blocking.BlockBuff.class));
                var shield=hero.buff(Blocking.BlockBuff.class);
                if(shield==null) continue;
                assertTrue(shield.shielding()>0);
                result=game.checkpoint();
                System.out.println("BLOCKING seat="+seat+" sharing="+sharing+" hits="+attempt+" shield="+shield.shielding());
                break;
            }
        }
        assertNotNull("No native shield in sample",result);
        try(var game=CoopSession.restore(result)) {
            assertTrue(game.hero(seat).buff(Blocking.BlockBuff.class).shielding()>0);
            assertNull(game.hero(1-seat).buff(Blocking.BlockBuff.class));
            var rat=(Rat)Actor.findById(target);
            assertNotNull(rat.buff(Cripple.class));
            for(var item:rat.buff(PinCushion.class).getStuckItems())
                assertEquals(game.player(seat),game.ownership.owner(item));
        }
    }

    public static void main(String[] args) throws Exception {
        var test=new DartLoadouts();
        test.temporary.create();
        test.startBackend();
        try {
            for(int seat=0;seat<2;seat++) {
                for(String name:List.of("clean","heal","haste","holy","rot")) durable(seat,name);
                charged(seat);
                enchant(seat,false);
                enchant(seat,true);
            }
        } finally { test.stopBackend(); test.temporary.delete(); }
    }
}
