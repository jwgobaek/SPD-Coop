package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.*;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.*;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ScrollOfDread;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Bundle;
import com.watabou.utils.Reflection;
import org.junit.Test;
import static org.junit.Assert.*;

public class ResidentScrollTest extends HeadlessDungeon {
    @Test public void rage() { read(ScrollOfRage.class, Amok.class); }
    @Test public void lullaby() { read(ScrollOfLullaby.class, Drowsy.class); }
    @Test public void dread() { read(ScrollOfDread.class, Dread.class); }

    private void read(Class<? extends Scroll> scroll, Class<? extends Buff> status) {
        for (int seat=0;seat<2;seat++) {
            Bundle before, after;
            int[] ids=new int[3], effects=new int[3];
            try (var game=CoopSession.open(572,11,HeroClass.CLERIC)) {
                game.join(22,HeroClass.CLERIC);
                Rat[] targets={new Rat(),new Rat(),CoopMageTest.encounter(game,seat)};
                for (int i=1;i>=0;i--) {
                    targets[i].pos=game.hero(seat).pos-3+2*i;
                    GameScene.add(targets[i],2000);
                }
                for(int i=0;i<3;i++) ids[i]=targets[i].id();
                int pos=targets[0].pos;
                targets[0].pos=targets[1].pos;
                assertSame(targets[1],Actor.scrollResidents()[0]);
                targets[0].pos=pos;
                game.observe(seat);
                SewerBeeTest.offer(game,seat);
                MultiAlchemyTest.pick(game,seat,Reflection.newInstance(scroll).identify());
                before=game.checkpoint();
            }
            try (var game=CoopSession.restore(before)) {
                var reader=game.hero(seat);
                var action=scroll==ScrollOfLullaby.class ? CoopSession.Action.READ_LULLABY : CoopSession.Action.READ_SCROLL;
                assertTrue(CoopFloorsTest.step(game,action,0,reader.belongings.getItem(scroll)));
                assertNull(reader.belongings.getItem(scroll));
                assertNull(game.hero(1-seat).buff(status));
                for (int i=0;i<3;i++) {
                    effects[i]=((Rat) Actor.findById(ids[i])).buff(status).id();
                    if (i>0) assertTrue(effects[i]>effects[i-1]);
                }
                after=game.checkpoint();
            }
            try (var game=CoopSession.restore(after)) {
                for(int i=0;i<3;i++)
                    assertEquals(effects[i],((Rat) Actor.findById(ids[i])).buff(status).id());
                game.validateActorGraph();
            }
        }
    }
}
