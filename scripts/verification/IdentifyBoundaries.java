package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.PotionBandolier;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfHealing;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfIdentify;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTerror;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.watabou.utils.Bundle;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;

/** Staged only. Use real pickup, projected selection, consumption and effect ticks. */
public final class IdentifyBoundaries extends HeadlessDungeon {
    private static int selection(CoopSession g, int seat, Item target) throws Exception {
        var v=ProjectionChecks.decodedSeat(g,seat);
        var i=v.belongings.stream().filter(x -> x.sprite==target.image()).findFirst().orElseThrow();
        assertEquals(0,v.scrollTarget(i,"UPGRADE"));
        int at=v.scrollTarget(i,"IDENTIFY");
        assertTrue(at>0);
        return at;
    }

    @Test public void everyRegularUnknownBottleHasTheSameOptions() throws Exception {
        for (int seat=0;seat<2;seat++) {
            String common=null;
            int count=0;
            for (var type:Generator.Category.POTION.classes) {
                try (var g=CoopSession.open(572,11,HeroClass.ROGUE)) {
                    g.join(22,HeroClass.CLERIC);
                    // Isolate identity as the only independent variable. Starting classes
                    // otherwise share their initially known Invisibility and Purity.
                    Potion.initColors();
                    var p=(Potion)type.getDeclaredConstructor().newInstance();
                    MultiAlchemyTest.pick(g,seat,p);
                    assertFalse(p.isKnown());
                    var v=ProjectionChecks.decodedSeat(g,seat);
                    var i=v.belongings.stream().filter(x -> x.sprite==p.image()).findFirst().orElseThrow();
                    assertEquals("OTHER",i.kind);
                    assertEquals("unknown",v.source.rows.get("bottle"+i.id));
                    assertFalse(v.actions(i).contains("DRINK"));
                    String options=v.actions(i).toString()+"/"+selection(g,seat,p);
                    if (common==null) common=options;
                    assertEquals(common,options);
                    long turn=g.turn();
                    assertFalse(step(g,DRINK,0,p));
                    assertEquals(turn,g.turn());
                    assertFalse(p.isKnown());
                    count++;
                }
            }
            assertEquals(12,count);
            System.out.println("BOTTLES seat="+seat+" count="+count+" options/index="+common);
        }
    }

    @Test public void identifyFromNestedBagThenDrinkOneAndRestore() throws Exception {
        for(int seat=0;seat<2;seat++) {
            int initial,peer;
            long physical;
            Bundle save;
            try(var g=CoopSession.open(572,11,HeroClass.ROGUE)) {
                g.join(22,HeroClass.CLERIC);
                var bag=new PotionBandolier();
                // Loose bags are not valid public PICK_UP. Only the empty bag is staged.
                assertTrue(bag.collect(g.hero(seat).belongings.backpack));
                g.ownership.claim(bag,g.player(seat));
                var p=new PotionOfHealing();
                p.quantity(2);
                MultiAlchemyTest.pick(g,seat,p);
                assertTrue(bag.contains(p));
                physical=g.ownership.identity(p);
                var page=new ScrollOfIdentify();
                page.setKnown();
                MultiAlchemyTest.pick(g,seat,page);
                assertFalse(p.isKnown());
                int at=selection(g,seat,p);
                long turn=g.turn();
                assertFalse(step(g,IDENTIFY,999,page));
                assertEquals(turn,g.turn());
                assertTrue(step(g,IDENTIFY,at,page));
                assertTrue(p.isKnown());
                assertEquals(2,p.quantity());
                assertFalse(g.hero(seat).belongings.contains(page));
                SewerBeeTest.offer(g,seat);
                peer=g.hero(1-seat).HP;
                initial=g.hero(seat).HP=g.hero(seat).HT/2;
                save=g.checkpoint();
            }
            try(var g=CoopSession.restore(save)) {
                var p=g.hero(seat).belongings.getItem(PotionOfHealing.class);
                assertTrue(p.isKnown());
                assertTrue(step(g,DRINK,0,p));
                assertEquals(1,p.quantity());
                save=g.checkpoint();
            }
            try(var g=CoopSession.restore(save)) {
                for(int i=0;i<6;i++) assertTrue(step(g,WAIT,0,null));
                var p=g.hero(seat).belongings.getItem(PotionOfHealing.class);
                assertEquals(1,p.quantity());
                assertEquals(g.player(seat),g.ownership.owner(p));
                assertEquals(physical,g.ownership.identity(p));
                assertTrue(g.hero(seat).belongings.getItem(PotionBandolier.class).contains(p));
                assertTrue(g.hero(seat).HP>initial);
                assertEquals(peer,g.hero(1-seat).HP);
                System.out.printf("HEAL seat=%d before=%d after=%d peer=%d left=%d%n",seat,initial,g.hero(seat).HP,peer,p.quantity());
            }
        }
    }

    @Test public void scrollCanIdentifyAnotherScroll() throws Exception {
        for(int seat=0;seat<2;seat++) {
            Bundle save;
            try(var g=SkeletonInsertTest.room()) {
                var target=new ScrollOfTerror();
                var page=new ScrollOfIdentify();
                page.setKnown();
                MultiAlchemyTest.pick(g,seat,target);
                MultiAlchemyTest.pick(g,seat,page);
                assertFalse(target.isKnown());
                assertTrue(step(g,IDENTIFY,selection(g,seat,target),page));
                assertTrue(target.isKnown());
                assertFalse(g.hero(seat).belongings.contains(page));
                save=g.checkpoint();
            }
            try(var g=CoopSession.restore(save)) {
                assertTrue(g.hero(seat).belongings.getItem(ScrollOfTerror.class).isKnown());
                assertTrue(step(g,WAIT,0,null));
            }
        }
    }
}
