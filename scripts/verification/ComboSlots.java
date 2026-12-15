package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.*;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.MeleeWeapon;
import com.watabou.utils.Bundle;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

/** Isolated Champion fixtures. The ability must require a real primary weapon after swapping. */
public final class ComboSlots extends HeadlessDungeon {
    static void run(String name,int seat) {
        Bundle saved;
        long id;
        int victim;
        try(var game=CoopSession.open(572,11,HeroClass.DUELIST)) {
            game.join(22,HeroClass.DUELIST);
            var enemy=CoopMageTest.encounter(game,seat);
            victim=enemy.id();
            var hero=TierGrowthTest.prepare(game,seat,HeroSubClass.CHAMPION,Talent.TWIN_UPGRADES,0);
            hero.STR=20;
            var spare=WeaponFamilyTest.weapon(name);
            spare.identify(false);
            MultiAlchemyTest.pick(game,seat,spare);
            id=game.ownership.identity(spare);
            assertTrue(step(game,EQUIP_SECOND,0,spare));
            SewerBeeTest.offer(game,seat);
            enemy.pos=hero.pos+1;
            if (name.equals("furyaxe")) hero.HP=(hero.HT-1)/2;
            game.observe(seat);
            var pool=hero.buff(MeleeWeapon.Charger.class);
            int charges=pool.charges,hp=enemy.HP;
            long turn=game.turn();
            assertFalse(step(game,WEAPON_ABILITY,enemy.pos,spare));
            assertEquals(charges,pool.charges);
            assertEquals(turn,game.turn());
            assertEquals(hp,enemy.HP);
            assertTrue(step(game,SWAP_WEAPONS,hero.pos,null));
            assertSame(spare,hero.belongings.weapon);
            saved=game.checkpoint();
        }
        try(var game=CoopSession.restore(saved)) {
            var hero=game.hero(seat);
            SewerBeeTest.offer(game,seat);
            var primary=hero.belongings.weapon;
            assertEquals(id,game.ownership.identity(primary));
            assertEquals(game.player(seat),game.ownership.owner(primary));
            var enemy=(com.shatteredpixel.shatteredpixeldungeon.actors.Char)Actor.findById(victim);
            int hp=enemy.HP;
            var pool=hero.buff(MeleeWeapon.Charger.class);
            int charges=pool.charges;
            assertTrue(step(game,WEAPON_ABILITY,enemy.pos,primary));
            assertTrue(enemy.HP<hp);
            assertEquals(charges-1,pool.charges);
            System.out.printf("SWAPPED seat=%d weapon=%s physical=%d hp=%d->%d charge=%d->%d%n",
                    seat,name,id,hp,enemy.HP,charges,pool.charges);
            game.checkpoint();
        }
    }
    public static void main(String[] args) throws Exception {
        var f=new ComboSlots();
        f.temporary.create();
        f.startBackend();
        try {for(int seat=0;seat<2;seat++) for(String weapon:new String[]{"combogloves","combosai","combogauntlet","furyaxe","runic"}) run(weapon,seat);}
        finally {f.stopBackend();f.temporary.delete();}
    }
}
