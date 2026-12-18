package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroSubClass;
import com.shatteredpixel.shatteredpixeldungeon.items.TengusMask;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfMagicMissile;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Blocking;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.*;
import com.watabou.utils.Bundle;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;

/** Exercise the real primary-slot gates separately from the staged Champion grant. */
public final class HarvestWeapons extends HeadlessDungeon {
    @Test public void staffIsEquipmentWithAWandButHasNoNativeDuelistOverride() throws Exception {
        assertSame(MeleeWeapon.class, MagesStaff.class.getSuperclass());
        assertFalse(java.util.Arrays.stream(MagesStaff.class.getDeclaredMethods())
                .anyMatch(m -> m.getName().equals("duelistAbility")));
        for(int seat=0;seat<2;seat++) {
            Bundle state;
            long id;
            try(var game=CoopSession.open(572,11,HeroClass.DUELIST)) {
                game.join(22,HeroClass.DUELIST);
                CoopMageTest.encounter(game,seat);
                var weapon=new MagesStaff(new WandOfMagicMissile());
                weapon.identify(false);
                assertTrue(CoopSession.basicWeaponType(weapon));
                assertFalse(CoopSession.supportedWeaponAbility(weapon));
                MultiAlchemyTest.pick(game,seat,weapon);
                id=game.ownership.identity(weapon);
                assertTrue(step(game,EQUIP,0,weapon));
                SewerBeeTest.offer(game,seat);
                assertFalse(step(game,WEAPON_ABILITY,game.hero(seat).pos,weapon));
                state=game.checkpoint();
            }
            try(var game=CoopSession.restore(state)) {
                var weapon=(MagesStaff)game.hero(seat).belongings.weapon;
                assertEquals(game.player(seat),game.ownership.owner(weapon));
                assertEquals(id,game.ownership.identity(weapon));
                assertEquals(WandOfMagicMissile.class,weapon.wandClass());
                assertFalse(step(game,WEAPON_ABILITY,game.hero(seat).pos,weapon));
            }
        }
    }

    @Test public void spinSwapLashAndEnchantmentBoundaries() {
        for(int seat=0;seat<2;seat++) {
            Bundle saved;
            long id;
            try(var game=CoopSession.open(572,11,HeroClass.DUELIST)) {
                game.join(22,HeroClass.DUELIST);
                WeaponFamilyTest.stage(game,seat,"stanceflail");
                var hero=game.hero(seat);
                game.beginMaskTrial(CoopSession.MaskTrial.ROSTER);
                var mask=new TengusMask();
                MultiAlchemyTest.pick(game,seat,mask);
                assertTrue(step(game,USE_MASK,HeroSubClass.CHAMPION.ordinal(),mask));
                SewerBeeTest.offer(game,seat);
                var whip=new Whip();
                whip.identify(false);
                MultiAlchemyTest.pick(game,seat,whip);
                assertTrue(step(game,EQUIP_SECOND,0,whip));
                SewerBeeTest.offer(game,seat);
                id=game.ownership.identity(whip);
                assertFalse(step(game,WEAPON_ABILITY,hero.pos,whip));
                var flail=hero.belongings.weapon;
                assertTrue(flail instanceof Flail);
                assertTrue(step(game,WEAPON_ABILITY,hero.pos,flail));
                SewerBeeTest.offer(game,seat);
                assertNotNull(hero.buff(Flail.SpinAbilityTracker.class));
                assertTrue(step(game,SWAP_WEAPONS,hero.pos,null));
                assertSame(whip,hero.belongings.weapon);
                assertSame(flail,hero.belongings.secondWep);
                saved=game.checkpoint();
            }
            try(var game=CoopSession.restore(saved)) {
                SewerBeeTest.offer(game,seat);
                var hero=game.hero(seat);
                var whip=(Whip)hero.belongings.weapon;
                assertEquals(id,game.ownership.identity(whip));
                assertEquals(game.player(seat),game.ownership.owner(whip));
                var pool=hero.buff(MeleeWeapon.Charger.class);
                int before=pool.charges;
                assertFalse(step(game,WEAPON_ABILITY,hero.pos,hero.belongings.secondWep));
                int peerHp=game.hero(1-seat).HP;
                boolean spin=hero.buff(Flail.SpinAbilityTracker.class)!=null;
                assertTrue(step(game,WEAPON_ABILITY,hero.pos,whip));
                assertEquals(before-1,pool.charges);
                assertEquals(peerHp,game.hero(1-seat).HP);
                SewerBeeTest.offer(game,seat);
                // Only the plain version is approved. Stage an enchantment after
                // the successful input and exercise the refusal without a debit.
                whip.enchant(new Blocking());
                assertFalse(CoopSession.supportedWeaponAbility(whip));
                before=pool.charges;
                assertFalse(step(game,WEAPON_ABILITY,hero.pos,whip));
                assertEquals(before,pool.charges);
                assertNull(game.hero(1-seat).buff(Flail.SpinAbilityTracker.class));
                System.out.printf("SWAP seat=%d spinBeforeLash=%s enchantedDenied=true%n",seat,spin);
            }
        }
    }
}
