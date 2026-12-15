package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.*;
import com.shatteredpixel.shatteredpixeldungeon.items.*;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.Bag;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfHealing;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfShielding;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.*;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.*;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Blocking;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.*;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.*;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.watabou.utils.Bundle;
import org.junit.Test;
import java.util.ArrayList;

import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

public class PhysicalTransmutationTest extends HeadlessDungeon {
    private static CoopSession open(int seat) {
        CoopSession g=CoopSession.open(572,11,HeroClass.WARRIOR);
        g.join(22,HeroClass.WARRIOR);
        CoopMageTest.encounter(g,seat);
        return g;
    }

    private static ScrollOfTransmutation page(CoopSession g,int seat,boolean known) {
        ScrollOfTransmutation scroll=new ScrollOfTransmutation();
        if (known) scroll.identify();
        assertEquals(known,scroll.isKnown());
        MultiAlchemyTest.pick(g,seat,scroll.quantity(2));
        return scroll;
    }

    static StagedInput stage(CoopSession g,int seat,String name) {
        if (name.startsWith("readingmorphart") || name.startsWith("readingmorphspent"))
            return ArtifactExchangeTest.stage(g,seat,name);
        CoopMageTest.encounter(g,seat);
        var reader=g.hero(seat);
        if (name.startsWith("readingmorphupper")) reader.STR=20;
        MeleeWeapon dagger=name.startsWith("readingmorpht") ? new HandAxe() : new Dagger();
        if (name.startsWith("readingmorphupper")) dagger=name.contains("three") ? new Sword() : name.contains("four") ? new Longsword() : new Greatsword();
        dagger.identify();
        MultiAlchemyTest.pick(g,seat,dagger);
        assertTrue(step(g,EQUIP,0,dagger));
        SewerBeeTest.offer(g,seat);
        ScrollOfTransmutation scroll=page(g,seat,false);
        if (name.startsWith("readingmorphstart") || name.startsWith("readingmorphtier")) return new StagedInput(g,"READ_SCROLL",0);
        assertTrue(step(g,READ_SCROLL,0,scroll));
        return new StagedInput(g,"SCROLL_TARGET",0);
    }

    static boolean published(CoopSession g,int seat,String name) {
        var hero=g.hero(seat);
        var page=hero.belongings.getItem(ScrollOfTransmutation.class);
        if (page==null || page.quantity()!=1 || !page.isKnown()) return false;
        if (name.startsWith("readingmorphart") || name.startsWith("readingmorphspent"))
            return ArtifactExchangeTest.published(g,seat,name);
        if (name.startsWith("readingmorphupper")) {
            var current=hero.belongings.weapon;
            int tier=name.contains("three")?3:name.contains("four")?4:5;
            return g.reading(seat)==null && current instanceof MeleeWeapon && !(current instanceof Sword)
                    && !(current instanceof Longsword) && !(current instanceof Greatsword)
                    && ((MeleeWeapon)current).tier==tier && g.ownership.owner(current)==g.player(seat);
        }
        if (name.startsWith("readingmorphtwo")) return g.reading(seat)==null
                && hero.belongings.weapon instanceof MeleeWeapon && !(hero.belongings.weapon instanceof HandAxe)
                && ((MeleeWeapon)hero.belongings.weapon).tier==2 && g.ownership.owner(hero.belongings.weapon)==g.player(seat);
        if (name.startsWith("readingmorphstart")) return g.reading(seat)!=null
                && g.reading(seat).phase().equals("CONSUMED") && hero.belongings.weapon instanceof Dagger;
        return g.reading(seat)==null && !(hero.belongings.weapon instanceof Dagger)
                && g.ownership.owner(hero.belongings.weapon)==g.player(seat);
    }

