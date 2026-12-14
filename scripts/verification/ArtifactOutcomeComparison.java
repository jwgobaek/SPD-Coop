package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.Ankh;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.ClothArmor;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.*;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.Ring;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTransmutation;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Dagger;
import com.watabou.utils.Bundle;
import java.util.*;
import static org.junit.Assert.*;

/** Offline probe. Calls changeItem with real deck state. Never admits an artifact to SCROLL_TARGET. */
public class ArtifactOutcomeComparison extends HeadlessDungeon {
    private static String state(Item item) {
        Bundle saved=new Bundle();
        item.storeInBundle(saved);
        return item.getClass().getSimpleName()+"/"+item.trueLevel()+"/"+item.levelKnown+"/"+item.cursed
                +"/"+item.cursedKnown+"/"+saved.getInt("charge")+"/"+saved.getFloat("partialcharge");
    }

    private static void draws(int seat) throws Exception {
        Set<Class<?>> pool=new HashSet<>(), covered=new HashSet<>();
        var deck=Generator.Category.ARTIFACT;
        for (int i=0;i<deck.classes.length;i++) if (deck.defaultProbs[i]>0) pool.add(deck.classes[i]);
        assertEquals(11,pool.size());
        assertFalse(pool.contains(CloakOfShadows.class));
        assertFalse(pool.contains(HolyTome.class));
        for (int seed=572;seed<582;seed++) {
            Map<Long,String> results=new TreeMap<>();
            Bundle saved;
            try(var game=CoopSession.open(seed,11,HeroClass.WARRIOR)) {
                game.join(22,HeroClass.WARRIOR);
                var hero=game.hero(seat);
                Set<Class<?>> available=new HashSet<>();
                for(int i=0;i<deck.classes.length;i++) if(deck.probs[i]>0) available.add(deck.classes[i]);
                // A class artifact is a source whose type cannot occur as a replacement.
                while (!available.isEmpty()) {
                    var old=new CloakOfShadows();
                    old.transferUpgrade(7);
                    old.levelKnown=true;
                    old.cursedKnown=seat==0;
                    old.cursed=seat==1;
                    assertFalse(CoopTransmutation.accepts(hero,old,false));
                    var item=(Artifact)ScrollOfTransmutation.changeItem(old);
                    assertTrue(available.remove(item.getClass()));
                    var expected=item.getClass().getDeclaredConstructor().newInstance();
                    expected.transferUpgrade(old.visiblyUpgraded());
                    assertEquals(expected.trueLevel(),item.trueLevel());
                    assertEquals(old.cursedKnown,item.cursedKnown);
                    assertEquals(old.cursed,item.cursed);
                    assertEquals(old.levelKnown,item.levelKnown);
                    game.ownership.claim(item,game.player(seat));
                    assertTrue(item.collect(hero.belongings.backpack));
                    results.put(game.ownership.identity(item),state(item));
                    covered.add(item.getClass());
                }
                for(int boost:new int[]{0,5,10}) {
                    Artifact source=new MasterThievesArmband();
                    source.upgrade(boost);
                    source.levelKnown=true;
                    source.cursed=true;
                    source.cursedKnown=false;
                    Item fallback=ScrollOfTransmutation.changeItem(source);
                    assertTrue(fallback instanceof Ring);
                    assertEquals(boost/5,fallback.trueLevel());
                    assertTrue(fallback.cursed && fallback.levelKnown && !fallback.cursedKnown);
                }
                saved=game.checkpoint();
            }
            try(var game=CoopSession.restore(saved)) {
                for(Item item:game.hero(seat).belongings) {
                    long id=game.ownership.identity(item);
                    if(!results.containsKey(id)) continue;
                    assertEquals(results.remove(id),state(item));
                    assertEquals(game.player(seat),game.ownership.owner(item));
                    System.out.println("ARTIFACT seat="+seat+" id="+id+" result="+state(item));
                }
                assertTrue(results.isEmpty());
                assertNull(Generator.randomArtifact());
            }
            if(covered.equals(pool)) break;
        }
        assertEquals(pool,covered);
    }

    private static void fullRose(int seat) {
        long blade,plate,source;
        Bundle saved;
        try(var game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
            game.join(22,HeroClass.WARRIOR);
            CoopMageTest.encounter(game,seat);
            RoseCompanionTest.completeQuestFixture();
            var hero=game.hero(seat);
            var rose=new DriedRose();
            var dagger=new Dagger();
            var armor=new ClothArmor();
            for(Item item:new Item[]{rose,dagger,armor}) MultiAlchemyTest.pick(game,seat,item.identify());
            blade=game.ownership.identity(dagger);
            plate=game.ownership.identity(armor);
            source=game.ownership.identity(rose);
            assertTrue(rose.changeOutfit(hero,true,dagger));
            assertTrue(rose.changeOutfit(hero,false,armor));
            while(new Ankh().collect(hero.belongings.backpack)) {}
            assertFalse(CoopTransmutation.accepts(hero,rose,false));
            Item result=ScrollOfTransmutation.changeItem(rose);
            assertNotNull(result);
            assertNull(rose.ghostWeapon());
            assertNull(rose.ghostArmor());
            assertSame(rose,rose.detachAll(hero.belongings.backpack));
            game.ownership.transform(rose,result);
            assertTrue(result.collect(hero.belongings.backpack));
            assertEquals(source,game.ownership.identity(result));
            saved=game.checkpoint();
        }
        try(var game=CoopSession.restore(saved)) {
            int copies=0;
            for(Item item:game.hero(seat).belongings) {
                long id=game.ownership.identity(item);
                if(id==source) {
                    assertFalse(item instanceof DriedRose);
                    assertEquals(game.player(seat),game.ownership.owner(item));
                    copies++;
                }
                assertTrue(id!=blade && id!=plate);
            }
            assertEquals(1,copies);
            assertNull(Dungeon.level.heaps.get(game.hero(1-seat).pos));
            var gear=Dungeon.level.heaps.get(game.hero(seat).pos).items;
            assertEquals(2,gear.size());
            for(Item piece:gear) {
                assertEquals(piece instanceof Dagger?blade:plate,game.ownership.identity(piece));
                assertFalse(game.ownership.allowed(piece,game.player(1-seat)));
            }
            System.out.printf("FULL_ROSE seat=%d replacement=%d weapon=%d armor=%d%n",seat,source,blade,plate);
        }
    }

    public static void main(String[] args) throws Exception {
        var f=new ArtifactOutcomeComparison();
        f.temporary.create();
        f.startBackend();
        try {
            for(int seat=0;seat<2;seat++) {
                draws(seat);
                fullRose(seat);
            }
        } finally { f.stopBackend(); f.temporary.delete(); }
    }
}
