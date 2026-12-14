package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.*;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTransmutation;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.watabou.utils.Bundle;
import java.util.*;

import static org.junit.Assert.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;

/** Probe the transaction below accepts(). Never change the public allow list or deck probabilities. */
public class ArtifactEquipComparison extends HeadlessDungeon {
    private static Artifact find(CoopSession game,int seat,long id) {
        Artifact result=null;
        for(Item item:game.hero(seat).belongings) {
            if (item instanceof Artifact && game.ownership.identity(item)==id) {
                assertNull(result);
                result=(Artifact)item;
            }
        }
        assertNotNull(result);
        assertEquals(game.player(seat),game.ownership.owner(result));
        assertFalse(game.ownership.allowed(result,game.player(1-seat)));
        return result;
    }

    private static void exercise(Bundle initial,int seat,long id) throws Exception {
        Bundle equipped;
        Class<?> type;
        try(var game=CoopSession.restore(initial)) {
            SewerBeeTest.offer(game,seat);
            var hero=game.hero(seat);
            var item=find(game,seat,id);
            type=item.getClass();
            assertFalse(CoopTransmutation.accepts(hero,item,false));
            var owner=ProjectionChecks.decodedSeat(game,seat);
            var other=ProjectionChecks.decodedSeat(game,1-seat);
            assertFalse(other.belongings.stream().anyMatch(i->i.sprite==item.image()));
            assertEquals(type.getSimpleName(),1,owner.belongings.stream().filter(i->i.sprite==item.image()).count());
            var row=owner.belongings.stream().filter(i->i.sprite==item.image()).findFirst().orElseThrow();
            boolean menu=owner.actions(row).contains("EQUIP");
            boolean worn=step(game,EQUIP,0,item);
            System.out.printf("OUTPUT seat=%d id=%d type=%s kind=%s menu=%s equip=%s%n",
                    seat,id,type.getSimpleName(),row.kind,menu,worn);
            assertEquals(type.getSimpleName(),type!=SkeletonKey.class,worn);
            assertEquals(type.getSimpleName(),worn,menu);
            if (!worn) return;
            assertSame(hero.belongings.artifact,item);
            assertNull(game.hero(1-seat).belongings.artifact);
            equipped=game.checkpoint();
        }
        try(var game=CoopSession.restore(equipped)) {
            var item=find(game,seat,id);
            assertEquals(type,item.getClass());
            assertSame(item,game.hero(seat).belongings.artifact);
            SewerBeeTest.offer(game,seat);
            assertTrue(type.getSimpleName(),step(game,UNEQUIP,0,item));
            assertSame(item,find(game,seat,id));
            assertTrue(game.hero(seat).belongings.backpack.contains(item));
            game.checkpoint();
        }
    }

    private static void compare(int seat) throws Exception {
        var advance=CoopSession.class.getDeclaredMethod("advance");
        advance.setAccessible(true);
        var covered=new HashSet<Class<?>>();
        for (int seed=572;seed<582 && covered.size()<11;seed++) {
            var check=new ArrayList<Long>();
            Bundle initial;
            try(var game=CoopSession.open(seed,11,HeroClass.WARRIOR)) {
                game.join(22,HeroClass.WARRIOR);
                CoopMageTest.encounter(game,seat);
                var hero=game.hero(seat);
                var deck=Generator.Category.ARTIFACT;
                var pool=new HashSet<Class<?>>();
                for(int i=0;i<deck.classes.length;i++) if(deck.probs[i]>0) pool.add(deck.classes[i]);
                var pages=new ScrollOfTransmutation();
                pages.identify().quantity(pool.size());
                MultiAlchemyTest.pick(game,seat,pages);
                while (!pool.isEmpty()) {
                    SewerBeeTest.offer(game,seat);
                    var source=new CloakOfShadows();
                    source.transferUpgrade(7);
                    source.identify();
                    assertTrue(source.collect(hero.belongings.backpack));
                    game.ownership.claim(source,game.player(seat));
                    long id=game.ownership.identity(source);
                    assertFalse(CoopTransmutation.accepts(hero,source,false));
                    var page=(ScrollOfTransmutation)pages.detach(hero.belongings.backpack);
                    assertNotNull(page);
                    float before=hero.cooldown();
                    CoopTransmutation.apply(game,hero,source,page);
                    assertEquals(before+1,hero.cooldown(),0.0001f);
                    advance.invoke(game);
                    assertFalse(hero.belongings.backpack.contains(source));
                    var item=find(game,seat,id);
                    assertTrue(pool.remove(item.getClass()));
                    if (covered.add(item.getClass())) check.add(id);
                }
                assertNull(hero.belongings.getItem(ScrollOfTransmutation.class));
                initial=game.checkpoint();
            }
            for(long id:check) exercise(initial,seat,id);
        }
        assertEquals(11,covered.size());
    }

    public static void main(String[] args) throws Exception {
        var test=new ArtifactEquipComparison();
        test.temporary.create();
        test.startBackend();
        try {
            for(int seat=0;seat<2;seat++) compare(seat);
        } finally { test.stopBackend(); test.temporary.delete(); }
    }
}
