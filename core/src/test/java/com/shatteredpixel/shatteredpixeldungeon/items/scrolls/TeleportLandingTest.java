package com.shatteredpixel.shatteredpixeldungeon.items.scrolls;

import com.shatteredpixel.shatteredpixeldungeon.*;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Roots;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.AlarmTrap;
import com.shatteredpixel.shatteredpixeldungeon.plants.Earthroot;
import com.watabou.utils.Random;
import org.junit.Test;

import static org.junit.Assert.*;

public class TeleportLandingTest extends HeadlessDungeon {
    @Test public void preflightMatchesTheNativeDrawAndDoesNotConsumeRandomness() {
        for(int seat=0;seat<2;seat++) for(boolean locked:new boolean[]{false,true})
            try(CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
                game.join(22,HeroClass.WARRIOR);
                var hero=game.hero(seat);
                var peer=game.hero(1-seat);
                int ally=peer.pos;
                Dungeon.level.locked=locked;
                var landings=ScrollOfTeleportation.possibleLandings(hero);
                assertFalse(landings.isEmpty());
                assertFalse(landings.contains(ally));
                int expected=-1,seed=0;
                for (;seed<512;seed++) {
                    Random.pushGenerator(seed);
                    try { expected=Random.element(landings); } finally { Random.popGenerator(); }
                    if (Dungeon.level.map[expected]==Terrain.EMPTY && Dungeon.level.plants.get(expected)==null
                            && Dungeon.level.traps.get(expected)==null) break;
                }
                assertTrue(seed<512);
                Dungeon.level.plant(new Earthroot.Seed(),expected);
                assertEquals(landings,ScrollOfTeleportation.possibleLandings(hero));
                Buff.affect(hero, Roots.class, 3);
                Random.pushGenerator(seed);
                try {
                    assertTrue(ScrollOfTeleportation.safeForParty(hero));
                    assertTrue(ScrollOfTeleportation.teleportPreferringUnseen(hero));
                } finally { Random.popGenerator(); }
                assertEquals(expected,hero.pos);
                assertEquals(ally,peer.pos);
                assertNull(hero.buff(Roots.class));
                assertNotNull(hero.buff(Earthroot.Armor.class));
                assertNull(peer.buff(Earthroot.Armor.class));
                assertNull(Dungeon.level.plants.get(expected));
            }
    }

    @Test public void arrivalTriggersTheRealTrapAndCannotDisplaceAnotherHero() {
        for(int seat=0;seat<2;seat++) try(CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
            game.join(22,HeroClass.WARRIOR);
            CoopMageTest.encounter(game,seat);
            var hero=game.hero(seat);
            int peer=game.hero(1-seat).pos;
            int cell=hero.pos+1;
            assertNull(Actor.findChar(cell));
            var trap=new AlarmTrap();
            Dungeon.level.setTrap(trap,cell);
            trap.reveal();
            Level.set(cell,Terrain.TRAP);
            assertFalse(ScrollOfTeleportation.teleportToLocation(hero,peer));
            assertTrue(trap.active);
            assertTrue(ScrollOfTeleportation.teleportToLocation(hero,cell));
            assertEquals(cell,hero.pos);
            assertFalse(trap.active);
            assertEquals(peer,game.hero(1-seat).pos);
        }
    }
}
