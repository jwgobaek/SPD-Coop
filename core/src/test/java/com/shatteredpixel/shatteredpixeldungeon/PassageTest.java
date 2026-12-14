package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.UnstableSpellbook;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTeleportation;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ScrollOfPassage;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.plants.BlandfruitBush;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import org.junit.Test;
import java.util.Arrays;

import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

public class PassageTest extends HeadlessDungeon {
    private static CoopSession open(int seed) {
        CoopSession g=CoopSession.open(seed,11,HeroClass.WARRIOR);
        g.join(22,HeroClass.WARRIOR);
        return g;
    }

    static UnstableSpellbook draw(CoopSession g,int seat,boolean exotic,boolean hazard) {
        UnstableSpellbook book=new UnstableSpellbook();
        if (exotic) {
            Bundle index=new Bundle();
            book.storeInBundle(index);
            index.put("scrolls",Arrays.stream(index.getClassArray("scrolls"))
                    .filter(c -> c!=ScrollOfTeleportation.class).toArray(Class[]::new));
            book.restoreFromBundle(index);
        }
        MultiAlchemyTest.pick(g,seat,book);
        assertTrue(step(g,EQUIP,0,book));
        SewerBeeTest.offer(g,seat);
        assertFalse(step(g,BOOK_READ,0,book));
        g.beginBookTrial();
        if (hazard) {
            Level l=Dungeon.level;
            for (int i=0;i<l.length();i++) {
                if (l.map[i]!=Terrain.EMPTY || g.knowledge(g.hero(seat)).visited(i) || Actor.findChar(i)!=null
                        || l.heaps.get(i)!=null || l.plants.get(i)!=null) continue;
                l.plant(new BlandfruitBush.Seed(),i);
                if (!ScrollOfTeleportation.safeForParty(g.hero(seat))) break;
            }
            assertFalse(ScrollOfTeleportation.safeForParty(g.hero(seat)));
        }
        int seed=0;
        for (;seed<512;seed++) {
            Random.pushGenerator(seed);
            try { if (UnstableSpellbook.drawScroll() instanceof ScrollOfTeleportation) break; }
            finally { Random.popGenerator(); }
        }
        assertTrue(seed<512);
        Random.pushGenerator(seed);
        try { assertTrue(step(g,BOOK_READ,0,book)); }
        finally { Random.popGenerator(); }
        assertEquals(1,book.charges());
        return book;
    }

    static void secondFloor(CoopSession g,int seat) {
        SewerSpecialActorTest.atGate(g,Dungeon.level.exit());
        CoopFloorsTest.cross(g);
        assertEquals(2,Dungeon.depth);
        assertTrue(g.stairs.hasParkedFloor());
        draw(g,seat,true,false);
    }

    static StagedInput stage(CoopSession game, int seat, String name) {
        if (name.startsWith("readingblocked")) {
            CoopMageTest.encounter(game,seat);
            draw(game,seat,false,true);
            return new StagedInput(game,"BOOK_FINISH",0);
        }
        secondFloor(game,seat);
        if (name.startsWith("readingpassaccept")) return new StagedInput(game,"PASSAGE_ACCEPT",1);
        if (name.startsWith("readingpassdecline")) return new StagedInput(game,"PASSAGE_DECLINE",1);
        return new StagedInput(game,"BOOK_CHOOSE",1);
    }

    static boolean published(CoopSession game,int seat,String name) {
        var book=game.hero(seat).belongings.getItem(UnstableSpellbook.class);
        if (book==null || game.ownership.owner(book)!=game.player(seat)) return false;
        if (name.startsWith("readingblocked"))
            return book.charges()==1 && game.reading(seat)==null && game.turn()>1;
        if (name.startsWith("readingpassaccept"))
            return book.charges()==0 && Dungeon.depth==1 && game.reading(seat)==null && game.stairs.hasParkedFloor();
        return Dungeon.depth==2 && book.charges()==1 && game.reading(seat)!=null
                && game.proposedPassage()==(name.startsWith("readingpassdecline") ? 0 : 1);
    }

