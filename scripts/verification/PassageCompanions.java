package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.UnstableSpellbook;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Shortsword;
import com.watabou.utils.Bundle;

import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

/** Staged trip only. A reader and the other player's equipped rose ghost visit the prison entrance. */
public final class PassageCompanions {
    private static void visit(int reader) {
        int owner=1-reader;
        long roseId,gearId,bookId;
        int ghostId;
        Bundle save;
        try (CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
            game.join(12,HeroClass.WARRIOR);
            WandmakerTest.enterPrison(game);
            assertEquals(7,Dungeon.depth);
            SewerBeeTest.offer(game,owner);
            StagedInput outfit=RoseCompanionTest.stage(game,owner,"roseoutfit");
            DriedRose rose=game.hero(owner).belongings.getItem(DriedRose.class);
            assertTrue(step(game,ROSE_WEAPON,outfit.cell,rose));
            var ghost=rose.activeGhost(game.hero(owner));
            ghostId=ghost.id();
            assertTrue(ghost.weapon() instanceof Shortsword);
            roseId=game.ownership.identity(rose);
            gearId=game.ownership.identity(ghost.weapon());
            SewerBeeTest.offer(game,reader);
            var book=PassageTest.draw(game,reader,true,false);
            bookId=game.ownership.identity(book);
            assertTrue(step(game,BOOK_CHOOSE,1,null));
            assertEquals(6,game.proposedPassage());
            save=game.checkpoint();
        }
        try (CoopSession game=CoopSession.restore(save)) {
            assertTrue(game.act(game.player(owner),game.turn(),PASSAGE_ACCEPT,6,null));
            assertEquals(6,Dungeon.depth);
            assertEquals(0,Dungeon.branch);
            var book=game.hero(reader).belongings.getItem(UnstableSpellbook.class);
            assertEquals(bookId,game.ownership.identity(book));
            assertEquals(0,book.charges());
            save=game.checkpoint();
            assertTrue(save.getBundle("dormant").contains("7"));
            assertFalse(save.getBundle("dormant").contains("6"));
        }
        try (CoopSession game=CoopSession.restore(save)) {
            for(int depth:new int[]{6,7}) {
                if(depth==7) SewerDepthTest.gate(game,true);
                assertEquals(depth,Dungeon.depth);
                var h=game.hero(owner);
                var rose=h.belongings.getItem(DriedRose.class);
                assertEquals(roseId,game.ownership.identity(rose));
                var ghost=rose.activeGhost(h);
                assertEquals(ghostId,ghost.id());
                assertSame(ghost,Actor.findById(ghostId));
                assertSame(h,ghost.commander());
                assertEquals(gearId,game.ownership.identity(ghost.weapon()));
                assertEquals(game.player(owner),game.ownership.owner(ghost.weapon()));
                assertEquals(1,Dungeon.level.mobs.stream().filter(m->m instanceof DriedRose.GhostHero).count());
                assertTrue(step(game,WAIT,0,null));
                System.out.printf("STAGED reader=%d owner=%d depth=%d book=%d rose=%d ghost=%d weapon=%d%n",
                        reader,owner,depth,bookId,roseId,ghostId,gearId);
            }
        }
    }

    public static void main(String[] args) {
        org.junit.runner.Result result=org.junit.runner.JUnitCore.runClasses(Survey.class);
        for (var failure:result.getFailures()) System.err.println(failure.getTrace());
        assertTrue(result.wasSuccessful());
    }

    public static class Survey extends HeadlessDungeon {
        @org.junit.Test public void bothReaders() { visit(0); visit(1); }
    }
}
