package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.UnstableSpellbook;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.*;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.*;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Dagger;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

/** One ordinary draw per trial from an independently sampled initial RNG state. */
public final class SpellbookChoiceMatrix extends HeadlessDungeon {
    private static CoopSession room(int seat) {
        CoopSession g=CoopSession.open(572,11,HeroClass.WARRIOR);
        g.join(22,HeroClass.WARRIOR);
        CoopMageTest.encounter(g,seat);
        return g;
    }

    private static UnstableSpellbook draw(CoopSession game,int seat,Class<? extends Scroll> type,int seed) {
        UnstableSpellbook book=new UnstableSpellbook();
        Bundle config=new Bundle();
        book.storeInBundle(config);
        config.put("scrolls", Arrays.stream(config.getClassArray("scrolls"))
                .filter(c -> c!=type).toArray(Class[]::new));
        book.restoreFromBundle(config);
        MultiAlchemyTest.pick(game,seat,book);
        assertTrue(step(game,EQUIP,0,book));
        SewerBeeTest.offer(game,seat);
        game.beginBookTrial();
        Random.pushGenerator(seed);
        try { assertTrue(step(game,BOOK_READ,0,book)); }
        finally { Random.popGenerator(); }
        return book;
    }

    // A real vote on the entrance to a parked floor must not double as consent to spend a book charge.
    private static void passageAtEntrance(int seat,int seed) throws Exception {
        Bundle snapshot;
        long source;
        try (CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
            game.join(22,HeroClass.WARRIOR);
            SewerSpecialActorTest.atGate(game,Dungeon.level.exit());
            CoopFloorsTest.cross(game);
            assertEquals(2,Dungeon.depth);
            assertTrue(game.stairs.hasParkedFloor());
            assertTrue(Dungeon.interfloorTeleportAllowed());
            UnstableSpellbook book=draw(game,seat,ScrollOfTeleportation.class,seed);
            source=game.ownership.identity(book);
            assertEquals(1,book.charges());
            CoopReading choice=game.reading(seat);
            assertTrue(choice.key(true).endsWith("scrollofpassage"));
            int cell=game.stairs.stair();
            assertEquals(Dungeon.level.entrance(),cell);
            assertTrue(game.stairs.consent(1-seat,game.turn(),cell,false));
            assertTrue(game.stairs.agreed());
            assertTrue(step(game,BOOK_CHOOSE,1,null));
            assertFalse(game.stairs.agreed());
            assertEquals(1,game.proposedPassage());
            assertFalse(step(game,TRAVEL,cell,null));
            assertSame(choice,game.reading(seat));
            assertEquals(1,book.charges());
            assertEquals(2,Dungeon.depth);
            snapshot=game.checkpoint();
        }
        try (CoopSession game=CoopSession.restore(snapshot)) {
            assertFalse(game.stairs.agreed());
            assertTrue(game.stairs.hasParkedFloor());
            assertEquals(2,Dungeon.depth);
            UnstableSpellbook book=game.hero(seat).belongings.getItem(UnstableSpellbook.class);
            assertEquals(source,game.ownership.identity(book));
            assertEquals(1,book.charges());
            assertTrue(game.reading(seat).key(true).endsWith("scrollofpassage"));
            assertFalse(step(game,BOOK_CHOOSE,1,null));
            assertEquals(1,game.proposedPassage());
            assertTrue(game.act(game.player(1-seat),game.turn(),PASSAGE_DECLINE,1,null));
            assertTrue(ScrollOfTeleportation.safeForParty(game.hero(seat)));
            assertTrue(step(game,BOOK_CHOOSE,0,null));
            assertNull(game.reading(seat));
            assertEquals(2,Dungeon.depth);
            System.out.printf("PASSAGE_BOUNDARY seat=%d parked=true stairVoteReused=false firstChargeRetained=true regularResolved=true%n",seat);
        }
    }

