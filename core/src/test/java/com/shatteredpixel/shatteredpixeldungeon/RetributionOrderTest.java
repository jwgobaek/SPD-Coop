package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Blindness;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfRetribution;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Bundle;
import org.junit.Test;
import static org.junit.Assert.*;

public class RetributionOrderTest extends HeadlessDungeon {
    @Test public void snapshotBeforeDamageAndOrderBeforeAllocatingBlindness() {
        for (int seat=0;seat<2;seat++) {
            int[] ids=new int[3], effects=new int[3];
            Bundle saved;
            try (var game=CoopSession.open(572,11,HeroClass.CLERIC)) {
                game.join(22,HeroClass.CLERIC);
                var reader=game.hero(seat);
                Rat[] targets={new Rat(),new Rat(),CoopMageTest.encounter(game,seat)};
                for(int i=0;i<2;i++) {
                    targets[i].pos=reader.pos-3+2*i;
                    GameScene.add(targets[i],2000);
                }
                game.observe(seat);
                SewerBeeTest.offer(game,seat);
                int previous=Buff.affect(targets[1],Blindness.class,1).id();
                ScrollOfRetribution scroll=new ScrollOfRetribution();
                MultiAlchemyTest.pick(game,seat,scroll);
                assertTrue(CoopFloorsTest.step(game,CoopSession.Action.READ_SCROLL,0,scroll));
                for(int i=0;i<3;i++) {
                    ids[i]=targets[i].id();
                    Blindness effect=targets[i].buff(Blindness.class);
                    assertNotNull(effect);
                    effects[i]=effect.id();
                    assertEquals(targets[i].HT-Math.round(targets[i].HT/10f),targets[i].HP);
                    assertTrue(effect.cooldown()>1);
                }
                assertEquals(previous,effects[1]);
                assertTrue(ids[0]>ids[2]);
                assertTrue(effects[0]<effects[2]);
                assertNull(reader.belongings.getItem(ScrollOfRetribution.class));
                assertNull(game.hero(1-seat).buff(Blindness.class));
                saved=game.checkpoint();
            }
            try (var game=CoopSession.restore(saved)) {
                for(int i=0;i<3;i++) {
                    var effect=((Rat)Actor.findById(ids[i])).buff(Blindness.class);
                    assertEquals(effects[i],effect.id());
                    assertNotNull(game.hero(seat).buff(Blindness.class));
                }
            }
        }
    }
}
