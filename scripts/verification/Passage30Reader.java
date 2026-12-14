package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.UnstableSpellbook;
import com.watabou.utils.Bundle;
import java.nio.file.Files;
import java.nio.file.Path;

import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

/** Read one real SYNC56 engine image per process. TCP replay is checked separately. */
public final class Passage30Reader extends HeadlessDungeon {
    public static void main(String[] args) throws Exception {
        var test=new Passage30Reader();
        test.temporary.create();
        test.startBackend();
        int seat=Integer.parseInt(args[1]);
        boolean pending="pending".equals(args[0]);
        try(var in=Files.newInputStream(Path.of(args[2]))) {
            var state=Bundle.read(in);
            assertEquals(30,state.getInt("schema"));
            var passage=state.getBundle("passage");
            assertEquals(829,passage.getLong("action"));
            assertEquals(2,passage.getInt("from"));
            assertEquals(0,passage.getInt("branch"));
            assertEquals(1,passage.getInt("destination"));
            assertEquals(!pending,passage.getBoolean("declined"));
            long source=state.getBundle("reading").getLong("source");
            Bundle result;
            try(var game=CoopSession.restore(state)) {
                var hero=game.hero(seat);
                var book=hero.belongings.getItem(UnstableSpellbook.class);
                assertEquals(source,game.ownership.identity(book));
                assertEquals(1,book.charges());
                assertEquals("items.scrolls.scrollofteleportation",game.reading(seat).key(false));
                assertEquals(30,game.checkpoint().getInt("schema"));
                assertEquals(pending ? 1 : 0,game.proposedPassage());
                assertFalse(game.act(game.player(1-seat),game.turn()-1,PASSAGE_ACCEPT,1,null));
                assertFalse(step(game,BOOK_CHOOSE,1,null));
                if(pending) {
                    assertTrue(game.act(game.player(1-seat),game.turn(),PASSAGE_ACCEPT,1,null));
                    assertEquals(1,Dungeon.depth);
                } else {
                    assertFalse(game.act(game.player(1-seat),game.turn(),PASSAGE_ACCEPT,1,null));
                    int from=hero.pos;
                    assertTrue(step(game,BOOK_CHOOSE,0,null));
                    assertNotEquals(from,hero.pos);
                    assertEquals(2,Dungeon.depth);
                }
                assertEquals(pending ? 0 : 1,book.charges());
                assertFalse(game.act(game.player(1-seat),game.turn(),PASSAGE_ACCEPT,1,null));
                assertEquals(0,game.proposedPassage());
                assertNull(game.reading(seat));
                result=game.checkpoint();
                assertFalse(result.contains("passage"));
            }
            try(var game=CoopSession.restore(result)) {
                var book=game.hero(seat).belongings.getItem(UnstableSpellbook.class);
                assertEquals(source,game.ownership.identity(book));
                assertEquals(pending ? 0 : 1,book.charges());
                assertTrue(step(game,WAIT,0,null));
                System.out.println("verified 30 "+args[0]+" "+seat+" source="+source+" charge="+book.charges());
            }
        } finally {test.stopBackend();test.temporary.delete();}
    }
}