    // The old 578 deadlock has its original before-images in Reading29Writer.
    private static void blockedChoice(int seat, int seed) throws Exception {
        Bundle snapshot;
        try (CoopSession game=CoopSession.open(578,11,HeroClass.WARRIOR)) {
            game.join(22,HeroClass.WARRIOR);
            CoopMageTest.encounter(game,seat);
            UnstableSpellbook book=draw(game,seat,ScrollOfTeleportation.class,seed);
            assertEquals(1,book.charges());
            assertTrue(ScrollOfTeleportation.safeForParty(game.hero(seat)));
            snapshot=game.checkpoint();
        }
        try (CoopSession game=CoopSession.restore(snapshot)) {
            long turn=game.turn();
            CoopReading choice=game.reading(seat);
            assertTrue(choice.key(true).endsWith("scrollofpassage"));
            assertFalse(step(game,SCROLL_CANCEL,0,null));
            assertFalse(step(game,WAIT,0,null));
            assertTrue(step(game,BOOK_CHOOSE,0,null));
            assertTrue(game.turn()>turn);
            assertNull(game.reading(seat));
            assertEquals(1,game.hero(seat).belongings.getItem(UnstableSpellbook.class).charges());
            assertTrue(step(game,WAIT,0,null));
            System.out.printf("RESOLVED seat=%d seed=578 retainedDraw=true remainingCharge=1%n",seat);
        }
    }

    private static void verify(int seat, Class<? extends Scroll> type, int seed, int option) throws Exception {
        Bundle image;
        long id;
        try (CoopSession game=room(seat)) {
            UnstableSpellbook book=draw(game,seat,type,seed);
            id=game.ownership.identity(book);
            assertEquals(1,book.charges());
            assertNull(game.reading(1-seat));
            assertTrue(game.reading(seat).key(false).endsWith(type.getSimpleName().toLowerCase(Locale.ROOT)));
            assertFalse(step(game,BOOK_READ,0,book));
            assertFalse(step(game,SCROLL_CANCEL,0,null));
            image=game.checkpoint();
        }
        try (CoopSession game=CoopSession.restore(image)) {
            Hero h=game.hero(seat);
            UnstableSpellbook book=h.belongings.getItem(UnstableSpellbook.class);
            assertEquals(id,game.ownership.identity(book));
            Class<?> effect=option==0 ? type : ExoticScroll.regToExo.get(type);
            String before=game.reading(seat).key(option==1);
            assertTrue(before.endsWith(effect.getSimpleName().toLowerCase(Locale.ROOT)));
            assertFalse(ProjectionChecks.decodedSeat(game,1-seat).source.rows.containsKey("scrollalt"));
            assertTrue(step(game,BOOK_CHOOSE,option,null));
            if (effect==ScrollOfPassage.class) {
                assertEquals(1,book.charges());
                assertEquals(1,game.proposedPassage());
                assertTrue(game.act(game.player(1-seat),game.turn(),PASSAGE_ACCEPT,1,null));
                assertEquals(1,Dungeon.depth);
                assertFalse(game.stairs.hasParkedFloor());
            }
            boolean cancelled=game.reading(seat)!=null && !game.reading(seat).aiming();
            if (effect==ScrollOfIdentify.class || effect==ScrollOfRemoveCurse.class) {
                assertEquals("ANONYMOUS",game.reading(seat).phase());
                assertTrue(step(game,SCROLL_CANCEL,0,null));
            }
            if (effect==ScrollOfSirensSong.class) {
                assertTrue(game.reading(seat).aiming());
                assertTrue(step(game,SCROLL_AIM,h.pos+3,null));
                assertTrue(CoopReadingTest.published(game,seat,"readingsirenhit"));
            }
            assertNull(game.reading(seat));
            assertTrue(book.charges()<=1-option);
            assertNull(h.belongings.getItem(Scroll.class));
            assertNotNull(game.checkpoint());
            System.out.printf((cancelled ? "TARGET_CANCEL" : "EFFECT")+" seat=%d seed=%d effect=%s option=%d charges=%d%n",
                    seat,seed,effect.getSimpleName(),option,book.charges());
        }
    }

