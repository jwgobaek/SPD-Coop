package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.*;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.elixirs.*;
import org.junit.Test;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static org.junit.Assert.*;

public class ImbuedImpactTest extends HeadlessDungeon {
    @Test public void icyTouchOnHit() { impact(false); }
    @Test public void dragonsBloodTrialOnHit() { impact(true); }

    private void impact(boolean fire) {
        for(int seat=0;seat<2;seat++) try(var g=SkeletonInsertTest.room()) {
            var rat=CoopMageTest.encounter(g,seat);
            var user=g.hero(seat);
            rat.pos=user.pos+1;
            if(fire) g.beginElementalTrial();
            var elixir=(fire ? new ElixirOfDragonsBlood() : new ElixirOfIcyTouch()).identify();
            MultiAlchemyTest.pick(g,seat,elixir);
            SewerBeeTest.offer(g,seat);
            assertTrue(step(g,DRINK,0,elixir));
            int hp=rat.HP;
            for(int hit=0;hit<12 && rat.HP==hp;hit++) {
                SewerBeeTest.offer(g,seat);
                assertTrue(step(g,ATTACK,rat.pos,null));
            }
            assertTrue(rat.HP<hp);
            if(!fire) assertNotNull(rat.buff(Chill.class));
            assertNull(g.hero(1-seat).buff(Chill.class));
            assertNull(g.hero(1-seat).buff(Burning.class));
            assertNotNull(g.checkpoint());
        }
    }
}
