package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.UnstableSpellbook;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfRemoveCurse;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTeleportation;
import com.watabou.utils.Bundle;
import java.nio.file.Files;
import java.nio.file.Path;

import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

/** One previous-writer image and one continuation per fresh process. */
public final class Reading29Reader extends HeadlessDungeon {
    public static void main(String[] args) throws Exception {
        Reading29Reader test=new Reading29Reader();
        test.temporary.create();
        test.startBackend();
        int seat=Integer.parseInt(args[1]);
        try (var in=Files.newInputStream(Path.of(args[2])); var game=CoopSession.restore(Bundle.read(in))) {
            assertEquals(29,game.checkpoint().getInt("schema"));
            assertEquals(seat,game.activeSeat());
            var hero=game.hero(seat);
            var reading=game.reading(seat);
            assertNull(game.reading(1-seat));
            var book=hero.belongings.getItem(UnstableSpellbook.class);
            var page=hero.belongings.getItem(ScrollOfRemoveCurse.class);
            long before=game.turn();
            switch (args[0]) {
                case "known":
                case "spent":
                    boolean known=args[0].equals("known");
                    assertEquals(known?"KNOWN":"CONSUMED",reading.phase());
                    assertEquals(known?2:1,page.quantity());
                    assertTrue(step(game,SCROLL_CANCEL,0,null));
                    assertEquals(known?2:1,page.quantity());
                    assertEquals(known,game.turn()==before);
                    break;
                case "choice":
                case "anonymous":
                    if (args[0].equals("choice")) assertTrue(step(game,BOOK_CHOOSE,0,null));
                    assertEquals("ANONYMOUS",game.reading(seat).phase());
                    assertEquals(1,book.charges());
                    assertTrue(step(game,SCROLL_CANCEL,0,null));
                    assertEquals(1,book.charges());
                    break;
                case "song":
                    assertTrue(reading.aiming());
                    assertEquals(0,book.charges());
                    assertTrue(step(game,SCROLL_AIM,hero.pos+3,null));
                    assertTrue(CoopReadingTest.published(game,seat,"readingsirenhit"));
                    assertEquals(0,book.charges());
                    break;
                case "blocked":
                case "single":
                    assertTrue(reading.key(false).endsWith("scrollofteleportation"));
                    assertEquals(args[0].equals("blocked"),reading.offersExotic(game,hero));
                    assertEquals(1,book.charges());
                    assertTrue(ScrollOfTeleportation.safeForParty(hero));
                    int origin=hero.pos;
                    assertTrue(step(game,BOOK_CHOOSE,0,null));
                    assertNotEquals(origin,hero.pos);
                    assertEquals(1,book.charges());
                    break;
                default: throw new AssertionError(args[0]);
            }
            assertNull(game.reading(seat));
            assertTrue(step(game,WAIT,0,null));
            assertNotNull(game.checkpoint());
            System.out.println("PASS schema=29 seat="+seat+" "+args[0]+" turn="+before+"->"+game.turn());
        } finally { test.stopBackend(); test.temporary.delete(); }
    }
}