    @Test public void restoredAcceptanceMovesBothAndChargesOnlyTheReader() throws Exception {
        for(int seat=0;seat<2;seat++) {
            Bundle pending;
            long id;
            try (CoopSession g=open(572)) {
                secondFloor(g,seat);
                var book=g.hero(seat).belongings.getItem(UnstableSpellbook.class);
                id=g.ownership.identity(book);
                assertTrue(g.act(g.player(seat),g.turn(),BOOK_CHOOSE,1,null,null,829));
                assertEquals(1,book.charges());
                assertFalse(step(g,WAIT,0,null));
                assertFalse(step(g,BOOK_CHOOSE,0,null));
                assertFalse(step(g,PASSAGE_ACCEPT,1,null));
                assertFalse(g.stairs.consent(1-seat,g.turn(),g.stairs.stair(),false));
                assertFalse(g.act(g.player(1-seat),g.turn(),PASSAGE_ACCEPT,6,null));
                assertFalse(g.act(g.player(1-seat),g.turn()-1,PASSAGE_ACCEPT,1,null));
                var peer=ProjectionChecks.decodedSeat(g,1-seat).source.rows;
                assertEquals("1",peer.get("passage"));
                assertNull(peer.get("scrollkey"));
                assertNull(peer.get("scrollalt"));
                pending=g.checkpoint();
                assertEquals(30,pending.getInt("schema"));
                assertEquals(829,pending.getBundle("passage").getLong("action"));
            }
            try (CoopSession g=CoopSession.restore(pending)) {
                assertEquals(1,g.proposedPassage());
                var book=g.hero(seat).belongings.getItem(UnstableSpellbook.class);
                int gold=Dungeon.gold, energy=Dungeon.energy;
                assertEquals(1,book.charges());
                assertEquals(id,g.ownership.identity(book));
                assertTrue(g.act(g.player(1-seat),g.turn(),PASSAGE_ACCEPT,1,null));
                assertEquals(1,Dungeon.depth);
                assertEquals(0,Dungeon.branch);
                assertEquals(gold,Dungeon.gold);
                assertEquals(energy,Dungeon.energy);
                assertEquals(0,g.proposedPassage());
                assertEquals(0,book.charges());
                assertTrue(g.stairs.hasParkedFloor());
                assertNotEquals(g.hero(0).pos,g.hero(1).pos);
                for(int i=0;i<2;i++) {
                    assertEquals(g.hero(i),Actor.findChar(g.hero(i).pos));
                    assertTrue(g.knowledge(g.hero(i)).visited(g.hero(i).pos));
                }
                assertFalse(g.act(g.player(1-seat),g.turn(),PASSAGE_ACCEPT,1,null));
                pending=g.checkpoint();
                assertEquals(29,pending.getInt("schema"));
            }
            try (CoopSession g=CoopSession.restore(pending)) {
                assertEquals(id,g.ownership.identity(g.hero(seat).belongings.getItem(UnstableSpellbook.class)));
                assertTrue(step(g,WAIT,0,null));
                SewerSpecialActorTest.atGate(g,Dungeon.level.exit());
                CoopFloorsTest.cross(g);
                assertEquals(2,Dungeon.depth);
            }
        }
    }

    @Test public void declineAndWithdrawalSurviveDisconnectWithoutRerollOrExtraCost() {
        for(int seat=0;seat<2;seat++) for(boolean withdraw:new boolean[]{false,true}) {
            Bundle save;
            try (CoopSession g=open(572)) {
                secondFloor(g,seat);
                assertTrue(step(g,BOOK_CHOOSE,1,null));
                assertFalse(step(g,PASSAGE_DECLINE,1,null));
                assertTrue(withdraw ? step(g,PASSAGE_WITHDRAW,1,null) :
                        g.act(g.player(1-seat),g.turn(),PASSAGE_DECLINE,1,null));
                save=g.checkpoint();
            }
            try (CoopSession g=CoopSession.restore(save)) {
                assertEquals(0,g.proposedPassage());
                assertFalse(step(g,BOOK_CHOOSE,1,null));
                assertFalse(step(g,BOOK_FINISH,0,null));
                assertFalse(step(g,SCROLL_CANCEL,0,null));
                assertTrue(step(g,BOOK_CHOOSE,0,null));
                assertEquals(2,Dungeon.depth);
                assertEquals(1,g.hero(seat).belongings.getItem(UnstableSpellbook.class).charges());
                assertTrue(step(g,WAIT,0,null));
            }
        }
    }

