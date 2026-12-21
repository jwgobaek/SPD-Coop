package com.shatteredpixel.shatteredpixeldungeon.lan;

import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator;
import java.util.TreeMap;
import java.util.UUID;
import static com.shatteredpixel.shatteredpixeldungeon.lan.VaultPublicRoute.*;
import static org.junit.Assert.*;

/** Run in its own JVM alongside MealDecisionChecks. Uses only projected rows. */
public final class PrisonDepartureChecks {
    private static PublicDungeon observation(int seat, int depth, boolean ally, boolean danger,
                                             String... extras) {
        var rows = new TreeMap<String,String>();
        rows.put("status", "IN_GAME");
        rows.put("active", ""+seat);
        rows.put("width", "9");
        rows.put("height", "9");
        rows.put("floor", "0,"+depth);
        rows.put("self", "1,40,12,30,"+(seat == 0 ? "ROGUE" : "CLERIC")+",3,0");
        if (ally) {
            rows.put("ally", "2,39,"+(seat == 0 ? "CLERIC" : "ROGUE"));
            rows.put("allylife", "ALIVE");
        }
        for (int i = 0; i < 81; i++) if (i != 42) rows.put("t"+i, ""+Terrain.EMPTY);
        rows.put("t41", ""+Terrain.DOOR);
        if (danger) rows.put("m1", "31,Skeleton,8,10");
        for (int i = 0; i < extras.length; i+=2) rows.put(extras[i], extras[i+1]);
        return new PublicDungeon(new StateImage(new UUID(1, 1), seat, 5, rows));
    }

    public static void main(String[] args) {
        var move = new Input("MOVE", 49, 0);
        var eat = new Input("EAT", 0, 1);
        var attack = new Input("ATTACK", 31, 0);
        for (int seat = 0; seat < 2; seat++) {
            System.clearProperty("trial.campTurns");
            System.clearProperty("trial.shelterDoor");
            var pair = observation(seat, 7, true, false);
            var separated = observation(seat, 8, false, true);
            var guide = new Guide();
            guide.lastAllyAlive = true;
            assertSame(move, guide.camp(pair, move));
            assertSame(move, guide.shelter(separated, move));

            System.setProperty("trial.campTurns", "45");
            assertSame(eat, guide.camp(pair, eat));
            assertSame(move, guide.camp(observation(seat, 7, true, true), move));
            assertSame(move, guide.camp(observation(seat, 7, false, false), move));
            assertSame(move, guide.camp(observation(seat, 7, true, false, "b1", ""+BuffIndicator.STARVATION), move));
            assertSame(move, guide.camp(observation(seat, 7, true, false, "cloud40", "1"), move));
            for (int i = 0; i < 40; i++) assertEquals("WAIT", guide.camp(pair, move).action);
            assertSame(move, guide.camp(pair, move));

            System.setProperty("trial.shelterDoor", "true");
            assertSame(attack, guide.shelter(separated, attack));
            assertSame(move, guide.shelter(observation(seat, 8, true, true), move));
            assertSame(move, guide.shelter(observation(seat, 8, false, false), move));
            assertSame(move, guide.shelter(observation(seat, 8, false, true, "t42", ""+Terrain.EMPTY), move));
            for (String hazard : new String[]{"trap41","cloud41","aim41"}) {
                assertSame(move, guide.shelter(observation(seat, 8, false, true, hazard, "1"), move));
            }
            guide.knownExit = 42;
            assertSame(move, guide.shelter(separated, move));
            guide.knownExit = -1;
            assertEquals("MOVE/41/0", guide.shelter(separated, move).toString());
            assertSame(move, guide.shelter(separated, move));
            System.out.println("PASS departure and door checks seat="+seat);
        }
    }
}
