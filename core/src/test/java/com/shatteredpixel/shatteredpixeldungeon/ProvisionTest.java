package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Hunger;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.WellFed;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Invisibility;
import com.shatteredpixel.shatteredpixeldungeon.items.food.*;
import com.watabou.utils.Bundle;
import com.watabou.utils.Reflection;
import org.junit.Test;
import static org.junit.Assert.*;

public class ProvisionTest extends HeadlessDungeon {
    @Test public void grilled() { verify(ChargrilledMeat.class); }
    @Test public void stewed() { verify(StewedMeat.class); }
    @Test public void frozen() { verify(FrozenCarpaccio.class); }
    @Test public void phantom() { verify(PhantomMeat.class); }
    @Test public void berry() { verify(Berry.class); }
    @Test public void pie() { verify(MeatPie.class); }

    private void verify(Class<? extends Food> type) {
        for(int seat=0; seat<2; seat++) {
            Bundle before,after;
            long physical;
            try(var game=SkeletonInsertTest.room()) {
                var hero=game.hero(seat);
                CoopMageTest.encounter(game,seat);
                var food=Reflection.newInstance(type);
                food.quantity(2);
                MultiAlchemyTest.pick(game,seat,food);
                physical=game.ownership.identity(food);
                hero.buff(Hunger.class).satisfy(-260);
                hero.HP=hero.HT/2;
                SewerBeeTest.offer(game,1-seat);
                assertFalse(CoopFloorsTest.step(game,CoopSession.Action.EAT,0,food));
                assertEquals(2,food.quantity());
                SewerBeeTest.offer(game,seat);
                before=game.checkpoint();
            }
            try(var game=CoopSession.restore(before)) {
                var hero=game.hero(seat);
                int hp=hero.HP;
                var food=hero.belongings.getItem(type);
                int hunger=hero.buff(Hunger.class).hunger();
                assertEquals(physical,game.ownership.identity(food));
                assertTrue(CoopFloorsTest.step(game,CoopSession.Action.EAT,0,food));
                assertTrue(hero.buff(Hunger.class).hunger()<hunger);
                if(type==PhantomMeat.class) {
                    assertTrue(hero.HP>hp);
                    assertNotNull(hero.buff(Invisibility.class));
                }
                after=game.checkpoint();
            }
            try(var game=CoopSession.restore(after)) {
                var hero=game.hero(seat);
                var remaining=hero.belongings.getItem(type);
                assertEquals(1,remaining.quantity());
                assertEquals(physical,game.ownership.identity(remaining));
                assertEquals(game.player(seat),game.ownership.owner(remaining));
                if(type==MeatPie.class) assertNotNull(hero.buff(WellFed.class));
                assertNull(game.hero(1-seat).buff(WellFed.class));
                SewerBeeTest.offer(game,seat);
                assertTrue(CoopFloorsTest.step(game,CoopSession.Action.EAT,0,remaining));
                assertNull(hero.belongings.getItem(type));
                game.validateActorGraph();
            }
        }
    }
}
