package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.*;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Hunger;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Ooze;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.food.*;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.*;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.brews.*;
import com.watabou.utils.Bundle;
import com.watabou.utils.Reflection;
import org.junit.Test;

import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static org.junit.Assert.*;

public class FieldRationsTest extends HeadlessDungeon {
    @Test public void blizzard() { verify(BlizzardBrew.class,Blizzard.class); }
    @Test public void caustic() { verify(CausticBrew.class,null); }
    @Test public void electricity() { verify(ShockingBrew.class,Electricity.class); }
    @Test public void inferno() { verify(InfernalBrew.class,Inferno.class); }
    @Test public void corrosive() { verify(PotionOfCorrosiveGas.class,CorrosiveGas.class); }
    @Test public void smoke() { verify(PotionOfShroudingFog.class,SmokeScreen.class); }
    @Test public void storm() { verify(PotionOfStormClouds.class,StormCloud.class); }
    @Test public void pastry() { verify(Pasty.class,null); }
    @Test public void raw() { verify(MysteryMeat.class,null); }

    private void verify(Class<? extends Item> type,Class<? extends Blob> effect) {
        for (int seat=0;seat<2;seat++) {
            var action=Food.class.isAssignableFrom(type)?EAT:THROW;
            Bundle before,after;
            long id;
            int cell;
            try (var game=SkeletonInsertTest.room()) {
                int rat=CoopMageTest.encounter(game,seat).pos;
                var user=game.hero(seat);
                game.hero(1-seat).pos=user.pos-4;
                game.observe(1-seat);
                user.buff(Hunger.class).satisfy(-350);
                cell=action==THROW?rat:0;
                SewerBeeTest.offer(game,seat);
                Item thing=Reflection.newInstance(type).identify().quantity(2);
                MultiAlchemyTest.pick(game,seat,thing);
                id=game.ownership.identity(thing);
                if(type!=Pasty.class) {
                    assertFalse(step(game,action,cell,thing));
                    assertEquals(2,thing.quantity());
                    game.beginElementalTrial();
                }
                before=game.checkpoint();
            }
            try(var game=CoopSession.restore(before)) {
                var user=game.hero(seat);
                var unit=user.belongings.getItem(type);
                assertEquals(id,game.ownership.identity(unit));
                assertEquals(game.player(seat),game.ownership.owner(unit));
                long turn=game.turn();
                if(action==THROW) assertFalse(step(game,action,game.hero(1-seat).pos,unit));
                assertEquals(turn,game.turn());
                assertTrue(step(game,action,cell,unit));
                assertEquals(turn+1,game.turn());
                assertEquals(1,unit.quantity());
                after=game.checkpoint();
            }
            try(var game=CoopSession.restore(after)) {
                var user=game.hero(seat);
                assertEquals(id,game.ownership.identity(user.belongings.getItem(type)));
                assertEquals(1,user.belongings.getItem(type).quantity());
                assertNull(game.hero(1-seat).belongings.getItem(type));
                if(action==EAT) assertTrue(user.buff(Hunger.class).hunger()<350);
                else if(effect==null) assertNotNull(Actor.findChar(cell).buff(Ooze.class));
                else assertTrue(Dungeon.level.blobs.get(effect).volume>0);
                assertTrue(step(game,WAIT,0,null));
                game.validateActorGraph();
            }
        }
    }
}
