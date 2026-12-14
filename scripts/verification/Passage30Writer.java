package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.UnstableSpellbook;
import com.watabou.utils.Bundle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

/** Compile with both core and tests of 79d8e76. No LAN tickets in the engine images. */
public final class Passage30Writer extends HeadlessDungeon {
    public static void main(String[] args) throws Exception {
        var test = new Passage30Writer();
        test.temporary.create();
        test.startBackend();
        try {
            for (int seat=0;seat<2;seat++) for (String name : new String[]{"pending","declined","withdrawn"}) {
                try (var game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
                    game.join(22,HeroClass.WARRIOR);
                    PassageTest.secondFloor(game,seat);
                    assertTrue(game.act(game.player(seat),game.turn(),BOOK_CHOOSE,1,null,null,829));
                    if (name.equals("declined"))
                        assertTrue(game.act(game.player(1-seat),game.turn(),PASSAGE_DECLINE,1,null,null,830));
                    if (name.equals("withdrawn"))
                        assertTrue(game.act(game.player(seat),game.turn(),PASSAGE_WITHDRAW,1,null,null,831));
                    Bundle save=game.checkpoint();
                    assertEquals(30,save.getInt("schema"));
                    var book=game.hero(seat).belongings.getItem(UnstableSpellbook.class);
                    assertEquals(1,book.charges());
                    Path file=Path.of(args[0],"30-"+name+"-"+seat+".bundle");
                    try(var out=Files.newOutputStream(file, StandardOpenOption.CREATE_NEW)) {
                        assertTrue(Bundle.write(save,out));
                    }
                    System.out.println(file.getFileName()+" source="+game.ownership.identity(book)
                            +" key="+game.reading(seat).key(false)+" charge="+book.charges());
                }
            }
        } finally { test.stopBackend(); test.temporary.delete(); }
    }
}
