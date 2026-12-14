package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTransmutation;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.MissileWeapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.ThrowingKnife;
import org.junit.Test;
import static org.junit.Assert.*;

/** Native conversion before replacement. PhysicalTransmutationTest covers the transaction. */
public class TransmutationOwnerTest extends HeadlessDungeon {
    @Test public void bothOldAndNewSetTrackersBelongToThePhysicalCarrier() {
        for (int seat=0;seat<2;seat++) {
            try (CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
                game.join(22,HeroClass.WARRIOR);
                CoopMageTest.encounter(game,seat);
                var reader=game.hero(seat);
                var peer=game.hero(1-seat);
                ThrowingKnife original=new ThrowingKnife();
                assertNull(ScrollOfTransmutation.changeItem(original));
                MultiAlchemyTest.pick(game,seat,original);
                original.upgradeForSeat(reader);
                long id=game.ownership.identity(original);
                var replacement=(MissileWeapon)ScrollOfTransmutation.changeItem(original);
                assertNotNull(replacement);
                assertNotEquals(original.getClass(),replacement.getClass());
                assertEquals(original.trueLevel(),replacement.trueLevel());
                assertEquals(original.tier,replacement.tier);
                assertEquals(original.durabilityLeft(),replacement.durabilityLeft(),0.001f);
                var own=reader.buff(MissileWeapon.UpgradedSetTracker.class);
                assertEquals(Integer.valueOf(Integer.MAX_VALUE),own.levelThresholds.get(original.setID));
                assertEquals(Integer.valueOf(replacement.trueLevel()),own.levelThresholds.get(replacement.setID));
                var other=peer.buff(MissileWeapon.UpgradedSetTracker.class);
                assertTrue(other==null || (!other.levelThresholds.containsKey(original.setID)
                        && !other.levelThresholds.containsKey(replacement.setID)));
                assertEquals(id,game.ownership.identity(original));
                assertSame(reader,game.carrierOf(original));
                assertNull(game.carrierOf(replacement));
            }
        }
    }
}
