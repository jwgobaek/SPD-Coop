package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.*;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.*;
import com.shatteredpixel.shatteredpixeldungeon.items.food.*;
import com.shatteredpixel.shatteredpixeldungeon.plants.*;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.*;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfShielding;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.shatteredpixel.shatteredpixeldungeon.levels.*;
import com.watabou.utils.Bundle;
import org.junit.Test;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

public class FoodAndForesightTest extends HeadlessDungeon {
    static StagedInput stage(CoopSession game, int seat, String feature) {
        Hero hero = game.hero(seat);
        CoopMageTest.encounter(game, seat);
        if (feature.startsWith("sandals")) {
            SandalsOfNature shoes = new SandalsOfNature();
            MultiAlchemyTest.pick(game, seat, shoes);
            assertTrue(CoopFloorsTest.step(game, EQUIP, 0, shoes));
            for (Plant.Seed seed : new Plant.Seed[]{new Mageroyal.Seed(),new Sungrass.Seed()}) {
                MultiAlchemyTest.pick(game,seat,seed);
                assertTrue(CoopFloorsTest.step(game,FEED_SEED,index(hero,seed),shoes));
            }
            Plant.Seed root = new Earthroot.Seed();
            root.quantity(2);
            MultiAlchemyTest.pick(game,seat,root);
            int selected = index(hero,root);
            if (feature.startsWith("sandalsfeed")) return new StagedInput(game,"FEED_SEED",selected);
            assertTrue(CoopFloorsTest.step(game,FEED_SEED,selected,shoes));
            shoes.charge(hero,30);
            SewerBeeTest.offer(game,seat);
            return new StagedInput(game,"ROOT_SELF",hero.pos);
        }
        if (feature.startsWith("scry")) {
            TalismanOfForesight talisman = new TalismanOfForesight();
            MultiAlchemyTest.pick(game, seat, talisman);
            assertTrue(CoopFloorsTest.step(game, EQUIP, 0, talisman));
            talisman.charge(hero, 29);
            int door = hero.pos + 2;
            Level.set(door, Terrain.SECRET_DOOR);
            Dungeon.level.drop(new SmallRation(), hero.pos + 3);
            SewerBeeTest.offer(game, seat);
            return new StagedInput(game, "SCRY", hero.pos + 3);
        }
        if (feature.startsWith("shielddrink")) {
            var potion = new PotionOfHealing();
            potion.setKnown();
            MultiAlchemyTest.pick(game, seat, potion);
            int pot = MultiAlchemyTest.station(game, seat);
            Dungeon.energy = 4;
            assertTrue(CoopFloorsTest.step(game, BREW_EXOTIC, pot, potion));
            SewerBeeTest.offer(game, seat);
            return new StagedInput(game, "DRINK", 0);
        }
        HornOfPlenty horn = new HornOfPlenty();
        MultiAlchemyTest.pick(game, seat, horn);
        assertTrue(CoopFloorsTest.step(game, EQUIP, 0, horn));
        SmallRation ration = new SmallRation();
        ration.quantity(3);
        MultiAlchemyTest.pick(game, seat, ration);
        ration = hero.belongings.getItem(SmallRation.class);
        int index = index(hero, ration);
        assertTrue(CoopFloorsTest.step(game, STORE_FOOD, index, horn));
        assertEquals(0, horn.level());
        assertEquals(2, ration.quantity());
        SewerBeeTest.offer(game, seat);
        return new StagedInput(game, "STORE_FOOD", index(hero, ration));
    }

    private static int index(Hero hero, Item item) {
        int i = 0;
        for (Item entry : hero.belongings) {
            i++;
            if (entry == item) return i;
        }
        throw new AssertionError("Missing owned ingredient");
    }

    static boolean published(CoopSession game, int seat, String feature) {
        Hero hero = game.hero(seat);
        if (feature.startsWith("sandals")) {
            var shoes=hero.belongings.getItem(SandalsOfNature.class);
            if (shoes.level()!=1 || shoes.curSeedEffect!=Earthroot.Seed.class
                    || hero.belongings.getItem(Earthroot.Seed.class).quantity()!=1) return false;
            return feature.startsWith("sandalsfeed") || shoes.charges()==20 && hero.buff(Earthroot.Armor.class)!=null
                    && game.hero(1-seat).buff(Earthroot.Armor.class)==null;
        }
        if (feature.startsWith("scry")) {
            var talisman = hero.belongings.getItem(TalismanOfForesight.class);
            return talisman.level() == 1 && talisman.charges() < 58
                    && Dungeon.level.map[hero.pos+2] == Terrain.DOOR
                    && !hero.buffs(TalismanOfForesight.CharAwareness.class).isEmpty()
                    && !hero.buffs(TalismanOfForesight.HeapAwareness.class).isEmpty()
                    && game.hero(1-seat).buff(TalismanOfForesight.CharAwareness.class) == null;
        }
        if (feature.startsWith("shielddrink")) {
            return hero.shielding() > 0 && game.hero(1-seat).shielding() == 0 && Dungeon.energy == 0
                    && hero.belongings.getItem(PotionOfShielding.class) == null;
        }
        return hero.belongings.getItem(HornOfPlenty.class).level() == 1
                && hero.belongings.getItem(SmallRation.class).quantity() == 1;
    }

