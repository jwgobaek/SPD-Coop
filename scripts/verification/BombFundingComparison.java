package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.*;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.AlchemistsToolkit;
import com.shatteredpixel.shatteredpixeldungeon.items.bombs.Bomb;
import com.watabou.utils.Bundle;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

/** Isolated integration of exact recipes and payment helpers. Does not register a recipe action. */
public final class BombFundingComparison extends HeadlessDungeon {
    private static void sample(int seat,boolean portable,Class<?> key,Class<?> result) throws Exception {
        var funded=CoopAlchemy.class.getDeclaredMethod("funded", AlchemistsToolkit.class,int.class);
        var pay=CoopAlchemy.class.getDeclaredMethod("pay",Hero.class,AlchemistsToolkit.class,int.class);
        var collect=CoopAlchemy.class.getDeclaredMethod("collectResult",CoopSession.class,Hero.class,Item.class);
        funded.setAccessible(true);
        pay.setAccessible(true);
        collect.setAccessible(true);
        Bundle save;
        int cost,shared,privateLeft,at;
        long id;
        try(var game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
            game.join(22,HeroClass.WARRIOR);
            game.beginFuseTrial();
            Hero owner=game.hero(seat);
            at=(portable ? PortableAlchemyTest.prepare(game,seat,2) : CauldronTest.prepare(game,seat)).cell;
            AlchemistsToolkit kit=CoopAlchemy.portable(game,owner);
            if (portable) {
                assertEquals(CoopAlchemy.PORTABLE,at);
                assertEquals(2,kit.availableEnergy());
                assertNull(CoopAlchemy.portable(game,game.hero(1-seat)));
            } else {
                assertNull(kit);
                assertTrue(CoopAlchemy.atStation(game,owner,at));
                MultiAlchemyTest.pick(game,seat,new EnergyCrystal().quantity(6));
            }
            assertEquals(6,Dungeon.energy);
            var base=new Bomb().quantity(2);
            var reagent=((Item)key.getDeclaredConstructor().newInstance()).identify().quantity(2);
            var bag=owner.belongings.backpack;
            for(Item item:List.of(base,reagent)) {
                assertTrue(item.stackable);
                assertTrue(item.collect(bag));
                game.ownership.claim(item,game.player(seat));
                assertTrue(bag.contains(item));
                assertFalse(game.ownership.allowed(item,game.player(1-seat)));
            }
            if (portable) while(new Ankh().collect(bag)) {}
            var recipe=new Bomb.EnhanceBomb();
            var input=new ArrayList<Item>(List.of(base,reagent));
            assertTrue(recipe.testIngredients(input));
            cost=recipe.cost(input);
            assertEquals(Boolean.TRUE,funded.invoke(null,kit,cost));
            assertEquals(Boolean.FALSE,funded.invoke(null,kit,7+(portable?2:0)));
            Item output=recipe.brew(input);
            assertEquals(result,output.getClass());
            assertEquals(1,base.quantity());
            assertEquals(1,reagent.quantity());
            pay.invoke(null,owner,kit,cost);
            collect.invoke(null,game,owner,output);
            privateLeft=portable ? Math.max(0,2-cost) : 0;
            shared=6-Math.max(0,cost-(portable?2:0));
            assertEquals(shared,Dungeon.energy);
            if (portable) {
                assertEquals(privateLeft,kit.availableEnergy());
                assertSame(output,Dungeon.level.heaps.get(owner.pos).peek());
                assertFalse(bag.contains(output));
            } else assertTrue(bag.contains(output));
            assertEquals(game.player(seat),game.ownership.owner(output));
            id=game.ownership.identity(output);
            assertNotEquals(game.ownership.identity(base),id);
            save=game.checkpoint();
        }
        try(var game=CoopSession.restore(save)) {
            Hero owner=game.hero(seat);
            Item output=portable ? Dungeon.level.heaps.get(owner.pos).peek()
                    : owner.belongings.getItem(result.asSubclass(Item.class));
            assertEquals(result,output.getClass());
            assertEquals(id,game.ownership.identity(output));
            assertFalse(game.ownership.allowed(output,game.player(1-seat)));
            assertEquals(game.player(seat),game.ownership.owner(output));
            assertEquals(shared,Dungeon.energy);
            if (portable) assertEquals(privateLeft,CoopAlchemy.portable(game,owner).availableEnergy());
            System.out.printf("ISOLATED seat=%d station=%d ingredient=%s output=%s cost=%d shared=%d tool=%d overflow=%s id=%d%n",
                    seat,at,key.getSimpleName(),result.getSimpleName(),cost,shared,privateLeft,portable,id);
        }
    }
    public static void main(String[] args) throws Exception {
        var test=new BombFundingComparison();
        test.temporary.create();
        test.startBackend();
        try {
            for(int seat=0;seat<2;seat++) for(boolean portable:new boolean[]{false,true})
                for(var entry:Bomb.EnhanceBomb.validIngredients.entrySet())
                    sample(seat,portable,entry.getKey(),entry.getValue());
        } finally { test.stopBackend(); test.temporary.delete(); }
    }
}
