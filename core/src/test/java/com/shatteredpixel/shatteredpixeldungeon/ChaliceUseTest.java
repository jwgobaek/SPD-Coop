package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Regeneration;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.ChaliceOfBlood;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.watabou.utils.Bundle;
import org.junit.Test;

import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

public class ChaliceUseTest extends HeadlessDungeon {
    static StagedInput prepare(CoopSession game, int seat) {
        CoopMageTest.encounter(game,seat);
        MultiAlchemyTest.pick(game,seat,new ChaliceOfBlood());
        return new StagedInput(game,"EQUIP",0);
    }

    static boolean published(CoopSession game, int seat) {
        var hero = game.hero(seat);
        var item = hero.belongings.getItem(ChaliceOfBlood.class);
        return item != null && item.isEquipped(hero) && game.ownership.owner(item) == game.player(seat)
                && hero.buff(ChaliceOfBlood.chaliceRegen.class) != null
                && game.hero(1-seat).buff(ChaliceOfBlood.chaliceRegen.class) == null;
    }

    @Test public void wornChaliceHealsOnlyItsOwnerAndRestoresTheOriginalBuff() throws Exception {
        for (int seat = 0; seat < 2; seat++) {
            Bundle saved;
            long itemId;
            int buffId;
            try (CoopSession game = CoopSession.open(572,11,HeroClass.WARRIOR)) {
                game.join(22,HeroClass.WARRIOR);
                CoopMageTest.encounter(game,seat);
                var owner = game.hero(seat);
                var peer = game.hero(1-seat);
                var chalice = new ChaliceOfBlood();
                MultiAlchemyTest.pick(game,seat,chalice);
                var view = ProjectionChecks.decodedSeat(game,seat);
                assertTrue(view.belongings.stream().anyMatch(it -> it.kind.equals("CHALICE") && view.actions(it).contains("EQUIP")));
                assertTrue(CoopFloorsTest.step(game,EQUIP,0,chalice));
                itemId = game.ownership.identity(chalice);
                buffId = owner.buff(ChaliceOfBlood.chaliceRegen.class).id();
                assertNull(peer.buff(ChaliceOfBlood.chaliceRegen.class));
                owner.HP = peer.HP = 5;
                Buff.detach(owner,Regeneration.class);
                Buff.detach(peer,Regeneration.class);
                var enhanced = Buff.affect(owner,Regeneration.class);
                var normal = Buff.affect(peer,Regeneration.class);
                for (int tick = 0; tick < 9; tick++) {
                    enhanced.act();
                    normal.act();
                }
                assertEquals(6,owner.HP);
                assertEquals(5,peer.HP);
                saved = game.checkpoint();
            }
            try (CoopSession game = CoopSession.restore(saved)) {
                var owner = game.hero(seat);
                var chalice = owner.belongings.getItem(ChaliceOfBlood.class);
                assertEquals(itemId,game.ownership.identity(chalice));
                assertEquals(game.player(seat),game.ownership.owner(chalice));
                assertEquals(buffId,owner.buff(ChaliceOfBlood.chaliceRegen.class).id());
                assertNull(game.hero(1-seat).buff(ChaliceOfBlood.chaliceRegen.class));
                SewerBeeTest.offer(game,seat);
                assertTrue(CoopFloorsTest.step(game,UNEQUIP,0,chalice));
                assertNull(owner.buff(ChaliceOfBlood.chaliceRegen.class));
            }
        }
    }
}
