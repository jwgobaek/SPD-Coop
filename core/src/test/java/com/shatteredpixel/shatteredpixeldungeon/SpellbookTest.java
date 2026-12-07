package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.UnstableSpellbook;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTransmutation;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfUpgrade;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.watabou.utils.Bundle;
import com.watabou.utils.Reflection;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Amok;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Dread;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.RecallInscription;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.HolyTome;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfRage;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTerror;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ScrollOfDread;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Random;
import org.junit.Test;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

public class SpellbookTest extends HeadlessDungeon {
    private static Bundle state(UnstableSpellbook book) {
        Bundle state = new Bundle();
        book.storeInBundle(state);
        return state;
    }

    private static int position(Hero hero, Item item) {
        int order = 0;
        for (Item candidate : hero.belongings) {
            order++;
            if (candidate == item) return order;
        }
        throw new AssertionError("Scroll absent from wearer's inventory");
    }

    private static Scroll page(CoopSession game, int seat, UnstableSpellbook book, int index) {
        Class type = state(book).getClassArray("scrolls")[index];
        Scroll scroll = (Scroll)Reflection.newInstance(type);
        scroll.identify();
        scroll.quantity(2);
        MultiAlchemyTest.pick(game,seat,scroll);
        return (Scroll)game.hero(seat).belongings.getItem(type);
    }

    static StagedInput stage(CoopSession game, int seat, String feature) {
        if (feature.startsWith("physicaldread")) {
            int pot = MultiAlchemyTest.station(game,seat);
            var source = new ScrollOfTerror();
            source.identify(false);
            MultiAlchemyTest.pick(game,seat,source);
            Dungeon.energy=6;
            assertTrue(CoopFloorsTest.step(game,BREW_EXOTIC,pot,source));
            SewerBeeTest.offer(game,seat);
            return new StagedInput(game,"READ_SCROLL",0);
        }
        CoopMageTest.encounter(game,seat);
        if (feature.startsWith("physicalrage")) {
            MultiAlchemyTest.pick(game,seat,new ScrollOfRage());
            return new StagedInput(game,"READ_SCROLL",0);
        }
        Hero hero = game.hero(seat);
        UnstableSpellbook book = new UnstableSpellbook();
        MultiAlchemyTest.pick(game,seat,book);
        assertTrue(CoopFloorsTest.step(game,EQUIP,0,book));
        Scroll scroll = page(game,seat,book,seat);
        return new StagedInput(game,"BOOK_ADD",position(hero,scroll));
    }

    static boolean published(CoopSession game, int seat, String feature) {
        Hero hero = game.hero(seat);
        UnstableSpellbook book = hero.belongings.getItem(UnstableSpellbook.class);
        if (feature.startsWith("physicaldread")) return hero.belongings.getItem(ScrollOfDread.class)==null && Dungeon.energy==0
                && Dungeon.level.mobs.stream().anyMatch(m -> m.buff(Dread.class)!=null && m.buff(Dread.class).object==hero.id());
        if (feature.startsWith("physicalrage")) return hero.belongings.getItem(ScrollOfRage.class)==null
                && Dungeon.level.mobs.stream().anyMatch(m -> m.buff(Amok.class)!=null);
        return book != null && book.isEquipped(hero) && game.ownership.owner(book)==game.player(seat)
                && book.level()==1 && state(book).getClassArray("scrolls").length==9
                && hero.buff(UnstableSpellbook.bookRecharge.class)!=null;
    }

    static String signature(CoopSession game, int seat) {
        Hero hero = game.hero(seat);
        UnstableSpellbook book = hero.belongings.getItem(UnstableSpellbook.class);
        Bundle data = state(book);
        return game.turn()+"/"+game.ownership.identity(book)+"/"+book.level()+"/"
                +Arrays.toString(data.getClassArray("scrolls"))+"/"+book.charges()+"/"
                +data.getFloat("partialcharge")+"/"+hero.buff(UnstableSpellbook.bookRecharge.class).id();
    }

