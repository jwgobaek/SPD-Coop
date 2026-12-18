package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.items.spells.BeaconOfReturning;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.ReclaimTrap;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.AlarmTrap;

import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.assertTrue;

/** Test-only, before accepting the first measured network action. */
public class WatchSpellFixture extends HeadlessDungeon {
    public static void prepare(CoopSession room,int seat,String scenario) {
        CoopMageTest.encounter(room,seat);
        room.beginElementalTrial();
        int pos=room.hero(seat).pos;
        if (scenario.startsWith("alarm")) {
            ReclaimTrap spell=new ReclaimTrap();
            MultiAlchemyTest.pick(room,seat,spell);
            Dungeon.level.setTrap(new AlarmTrap().reveal(),pos+1);
            Level.set(pos+1,Terrain.TRAP);
            room.observe(seat);
            if (scenario.equals("alarm-release")) assertTrue(step(room,RECLAIM,pos+1,spell));
        } else {
            BeaconOfReturning spell=new BeaconOfReturning();
            MultiAlchemyTest.pick(room,seat,spell);
            if (scenario.equals("return")) {
                assertTrue(step(room,MARK_BEACON,0,spell));
                SewerBeeTest.offer(room,seat);
                assertTrue(step(room,MOVE,pos-1,null));
            }
        }
        SewerBeeTest.offer(room,seat);
    }
}
