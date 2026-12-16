package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Shopkeeper;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.ClothArmor;
import com.shatteredpixel.shatteredpixeldungeon.items.food.SmallRation;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.watabou.utils.Bundle;
import java.nio.file.Files;
import java.nio.file.Path;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

/** Disposable negative fixtures. Never emit these copies as campaign parents. */
public final class MarketBoundaries extends HeadlessDungeon {
    private static void check(Path path,int seat,String kind) throws Exception {
        Bundle source;
        try(var in=Files.newInputStream(path)) { source=Bundle.read(in); }
        try(var g=CoopSession.restore(source)) {
            var h=g.hero(seat);
            Heap shelf=Dungeon.level.heaps.valueList().stream().filter(it -> it.type==Heap.Type.FOR_SALE
                    && it.peek() instanceof SmallRation).findFirst().orElseThrow();
            Item offer=shelf.peek();
            long id=g.ownership.identity(offer);
            int tile=shelf.pos,price=Shopkeeper.sellPrice(offer);
            SewerBeeTest.offer(g,seat);
            h.pos=tile;
            g.observe(seat);
            var image=ProjectionChecks.seatImage(g,seat);
            assertTrue(image.visible(tile));
            assertNotNull(image.source.rows.get("quote"+tile));
            int start=Dungeon.gold;
            switch(kind) {
                case "bought":
                    assertTrue(step(g,BUY,tile,offer));
                    assertEquals(start-price,Dungeon.gold);
                    assertEquals(g.player(seat),g.ownership.owner(offer));
                    assertEquals(id,g.ownership.identity(offer));
                    assertTrue(h.belongings.contains(offer));
                    assertNull(ProjectionChecks.seatImage(g,seat).source.rows.get("quote"+tile));
                    // Neither a new action by this seat nor a concurrent buyer may take it twice.
                    for (int other:new int[]{seat,1-seat}) {
                        SewerBeeTest.offer(g,other);
                        long tick=g.turn();
                        assertFalse(step(g,BUY,tile,offer));
                        assertEquals(tick,g.turn());
                        assertEquals(start-price,Dungeon.gold);
                    }
                    System.out.printf("SINGLE seat=%d item=%d cost=%d%n",seat,id,price);
                    return;
                case "short": Dungeon.gold=price-1;break;
                case "full":
                    while (h.belongings.backpack.canHold(new ClothArmor())) {
                        var armor=new ClothArmor();
                        assertTrue(armor.collect(h.belongings.backpack));
                        g.ownership.claim(armor,g.player(seat));
                    }
                    assertFalse(CoopTrade.roomFor(h,offer));
                    break;
                case "unlisted": shelf.type=Heap.Type.HEAP; break;
                case "reserved": g.ownership.claim(offer,g.player(1-seat));break;
                case "missing": break;
                default: throw new IllegalArgumentException(kind);
            }
            int gold=Dungeon.gold;
            long turn=g.turn(),owner=g.ownership.owner(offer);
            var random=com.watabou.utils.Random.worldState();
            assertFalse(step(g,BUY,tile,kind.equals("missing") ? null:offer));
            assertEquals(gold,Dungeon.gold);
            assertSame(offer,shelf.peek());
            assertEquals(turn,g.turn());
            assertEquals(id,g.ownership.identity(offer));
            assertEquals(owner,g.ownership.owner(offer));
            assertArrayEquals(random,com.watabou.utils.Random.worldState());
            assertTrue(step(g,WAIT,0,null));
            System.out.printf("REFUSAL seat=%d kind=%s item=%d next=WAIT%n",seat,kind,id);
        }
    }
    public static void main(String[] args) throws Exception {
        var test=new MarketBoundaries();
        test.temporary.create();
        test.startBackend();
        try {
            for(int seat=0;seat<2;seat++) for(String kind:new String[]{"bought","short","full","unlisted","reserved","missing"})
                check(Path.of(args[0]),seat,kind);
        } finally { test.stopBackend();test.temporary.delete(); }
    }
}
