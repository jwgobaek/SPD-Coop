package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Hunger;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.HornOfPlenty;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.watabou.utils.Bundle;
import org.junit.Test;

import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

public class HornSnackTest extends HeadlessDungeon {
    static StagedInput prepare(CoopSession game, int seat) {
        CoopMageTest.encounter(game, seat);
        var hero = game.hero(seat);
        var horn = new HornOfPlenty();
        MultiAlchemyTest.pick(game, seat, horn);
        SewerBeeTest.offer(game, seat);
        assertTrue(CoopFloorsTest.step(game, EQUIP, 0, horn));
        horn.charge(hero, 12);
        assertEquals(3, horn.charges());
        Buff.affect(hero, Hunger.class).affectHunger(-Hunger.HUNGRY);
        SewerBeeTest.offer(game, seat);
        return new StagedInput(game, "SNACK", 0);
    }

    static boolean published(CoopSession game, int seat) {
        var hero = game.hero(seat);
        var horn = hero.belongings.getItem(HornOfPlenty.class);
        return horn != null && horn.isEquipped(hero) && horn.charges() == 2
                && game.ownership.owner(horn) == game.player(seat);
    }

    @Test public void snackUsesOneNativeChargeAndFeedsOnlyTheWearer() throws Exception {
        for (int seat = 0; seat < 2; seat++) {
            Bundle saved;
            long id;
            try (CoopSession game = CoopSession.open(572, 11, HeroClass.WARRIOR)) {
                game.join(22, HeroClass.WARRIOR);
                prepare(game, seat);
                var hero = game.hero(seat);
                var horn = hero.belongings.getItem(HornOfPlenty.class);
                id = game.ownership.identity(horn);
                int hunger = hero.buff(Hunger.class).hunger();
                Buff.affect(hero, MagicImmune.class);
                assertFalse(CoopFloorsTest.step(game, SNACK, 0, horn));
                assertEquals(3, horn.charges());
                Buff.detach(hero, MagicImmune.class);
                var view = ProjectionChecks.decodedSeat(game, seat);
                assertTrue(view.belongings.stream().anyMatch(i -> view.actions(i).contains("SNACK")));
                assertFalse(ProjectionChecks.decodedSeat(game, 1-seat).source.rows.keySet().stream()
                        .anyMatch(k -> k.startsWith("snack")));
                assertTrue(CoopFloorsTest.step(game, SNACK, 0, horn));
                assertTrue(published(game, seat));
                assertTrue(hero.buff(Hunger.class).hunger() < hunger);
                saved = game.checkpoint();
            }
            try (CoopSession game = CoopSession.restore(saved)) {
                assertTrue(published(game, seat));
                assertEquals(id, game.ownership.identity(game.hero(seat).belongings.getItem(HornOfPlenty.class)));
            }
        }
    }
}
