package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.TengusMask;
import com.shatteredpixel.shatteredpixeldungeon.levels.PrisonBossLevel.State;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.TenguArenaTest.*;
import static org.junit.Assert.*;

/** Arranged fights only. A prior subclass is a hypothetical reward boundary, never a normal run. */
public final class MaskDropComparison extends HeadlessDungeon {
    private static int masks() {
        return (int) CoopSession.floorItems(Dungeon.level).values().stream().filter(TengusMask.class::isInstance).count();
    }

    private static void test(int killer,int prior) {
        try (var room=CoopSession.open(578,11,HeroClass.WARRIOR)) {
            room.join(22,HeroClass.HUNTRESS);
            prepareSocket(room,"kill");
            if (prior>=0) room.hero(prior).subClass=room.hero(prior).heroClass.subClasses()[0];
            int last=-1;
            for(int i=0;i<80 && floor().state()==State.FIGHT_ARENA;i++) {
                int who=room.activeSeat();
                if (who==killer) {
                    lineUp(room);
                    assertTrue(step(room,ATTACK,boss().pos,null));
                    last=who;
                } else assertTrue(step(room,WAIT,0,null));
            }
            assertEquals(State.WON,floor().state());
            assertEquals(killer,last);
            assertEquals(prior==0 ? 0:1,masks());
            assertFalse(room.mayUseMask(0));
            assertFalse(room.mayUseMask(1));
            assertFalse(room.mayClaimSubclass(0));
            assertFalse(room.mayClaimSubclass(1));
            if (prior<0) {
                room.validateActorGraph();
                room.checkpoint();
                assertTrue(step(room,WAIT,0,null));
                assertEquals(1,masks());
            }
            System.out.printf("STAGED killer=%d prior=%d hostReference=%s floorMasks=%d mode=OFF%n",
                    last,prior,Dungeon.hero==room.hero(0),masks());
        }
    }

    public static void main(String[] args) throws Exception {
        var env=new MaskDropComparison();
        env.temporary.create();
        env.startBackend();
        try {
            for(int p=-1;p<=1;p++) for(int k=0;k<=1;k++) test(k,p);
        } finally {
            env.stopBackend();
            env.temporary.delete();
        }
    }
}
