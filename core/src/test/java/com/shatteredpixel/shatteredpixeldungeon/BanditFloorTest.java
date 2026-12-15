package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Blindness;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Cripple;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Poison;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Bandit;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Thief;
import com.shatteredpixel.shatteredpixeldungeon.items.food.Food;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Bundle;
import org.junit.Test;
import static org.junit.Assert.*;

public class BanditFloorTest extends HeadlessDungeon {
    @Test public void stolenUnitAndVictimEffectsSurviveRestAndDormancy() throws Exception {
        for(int seat=0;seat<2;seat++) {
            Bundle hit,away;
            long stolen;
            int actor;
            try(var game=SkeletonInsertTest.room()) {
                var rat=CoopMageTest.encounter(game,seat);
                Actor.remove(rat);
                Dungeon.level.mobs.remove(rat);
                var hero=game.hero(seat);
                // The inherited Thief field is the one used by native theft and serialization.
                Thief mob=new Bandit();
                mob.pos=hero.pos+1;
                GameScene.add(mob,2000);
                actor=mob.id();
                game.observe(seat);
                assertTrue(CoopSession.basicMob(mob));
                assertEquals("Bandit",ProjectionChecks.decodedSeat(game,seat).monsters.get(mob.pos));
                Food original=SewerCrystalMimicTest.pack(game,seat,3);
                mob.attackProc(hero,1);
                assertEquals(2,original.quantity());
                assertEquals(1,mob.item.quantity());
                assertSame(mob.FLEEING,mob.state);
                stolen=game.ownership.identity(mob.item);
                assertNotEquals(stolen,game.ownership.identity(original));
                hit=game.checkpoint();
            }
            try(var game=CoopSession.restore(hit)) {
                for(int s=0;s<2;s++) {
                    assertEquals(s==seat,game.hero(s).buff(Blindness.class)!=null);
                    assertEquals(s==seat,game.hero(s).buff(Cripple.class)!=null);
                    assertEquals(s==seat,game.hero(s).buff(Poison.class)!=null);
                }
                for(int i=0;i<22 && game.hero(seat).buff(Blindness.class)!=null;i++)
                    SewerSpecialActorTest.waitOne(game);
                assertNull(game.hero(seat).buff(Blindness.class));
                SewerDepthTest.gate(game,true);
                assertNull(Actor.findById(actor));
                away=game.checkpoint();
            }
            try(var game=CoopSession.restore(away)) {
                SewerDepthTest.gate(game,false);
                Thief thief=(Bandit)Actor.findById(actor);
                assertEquals(stolen,game.ownership.identity(thief.item));
                assertEquals(game.player(seat),game.ownership.owner(thief.item));
                assertFalse(game.ownership.allowed(thief.item,game.player(1-seat)));
                assertEquals(2,game.hero(seat).belongings.getItem(Food.class).quantity());
                game.checkpoint();
                int cell=thief.pos;
                var prize=thief.item;
                thief.die(game.hero(seat));
                assertNull(thief.item);
                var heap=Dungeon.level.heaps.get(cell);
                assertTrue(heap.items.contains(prize));
                // Native bonus drops can cover the stolen unit. Collect them in heap order.
                int drops=heap.size();
                while (heap.peek()!=prize && drops-->0) {
                    SewerBeeTest.offer(game,seat);
                    int prior=game.hero(seat).pos;
                    game.hero(seat).pos=cell;
                    game.observe(seat);
                    assertTrue(CoopFloorsTest.step(game,CoopSession.Action.PICK_UP,cell,heap.peek()));
                    game.hero(seat).pos=prior;
                }
                assertSame(prize,Dungeon.level.heaps.get(cell).peek());
                assertEquals(stolen,game.ownership.identity(prize));
                // Position the two pickers in turn, without granting the item directly.
                for(int who:new int[]{1-seat,seat}) {
                    SewerBeeTest.offer(game,who);
                    int prior=game.hero(who).pos;
                    game.hero(who).pos=cell;
                    game.observe(who);
                    long turn=game.turn();
                    assertEquals(who==seat,CoopFloorsTest.step(game,CoopSession.Action.PICK_UP,cell,prize));
                    if (who!=seat) {
                        assertEquals(turn,game.turn());
                        assertSame(prize,Dungeon.level.heaps.get(cell).peek());
                        game.hero(who).pos=prior;
                    }
                }
                assertEquals(3,game.hero(seat).belongings.getItem(Food.class).quantity());
                assertFalse(heap.items.contains(prize));
                game.checkpoint();
            }
        }
    }
}
