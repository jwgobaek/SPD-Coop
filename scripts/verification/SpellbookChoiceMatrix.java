package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.UnstableSpellbook;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.*;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.*;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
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

    private static void verify(int seat, Class<? extends Scroll> type, int seed, int option) throws Exception {
        Bundle image;
        long id;
        try (CoopSession game=room(seat)) {
            Hero h=game.hero(seat);
            UnstableSpellbook book=new UnstableSpellbook();
            Bundle config=new Bundle();
            book.storeInBundle(config);
            config.put("scrolls", Arrays.stream(config.getClassArray("scrolls"))
                    .filter(c -> c!=type).toArray(Class[]::new));
            book.restoreFromBundle(config);
            MultiAlchemyTest.pick(game,seat,book);
            assertTrue(step(game,EQUIP,0,book));
            SewerBeeTest.offer(game,seat);
            id=game.ownership.identity(book);
            game.beginBookTrial();
            Random.pushGenerator(seed);
            try { assertTrue(step(game,BOOK_READ,0,book)); }
            finally { Random.popGenerator(); }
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
            boolean enabled=effect!=ScrollOfPassage.class;
            String before=game.reading(seat).key(option==1);
            assertTrue(before.endsWith(effect.getSimpleName().toLowerCase(Locale.ROOT)));
            assertFalse(ProjectionChecks.decodedSeat(game,1-seat).source.rows.containsKey("scrollalt"));
            assertEquals(enabled,step(game,BOOK_CHOOSE,option,null));
            if (!enabled) {
                assertEquals(1,book.charges());
                assertEquals(before,game.reading(seat).key(true));
                System.out.printf("RESTRICTED seat=%d effect=%s draw-preserved%n",seat,effect.getSimpleName());
                return;
            }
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
            System.out.printf("PASS seat=%d seed=%d effect=%s option=%d charges=%d%n",
                    seat,seed,effect.getSimpleName(),option,book.charges());
        }
    }

    private static void unsafeFloor(int seat) {
        try (CoopSession game=CoopSession.open(578,11,HeroClass.WARRIOR)) {
            game.join(22,HeroClass.WARRIOR);
            CoopReadingTest.stage(game,seat,"readingtele"+seat);
            Hero h=game.hero(seat);
            int origin=h.pos;
            long turn=game.turn();
            Scroll page=h.belongings.getItem(ScrollOfTeleportation.class);
            assertNotNull(page);
            assertFalse(ScrollOfTeleportation.safeForParty());
            assertFalse(step(game,READ_SCROLL,0,page));
            assertEquals(origin,h.pos);
            assertEquals(turn,game.turn());
            assertSame(page,h.belongings.getItem(ScrollOfTeleportation.class));
            assertEquals(1,page.quantity());
            System.out.println("UNSAFE_FLOOR seed=578 seat="+seat+" stayed, retained scroll and turn");
        }
    }

    public static void main(String[] args) throws Exception {
        SpellbookChoiceMatrix test=new SpellbookChoiceMatrix();
        test.temporary.create();
        test.startBackend();
        try {
            unsafeFloor(0);
            unsafeFloor(1);
            Map<Class<? extends Scroll>,Integer> seeds=new LinkedHashMap<>();
            try (CoopSession game=room(0)) {
                for (int seed=0;seed<512;seed++) {
                    Random.pushGenerator(seed);
                    try { seeds.putIfAbsent(UnstableSpellbook.drawScroll().getClass(),seed); }
                    finally { Random.popGenerator(); }
                }
            }
            assertEquals(10,seeds.size());
            for (var entry:seeds.entrySet()) for (int seat=0;seat<2;seat++) for (int option=0;option<2;option++) {
                System.out.println("CHECK "+entry+" "+seat+"/"+option);
                verify(seat,entry.getKey(),entry.getValue(),option);
            }
        } finally { test.stopBackend();test.temporary.delete(); }
    }
}
