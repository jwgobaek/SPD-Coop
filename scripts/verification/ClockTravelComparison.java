package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.TimekeepersHourglass;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.TimekeepersHourglass.timeFreeze;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.AlarmTrap;
import com.shatteredpixel.shatteredpixeldungeon.plants.Earthroot;
import com.shatteredpixel.shatteredpixeldungeon.plants.Swiftthistle.TimeBubble;
import com.watabou.utils.Bundle;
import com.watabou.utils.Bundlable;
import com.watabou.utils.Random;

import static org.junit.Assert.*;

/** Isolated native time effects. This does not add a freeze command or choose a party policy. */
public final class ClockTravelComparison extends HeadlessDungeon {
    private static Bundle state(Bundlable value) {
        Bundle bundle=new Bundle();
        value.storeInBundle(bundle);
        return bundle;
    }

    private static timeFreeze equip(CoopSession game, int seat) {
        Hero hero=game.hero(seat);
        TimekeepersHourglass glass=new TimekeepersHourglass();
        Bundle saved=state(glass);
        saved.put("buff",glass.new timeFreeze());
        glass.restoreFromBundle(saved);
        assertNull(hero.belongings.artifact);
        hero.belongings.artifact=glass;
        game.ownership.claim(glass,game.player(seat));
        glass.activate(hero);
        return hero.buff(timeFreeze.class);
    }

    private static void travel(int seat) {
        int root,trap;
        int[] ids=new int[2];
        long[] items=new long[2];
        int bubbleId;
        Bundle checkpoint;
        try(var game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
            game.join(22,HeroClass.WARRIOR);
            SewerSpecialActorTest.atGate(game,Dungeon.level.exit());
            for(int i=0;i<2;i++) {
                ids[i]=equip(game,i).id();
                items[i]=game.ownership.identity(game.hero(i).belongings.artifact);
            }
            assertNotEquals(ids[0],ids[1]);
            assertNotEquals(items[0],items[1]);
            Hero owner=game.hero(seat), peer=game.hero(1-seat);
            TimeBubble bubble=Buff.affect(peer,TimeBubble.class);
            bubble.reset();
            bubbleId=bubble.id();
            root=owner.pos;
            trap=peer.pos;
            assertNotNull(Dungeon.level.plant(new Earthroot.Seed(),root));
            Dungeon.level.setTrap(new AlarmTrap(),trap);
            Level.set(trap,Terrain.TRAP);
            for(int n=0;n<2;n++) {
                Dungeon.level.occupyCell(owner);
                Dungeon.level.occupyCell(peer);
            }
            assertArrayEquals(new int[]{root},state(owner.buff(timeFreeze.class)).getIntArray("presses"));
            assertArrayEquals(new int[]{trap},state(bubble).getIntArray("presses"));
            assertEquals(0,state(peer.buff(timeFreeze.class)).getIntArray("presses").length);
            assertNotNull(Dungeon.level.plants.get(root));
            assertTrue(Dungeon.level.traps.get(trap).active);
            checkpoint=game.checkpoint();
        }
        try(var game=CoopSession.restore(checkpoint)) {
            assertArrayEquals(new int[]{root},state(game.hero(seat).buff(timeFreeze.class)).getIntArray("presses"));
            assertArrayEquals(new int[]{trap},state(game.hero(1-seat).buff(TimeBubble.class)).getIntArray("presses"));
            CoopFloorsTest.cross(game);
            assertEquals(2,Dungeon.depth);
            assertTrue(game.stairs.hasParkedFloor());
            checkpoint=game.checkpoint();
        }
        try(var game=CoopSession.restore(checkpoint)) {
            for(int i=0;i<2;i++) {
                Hero hero=game.hero(i);
                timeFreeze freeze=hero.buff(timeFreeze.class);
                assertEquals(ids[i],freeze.id());
                assertSame(hero,freeze.target);
                assertEquals(items[i],game.ownership.identity(hero.belongings.artifact));
                assertEquals(0,state(freeze).getIntArray("presses").length);
            }
            TimeBubble bubble=game.hero(1-seat).buff(TimeBubble.class);
            assertEquals(bubbleId,bubble.id());
            assertEquals(0,state(bubble).getIntArray("presses").length);
            SewerBeeTest.cross(game,Dungeon.level.entrance());
            assertEquals(1,Dungeon.depth);
            assertNull(Dungeon.level.plants.get(root));
            assertFalse(Dungeon.level.traps.get(trap).active);
            System.out.printf("ISOLATED TRAVEL seat=%d freeze=%d/%d bubble=%d plant=%d trap=%d disarmed and restored%n",
                    seat,ids[0],ids[1],bubbleId,root,trap);
        }
    }

