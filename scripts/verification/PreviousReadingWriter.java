package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.StoneOfIntuition;
import com.watabou.utils.Bundle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

import static org.junit.Assert.*;

/** Compile and run only against the previous writer's main AND test classes. No schema editing. */
public final class PreviousReadingWriter extends HeadlessDungeon {
    private static final String[] STAGES = {"sealattach", "trinitymindhistory", null, "scrollapply",
            "stasisrelease", "warppropose", "gaswait", "guessstone"};
    private static final HeroClass[] CLASSES = {HeroClass.WARRIOR, HeroClass.CLERIC, HeroClass.WARRIOR,
            HeroClass.HUNTRESS, HeroClass.CLERIC, HeroClass.MAGE, HeroClass.MAGE, HeroClass.WARRIOR};

    public static void main(String[] args) throws Exception {
        int schema = Integer.parseInt(args[0]), seat = Integer.parseInt(args[1]);
        Path path = Path.of(args[2]);
        if (schema == 23) {
            assertFalse(Files.exists(path));
            DeathlessMigration.main(new String[]{"prepare", args[2], args[1]});
            return;
        }
        HeroClass heroClass = CLASSES[schema-21];
        PreviousReadingWriter fixture = new PreviousReadingWriter();
        fixture.temporary.create();
        fixture.startBackend();
        try (CoopSession game = CoopSession.open(schema == 26 ? 409 : 572, 11, heroClass)) {
            game.join(22, heroClass);
            StagedInput input = PlayerGrowthTest.stage(game, STAGES[schema-21]+seat);
            if (schema == 26 || schema == 28) {
                assertTrue(CoopFloorsTest.step(game, CoopSession.Action.valueOf(input.verb), input.cell,
                        schema == 26 ? game.hero(seat).belongings.armor()
                                : game.hero(seat).belongings.getItem(StoneOfIntuition.class)));
            }
            Bundle state = game.checkpoint();
            assertEquals(schema, state.getInt("schema"));
            try (var stream = Files.newOutputStream(path, StandardOpenOption.CREATE_NEW)) {
                assertTrue(Bundle.write(state, stream));
            }
        } finally {
            fixture.stopBackend();
            fixture.temporary.delete();
        }
    }
}
