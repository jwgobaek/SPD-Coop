package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Blob;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Freezing;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Frost;
import com.shatteredpixel.shatteredpixeldungeon.items.bombs.Bomb;
import com.shatteredpixel.shatteredpixeldungeon.items.food.MysteryMeat;
import com.shatteredpixel.shatteredpixeldungeon.items.food.FrozenCarpaccio;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfHealing;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfCleansing;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Bundle;
import org.junit.Test;
import static org.junit.Assert.*;

public class FrostMixtureTest extends HeadlessDungeon {
    @Test public void unsupportedSecondCellDoesNotAdvanceTheTickOrChillTheFirst() {
        try(var game=SkeletonInsertTest.room()) {
            int cell=CoopMageTest.encounter(game,0).pos;
            var meat=new MysteryMeat();
            var heap=Dungeon.level.drop(meat,cell-1);
            Dungeon.level.drop(new PotionOfCleansing(),cell);
            GameScene.add(Blob.seed(cell-1,3,Freezing.class));
            var ice=Blob.seed(cell,2,Freezing.class);
            int before=ice.volume;
            float time=ice.cooldown();
            try { ice.act(); fail("Unsafe mixed tick"); }
            catch(IllegalStateException expected) { assertEquals("Unsupported frozen heap",expected.getMessage()); }
            assertTrue(heap.items.contains(meat));
            assertEquals(before,ice.volume);
            assertEquals(time,ice.cooldown(),0);
            try { Freezing.affect(cell); fail("Unsafe direct freeze"); }
            catch(IllegalStateException expected) { assertEquals("Unsupported frozen heap",expected.getMessage()); }
            assertNull(Actor.findChar(cell).buff(Frost.class));
        }
    }

    @Test public void mixedHeapKeepsPeerOwnershipAndSnuffsLiveFuseAfterFoodAndPotion() {
        for (int seat=0;seat<2;seat++) {
            int cell,fuse;
            long meatId;
            Bundle before,after;
            try(var game=SkeletonInsertTest.room()) {
                game.beginFuseTrial();
                CoopMageTest.encounter(game,seat);
                cell=game.hero(seat).pos+1;
                Bomb lit=new Bomb();
                lit.landInTrial(game.hero(seat),cell);
                fuse=lit.fuse.id();
                var meat=new MysteryMeat().quantity(2);
                game.ownership.claim(meat,game.player(1-seat));
                meatId=game.ownership.identity(meat);
                Dungeon.level.drop(meat,cell);
                Dungeon.level.drop(new PotionOfHealing(),cell);
                GameScene.add(Blob.seed(cell,3,Freezing.class));
                before=game.checkpoint();
            }
            try(var game=CoopSession.restore(before)) {
                var ice=Dungeon.level.blobs.get(Freezing.class);
                assertNotNull(Actor.findById(fuse));
                ice.act();
                assertNull(Actor.findById(fuse));
                Freezing.freeze(cell);
                after=game.checkpoint();
            }
            try(var game=CoopSession.restore(after)) {
                var heap=Dungeon.level.heaps.get(cell);
                assertEquals(2,heap.items.size());
                var meat=heap.items.stream().filter(i->i instanceof FrozenCarpaccio).findFirst().orElseThrow();
                assertEquals(2,meat.quantity());
                assertEquals(meatId,game.ownership.identity(meat));
                assertEquals(game.player(1-seat),game.ownership.owner(meat));
                assertTrue(heap.items.stream().anyMatch(i->i instanceof Bomb && ((Bomb)i).fuse==null));
                game.validateActorGraph();
            }
        }
    }
}
