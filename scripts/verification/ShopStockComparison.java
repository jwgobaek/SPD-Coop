package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Shopkeeper;
import com.shatteredpixel.shatteredpixeldungeon.items.*;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.MasterThievesArmband;
import com.shatteredpixel.shatteredpixeldungeon.items.food.SmallRation;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import static org.junit.Assert.*;

/** No wire action. Compare WndTradeItem's two branches on copies of real sale heaps. */
public class ShopStockComparison extends HeadlessDungeon {
    private static long stockCount() {
        return Dungeon.level.heaps.valueList().stream().filter(h -> h.type==Heap.Type.FOR_SALE).count();
    }

    private static boolean attempt(CoopSession game, Hero hero, int tile, Item stock) {
        Heap heap=Dungeon.level.heaps.get(tile);
        Shopkeeper shop=CoopTrade.merchant(hero,false);
        if (heap==null || hero.pos!=tile || shop==null || heap.type!=Heap.Type.FOR_SALE
                || heap.size()!=1 || heap.peek()!=stock || !game.knowledge(hero).visible(tile)
                || !game.ownership.allowed(stock,game.playerOf(hero))) return false;
        var passive=hero.buff(MasterThievesArmband.Thievery.class);
        if (passive==null || passive.isCursed() || passive.chargesToUse(stock)==0) return false;
        if (!passive.steal(stock)) {
            shop.flee();
            return true;
        }
        assertSame(stock,heap.pickUp());
        if (!stock.doPickUp(hero)) {
            game.ownership.claim(stock,game.playerOf(hero));
            Dungeon.level.drop(stock,tile);
        }
        return true;
    }

    private static void compare(Bundle parent,int seat,String mode) throws Exception {
        boolean fail=mode.equals("fail"), full=mode.equals("full"), buy=mode.equals("buy");
        int pos, remaining;
        long id, count;
        Bundle saved;
        try (CoopSession game=CoopSession.restore(parent)) {
            Hero hero=game.hero(seat);
            Heap stock=Dungeon.level.heaps.valueList().stream().filter(h->h.type==Heap.Type.FOR_SALE
                    && h.size()==1 && CoopTrade.supported(h.peek())
                    && (fail ? h.peek().value()>21 : h.peek() instanceof SmallRation)).findFirst().orElseThrow();
            pos=stock.pos;
            Item item=stock.peek();
            id=game.ownership.identity(item);
            count=stockCount();
            int price=Shopkeeper.sellPrice(item);
            Dungeon.gold=price;
            var band=new MasterThievesArmband();
            game.ownership.claim(band,game.player(seat));
            assertNull(hero.belongings.artifact);
            hero.belongings.artifact=band;
            band.activate(hero);
            band.charge(hero,fail ? 15 : 35);
            var thievery=hero.buff(MasterThievesArmband.Thievery.class);
            int cost=thievery.chargesToUse(item);
            float chance=thievery.stealChance(item);
            if (fail) assertTrue(chance<0.5f);
            else assertEquals(1f,chance,0f);
            if (full) {
                while(new Ankh().collect(hero.belongings.backpack)) {}
                assertFalse(CoopTrade.roomFor(hero,item));
            }
            int first=buy?1-seat:seat;
            var winner=game.hero(first);
            winner.pos=pos;
            SewerBeeTest.offer(game,first);
            game.observe(first);
            if (buy) {
                assertTrue(CoopFloorsTest.step(game,CoopSession.Action.BUY,pos,item));
                assertEquals(0,Dungeon.gold);
                assertFalse(attempt(game,hero,pos,item));
            } else {
                Random.pushGenerator(572);
                try {assertTrue(attempt(game,hero,pos,item));}
                finally {Random.popGenerator();}
                assertEquals(price,Dungeon.gold);
                assertFalse(attempt(game,hero,pos,item));
                assertFalse(CoopTrade.execute(game,game.hero(1-seat),CoopSession.Action.BUY,pos,item));
            }
            if(!buy && !fail && !full) {
                // doPickUp spent time. Resume the original scheduler before taking a checkpoint.
                var advance=CoopSession.class.getDeclaredMethod("advance");
                advance.setAccessible(true);
                advance.invoke(game);
            }
            remaining=band.charges();
            assertEquals(fail?1:buy?3:3-cost,remaining);
            assertEquals(fail?0:count-1,stockCount());
            if (!fail) {
                assertEquals(game.player(first),game.ownership.owner(item));
                if (full) assertSame(item,Dungeon.level.heaps.get(pos).peek());
                else assertTrue(winner.belongings.contains(item));
            }
            System.out.printf("STOCK seat=%d case=%s id=%d value=%d price=%d chance=%.4f charges=%d before=%d after=%d%n",
                    seat,mode,id,item.value(),price,chance,remaining,count,stockCount());
            saved=game.checkpoint();
        }
        try (CoopSession game=CoopSession.restore(saved)) {
            var hero=game.hero(seat);
            assertEquals(remaining,hero.belongings.getItem(MasterThievesArmband.class).charges());
            assertEquals(fail?0:count-1,stockCount());
            if (fail) {
                for (int i=0;i<2;i++) assertNull(CoopTrade.merchant(game.hero(i),false));
            } else {
                int winner=buy?1-seat:seat;
                Item item=full?Dungeon.level.heaps.get(pos).peek():game.hero(winner).belongings.getItem(SmallRation.class);
                assertEquals(id,game.ownership.identity(item));
                assertEquals(game.player(winner),game.ownership.owner(item));
                assertFalse(attempt(game,hero,pos,item));
            }
        }
    }
    public static void main(String[] args) throws Exception {
        var f=new ShopStockComparison();
        f.temporary.create();
        f.startBackend();
        try {
            Bundle saved;
            try(CoopSession game=CavesInteriorTest.open(572)) {
                CityEntranceTest.win(game);
                CoopFloorsTest.cross(game);
                saved=game.checkpoint();
            }
            for (int seat=0;seat<2;seat++)
                for(String mode:new String[]{"steal","buy","full","fail"}) compare(saved,seat,mode);
        } finally { f.stopBackend(); f.temporary.delete(); }
    }
}
