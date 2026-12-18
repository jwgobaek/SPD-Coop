package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Terror;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTerror;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Bundle;
import org.junit.Test;
import static org.junit.Assert.*;

public class ArrivalOrderTest extends HeadlessDungeon {
    @Test public void terrorOrdersOnlyNewAttachmentsAndRetainsTheExistingDebuff() {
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
                int previous=Buff.affect(targets[1],Terror.class,1).id();
                ScrollOfTerror scroll=new ScrollOfTerror();
                MultiAlchemyTest.pick(game,seat,scroll);
                assertTrue(CoopFloorsTest.step(game,CoopSession.Action.READ_SCROLL,0,scroll));
                for(int i=0;i<3;i++) {
                    ids[i]=targets[i].id();
                    Terror effect=targets[i].buff(Terror.class);
                    assertNotNull(effect);
                    effects[i]=effect.id();
                    assertEquals(reader.id(),effect.object);
                    assertTrue(effect.cooldown()>1);
                }
                assertEquals(previous,effects[1]);
                assertTrue(ids[0]>ids[2]);
                assertTrue(effects[0]<effects[2]);
                assertNull(reader.belongings.getItem(ScrollOfTerror.class));
                assertNull(game.hero(1-seat).buff(Terror.class));
                saved=game.checkpoint();
            }
            try (var game=CoopSession.restore(saved)) {
                for(int i=0;i<3;i++) {
                    var effect=((Rat)Actor.findById(ids[i])).buff(Terror.class);
                    assertEquals(effects[i],effect.id());
                    assertEquals(game.hero(seat).id(),effect.object);
                }
            }
        }
    }

    @Test public void firstCheckpointDoesNotAllocateMimicLootAfterAnUnrelatedItem() {
        long[][] order=new long[2][];
        for (int early=0;early<2;early++) {
            Bundle save;
            int actor;
            try (var game=CoopSession.open(408,1,HeroClass.MAGE)) {
                game.join(2,HeroClass.MAGE);
                SewerBeeTest.cross(game,Dungeon.level.exit());
                var mimic=SewerSpecialActorTest.actor(com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mimic.class);
                actor=mimic.id();
                if(early==1) game.checkpoint();
                long next=game.ownership.identity(new com.shatteredpixel.shatteredpixeldungeon.items.Gold());
                order[early]=mimic.items.stream().mapToLong(game.ownership::identity).toArray();
                assertTrue(order[early].length>0);
                for(long id:order[early]) assertTrue(id<next);
                save=game.checkpoint();
            }
            try (var game=CoopSession.restore(save)) {
                var mimic=(com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mimic)Actor.findById(actor);
                assertArrayEquals(order[early],mimic.items.stream().mapToLong(game.ownership::identity).toArray());
            }
        }
        assertArrayEquals(order[0],order[1]);
    }
}
