package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.*;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Frost;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.SandalsOfNature;
import com.shatteredpixel.shatteredpixeldungeon.plants.*;
import java.lang.reflect.Method;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

/** Exercise the native activation in an isolated room after confirming the public command is closed. */
public class RestrictedSandalEffects extends HeadlessDungeon {
    private static void verify(int seat, Plant.Seed seed, int cost) throws Exception {
        try (CoopSession room=CoopSession.open(572,11,HeroClass.WARRIOR)) {
            room.join(22,HeroClass.WARRIOR);
            var enemy=CoopMageTest.encounter(room,seat);
            Hero owner=room.hero(seat);
            SandalsOfNature shoes=new SandalsOfNature();
            MultiAlchemyTest.pick(room,seat,shoes);
            assertTrue(CoopFloorsTest.step(room,EQUIP,0,shoes));
            MultiAlchemyTest.pick(room,seat,seed);
            assertTrue(CoopFloorsTest.step(room,FEED_SEED,RoseCompanionTest.index(owner,seed),shoes));
            assertFalse(owner.belongings.contains(seed));
            shoes.charge(owner,100);
            SewerBeeTest.offer(room,seat);
            int charge=shoes.charges();
            boolean time=seed instanceof Swiftthistle.Seed;
            Char target=time ? owner : enemy;
            assertFalse(CoopFloorsTest.step(room,ROOT_AIM,target.pos,shoes));
            if (time) {
                assertTrue(CoopFloorsTest.step(room,ROOT_SELF,owner.pos,shoes));
                assertNotNull(owner.buff(Swiftthistle.TimeBubble.class));
                assertNull(room.hero(1-seat).buff(Swiftthistle.TimeBubble.class));
                assertEquals(charge-cost,shoes.charges());
                System.out.println("PUBLIC_SELF Swiftthistle seat="+seat+" cost="+cost);
                return;
            }
            assertFalse(CoopFloorsTest.step(room,ROOT_SELF,owner.pos,shoes));
            assertEquals(charge,shoes.charges());
            Method activate=SandalsOfNature.class.getDeclaredMethod("activatePlant",Hero.class,int.class);
            activate.setAccessible(true);
            activate.invoke(shoes,owner,target.pos);
            if (seed instanceof Icecap.Seed) assertNotNull(target.buff(Frost.class));
            else assertTrue(Blob.volumeAt(target.pos,seed instanceof Rotberry.Seed ? ToxicGas.class : Fire.class)>0);
            assertEquals(charge-cost,shoes.charges());
            System.out.println("NATIVE_ONLY "+seed.getClass().getEnclosingClass().getSimpleName()+" seat="+seat+" cost="+cost+" owner="+owner.id());
        }
    }
    public static void main(String[] args) throws Exception {
        RestrictedSandalEffects fixture=new RestrictedSandalEffects();
        fixture.temporary.create(); fixture.startBackend();
        try {
            for (int seat=0;seat<2;seat++) {
                verify(seat,new Rotberry.Seed(),8);
                verify(seat,new Firebloom.Seed(),20);
                verify(seat,new Icecap.Seed(),20);
                verify(seat,new Swiftthistle.Seed(),20);
            }
        } finally {fixture.stopBackend();fixture.temporary.delete();}
    }
}
