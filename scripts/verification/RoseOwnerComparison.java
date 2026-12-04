package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose;
import com.watabou.utils.Bundle;
import static org.junit.Assert.*;

/** Compare original rose state and native ghost bindings before enabling SUMMON for two players. */
public class RoseOwnerComparison extends HeadlessDungeon {
    public static void main(String[] args) throws Exception {
        RoseOwnerComparison fixture = new RoseOwnerComparison();
        fixture.temporary.create();
        fixture.startBackend();
        try (CoopSession room = CoopSession.open(572, 11, HeroClass.WARRIOR)) {
            room.join(22, HeroClass.WARRIOR);
            DriedRose[] roses = new DriedRose[2];
            int mismatches = 0;
            for (int seat = 0; seat < 2; seat++) {
                Hero wearer = room.hero(seat);
                // Isolated constructor comparison, separate from the network and UI tests.
                wearer.lvl = 1 + seat * 3;
                DriedRose rose = roses[seat] = new DriedRose();
                assertTrue(rose.collect(wearer.belongings.backpack));
                room.ownership.claim(rose,room.player(seat));
                rose.identify();
                for (int level = 0; level <= seat; level++) rose.upgrade();
                Bundle saved = new Bundle();
                saved.put("rose", rose);
                DriedRose restored = (DriedRose) saved.get("rose");
                assertEquals(rose.level(), restored.level());
                assertEquals(rose.ghostStrength(), restored.ghostStrength());
                Bundle restoredState = new Bundle();
                restored.storeInBundle(restoredState);
                assertEquals(100, restoredState.getInt("charge"));
                assertEquals(rose.droppedPetals, restored.droppedPetals);
            }
            for (int seat = 0; seat < 2; seat++) {
                Hero wearer = room.hero(seat);
                DriedRose rose = roses[seat];
                DriedRose.GhostHero ghost = new DriedRose.GhostHero(rose,wearer);
                assertEquals(40 + 10 * rose.level(), ghost.HT);
                assertEquals(ghost.HT, ghost.HP);
                int expected = wearer.lvl + 9, actual = ghost.attackSkill(null);
                boolean bound = ghost.commander() == wearer;
                if (!bound || actual != expected) mismatches++;
                System.out.printf("seat=%d ownerActor=%d commanderActor=%d level=%d HP=%d actualAccuracy=%d expectedAccuracy=%d ownsCommand=%s%n",
                        seat, wearer.id(), ghost.commander().id(), rose.level(), ghost.HP, actual, expected, bound);
            }
            System.out.printf("Native rose owner comparisons: %d/2 match. Public ability not exercised.%n", 2 - mismatches);
            if (args.length > 0 && args[0].equals("--require-owners")) assertEquals(0, mismatches);
        } finally {
            fixture.stopBackend();
            fixture.temporary.delete();
        }
    }
}