    @Test public void knownAndSpentPagesKeepOwnerTargetAndOnlyOneChargeAcrossRestore() throws Exception {
        for (int seat=0;seat<2;seat++) for(boolean known:new boolean[]{false,true}) {
            Bundle save;
            long id;
            Class<?> replacement;
            try(CoopSession g=open(seat)) {
                var hero=g.hero(seat);
                var page=page(g,seat,known);
                var sword=(MeleeWeapon)hero.belongings.weapon;
                sword.upgrade();
                sword.enchantment=new Blocking();
                sword.augment=Weapon.Augment.SPEED;
                sword.cursed=true;
                sword.cursedKnown=true;
                id=g.ownership.identity(sword);
                assertTrue(step(g,READ_SCROLL,0,page));
                assertEquals(known?2:1,page.quantity());
                assertFalse(step(g,SCROLL_TARGET,0,g.hero(1-seat).belongings.weapon));
                assertFalse(step(g,SCROLL_TARGET,0,hero.belongings.armor));
                assertNull(ProjectionChecks.decodedSeat(g,1-seat).source.rows.get("scrollkey"));
                assertEquals(known?2:1,page.quantity());
                save=g.checkpoint();
            }
            try(CoopSession g=CoopSession.restore(save)) {
                var h=g.hero(seat);
                var old=h.belongings.weapon;
                int lvl=old.trueLevel();
                long turn=g.turn();
                assertTrue(step(g,SCROLL_TARGET,0,old));
                var result=(MeleeWeapon)h.belongings.weapon;
                assertNotEquals(old.getClass(),result.getClass());
                replacement=result.getClass();
                assertEquals(lvl,result.trueLevel());
                assertEquals(Weapon.Augment.SPEED,result.augment);
                assertTrue(result.enchantment instanceof Blocking);
                assertTrue(result.cursed);
                assertEquals(id,g.ownership.identity(result));
                assertEquals(g.player(seat),g.ownership.owner(result));
                assertNull(g.carrierOf(old));
                assertEquals(1,h.belongings.getItem(ScrollOfTransmutation.class).quantity());
                assertTrue(g.turn()>turn);
                save=g.checkpoint();
            }
            try(CoopSession g=CoopSession.restore(save)) {
                assertEquals(replacement,g.hero(seat).belongings.weapon.getClass());
                assertEquals(id,g.ownership.identity(g.hero(seat).belongings.weapon));
                assertTrue(step(g,WAIT,0,null));
            }
        }
    }

    @Test public void oneSplitFallsAtFullPackAndCanOnlyBeReclaimedByItsOriginalOwner() {
        for(int seat=0;seat<2;seat++) {
            Bundle save;
            long id;
            try(CoopSession g=open(seat)) {
                var h=g.hero(seat);
                var bag=h.belongings.backpack;
                for (var item:new ArrayList<>(bag.items)) if(item instanceof Bag) item.detachAll(bag);
                var potion=new PotionOfHealing().quantity(3);
                MultiAlchemyTest.pick(g,seat,potion);
                long stack=g.ownership.identity(potion);
                var scroll=page(g,seat,true);
                while(new Ankh().collect(bag)) {}
                assertTrue(step(g,READ_SCROLL,0,scroll));
                assertTrue(step(g,SCROLL_TARGET,0,potion));
                assertEquals(2,potion.quantity());
                assertEquals(stack,g.ownership.identity(potion));
                Item result=Dungeon.level.heaps.get(h.pos).peek();
                assertTrue(result instanceof PotionOfShielding);
                assertEquals(1,result.quantity());
                id=g.ownership.identity(result);
                assertNotEquals(stack,id);
                assertEquals(g.player(seat),g.ownership.owner(result));
                assertFalse(result.collect(g.hero(1-seat).belongings.backpack));
                save=g.checkpoint();
            }
            try(CoopSession g=CoopSession.restore(save)) {
                var h=g.hero(seat);
                var result=Dungeon.level.heaps.get(h.pos).peek();
                assertEquals(id,g.ownership.identity(result));
                h.belongings.getItem(Ankh.class).detachAll(h.belongings.backpack);
                SewerBeeTest.offer(g,seat);
                assertTrue(step(g,PICK_UP,h.pos,result));
                assertSame(h,g.carrierOf(result));
            }
        }
    }

    @Test public void onlyOwnersMightRingIsReplacedAndItsBonusIsRemoved() {
        for(int seat=0;seat<2;seat++) try (CoopSession g=open(seat)) {
            var h=g.hero(seat);
            int ht=h.HT, peer=g.hero(1-seat).HT;
            var ring=new RingOfMight();
            ring.upgrade(3);
            ring.identify();
            MultiAlchemyTest.pick(g,seat,ring);
            assertTrue(step(g,EQUIP,0,ring));
            SewerBeeTest.offer(g,seat);
            assertTrue(h.HT>ht);
            long id=g.ownership.identity(ring);
            assertTrue(step(g,READ_SCROLL,0,page(g,seat,true)));
            assertTrue(step(g,SCROLL_TARGET,0,ring));
            assertFalse(h.belongings.ring instanceof RingOfMight);
            assertEquals(3,h.belongings.ring.trueLevel());
            assertEquals(id,g.ownership.identity(h.belongings.ring));
            assertEquals(ht,h.HT);
            assertEquals(peer,g.hero(1-seat).HT);
            g.checkpoint();
        }
    }

