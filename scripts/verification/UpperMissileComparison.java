package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTransmutation;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Blocking;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.MissileWeapon;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import java.util.*;
import static org.junit.Assert.*;

/** One original changeItem call per independent fixture. Only compare native sets and save identities. */
public final class UpperMissileComparison extends HeadlessDungeon {
    private static void compare(int seat,Generator.Category category,int tier) throws Exception {
        Set<String> expected=new TreeSet<>(),seen=new TreeSet<>();
        for(int i=0;i<category.classes.length;i++)
            if(category.defaultProbs[i]>0) expected.add(category.classes[i].getSimpleName());
        assertEquals(3,expected.size());
        int attempts=0;
        for (;attempts<48 && !seen.equals(expected);attempts++) {
            Bundle state;
            long physical;
            Class<?> type;
            long oldSet,newSet;
            int amount;
            float durability;
            try(var game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
                game.join(22,HeroClass.WARRIOR);
                var hero=game.hero(seat);
                var weapon=(MissileWeapon)category.classes[attempts%category.classes.length].getDeclaredConstructor().newInstance();
                long[] rng=Random.worldState();
                assertNull(ScrollOfTransmutation.changeItem(weapon));
                assertArrayEquals(rng,Random.worldState());
                weapon.identify(false);
                assertTrue(weapon.collect(hero.belongings.backpack));
                game.ownership.claim(weapon,game.player(seat));
                weapon.upgradeForSeat(hero);
                weapon.augment=Weapon.Augment.SPEED;
                weapon.enchantment=new Blocking();
                weapon.damage(13f);
                amount=weapon.quantity();
                durability=weapon.durabilityLeft();
                physical=game.ownership.identity(weapon);
                oldSet=weapon.setID;
                assertTrue(CoopTransmutation.accepts(hero,weapon,false));
                MissileWeapon result;
                Random.pushGenerator(1000+attempts);
                try {result=(MissileWeapon)ScrollOfTransmutation.changeItem(weapon);}
                finally {Random.popGenerator();}
                type=result.getClass();
                assertNotEquals(weapon.getClass(),type);
                assertEquals(weapon.tier,result.tier);
                assertEquals(weapon.trueLevel(),result.trueLevel());
                assertEquals(weapon.cursedKnown,result.cursedKnown);
                assertEquals(weapon.levelKnown,result.levelKnown);
                assertSame(weapon.enchantment,result.enchantment);
                assertEquals(weapon.augment,result.augment);
                assertEquals(durability,result.durabilityLeft(),0.001f);
                assertEquals(amount,result.quantity());
                assertNotEquals(oldSet,result.setID);
                newSet=result.setID;
                assertSame(weapon,weapon.detachAll(hero.belongings.backpack));
                game.ownership.transform(weapon,result);
                assertTrue(result.collect(hero.belongings.backpack));
                assertFalse(game.ownership.allowed(result,game.player(1-seat)));
                assertEquals(physical,game.ownership.identity(result));
                seen.add(type.getSimpleName());
                state=game.checkpoint();
            }
            try(var game=CoopSession.restore(state)) {
                var hero=game.hero(seat);
                var result=hero.belongings.getItem(type.asSubclass(MissileWeapon.class));
                assertEquals(physical,game.ownership.identity(result));
                assertEquals(game.player(seat),game.ownership.owner(result));
                assertEquals(amount,result.quantity());
                assertEquals(durability,result.durabilityLeft(),0.001f);
                assertEquals(newSet,result.setID);
                var own=hero.buff(MissileWeapon.UpgradedSetTracker.class);
                assertEquals(Integer.valueOf(Integer.MAX_VALUE),own.levelThresholds.get(oldSet));
                assertEquals(Integer.valueOf(result.trueLevel()),own.levelThresholds.get(newSet));
                var other=game.hero(1-seat).buff(MissileWeapon.UpgradedSetTracker.class);
                assertTrue(other==null || (!other.levelThresholds.containsKey(oldSet) && !other.levelThresholds.containsKey(newSet)));
                SewerSpecialActorTest.waitOne(game);
                game.checkpoint();
            }
        }
        assertEquals(expected,seen);
        System.out.printf("NATIVE_SET seat=%d tier=%d samples=%d results=%s eligible=true%n",seat,tier,attempts,seen);
    }

    public static void main(String[] args) throws Exception {
        var test=new UpperMissileComparison();
        test.temporary.create();
        test.startBackend();
        try {
            for(int seat=0;seat<2;seat++) for(int tier=2;tier<=5;tier++)
                compare(seat,Generator.Category.valueOf("MIS_T"+tier),tier);
        } finally { test.stopBackend(); test.temporary.delete(); }
    }
}
