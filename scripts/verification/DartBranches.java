package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.*;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Skeleton;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfCleansing;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.MissileWeapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.darts.*;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Bundle;
import com.shatteredpixel.shatteredpixeldungeon.plants.*;

import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.THROW;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static org.junit.Assert.*;

/** Native proc comparisons on non-player allies and original misses outside the lobby allow list. */
public final class DartBranches extends HeadlessDungeon {
    private static CoopSession room() {
        var game=CoopSession.open(572,11,HeroClass.DUELIST);
        game.join(22,HeroClass.DUELIST);
        return game;
    }

    private static void support(int seat,String kind,Class<? extends Buff> effect) throws Exception {
        Bundle state;
        int id;
        try(var game=room()) {
            var action=TippedDartUseTest.stage(game,seat,kind);
            var rat=Actor.findChar(action.cell);
            var hero=game.hero(seat);
            id=rat.id();
            var tip=hero.belongings.getItem(TippedDart.class);
            assertFalse(step(game,THROW,game.hero(1-seat).pos,tip));
            Buff.affect(rat,Corruption.class).setCaster(hero.id());
            assertEquals(Char.Alignment.ALLY,rat.alignment);
            if (kind.equals("clean") || kind.equals("heal")) Buff.affect(rat,Poison.class).set(10);
            assertNull(rat.buff(effect));
            assertEquals(0,tip.proc(hero,rat,9));
            assertNotNull(rat.buff(effect));
            assertNull(game.hero(1-seat).buff(effect));
            assertNull(rat.buff(Poison.class));
            assertEquals(2,tip.quantity());
            assertNull(rat.buff(Cripple.class));
            state=game.checkpoint();
        }
        try(var game=CoopSession.restore(state)) {
            var ally=(Char)Actor.findById(id);
            assertEquals(Char.Alignment.ALLY,ally.alignment);
            assertEquals(game.hero(seat).id(),ally.buff(Corruption.class).casterId());
            assertNotNull(ally.buff(effect));
            assertNull(game.hero(1-seat).buff(effect));
            System.out.println("ALLY_PROC seat="+seat+" kind="+kind+" effect="+effect.getSimpleName()+" actor="+id);
        }
    }

    private static void undead(int seat) throws Exception {
        Bundle save;
        int id,hp;
        try(var game=room()) {
            var target=TippedDartUseTest.stage(game,seat,"holy");
            var rat=(com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat)Actor.findChar(target.cell);
            Actor.remove(rat);
            Dungeon.level.mobs.remove(rat);
            var skeleton=new Skeleton();
            skeleton.pos=target.cell;
            skeleton.HP=skeleton.HT=100;
            GameScene.add(skeleton,2000);
            id=skeleton.id();
            var hero=game.hero(seat);
            var dart=hero.belongings.getItem(HolyDart.class);
            assertTrue(Char.hasProp(skeleton,Char.Property.UNDEAD));
            dart.proc(hero,skeleton,0);
            assertNull(skeleton.buff(Bless.class));
            hp=skeleton.HP;
            assertTrue(100-hp>=10 && 100-hp<=20);
            save=game.checkpoint();
        }
        try(var game=CoopSession.restore(save)) {
            assertEquals(hp,((Skeleton)Actor.findById(id)).HP);
            System.out.println("UNDEAD_PROC seat="+seat+" holyDamage="+(100-hp));
        }
    }

    private static void miss(int seat,TippedDart tip) throws Exception {
        var impact=MissileWeapon.class.getDeclaredMethod("resolveCoopImpact",Hero.class,int.class);
        var advance=CoopSession.class.getDeclaredMethod("advance");
        impact.setAccessible(true);
        advance.setAccessible(true);
        int cell;
        long id;
        float durability=tip.durabilityLeft();
        Bundle save;
        try(var game=room()) {
            var rat=CoopMageTest.encounter(game,seat);
            var hero=game.hero(seat);
            var consume=CoopDarts.class.getDeclaredMethod("consume",CoopSession.class,Hero.class,Dart.class,
                    Plant.Seed.class,int.class,int.class,boolean.class);
            consume.setAccessible(true);
            var plain=new Dart();
            plain.quantity(2);
            Plant.Seed seed=tip instanceof IncendiaryDart ? new Firebloom.Seed() : new Fadeleaf.Seed();
            MultiAlchemyTest.pick(game,seat,plain);
            MultiAlchemyTest.pick(game,seat,seed);
            consume.invoke(null,game,hero,plain,seed,2,1,false);
            advance.invoke(game);
            tip=hero.belongings.getItem(tip.getClass());
            assertNotNull(tip);
            SewerBeeTest.offer(game,seat);
            hero.STR=tip.STRReq();
            cell=rat.pos;
            Buff.affect(rat,MonkEnergy.MonkAbility.Focus.FocusBuff.class);
            assertFalse(step(game,THROW,cell,tip));
            impact.invoke(tip,hero,cell);
            advance.invoke(game);
            assertNull(rat.buff(PinCushion.class));
            assertNull(rat.buff(Burning.class));
            assertEquals(cell,rat.pos);
            assertEquals(1,tip.quantity());
            var missed=(TippedDart)Dungeon.level.heaps.get(cell).peek();
            assertEquals(tip.getClass(),missed.getClass());
            assertEquals(durability,missed.durabilityLeft(),0f);
            id=game.ownership.identity(missed);
            assertNotEquals(id,game.ownership.identity(tip));
            save=game.checkpoint();
        }
        try(var game=CoopSession.restore(save)) {
            var item=Dungeon.level.heaps.get(cell).peek();
            assertEquals(id,game.ownership.identity(item));
            assertFalse(game.ownership.allowed(item,game.player(1-seat)));
            assertEquals(game.player(seat),game.ownership.owner(item));
            assertEquals(durability,((TippedDart)item).durabilityLeft(),0f);
            System.out.println("MISS seat="+seat+" effect="+tip.getClass().getSimpleName()+" id="+id+" durability="+durability);
        }
    }

    public static void main(String[] args) throws Exception {
        var test=new DartBranches();
        test.temporary.create();
        test.startBackend();
        try {
            for(int seat=0;seat<2;seat++) {
                support(seat,"heal",Healing.class);
                support(seat,"clean",PotionOfCleansing.Cleanse.class);
                support(seat,"haste",Adrenaline.class);
                support(seat,"holy",Bless.class);
                undead(seat);
                miss(seat,new IncendiaryDart());
                miss(seat,new DisplacingDart());
            }
        } finally { test.stopBackend(); test.temporary.delete(); }
    }
}
