package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.UnstableSpellbook;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.*;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

/** Compile with 9d5cdac main AND tests. Write unedited engine images, never a LAN credential. */
public final class Reading29Writer extends HeadlessDungeon {
    static final String[] CASES={"known","spent","choice","anonymous","song","blocked","single"};
    private static void blocked(CoopSession g,int seat,boolean single) {
        CoopMageTest.encounter(g,seat);
        UnstableSpellbook book=new UnstableSpellbook();
        if (!single) {
            Bundle index=new Bundle();
            book.storeInBundle(index);
            index.put("scrolls",Arrays.stream(index.getClassArray("scrolls"))
                    .filter(c -> c!=ScrollOfTeleportation.class).toArray(Class[]::new));
            book.restoreFromBundle(index);
        }
        MultiAlchemyTest.pick(g,seat,book);
        assertTrue(step(g,EQUIP,0,book));
        SewerBeeTest.offer(g,seat);
        g.beginBookTrial();
        for (int i=0;i<512;i++) {
            Random.pushGenerator(i);
            try { if (!(UnstableSpellbook.drawScroll() instanceof ScrollOfTeleportation)) continue; }
            finally { Random.popGenerator(); }
            Random.pushGenerator(i);
            try { assertTrue(step(g,BOOK_READ,0,book)); }
            finally { Random.popGenerator(); }
            break;
        }
        assertEquals(1, book.charges());
        assertEquals(!single,g.reading(seat).offersExotic(g,g.hero(seat)));
        assertEquals("CHOICE",g.reading(seat).phase());
        assertFalse(step(g,BOOK_CHOOSE,0,null));
        assertFalse(step(g,BOOK_CHOOSE,1,null));
        assertFalse(step(g,SCROLL_CANCEL,0,null));
        assertFalse(step(g,WAIT,0,null));
        assertFalse(step(g,TRAVEL,g.hero(seat).pos,null));
        assertEquals(1, book.charges());
    }

    public static void main(String[] args) throws Exception {
        Reading29Writer test=new Reading29Writer();
        test.temporary.create();
        test.startBackend();
        try {
            for (int seat=0;seat<2;seat++) for (String name:CASES) {
                boolean stuck=name.equals("blocked") || name.equals("single");
                try (CoopSession g=CoopSession.open(stuck ? 578 : 572,11,HeroClass.WARRIOR)) {
                    g.join(22,HeroClass.WARRIOR);
                    if (stuck) blocked(g,seat,name.equals("single"));
                    else if (name.equals("known")) {
                        CoopMageTest.encounter(g,seat);
                        Scroll page=new ScrollOfRemoveCurse();
                        page.identify();
                        MultiAlchemyTest.pick(g,seat,page.quantity(2));
                        assertTrue(step(g,READ_SCROLL,0,page));
                    } else {
                        String stage=name.equals("spent") ? "readingtarget" :
                                name.equals("song") ? "readingsonghit" : "readingbook";
                        CoopReadingTest.stage(g,seat,stage+seat);
                        if (name.equals("anonymous")) assertTrue(step(g,BOOK_CHOOSE,0,null));
                    }
                    Bundle state=g.checkpoint();
                    assertEquals(29,state.getInt("schema"));
                    Path file=Path.of(args[0],"29-"+name+"-"+seat+".bundle");
                    try (var out=Files.newOutputStream(file,StandardOpenOption.CREATE_NEW)) {
                        assertTrue(Bundle.write(state,out));
                    }
                    System.out.println(file.getFileName()+" phase="+g.reading(seat).phase()
                            +" locked="+stuck+" "+CoopReadingTest.signature(g,seat,""));
                }
            }
        } finally { test.stopBackend(); test.temporary.delete(); }
    }
}