    static String signature(CoopSession game, int seat, String feature) {
        Hero hero = game.hero(seat);
        if (feature.startsWith("shielddrink")) return game.turn()+"/"+hero.shielding()+"/"+Dungeon.energy;
        Artifact artifact = feature.startsWith("sandals") ? hero.belongings.getItem(SandalsOfNature.class) : feature.startsWith("scry") ? hero.belongings.getItem(TalismanOfForesight.class)
                : hero.belongings.getItem(HornOfPlenty.class);
        Bundle state = new Bundle();
        artifact.storeInBundle(state);
        return game.turn()+"/"+game.ownership.identity(artifact)+"/"+game.ownership.owner(artifact)+"/"+artifact.level()+"/"
                +state.getInt("stored")+"/"+state.getInt("charge")+"/"+state.getFloat("partialcharge")+"/"
                +state.getBundle("coop_recharge").getInt("id");
    }

    @Test public void storeUsesOneUnitRetainsPartialFoodAndOnlyFeedsTheWearer() {
        for (int seat=0; seat<2; seat++) {
            Bundle save;
            long stackId;
            try (CoopSession game=CoopSession.open(572, 11, HeroClass.WARRIOR)) {
                game.join(22, HeroClass.WARRIOR);
                StagedInput input=stage(game,seat,"hornstore");
                Hero hero=game.hero(seat);
                var horn=hero.belongings.getItem(HornOfPlenty.class);
                var ration=hero.belongings.getItem(SmallRation.class);
                stackId=game.ownership.identity(ration);
                MagicImmune immune=Buff.affect(hero,MagicImmune.class);
                assertFalse(CoopFloorsTest.step(game,STORE_FOOD,input.cell,horn));
                immune.detach();
                horn.cursed=true;
                assertFalse(CoopFloorsTest.step(game,STORE_FOOD,input.cell,horn));
                horn.cursed=false;
                assertFalse(CoopFloorsTest.step(game,STORE_FOOD,index(hero,horn),horn));
                assertFalse(HornOfPlenty.canStoreFood(new Blandfruit()));
                assertEquals(2,ration.quantity());
                save=game.checkpoint();
            }
            try (CoopSession game=CoopSession.restore(save)) {
                Hero hero=game.hero(seat);
                var horn=hero.belongings.getItem(HornOfPlenty.class);
                var ration=hero.belongings.getItem(SmallRation.class);
                assertEquals(stackId,game.ownership.identity(ration));
                assertTrue(CoopFloorsTest.step(game,STORE_FOOD,index(hero,ration),horn));
                assertTrue(published(game,seat,"hornstore"));
                SewerBeeTest.offer(game,seat);
                horn.charge(hero,20);
                Buff.affect(hero,Hunger.class).affectHunger(-Hunger.HUNGRY);
                int charge=horn.charges(), hunger=hero.buff(Hunger.class).hunger();
                int used=Math.max(1,Math.min(charge,hunger/(int)(Hunger.STARVING/5)));
                assertTrue(used>1);
                assertTrue(CoopFloorsTest.step(game,EAT,0,horn));
                assertEquals(charge-used,horn.charges());
                assertTrue(hero.buff(Hunger.class).hunger()<hunger);
            }
        }
    }

    @Test public void scryMapsDiscoversAndMarksOnlyForItsOwnerAndRestoresTheWornActor() throws Exception {
        for (int seat=0;seat<2;seat++) {
            Bundle save;
            int buffId;
            try (CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
                game.join(22,HeroClass.WARRIOR);
                StagedInput input=stage(game,seat,"scry");
                Hero hero=game.hero(seat);
                var item=hero.belongings.getItem(TalismanOfForesight.class);
                buffId=hero.buff(TalismanOfForesight.Foresight.class).id();
                var own=ProjectionChecks.decodedSeat(game,seat);
                assertTrue(own.belongings.stream().anyMatch(i -> own.actions(i).contains("SCRY")));
                assertFalse(ProjectionChecks.decodedSeat(game,1-seat).source.rows.keySet().stream().anyMatch(k -> k.startsWith("scry")));
                item.cursed=true;
                assertFalse(CoopFloorsTest.step(game,SCRY,input.cell,item));
                item.cursed=false;
                assertFalse(CoopFloorsTest.step(game,SCRY,hero.pos,item));
                assertTrue(CoopFloorsTest.step(game,SCRY,input.cell,item));
                assertTrue(published(game,seat,"scry"));
                save=game.checkpoint();
            }
            try (CoopSession game=CoopSession.restore(save)) {
                assertTrue(published(game,seat,"scry"));
                assertEquals(buffId,game.hero(seat).buff(TalismanOfForesight.Foresight.class).id());
            }
        }
    }