    @Test public void unreachablePlantDoesNotPreventNativeUnseenDraw() {
        for (int seat=0;seat<2;seat++) try(CoopSession g=open(578)) {
            CoopMageTest.encounter(g,seat);
            assertFalse(CoopSession.supportedLanding(242));
            assertTrue(ScrollOfTeleportation.safeForParty(g.hero(seat)));
            int from=g.hero(seat).pos;
            draw(g,seat,false,false);
            assertNull(g.reading(seat));
            assertNotEquals(from,g.hero(seat).pos);
            assertTrue(step(g,WAIT,0,null));
        }
    }

    @Test public void genuinelyUnsafeDrawCanOnlySettleAfterAllChoicesAreBlocked() throws Exception {
        for (int seat=0;seat<2;seat++) for(boolean exotic:new boolean[]{true,false}) {
            Bundle save;
            try(CoopSession g=open(572)) {
                CoopMageTest.encounter(g,seat);
                draw(g,seat,exotic,true);
                assertFalse(step(g,BOOK_CHOOSE,0,null));
                assertFalse(step(g,SCROLL_CANCEL,0,null));
                if (exotic) {
                    assertFalse(step(g,BOOK_FINISH,0,null));
                    assertTrue(step(g,BOOK_CHOOSE,1,null));
                    assertTrue(g.act(g.player(1-seat),g.turn(),PASSAGE_DECLINE,1,null));
                }
                save=g.checkpoint();
            }
            try (CoopSession g=CoopSession.restore(save)) {
                var h=g.hero(seat);
                int from=h.pos;
                long turn=g.turn();
                assertNotNull(ProjectionChecks.decodedSeat(g,seat).source.rows.get("scrollblocked"));
                assertFalse(g.act(g.player(1-seat),turn,BOOK_FINISH,0,null));
                assertTrue(step(g,BOOK_FINISH,0,null));
                assertTrue(g.turn()>turn);
                assertEquals(from,h.pos);
                assertEquals(1,h.belongings.getItem(UnstableSpellbook.class).charges());
                assertNull(g.reading(seat));
                assertFalse(step(g,BOOK_FINISH,0,null));
                assertTrue(step(g,WAIT,0,null));
            }
        }
    }

    @Test public void proposalCannotChangeDestinationInSave() {
        for (int d=1;d<=26;d++) assertEquals(d==1 ? 1 : 1+5*((d-2)/5),ScrollOfPassage.destination(d));
        Bundle save;
        try (CoopSession g=open(572)) {
            secondFloor(g,1);
            assertTrue(step(g,BOOK_CHOOSE,1,null));
            save=g.checkpoint();
        }
        save.getBundle("passage").put("destination",6);
        assertThrows(IllegalArgumentException.class,()->CoopSession.restore(save));
    }

    @Test public void unavailableEntranceRestoresTheOriginalVoteAndChargeBeforeWithdrawal() {
        for (int seat=0;seat<2;seat++) try (CoopSession g=open(572)) {
            SewerSpecialActorTest.atGate(g,Dungeon.level.exit());
            for(int offset:com.watabou.utils.PathFinder.NEIGHBOURS8) {
                int pos=Dungeon.level.entrance()+offset;
                if (Dungeon.level.passable[pos]) Level.set(pos,Terrain.WALL);
            }
            CoopFloorsTest.cross(g);
            draw(g,seat,true,false);
            assertTrue(step(g,BOOK_CHOOSE,1,null));
            assertFalse(g.act(g.player(1-seat),g.turn(),PASSAGE_ACCEPT,1,null));
            assertTrue(g.restoredAfterTravel());
            assertEquals(2,Dungeon.depth);
            assertEquals(1,g.proposedPassage());
            assertEquals(1,g.hero(seat).belongings.getItem(UnstableSpellbook.class).charges());
            assertTrue(step(g,PASSAGE_WITHDRAW,1,null));
            assertTrue(step(g,BOOK_CHOOSE,0,null));
            assertTrue(step(g,WAIT,0,null));
        }
    }

    @Test public void lockedLevelAndRootsCannotStartAPartyReturn() {
        try (CoopSession g=open(572)) {
            secondFloor(g,0);
            Dungeon.level.locked=true;
            assertFalse(step(g,BOOK_CHOOSE,1,null));
            Dungeon.level.locked=false;
            g.hero(1).rooted=true;
            assertFalse(step(g,BOOK_CHOOSE,1,null));
            g.hero(1).rooted=false;
            assertTrue(step(g,BOOK_CHOOSE,1,null));
        }
    }
}
