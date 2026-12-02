package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.Ankh;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.Bag;
import com.shatteredpixel.shatteredpixeldungeon.items.food.Food;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfUpgrade;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ScrollOfEnchantment;
import com.watabou.utils.Bundle;
import java.util.ArrayList;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

/** A paid recipe leaves the ingredient stack in a full bag on both seats. */
public class PortableOverflow extends HeadlessDungeon {
    private static void overflow(int seat) {
        Bundle saved;
        long outputId;
        try (CoopSession game = CoopSession.open(572, 11, HeroClass.WARRIOR)) {
            game.join(22, HeroClass.WARRIOR);
            PortableAlchemyTest.prepare(game, seat, 2);
            var hero = game.hero(seat);
            Bag bag = hero.belongings.backpack;
            for (Item item : new ArrayList<>(bag.items)) {
                if (item instanceof Bag) item.detachAll(bag);
            }
            MultiAlchemyTest.pick(game, seat, new ScrollOfUpgrade());
            Item ingredient = hero.belongings.getItem(ScrollOfUpgrade.class);
            assertEquals(2, ingredient.quantity());
            while (new Ankh().collect(bag)) {}
            assertTrue(CoopFloorsTest.step(game, BREW_ENCHANTMENT, CoopAlchemy.PORTABLE, ingredient));
            assertEquals(1, ingredient.quantity());
            assertEquals(0, CoopAlchemy.portable(game, hero).availableEnergy());
            assertEquals(2, Dungeon.energy);
            Item result = Dungeon.level.heaps.get(hero.pos).peek();
            assertTrue(result instanceof ScrollOfEnchantment);
            assertEquals(1, result.quantity());
            assertEquals(game.player(seat), game.ownership.owner(result));
            outputId = game.ownership.identity(result);
            assertFalse(result.collect(game.hero(1-seat).belongings.backpack));
            saved = game.checkpoint();
        }
        try (CoopSession game = CoopSession.restore(saved)) {
            var hero = game.hero(seat);
            Item result = Dungeon.level.heaps.get(hero.pos).peek();
            assertEquals(outputId, game.ownership.identity(result));
            assertEquals(game.player(seat), game.ownership.owner(result));
            SewerBeeTest.offer(game, seat);
            assertTrue(CoopFloorsTest.step(game, EAT, 0, hero.belongings.getItem(Food.class)));
            SewerBeeTest.offer(game, seat);
            assertTrue(CoopFloorsTest.step(game, PICK_UP, hero.pos, result));
            assertSame(result, hero.belongings.getItem(ScrollOfEnchantment.class));
            assertEquals(outputId, game.ownership.identity(result));
            assertEquals(2, Dungeon.energy);
            System.out.printf("PASS portable overflow seat=%d recoveredItem=%d kit=0 shared=2%n",seat,outputId);
        }
    }

    public static void main(String[] args) throws Exception {
        var backend = new PortableOverflow();
        backend.temporary.create();
        backend.startBackend();
        try {
            overflow(0);
            overflow(1);
        } finally {
            backend.stopBackend();
            backend.temporary.delete();
        }
    }
}