    @Test public void indexedPageConsumesOneOwnedUnitAndRestoresTheSameBook() throws Exception {
        for (int seat=0;seat<2;seat++) {
            Bundle save;
            String signature;
            long scrollId;
            Class scrollType;
            try (CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
                game.join(22,HeroClass.WARRIOR);
                stage(game,seat,"bookadd");
                Hero hero=game.hero(seat);
                UnstableSpellbook book=hero.belongings.getItem(UnstableSpellbook.class);
                Class[] index=state(book).getClassArray("scrolls");
                scrollType=index[seat];
                Item scroll=hero.belongings.getItem(scrollType);
                scrollId=game.ownership.identity(scroll);
                Scroll later=page(game,seat,book,2);
                assertFalse(CoopFloorsTest.step(game,BOOK_ADD,position(hero,later),book));
                book.cursed=true;
                assertFalse(CoopFloorsTest.step(game,BOOK_ADD,position(hero,scroll),book));
                book.cursed=false;
                Buff.affect(hero,MagicImmune.class);
                assertFalse(CoopFloorsTest.step(game,BOOK_ADD,position(hero,scroll),book));
                hero.buff(MagicImmune.class).detach();
                assertEquals(2,scroll.quantity());
                var own=ProjectionChecks.decodedSeat(game,seat);
                assertTrue(own.belongings.stream().anyMatch(i -> own.actions(i).contains("BOOK_ADD")));
                assertTrue(own.source.rows.entrySet().stream().anyMatch(e -> e.getKey().startsWith("bookpage")
                        && e.getValue().equals(Integer.toString(position(hero,scroll)))));
                assertFalse(ProjectionChecks.decodedSeat(game,1-seat).source.rows.keySet().stream()
                        .anyMatch(k -> k.startsWith("book")));
                assertTrue(CoopFloorsTest.step(game,BOOK_ADD,position(hero,scroll),book));
                assertFalse(Arrays.asList(state(book).getClassArray("scrolls")).contains(scrollType));
                assertEquals(1,scroll.quantity());
                assertTrue(published(game,seat,"bookadd"));
                signature=signature(game,seat);
                save=game.checkpoint();
            }
            try (CoopSession game=CoopSession.restore(save)) {
                assertEquals(signature,signature(game,seat));
                Item scroll=game.hero(seat).belongings.getItem(scrollType);
                assertEquals(scrollId,game.ownership.identity(scroll));
                assertEquals(1,scroll.quantity());
            }
        }
    }

    @Test public void twoEquippedBooksHaveIndependentIndicesAndCannotBeFedByTheirPeer() {
        try (CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
            game.join(22,HeroClass.WARRIOR);
            stage(game,0,"bookadd");
            StagedInput second=stage(game,1,"bookadd");
            UnstableSpellbook first=game.hero(0).belongings.getItem(UnstableSpellbook.class);
            UnstableSpellbook other=game.hero(1).belongings.getItem(UnstableSpellbook.class);
            Class[] before=state(first).getClassArray("scrolls");
            assertFalse(CoopFloorsTest.step(game,BOOK_ADD,second.cell,first));
            assertTrue(CoopFloorsTest.step(game,BOOK_ADD,second.cell,other));
            assertArrayEquals(before,state(first).getClassArray("scrolls"));
            assertEquals(0,first.level());
            assertEquals(1,other.level());
        }
    }

    @Test public void nativeBookDrawIncludesAllTenEligibleScrollsAndCreatesNoInventoryItem() {
        try (CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
            game.join(22,HeroClass.WARRIOR);
            UnstableSpellbook book=new UnstableSpellbook();
            Set<Class> expected=new HashSet<>(Arrays.asList(state(book).getClassArray("scrolls")));
            Set<Class> drawn=new HashSet<>();
            for (int i=0;i<512;i++) {
                Scroll roll=UnstableSpellbook.drawScroll();
                assertEquals(0f,roll.talentChance,0f);
                assertFalse(roll instanceof ScrollOfTransmutation || roll instanceof ScrollOfUpgrade);
                assertFalse(game.hero(0).belongings.backpack.contains(roll));
                drawn.add(roll.getClass());
            }
            assertEquals(10,expected.size());
            assertEquals(expected,drawn);
        }
    }

    @Test public void rageBeckonsOffscreenMobsAndTheClericRecallsItOnce() {
        for (int seat=0;seat<2;seat++) {
            try (CoopSession game=CoopSession.open(572,11,HeroClass.CLERIC)) {
                game.join(22,HeroClass.CLERIC);
                var visible=CoopMageTest.encounter(game,seat);
                Hero reader=game.hero(seat);
                reader.lvl=15;
                SewerBeeTest.offer(game,seat);
                assertTrue(CoopFloorsTest.step(game,INVEST_TALENT,Talent.RECALL_INSCRIPTION.ordinal(),null));
                var far=new Rat();
                for (int cell=1;cell<Dungeon.level.length();cell++) {
                    if (Dungeon.level.passable[cell] && !game.knowledge(reader).visible(cell)
                            && Actor.findChar(cell)==null) { far.pos=cell; break; }
                }
                assertTrue(far.pos>0);
                GameScene.add(far,2000);
                var scroll=new ScrollOfRage();
                MultiAlchemyTest.pick(game,seat,scroll);
                assertTrue(CoopFloorsTest.step(game,READ_SCROLL,0,scroll));
                assertTrue(scroll.isKnown());
                assertNotNull(visible.buff(Amok.class));
                assertNull(far.buff(Amok.class));
                Bundle target=new Bundle();
                far.storeInBundle(target);
                assertEquals(reader.pos,target.getInt("target"));
                assertNull(reader.belongings.getItem(ScrollOfRage.class));
                assertTrue(RecallInscription.hasUntargetedScroll(reader));
                assertFalse(RecallInscription.hasUntargetedScroll(game.hero(1-seat)));
                SewerBeeTest.offer(game,seat);
                assertTrue(CoopFloorsTest.step(game,RECALL_INSCRIPTION,reader.pos,reader.belongings.getItem(HolyTome.class)));
                assertFalse(RecallInscription.hasUntargetedScroll(reader));
            }
        }
    }

