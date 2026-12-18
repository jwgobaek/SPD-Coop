package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.*;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.*;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.watabou.utils.Bundle;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;

public class InsightTest extends HeadlessDungeon {
    @Test public void sharedKnowledgeButPersonalConsumptionAndStrength() throws Exception {
        for (int seat=0;seat<=1;seat++) {
            Bundle save;
            try (var game=SkeletonInsertTest.room()) {
                var potion=new PotionOfStrength();
                var scroll=new ScrollOfIdentify();
                scroll.setKnown();
                MultiAlchemyTest.pick(game,seat,potion);
                MultiAlchemyTest.pick(game,seat,scroll);
                var v=ProjectionChecks.decodedSeat(game,seat);
                int selection=0;
                for (var i:v.belongings) if (i.sprite==potion.image()) {
                    selection=v.scrollTarget(i,"IDENTIFY");
                    assertEquals(0,v.scrollTarget(i,"UPGRADE"));
                    assertFalse(v.actions(i).contains("DRINK"));
                }
                assertTrue(selection>0);
                assertFalse(step(game,DRINK,0,potion));
                assertFalse(step(game,IDENTIFY,0,scroll));
                assertTrue(step(game,IDENTIFY,selection,scroll));
                assertTrue(potion.isKnown());
                SewerBeeTest.offer(game,seat);
                assertFalse(game.hero(seat).belongings.contains(scroll));
                save=game.checkpoint();
            }
            try (var game=CoopSession.restore(save)) {
                var potion=game.hero(seat).belongings.getItem(PotionOfStrength.class);
                assertTrue(potion.isKnown());
                assertTrue(step(game,DRINK,0,potion));
                assertFalse(game.hero(seat).belongings.contains(potion));
                save=game.checkpoint();
            }
            try (var game=CoopSession.restore(save)) {
                assertEquals(11,game.hero(seat).STR);
                assertEquals(10,game.hero(1-seat).STR);
            }
        }
    }

    @Test public void unknownUpgradePersistsWithoutGrantingAnotherPage() {
        for (int seat=0;seat<=1;seat++) {
            Bundle save;
            try (var game=SkeletonInsertTest.room()) {
                var page=new ScrollOfUpgrade();
                MultiAlchemyTest.pick(game,seat,page);
                assertFalse(page.isKnown());
                assertTrue(step(game,READ_SCROLL,0,page));
                assertFalse(game.hero(seat).belongings.contains(page));
                assertNull(game.reading(1-seat));
                save=game.checkpoint();
            }
            try (var game=CoopSession.restore(save)) {
                var armor=game.hero(seat).belongings.armor;
                int old=armor.trueLevel();
                assertFalse(step(game,SCROLL_TARGET,0,game.hero(1-seat).belongings.armor));
                assertTrue(step(game,SCROLL_TARGET,0,armor));
                assertEquals(old+1,armor.trueLevel());
                SewerBeeTest.offer(game,seat);
                assertFalse(step(game,SCROLL_TARGET,0,armor));
                assertEquals(old+1,armor.trueLevel());
            }
        }
    }

    @Test public void hiddenDangerAndHiddenBenefitOfferSameSelectionAndNoDrink() throws Exception {
        for (Item bottle:new Item[]{new PotionOfStrength(),new PotionOfHealing(),
                new PotionOfLiquidFlame(),new PotionOfFrost(),new PotionOfParalyticGas(),new PotionOfToxicGas()}) {
            try(var game=CoopSession.open(572,11,com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass.ROGUE)) {
                game.join(22,com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass.CLERIC);
                assertFalse(bottle.isIdentified());
                MultiAlchemyTest.pick(game,1,bottle);
                var view=ProjectionChecks.decodedSeat(game,1);
                var i=view.belongings.stream().filter(x->x.sprite==bottle.image()).findFirst().orElseThrow();
                assertEquals("OTHER",i.kind);
                assertTrue(view.scrollTarget(i,"IDENTIFY")>0);
                assertFalse(view.actions(i).contains("DRINK"));
                assertFalse(step(game,DRINK,0,bottle));
            }
        }
    }
}
