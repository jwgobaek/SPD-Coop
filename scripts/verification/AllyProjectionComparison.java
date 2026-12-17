package com.shatteredpixel.shatteredpixeldungeon.lan;

import com.shatteredpixel.shatteredpixeldungeon.*;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.cleric.PowerOfMany.LightAlly;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.duelist.Feint.AfterImage;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.huntress.SpiritHawk.HawkAlly;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.rogue.ShadowClone.ShadowAlly;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.rogue.SmokeBomb.NinjaLog;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfLivingEarth.EarthGuardian;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfRegrowth.Lotus;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfWarding.Ward;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import java.util.List;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Wandmaker;
import org.junit.Test;
import static org.junit.Assert.*;

/** Arranged encounters, using the real actor classes and the decoded per-seat wire projection. */
public final class AllyProjectionComparison extends HeadlessDungeon {
    @Test public void nativeAlliesKeepOccupancyWithoutDrawingFire() throws Exception {
        for (int seat : new int[]{0,1}) for (int offset : new int[]{-1,1}) {
            try (CoopSession room=CoopSession.open(575,11,HeroClass.WARRIOR)) {
                room.join(22,HeroClass.CLERIC);
                var rat=CoopMageTest.encounter(room,seat);
                rat.pos=room.hero(seat).pos-offset;
                for (Mob ally : List.of(new Ward(),new EarthGuardian(),new Lotus(),
                        new LightAlly(1),new ShadowAlly(room.hero(seat)),new HawkAlly(),new AfterImage(),new NinjaLog(),
                        new Wandmaker())) {
                    // Projection fixture only. A quest giver on depth 1 is filtered
                    // by basicMob before either replica could receive its cell.
                    int savedDepth=Dungeon.depth;
                    if (ally instanceof Wandmaker) Dungeon.depth=8;
                    String kind=ally.getClass().getSimpleName();
                    ally.pos=room.hero(seat).pos+offset;
                    if (ally.HT==0) ally.HP=ally.HT=1;
                    GameScene.add(ally,2000);
                    room.observe(seat);
                    var both=ProjectionChecks.decodedSeat(room,seat);
                    assertEquals(kind,both.monsters.get(ally.pos));
                    // Lotus is a stationary neutral NPC in the original, not an ALLY actor.
                    assertEquals(kind,ally instanceof Lotus || ally instanceof Wandmaker ? null : "1",both.source.rows.get("friendly"+ally.pos));
                    assertFalse(kind,VaultPublicRoute.Guide.enemy(both,ally.pos));
                    assertEquals(kind,List.of(rat.pos),ExperienceProgress.visibleAttackTargets(both));
                    Dungeon.level.mobs.remove(rat);
                    room.observe(seat);
                    var alone=ProjectionChecks.decodedSeat(room,seat);
                    assertEquals(kind,alone.monsters.get(ally.pos));
                    assertTrue(kind,VaultPublicRoute.Guide.calm(alone));
                    assertTrue(kind,ExperienceProgress.visibleAttackTargets(alone).isEmpty());
                    assertTrue(kind,new VaultPublicRoute.Guide().dangerDistance(alone,alone.pos)>1);
                    System.out.printf("PROJECTED seat=%d ally=%s offset=%d enemy=%d alone=calm%n",seat,kind,offset,rat.pos);
                    Dungeon.level.mobs.add(rat);
                    Actor.remove(ally);
                    Dungeon.level.mobs.remove(ally);
                    Dungeon.depth=savedDepth;
                }
            }
        }
    }
}