    @Test public void exoticDreadBrewedFromTerrorScaresOnlyVisibleTargetsForItsActualReader() {
        for (int seat=0;seat<2;seat++) {
            try (CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
                game.join(22,HeroClass.WARRIOR);
                int station=MultiAlchemyTest.station(game,seat);
                Rat rat=(Rat)Dungeon.level.mobs.stream().filter(m -> m instanceof Rat).findFirst().orElseThrow();
                var terror=new ScrollOfTerror();
                terror.identify(false);
                MultiAlchemyTest.pick(game,seat,terror);
                Dungeon.energy=6;
                assertTrue(CoopFloorsTest.step(game,BREW_EXOTIC,station,terror));
                Hero reader=game.hero(seat);
                var dread=reader.belongings.getItem(ScrollOfDread.class);
                assertNotNull(dread);
                SewerBeeTest.offer(game,seat);
                assertTrue(game.knowledge(reader).visible(rat.pos));
                assertTrue(CoopFloorsTest.step(game,READ_SCROLL,0,dread));
                assertEquals(reader.id(),rat.buff(Dread.class).object);
                assertTrue(dread.isKnown());
                assertNull(reader.belongings.getItem(ScrollOfDread.class));
                assertEquals(0,Dungeon.energy);
            }
        }
    }

    @Test public void originalBookChoicePreservesTheRolledPageAndChargesOncePerTier() {
        try (CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
            game.join(22,HeroClass.WARRIOR);
            Hero owner=game.hero(1);
            var rat=CoopMageTest.encounter(game,1);
            // A previously absorbed page in a leveled original book, with two remaining charges.
            UnstableSpellbook book=new UnstableSpellbook();
            Bundle loaded=state(book);
            Class[] pages=Arrays.stream(loaded.getClassArray("scrolls")).filter(c -> c!=ScrollOfTerror.class).toArray(Class[]::new);
            loaded.put("scrolls",pages);
            book.restoreFromBundle(loaded);
            MultiAlchemyTest.pick(game,1,book);
            assertTrue(CoopFloorsTest.step(game,EQUIP,0,book));
            // Find a reproduction seed for Terror using the unchanged generator, without advancing world RNG.
            int seed=0;
            for (;seed<1000;seed++) {
                Random.pushGenerator(seed);
                boolean found;
                try { found=UnstableSpellbook.drawScroll() instanceof ScrollOfTerror; }
                finally { Random.popGenerator(); }
                if (found) break;
            }
            assertTrue(seed<1000);
            Random.pushGenerator(seed);
            Scroll rolled;
            try { rolled=book.beginReading(); } finally { Random.popGenerator(); }
            assertEquals(ScrollOfTerror.class,rolled.getClass());
            assertEquals(1,book.charges());
            assertTrue(book.offersEmpowered(rolled));
            UnstableSpellbook.ExploitHandler pending=new UnstableSpellbook.ExploitHandler();
            pending.scroll=rolled;
            Bundle saved=new Bundle();
            pending.storeInBundle(saved);
            var restored=new UnstableSpellbook.ExploitHandler();
            restored.restoreFromBundle(saved);
            assertEquals(rolled.getClass(),restored.scroll.getClass());
            boolean known=new ScrollOfDread().isKnown();
            ScrollOfDread exotic=(ScrollOfDread)book.empower(restored.scroll);
            assertEquals(0,book.charges());
            assertEquals(0f,exotic.talentChance,0f);
            exotic.readFor(owner);
            assertEquals(owner.id(),rat.buff(Dread.class).object);
            assertEquals(known,new ScrollOfDread().isKnown());
            assertNull(owner.belongings.getItem(ScrollOfDread.class));
        }
    }
}
