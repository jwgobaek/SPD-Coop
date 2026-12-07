package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.TimekeepersHourglass;
import com.watabou.utils.Bundle;
import org.junit.Test;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

public class CoopHourglassTest extends HeadlessDungeon {
    static StagedInput stage(CoopSession game, int seat) {
        CoopMageTest.encounter(game,seat);
        TimekeepersHourglass glass=new TimekeepersHourglass();
        MultiAlchemyTest.pick(game,seat,glass);
        assertTrue(CoopFloorsTest.step(game,EQUIP,0,glass));
        SewerBeeTest.offer(game,seat);
        return new StagedInput(game,"TIME_STASIS",0);
    }

    static boolean published(CoopSession game, int seat) {
        Hero owner=game.hero(seat), peer=game.hero(1-seat);
        TimekeepersHourglass glass=owner.belongings.getItem(TimekeepersHourglass.class);
        return glass != null && glass.charges()==3 && owner.buff(TimekeepersHourglass.timeStasis.class)!=null
                && owner.invisible==1 && owner.paralysed==1 && peer.paralysed==0 && peer.invisible==0
                && game.activeSeat()==1-seat;
    }

    static String signature(CoopSession game, int seat) {
        Hero hero=game.hero(seat);
        var glass=hero.belongings.getItem(TimekeepersHourglass.class);
        var stasis=hero.buff(TimekeepersHourglass.timeStasis.class);
        return game.turn()+"/"+game.ownership.identity(glass)+"/"+glass.charges()+"/"
                +hero.buff(TimekeepersHourglass.hourglassRecharge.class).id()+"/"
                +(stasis==null ? "awake" : stasis.id()+"/"+stasis.cooldown());
    }

    @Test public void wearerSleepsWhilePeerActsAndReattachmentDoesNotPayAgain() {
        for (int seat=0;seat<2;seat++) {
            Bundle save;
            String signature;
            try (CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
                game.join(22,HeroClass.WARRIOR);
                stage(game,seat);
                Hero owner=game.hero(seat);
                var glass=owner.belongings.getItem(TimekeepersHourglass.class);
                glass.cursed=true;
                assertFalse(CoopFloorsTest.step(game,TIME_STASIS,0,glass));
                glass.cursed=false;
                Buff.affect(owner,MagicImmune.class);
                assertFalse(CoopFloorsTest.step(game,TIME_STASIS,0,glass));
                owner.buff(MagicImmune.class).detach();
                assertEquals(5,glass.charges());
                assertTrue(CoopFloorsTest.step(game,TIME_STASIS,0,glass));
                assertTrue(published(game,seat));
                assertFalse(CoopFloorsTest.step(game,TIME_STASIS,0,glass));
                signature=signature(game,seat);
                save=game.checkpoint();
            }
            try (CoopSession game=CoopSession.restore(save)) {
                assertTrue(published(game,seat));
                assertEquals(signature,signature(game,seat));
                int waits=0;
                while (game.activeSeat()!=seat && waits<13) {
                    assertTrue(CoopFloorsTest.step(game,WAIT,0,null));
                    waits++;
                }
                assertTrue(waits>=8 && waits<=11);
                assertEquals(seat,game.activeSeat());
                assertEquals(0,game.hero(seat).invisible);
                assertEquals(0,game.hero(seat).paralysed);
                assertNull(game.hero(seat).buff(TimekeepersHourglass.timeStasis.class));
                assertTrue(CoopFloorsTest.step(game,WAIT,0,null));
            }
        }
    }
}