    @Test public void upgradedMissileSetMovesAsOneLot() {
        for(int seat=0;seat<2;seat++) try(CoopSession g=open(seat)) {
            var h=g.hero(seat);
            var knives=new ThrowingKnife();
            MultiAlchemyTest.pick(g,seat,knives.quantity(4));
            knives.upgradeForSeat(h);
            long id=g.ownership.identity(knives);
            int count=knives.quantity();
            assertTrue(step(g,READ_SCROLL,0,page(g,seat,false)));
            assertTrue(step(g,SCROLL_TARGET,0,knives));
            assertFalse(h.belongings.contains(knives));
            assertEquals(Integer.valueOf(Integer.MAX_VALUE),h.buff(MissileWeapon.UpgradedSetTracker.class).levelThresholds.get(knives.setID));
            int found=0;
            for (var item:h.belongings) if (g.ownership.identity(item)==id) {
                found++;
                assertTrue(item instanceof MissileWeapon);
                assertFalse(item instanceof ThrowingKnife);
                assertEquals(count,item.quantity());
                assertEquals(knives.trueLevel(),item.trueLevel());
            }
            assertEquals(1,found);
            g.checkpoint();
        }
    }

    @Test public void secondarySlotStaysSecondaryForTheActualChampion() {
        for (int seat=0;seat<2;seat++) {
            Bundle save;
            long primary,secondary;
            try (CoopSession g=CoopSession.open(572,11,HeroClass.DUELIST)) {
                g.join(22,HeroClass.DUELIST);
                CoopMageTest.encounter(g,seat);
                var h=TierGrowthTest.prepare(g,seat,HeroSubClass.CHAMPION,Talent.TWIN_UPGRADES,0);
                Dagger spare=new Dagger();
                spare.identify();
                MultiAlchemyTest.pick(g,seat,spare);
                assertTrue(step(g,EQUIP_SECOND,0,spare));
                SewerBeeTest.offer(g,seat);
                primary=g.ownership.identity(h.belongings.weapon);
                secondary=g.ownership.identity(spare);
                assertTrue(step(g,READ_SCROLL,0,page(g,seat,true)));
                assertTrue(step(g,SCROLL_TARGET,0,spare));
                assertFalse(h.belongings.secondWep instanceof Dagger);
                save=g.checkpoint();
            }
            try(CoopSession g=CoopSession.restore(save)) {
                assertEquals(primary,g.ownership.identity(g.hero(seat).belongings.weapon));
                assertEquals(secondary,g.ownership.identity(g.hero(seat).belongings.secondWep));
                assertNull(g.hero(1-seat).belongings.secondWep);
            }
        }
    }

    @Test public void isolatedArtifactConversionDropsBothPiecesOnceAndRejectsALinkedGhost() {
        for (int seat=0;seat<2;seat++) {
            Bundle save;
            long weaponId,armorId;
            try (CoopSession g=open(seat)) {
                RoseCompanionTest.completeQuestFixture();
                var h=g.hero(seat);
                var rose=new DriedRose();
                rose.identify();
                var sword=new Dagger();
                var armor=new com.shatteredpixel.shatteredpixeldungeon.items.armor.ClothArmor();
                for(Item item:new Item[]{rose,sword,armor}) MultiAlchemyTest.pick(g,seat,item.identify());
                weaponId=g.ownership.identity(sword);
                armorId=g.ownership.identity(armor);
                assertTrue(rose.changeOutfit(h,true,sword));
                assertTrue(rose.changeOutfit(h,false,armor));
                assertFalse(CoopTransmutation.accepts(h,rose,false));
                assertNotNull(ScrollOfTransmutation.changeItem(rose));
                assertNull(rose.ghostWeapon());
                assertNull(rose.ghostArmor());
                assertNull(Dungeon.level.heaps.get(g.hero(1-seat).pos));
                rose.detachAll(h.belongings.backpack);
                save=g.checkpoint();
            }
            try (CoopSession g=CoopSession.restore(save)) {
                var loot=Dungeon.level.heaps.get(g.hero(seat).pos).items;
                assertEquals(2,loot.size());
                for (Item item:loot) {
                    assertEquals(item instanceof Dagger?weaponId:armorId,g.ownership.identity(item));
                    assertEquals(g.player(seat),g.ownership.owner(item));
                }
            }
            try (CoopSession g=open(seat)) {
                RoseCompanionTest.stage(g,seat,"rosedirect");
                var h=g.hero(seat);
                var rose=h.belongings.getItem(DriedRose.class);
                assertNull(ScrollOfTransmutation.changeItem(rose));
                assertTrue(RoseCompanionTest.published(g,seat,"rosesummon"));
            }
        }
    }
}
