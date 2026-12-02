package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.Stasis;
import com.shatteredpixel.shatteredpixeldungeon.items.BrokenSeal;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.StoneOfIntuition;
import com.watabou.utils.Bundle;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.Assert.*;

/** Read an actual private QA writer bundle and continue its saved action on the current engine. */
public final class ArchivedGrowthReader extends HeadlessDungeon {
    public static void main(String[] args) throws Exception {
        int schema = Integer.parseInt(args[0]);
        int seat = Integer.parseInt(args[1]);
        Path file = Path.of(args[2]);
        if (schema == 23) {
            DeathlessMigration.main(new String[]{"revive", file.toString(), args[1]});
            return;
        }
        var backend = new ArchivedGrowthReader();
        backend.temporary.create();
        backend.startBackend();
        try (var input = Files.newInputStream(file);
             var game = CoopSession.restore(Bundle.read(input))) {
            assertEquals(schema, game.checkpoint().getInt("schema"));
            Hero owner = game.hero(seat);
            switch (schema) {
                case 21:
                    assertNotNull(owner.belongings.getItem(BrokenSeal.class));
                    break;
                case 22:
                    assertTrue(game.discoveries(seat).knows(TrinityDiscoveries.Choice.LIGHTNING));
                    assertFalse(game.discoveries(1-seat).knows(TrinityDiscoveries.Choice.LIGHTNING));
                    break;
                case 24:
                    assertTrue(game.enchantScroll(seat).hasOptions());
                    assertNull(game.enchantScroll(1-seat));
                    assertTrue(CoopFloorsTest.step(game, CoopSession.Action.ENCHANT_CHOOSE, 0, null));
                    break;
                case 25:
                    assertNotNull(Stasis.getStasisAlly(owner));
                    assertNull(Stasis.getStasisAlly(game.hero(1-seat)));
                    break;
                case 26:
                    assertTrue(game.stairs.warpPending());
                    break;
                case 27:
                    assertTrue(CorrosionAttributionTest.publishedGasTick(game, seat));
                    break;
                case 28:
                    StoneOfIntuition stone = owner.belongings.getItem(StoneOfIntuition.class);
                    assertEquals(1, stone.quantity());
                    assertEquals(game.player(seat), game.ownership.owner(stone));
                    assertNotNull(owner.buff(StoneOfIntuition.IntuitionUseTracker.class));
                    assertNull(game.hero(1-seat).buff(StoneOfIntuition.IntuitionUseTracker.class));
                    break;
                default:
                    throw new IllegalArgumentException("Unknown QA fixture schema " + schema);
            }
            if (schema == 26) assertTrue(game.stairs.consent(1-seat, game.turn(), owner.pos, true));
            else assertTrue(CoopFloorsTest.step(game, CoopSession.Action.WAIT, 0, null));
            System.out.printf("PASS schema=%d seat=%d continued%n", schema, seat);
        } finally {
            backend.stopBackend();
            backend.temporary.delete();
        }
    }
}
