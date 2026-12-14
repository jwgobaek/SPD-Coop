package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfHealing;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfShielding;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.Ring;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfMight;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfRemoveCurse;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTransmutation;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ScrollOfAntiMagic;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.curses.Wayward;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Dagger;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.MeleeWeapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.MissileWeapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.ThrowingKnife;

import static org.junit.Assert.*;

/** Isolated changeItem probe only. No result enters the world or a player's bag. */
public final class TransmutationBoundary extends HeadlessDungeon {
    private static boolean retired(Hero hero, long id) {
        var tracker=hero.buff(MissileWeapon.UpgradedSetTracker.class);
        return tracker!=null && tracker.levelThresholds.getOrDefault(id,0)==Integer.MAX_VALUE;
    }

    private static void examine(int seat) {
        try (CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
            game.join(22,HeroClass.WARRIOR);
            CoopMageTest.encounter(game,seat);
            Hero reader=game.hero(seat);
            Dagger dagger=new Dagger();
            dagger.level(2);
            dagger.cursed=true;
            dagger.levelKnown=false;
            dagger.cursedKnown=true;
            dagger.enchantment=new Wayward();
            dagger.augment=Weapon.Augment.SPEED;
            MultiAlchemyTest.pick(game,seat,dagger);
            long id=game.ownership.identity(dagger);
            var result=(MeleeWeapon)ScrollOfTransmutation.changeItem(dagger);
            assertNotEquals(dagger.getClass(),result.getClass());
            assertEquals(dagger.tier,result.tier);
            assertEquals(dagger.trueLevel(),result.trueLevel());
            assertEquals(dagger.levelKnown,result.levelKnown);
            assertEquals(dagger.cursedKnown,result.cursedKnown);
            assertEquals(dagger.cursed,result.cursed);
            assertSame(dagger.enchantment,result.enchantment);
            assertEquals(dagger.augment,result.augment);
            assertTrue(reader.belongings.contains(dagger));
            assertFalse(reader.belongings.contains(result));
            assertEquals(id,game.ownership.identity(dagger));
            Ring ring=new RingOfMight();
            ring.level(2);
            ring.cursed=true;
            ring.cursedKnown=true;
            Item replacement=ScrollOfTransmutation.changeItem(ring);
            assertNotEquals(ring.getClass(),replacement.getClass());
            assertEquals(ring.level(),replacement.level());
            assertTrue(replacement.cursedKnown && replacement.cursed);
            assertTrue(ScrollOfTransmutation.changeItem(new PotionOfHealing()) instanceof PotionOfShielding);
            assertTrue(ScrollOfTransmutation.changeItem(new ScrollOfRemoveCurse()) instanceof ScrollOfAntiMagic);

            ThrowingKnife knives=new ThrowingKnife();
            MultiAlchemyTest.pick(game,seat,knives);
            assertTrue(reader.belongings.contains(knives));
            assertTrue(knives.isUpgradable());
            assertFalse(retired(reader,knives.setID));
            assertFalse(retired(game.hero(1-seat),knives.setID));
            assertTrue(ScrollOfTransmutation.changeItem(knives) instanceof MissileWeapon);
            boolean own=retired(reader,knives.setID);
            boolean other=retired(game.hero(1-seat),knives.setID);
            assertTrue(own);
            assertFalse(other);
            System.out.printf("ISOLATED seat=%d tier=%d level=%d oldId=%d trackerOwn=%s trackerPeer=%s%n",
                    seat,result.tier,result.trueLevel(),id,own,other);
        }
    }

    public static void main(String[] args) throws Exception {
        var fixture=new TransmutationBoundary();
        fixture.temporary.create();
        fixture.startBackend();
        try {
            examine(0);
            examine(1);
        } finally {
            fixture.stopBackend();
            fixture.temporary.delete();
        }
    }
}
