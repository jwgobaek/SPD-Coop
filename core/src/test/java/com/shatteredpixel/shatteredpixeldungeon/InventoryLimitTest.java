package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.*;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.*;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.PotionBandolier;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.*;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.*;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTransmutation;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.*;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import org.junit.Test;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.MultiAlchemyTest.pick;
import static org.junit.Assert.*;

public class InventoryLimitTest extends HeadlessDungeon {
    @Test public void oneFreeSpaceGrabsOnlyFirstMissileBeforeLastSpellLeavesBag() throws Exception {
        for(int seat=0;seat<2;seat++) {
            Bundle saved;
            long first,last;
            int cell;
            try(var g=SkeletonInsertTest.room()) {
                cell=RemoteGrabTest.stage(g,seat,"grabcast").cell;
                var h=g.hero(seat);
                var spell=h.belongings.getItem(TelekineticGrab.class);
                spell.quantity(1);
                var bag=h.belongings.backpack;
                while (bag.items.size()<bag.capacity()-1) assertTrue(new Ankh().collect(bag));
                var heap=Dungeon.level.heaps.get(cell);
                assertEquals(2,heap.items.size());
                first=g.ownership.identity(heap.peek());
                last=g.ownership.identity(heap.items.getLast());
                float at=Actor.now()+h.cooldown();
                assertTrue(step(g,GRAB,cell,spell));
                assertEquals(at+1,Actor.now()+h.cooldown(),0.0001f);
                assertEquals(1,heap.items.size());
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                var h=g.hero(seat);
                assertNull(h.belongings.getItem(TelekineticGrab.class));
                var missile=h.belongings.getItem(ThrowingSpear.class);
                assertEquals(first,g.ownership.identity(missile));
                assertEquals(g.player(seat),g.ownership.owner(missile));
                assertEquals(last,g.ownership.identity(Dungeon.level.heaps.get(cell).peek()));
                assertTrue(step(g,WAIT,0,null));
            }
        }
    }

    @Test public void lastRecycleUsesOneNestedUnitAndPreservesStackAndOwner() throws Exception {
        for (int seat=0;seat<2;seat++) for(boolean known:new boolean[]{true,false}) {
            Bundle saved;
            long stack;
            try(var g=SkeletonInsertTest.room()) {
                CoopMageTest.encounter(g,seat);
                var h=g.hero(seat);
                var bag=new PotionBandolier();
                assertTrue(bag.collect(h.belongings.backpack));
                g.ownership.claim(bag,g.player(seat));
                var potion=new PotionOfHealing();
                if (known) potion.identify();
                pick(g,seat,potion.quantity(3));
                assertTrue(bag.contains(potion));
                stack=g.ownership.identity(potion);
                var spell=new Recycle();
                pick(g,seat,spell);
                int target=RoseCompanionTest.index(h,potion);
                long[] rng=Random.worldState();
                assertFalse(step(g,RECYCLE,-1,spell));
                assertArrayEquals(rng,Random.worldState());
                assertTrue(step(g,RECYCLE,target,spell));
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                var h=g.hero(seat);
                assertNull(h.belongings.getItem(Recycle.class));
                var bag=h.belongings.getItem(PotionBandolier.class);
                assertEquals(2,bag.items.size());
                for (var item:bag.items) {
                    assertTrue(item instanceof Potion);
                    assertEquals(g.player(seat),g.ownership.owner(item));
                    if (item instanceof PotionOfHealing) {
                        assertEquals(2,item.quantity());
                        assertEquals(stack,g.ownership.identity(item));
                    } else {
                        assertEquals(1,item.quantity());
                        assertNotEquals(stack,g.ownership.identity(item));
                    }
                }
            }
        }
    }

    @Test public void uniqueArtifactsRefuseExchangeWithoutTouchingDeckOrReading() {
        for(int seat=0;seat<2;seat++) for(boolean worn:new boolean[]{true,false})
            try(var g=CoopSession.open(572,11,HeroClass.ROGUE)) {
                g.join(22,HeroClass.ROGUE);
                CoopMageTest.encounter(g,seat);
                SewerBeeTest.offer(g,seat);
                var h=g.hero(seat);
                var cloak=h.belongings.getItem(CloakOfShadows.class);
                if (!worn) {
                    assertTrue(step(g,UNEQUIP,0,cloak));
                    SewerBeeTest.offer(g,seat);
                }
                var page=new ScrollOfTransmutation();
                pick(g,seat,page.identify());
                assertTrue(step(g,READ_SCROLL,0,page));
                float[] deck=Generator.Category.ARTIFACT.probs.clone();
                long id=g.ownership.identity(cloak);
                var rng=Random.worldState();
                var turn=g.turn();
                assertFalse(step(g,SCROLL_TARGET,0,cloak));
                assertEquals(turn,g.turn());
                assertEquals(id,g.ownership.identity(cloak));
                assertEquals(worn,cloak.isEquipped(h));
                assertSame(page,h.belongings.getItem(ScrollOfTransmutation.class));
                assertArrayEquals(deck,Generator.Category.ARTIFACT.probs,0f);
                assertArrayEquals(rng,Random.worldState());
                assertTrue(step(g,SCROLL_CANCEL,0,null));
                assertSame(page,h.belongings.getItem(ScrollOfTransmutation.class));
                g.checkpoint();
            }
    }
}