    private static void scheduler(int seat) {
        try(var game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
            game.join(22,HeroClass.WARRIOR);
            var rat=CoopMageTest.encounter(game,seat);
            SewerBeeTest.offer(game,seat);
            Hero hero=game.hero(seat),peer=game.hero(1-seat);
            timeFreeze freeze=equip(game,seat);
            float start=Actor.now(), peerDelay=peer.cooldown(), ratDelay=rat.cooldown();
            float remainder=state(freeze).getFloat("turnsToCost");
            assertTrue(CoopFloorsTest.step(game,CoopSession.Action.WAIT,0,null));
            assertEquals(remainder-1,state(freeze).getFloat("turnsToCost"),0);
            assertEquals(start,Actor.now(),0);
            assertEquals(peerDelay,peer.cooldown(),0);
            assertEquals(ratDelay,rat.cooldown(),0);
            assertEquals(seat,game.activeSeat());
            System.out.printf("ISOLATED WAIT seat=%d next=%d now=%.2f peer=%.2f rat=%.2f remainder=%.2f%n",
                    seat,game.activeSeat(),start,peerDelay,ratDelay,state(freeze).getFloat("turnsToCost"));
            TimekeepersHourglass glass=(TimekeepersHourglass)hero.belongings.artifact;
            int from=hero.pos, initial=glass.charges();
            for (int n=1;n<=2;n++) {
                int destination=from+n;
                assertTrue(CoopFloorsTest.step(game,CoopSession.Action.MOVE,destination,null));
                assertEquals(destination,hero.pos);
                assertEquals(seat,game.activeSeat());
                assertEquals(initial-(n-1),glass.charges());
                assertEquals(n==1 ? 0f : 1f,state(freeze).getFloat("turnsToCost"),0);
                assertEquals(start,Actor.now(),0);
                assertEquals(peerDelay,peer.cooldown(),0);
                assertEquals(ratDelay,rat.cooldown(),0);
            }
            int hp=rat.HP;
            // Independent test RNG gives this isolated hit a repeatable native damage roll.
            Random.pushGenerator(572);
            try { assertTrue(CoopFloorsTest.step(game,CoopSession.Action.ATTACK,rat.pos,null)); }
            finally { Random.popGenerator(); }
            System.out.printf("ISOLATED MOVE MOVE ATTACK seat=%d next=%d actorTime=%.2f charge=%d->%d hp=%d->%d remaining=%s%n",
                    seat,game.activeSeat(),Actor.now(),initial,glass.charges(),hp,rat.HP,hero.buff(timeFreeze.class)!=null);
            assertEquals(initial-1,glass.charges());
            assertTrue(rat.HP<hp);
            assertNull(hero.buff(timeFreeze.class));
            assertEquals(1-seat,game.activeSeat());
        }
    }

    public static void main(String[] args) throws Exception {
        var test=new ClockTravelComparison();
        test.temporary.create();
        test.startBackend();
        try {
            for(int i=0;i<2;i++) {
                scheduler(i);
                travel(i);
            }
        } finally {
            test.stopBackend();
            test.temporary.delete();
        }
    }
}
