package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Blindness;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.UnstableSpellbook;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTransmutation;
import com.watabou.utils.Bundle;

import java.util.Arrays;
import java.util.HashSet;
import static org.junit.Assert.*;

/** Native item comparison in isolated slots, before exposing cooperative READ or ADD. */
public class SpellbookComparison extends HeadlessDungeon {
    private static Bundle state(UnstableSpellbook book) {
        Bundle fields = new Bundle();
        book.storeInBundle(fields);
        return fields;
    }

    private static void gates(UnstableSpellbook book, Hero owner, Hero peer) {
        assertTrue(book.actions(owner).contains(UnstableSpellbook.AC_ADD));
        assertTrue(book.actions(owner).contains(UnstableSpellbook.AC_READ));
        assertFalse(book.actions(peer).contains(UnstableSpellbook.AC_READ));
        assertFalse(book.actions(peer).contains(UnstableSpellbook.AC_ADD));
        float partial = state(book).getFloat("partialcharge");
        int charge = state(book).getInt("charge");
        book.cursed = true;
        assertFalse(book.actions(owner).contains(UnstableSpellbook.AC_ADD));
        assertFalse(book.actions(owner).contains(UnstableSpellbook.AC_READ));
        book.charge(owner, 10);
        assertEquals(charge, state(book).getInt("charge"));
        assertEquals(partial, state(book).getFloat("partialcharge"), 0);
        book.cursed = false;
        Buff.affect(owner, MagicImmune.class);
        assertFalse(book.actions(owner).contains(UnstableSpellbook.AC_READ));
        assertFalse(book.actions(owner).contains(UnstableSpellbook.AC_ADD));
        book.charge(owner, 10);
        assertEquals(charge, state(book).getInt("charge"));
        assertEquals(partial, state(book).getFloat("partialcharge"), 0);
        Buff.detach(owner, MagicImmune.class);
        Buff.affect(owner, Blindness.class);
        book.execute(owner, UnstableSpellbook.AC_READ);
        assertEquals(charge, state(book).getInt("charge"));
        Buff.detach(owner, Blindness.class);
    }

    public static void main(String[] args) throws Exception {
        SpellbookComparison fixture = new SpellbookComparison();
        fixture.temporary.create();
        fixture.startBackend();
        try (CoopSession game = CoopSession.open(572, 11, HeroClass.WARRIOR)) {
            game.join(22, HeroClass.WARRIOR);
            Bundle pair = new Bundle();
            for (int seat = 0; seat < 2; seat++) {
                Hero hero = game.hero(seat);
                UnstableSpellbook book = new UnstableSpellbook();
                hero.belongings.artifact = book; // Isolated native menu and effect fixture.
                book.upgrade(3 + seat);
                book.charge(hero, 5 + seat);
                Bundle fields = state(book);
                Class<?>[] pages = fields.getClassArray("scrolls");
                assertTrue(pages.length >= 2);
                assertFalse(Arrays.asList(pages).contains(ScrollOfTransmutation.class));
                assertEquals(pages.length, new HashSet<>(Arrays.asList(pages)).size());
                gates(book, hero, game.hero(1-seat));
                pair.put("book" + seat, book);
                UnstableSpellbook loaded = (UnstableSpellbook)pair.get("book" + seat);
                assertEquals(book.level(), loaded.level());
                assertArrayEquals(pages, state(loaded).getClassArray("scrolls"));
                assertEquals(2, state(loaded).getInt("charge"));
                assertEquals((5+seat)*0.1f, state(loaded).getFloat("partialcharge"), 0.0001f);
                System.out.printf("PASS seat=%d level=%d pages=%d charge=%d partial=%.2f first=%s second=%s%n",
                        seat, loaded.level(), pages.length, state(loaded).getInt("charge"),
                        state(loaded).getFloat("partialcharge"), pages[0].getSimpleName(), pages[1].getSimpleName());
            }
        } finally {
            fixture.stopBackend();
            fixture.temporary.delete();
        }
    }
}