    @Test public void threeDifferentSeedsGrowTheShoesAndRootOnlyTheirWearer() {
        for(int seat=0;seat<2;seat++) {
            Bundle saved;
            int buffId;
            try(CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
                game.join(22,HeroClass.WARRIOR);
                stage(game,seat,"sandalsroot");
                Hero hero=game.hero(seat);
                var shoes=hero.belongings.getItem(SandalsOfNature.class);
                buffId=hero.buff(SandalsOfNature.Naturalism.class).id();
                shoes.cursed=true;
                assertFalse(CoopFloorsTest.step(game,ROOT_SELF,hero.pos,shoes));
                shoes.cursed=false;
                assertFalse(CoopFloorsTest.step(game,ROOT_SELF,game.hero(1-seat).pos,shoes));
                assertEquals(60,shoes.charges());
                assertTrue(CoopFloorsTest.step(game,ROOT_SELF,hero.pos,shoes));
                saved=game.checkpoint();
            }
            try(CoopSession game=CoopSession.restore(saved)) {
                assertTrue(published(game,seat,"sandalsroot"));
                assertEquals(buffId,game.hero(seat).buff(SandalsOfNature.Naturalism.class).id());
            }
        }
    }

    @Test public void matureHornClampsOriginalPastyBonusAndRejectsFurtherFood() {
        for(int seat=0;seat<2;seat++) try(CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
            game.join(22,HeroClass.WARRIOR);
            stage(game,seat,"hornstore");
            Hero hero=game.hero(seat);
            var horn=hero.belongings.getItem(HornOfPlenty.class);
            var pasty=new Pasty();
            horn.level(9);
            MultiAlchemyTest.pick(game,seat,pasty);
            assertTrue(CoopFloorsTest.step(game,STORE_FOOD,index(hero,pasty),horn));
            assertEquals(10,horn.level());
            assertEquals(10,horn.capacity());
            Bundle state=new Bundle();
            horn.storeInBundle(state);
            assertEquals(0,state.getInt("stored"));
            SewerBeeTest.offer(game,seat);
            var ration=hero.belongings.getItem(SmallRation.class);
            assertFalse(CoopFloorsTest.step(game,STORE_FOOD,index(hero,ration),horn));
            assertEquals(2,ration.quantity());
        }
    }

    @Test public void wardAndRegrowthMemoriesRetainTheirNativeCostAndOwnerAcrossReload() {
        for (int seat=0;seat<2;seat++) for (String type : new String[]{"trinitymindward", "trinitymindgrow"}) {
            StagedInput input;
            try (CoopSession game=CoopSession.open(572,11,HeroClass.CLERIC)) {
                game.join(22,HeroClass.CLERIC);
                input=PlayerGrowthTest.stage(game,type+"cast"+seat);
            }
            try (CoopSession game=CoopSession.restore(input.before)) {
                Hero hero=game.hero(seat);
                var armor=(com.shatteredpixel.shatteredpixeldungeon.items.armor.ClassArmor)hero.belongings.armor();
                float before=armor.charge;
                assertFalse(CoopFloorsTest.step(game,TRINITY_MIND,game.hero(1-seat).pos,armor));
                assertEquals(before,armor.charge,0);
                assertTrue(CoopFloorsTest.step(game,TRINITY_MIND,input.cell,armor));
                assertEquals(type.endsWith("ward") ? 25 : 50,before-armor.charge,1);
                assertTrue(PlayerGrowthTest.published(type+"cast"+seat));
            }
        }
    }

    @Test public void healingRecipeCostsFourAndDrinkingGrantsNativeShieldToTheBrewer() {
        for (int seat=0;seat<2;seat++) try (CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
            game.join(22,HeroClass.WARRIOR);
            stage(game,seat,"shielddrink");
            Hero hero=game.hero(seat);
            var potion=hero.belongings.getItem(PotionOfShielding.class);
            assertNotNull(potion);
            assertTrue(potion.isKnown());
            assertEquals(game.player(seat),game.ownership.owner(potion));
            assertTrue(CoopFloorsTest.step(game,DRINK,0,potion));
            assertTrue(published(game,seat,"shielddrink"));
            assertTrue(hero.shielding() <= (int)(0.6f*hero.HT+10));
        }
    }
}
