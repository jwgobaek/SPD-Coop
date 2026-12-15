package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.*;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.*;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.PhaseShift;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.plants.Earthroot;
import com.watabou.utils.Bundle;
import com.watabou.utils.Reflection;
import java.util.HashSet;

import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.MultiAlchemyTest.pick;
import static org.junit.Assert.*;

/** Isolated after-use probes. Each room exchanges once. No preview or modification of the output pool. */
public final class ArtifactFollowup extends HeadlessDungeon {
    private static int position(Hero h,Item item) {
        int n=0;
        for (Item i:h.belongings) {
            n++;
            if (i==item) return n;
        }
        throw new AssertionError();
    }

    private static void exercise(CoopSession game,int seat,Artifact item) {
        Hero h=game.hero(seat);
        int cell=h.pos;
        // Prepare charge only for the isolated follow-up, through the native artifact recharge hook.
        item.charge(h,100);
        if (item instanceof AlchemistsToolkit) {
            var kit=(AlchemistsToolkit)item;
            for (int n=0; n<240 && !kit.readyToBrew(h); n++) SewerSpecialActorTest.waitOne(game);
            assertTrue(kit.readyToBrew(h));
            var page=new ScrollOfTeleportation();
            pick(game,seat,page.identify());
            int before=kit.availableEnergy();
            assertTrue(step(game,BREW_PHASE,-1,page));
            assertEquals(before-10,kit.availableEnergy());
            assertEquals(6,h.belongings.getItem(PhaseShift.class).quantity());
        } else if (item instanceof SkeletonKey) {
            Level.set(cell+1,Terrain.LOCKED_DOOR);
            game.observe(seat);
            assertTrue(step(game,INSERT,cell+1,item));
            assertEquals(Terrain.DOOR,Dungeon.level.map[cell+1]);
        } else if (item instanceof DriedRose) {
            RoseCompanionTest.completeQuestFixture();
            assertTrue(step(game,ROSE_SUMMON,0,item));
            assertNotNull(((DriedRose)item).activeGhost(h));
        } else if (item instanceof EtherealChains) {
            var rat=Actor.findChar(cell+3);
            assertTrue(step(game,CHAIN_CAST,cell+3,item));
            assertEquals(cell+1,rat.pos);
        } else if (item instanceof MasterThievesArmband) {
            Actor.findChar(cell+3).pos=cell+1;
            game.observe(seat);
            assertTrue(step(game,STEAL,cell+1,item));
        } else if (item instanceof ChaliceOfBlood) {
            int before=item.level();
            assertTrue(step(game,PRICK,0,item));
            assertEquals(before+1,item.level());
        } else if (item instanceof TimekeepersHourglass) {
            assertTrue(step(game,TIME_STASIS,0,item));
        } else if (item instanceof UnstableSpellbook) {
            var state=new Bundle();
            item.storeInBundle(state);
            var page=(Scroll)Reflection.newInstance(state.getClassArray("scrolls")[0]);
            pick(game,seat,page.identify());
            int before=item.level();
            assertTrue(step(game,BOOK_ADD,position(h,h.belongings.getItem(page.getClass())),item));
            assertEquals(before+1,item.level());
        } else if (item instanceof HornOfPlenty) {
            assertTrue(step(game,SNACK,0,item));
        } else if (item instanceof SandalsOfNature) {
            pick(game,seat,new Earthroot.Seed());
            assertTrue(step(game,FEED_SEED,position(h,h.belongings.getItem(Earthroot.Seed.class)),item));
        } else if (item instanceof TalismanOfForesight) {
            assertTrue(step(game,SCRY,cell+3,item));
        } else fail(item.getClass().getName());
    }

    private static void run(int seat) throws Exception {
        var seen=new HashSet<Class<?>>();
        for(int seed=570;seed<730 && seen.size()<11;seed++) {
            CoopSession room;
            try { room=CoopSession.open(seed,11,HeroClass.WARRIOR); }
            catch (CoopFloors.UnsupportedDestination e) { continue; }
            Bundle changed,used;
            long id;
            Class<?> type;
            try(var game=room) {
                game.join(22,HeroClass.WARRIOR);
                CoopMageTest.encounter(game,seat);
                Artifact source=seed%2==0 ? new SkeletonKey() : new EtherealChains();
                pick(game,seat,source);
                Generator.removeArtifact(source.getClass());
                assertTrue(step(game,EQUIP,0,source));
                id=game.ownership.identity(source);
                var page=new ScrollOfTransmutation();
                pick(game,seat,page.identify());
                assertTrue(step(game,READ_SCROLL,0,page));
                assertTrue(step(game,SCROLL_TARGET,0,source));
                var out=game.hero(seat).belongings.artifact;
                assertEquals(id,game.ownership.identity(out));
                type=out.getClass();
                if(seen.contains(type)) continue;
                changed=game.checkpoint();
            }
            System.out.printf("START %d %d %s %d%n",seat,seed,type.getSimpleName(),id);
            try(var game=CoopSession.restore(changed)) {
                SewerBeeTest.offer(game,seat);
                var item=game.hero(seat).belongings.artifact;
                assertEquals(type,item.getClass());
                assertEquals(id,game.ownership.identity(item));
                assertEquals(game.player(seat),game.ownership.owner(item));
                exercise(game,seat,item);
                used=game.checkpoint();
            }
            try(var game=CoopSession.restore(used)) {
                var item=game.hero(seat).belongings.artifact;
                assertEquals(id,game.ownership.identity(item));
                assertEquals(type,item.getClass());
                assertEquals(game.player(seat),game.ownership.owner(item));
                assertFalse(game.ownership.allowed(item,game.player(1-seat)));
                SewerSpecialActorTest.waitOne(game);
                System.out.printf("RESTORED %d %d %s %d%n",seat,seed,type.getSimpleName(),id);
                seen.add(type);
            }
        }
        assertEquals(11,seen.size());
    }

    public static void main(String[] args) throws Exception {
        var test=new ArtifactFollowup();
        test.temporary.create();
        test.startBackend();
        try { run(0); run(1); }
        finally { test.stopBackend(); test.temporary.delete(); }
    }
}