    // Keep the original cancellation matrix. Independently test actually applying each
    // inventory effect to an owned item from the restored anonymous selection.
    private static void applyInventory(int seat, Class<? extends Scroll> type, int seed) throws Exception {
        Bundle save;
        boolean identify=type==ScrollOfIdentify.class;
        long targetId, bookId;
        boolean known;
        try (CoopSession game=room(seat)) {
            Dagger blade=new Dagger();
            blade.cursed=true;
            blade.levelKnown=blade.cursedKnown=false;
            MultiAlchemyTest.pick(game,seat,blade);
            targetId=game.ownership.identity(blade);
            known=type.getDeclaredConstructor().newInstance().isKnown();
            UnstableSpellbook book=draw(game,seat,type,seed);
            bookId=game.ownership.identity(book);
            assertTrue(game.reading(seat).key(false).endsWith(type.getSimpleName().toLowerCase(Locale.ROOT)));
            assertTrue(step(game,BOOK_CHOOSE,0,null));
            assertEquals("ANONYMOUS",game.reading(seat).phase());
            assertEquals(1,book.charges());
            save=game.checkpoint();
        }
        try (CoopSession game=CoopSession.restore(save)) {
            Hero hero=game.hero(seat);
            Dagger blade=hero.belongings.getItem(Dagger.class);
            UnstableSpellbook book=hero.belongings.getItem(UnstableSpellbook.class);
            assertEquals(bookId,game.ownership.identity(book));
            assertEquals(targetId,game.ownership.identity(blade));
            assertTrue(blade.cursed);
            assertFalse(blade.levelKnown);
            assertFalse(step(game,SCROLL_TARGET,0,game.hero(1-seat).belongings.weapon()));
            assertTrue(step(game,SCROLL_TARGET,0,blade));
            assertTrue(blade.cursedKnown);
            assertEquals(identify,blade.levelKnown);
            assertEquals(identify,blade.cursed);
            assertEquals(known,type.getDeclaredConstructor().newInstance().isKnown());
            assertEquals(1,book.charges());
            assertNull(hero.belongings.getItem(Scroll.class));
            assertNull(game.reading(seat));
            save=game.checkpoint();
        }
        try (CoopSession game=CoopSession.restore(save)) {
            Dagger blade=game.hero(seat).belongings.getItem(Dagger.class);
            assertEquals(targetId,game.ownership.identity(blade));
            assertEquals(game.player(seat),game.ownership.owner(blade));
            assertEquals(identify,blade.cursed);
            assertEquals(identify,blade.levelKnown);
            assertTrue(step(game,WAIT,0,null));
            System.out.printf("TARGET_EFFECT seat=%d seed=%d effect=%s book=%d blade=%d known=%b%n",
                    seat,seed,type.getSimpleName(),bookId,targetId,known);
        }
    }

    private static void previouslyRejectedFloor(int seat) {
        try (CoopSession game=CoopSession.open(578,11,HeroClass.WARRIOR)) {
            game.join(22,HeroClass.WARRIOR);
            CoopReadingTest.stage(game,seat,"readingtele"+seat);
            Hero h=game.hero(seat);
            int origin=h.pos;
            long turn=game.turn();
            Scroll page=h.belongings.getItem(ScrollOfTeleportation.class);
            assertNotNull(page);
            assertTrue(ScrollOfTeleportation.safeForParty(game.hero(seat)));
            assertTrue(step(game,READ_SCROLL,0,page));
            assertNotEquals(origin,h.pos);
            assertTrue(game.turn()>turn);
            assertNull(h.belongings.getItem(ScrollOfTeleportation.class));
            System.out.println("NATIVE_DRAW seed=578 seat="+seat+" moved, consumed scroll and time");
        }
    }

    public static void main(String[] args) throws Exception {
        SpellbookChoiceMatrix test=new SpellbookChoiceMatrix();
        test.temporary.create();
        test.startBackend();
        try {
            previouslyRejectedFloor(0);
            previouslyRejectedFloor(1);
            Map<Class<? extends Scroll>,Integer> seeds=new LinkedHashMap<>();
            try (CoopSession game=room(0)) {
                for (int seed=0;seed<512;seed++) {
                    Random.pushGenerator(seed);
                    try { seeds.putIfAbsent(UnstableSpellbook.drawScroll().getClass(),seed); }
                    finally { Random.popGenerator(); }
                }
            }
            assertEquals(10,seeds.size());
            for (int seat=0;seat<2;seat++) {
                int seed=seeds.get(ScrollOfTeleportation.class);
                passageAtEntrance(seat,seed);
                blockedChoice(seat,seed);
                applyInventory(seat,ScrollOfIdentify.class,seeds.get(ScrollOfIdentify.class));
                applyInventory(seat,ScrollOfRemoveCurse.class,seeds.get(ScrollOfRemoveCurse.class));
            }
            for (var entry:seeds.entrySet()) for (int seat=0;seat<2;seat++) for (int option=0;option<2;option++) {
                System.out.println("CHECK "+entry+" "+seat+"/"+option);
                verify(seat,entry.getKey(),entry.getValue(),option);
            }
        } finally { test.stopBackend();test.temporary.delete(); }
    }
}
