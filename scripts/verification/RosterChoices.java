package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroSubClass;
import com.shatteredpixel.shatteredpixeldungeon.items.TengusMask;
import com.watabou.utils.Bundle;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;

/** Uses the staged arena and stair fixtures. Never enables the trial on a normal save. */
public final class RosterChoices extends HeadlessDungeon {
    @Test public void separateChoicesAcrossSaves() {
        for(int owner=0;owner<2;owner++) {
            for(var rogue:HeroClass.ROGUE.subClasses()) for(var cleric:HeroClass.CLERIC.subClasses()) {
                var choices=new HeroSubClass[]{rogue,cleric};
                int peer=1-owner;
                Bundle first,second,after;
                try(var g=CoopSession.open(578,11,HeroClass.ROGUE)) {
                    g.join(22,HeroClass.CLERIC);
                    var mask=PlayerGrowthTest.pickMask(g,owner);
                    assertFalse(g.mayUseMask(owner));
                    assertFalse(step(g,USE_MASK,choices[owner].ordinal(),mask));
                    g.beginMaskTrial(CoopSession.MaskTrial.ROSTER);
                    assertFalse(step(g,USE_MASK,choices[peer].ordinal(),mask));
                    SewerBeeTest.offer(g,peer);
                    assertFalse(step(g,USE_MASK,choices[peer].ordinal(),mask));
                    SewerBeeTest.offer(g,owner);
                    assertEquals(1,mask.quantity());
                    assertTrue(step(g,USE_MASK,choices[owner].ordinal(),mask));
                    assertNull(g.hero(owner).belongings.getItem(TengusMask.class));
                    first=g.checkpoint();
                }
                try(var g=CoopSession.restore(first)) {
                    assertEquals(choices[owner],g.hero(owner).subClass);
                    assertEquals(HeroSubClass.NONE,g.hero(peer).subClass);
                    assertFalse(g.mayUseMask(owner));
                    assertFalse(g.mayClaimSubclass(owner));
                    SewerBeeTest.offer(g,peer);
                    assertTrue(g.mayClaimSubclass(peer));
                    assertFalse(step(g,CLAIM_SUBCLASS,choices[owner].ordinal(),null));
                    assertTrue(step(g,CLAIM_SUBCLASS,choices[peer].ordinal(),null));
                    second=g.checkpoint();
                }
                try(var g=CoopSession.restore(second)) {
                    for(int i=0;i<2;i++) {
                        SewerBeeTest.offer(g,i);
                        assertNull(g.hero(i).belongings.getItem(TengusMask.class));
                        assertFalse(g.mayClaimSubclass(i));
                        assertFalse(step(g,CLAIM_SUBCLASS,choices[i].ordinal(),null));
                        assertFalse(g.hero(i).talents.get(2).isEmpty());
                        assertEquals(choices[i],g.hero(i).subClass);
                    }
                    SewerDepthTest.gate(g,true);
                    assertEquals(11,Dungeon.depth);
                    after=g.checkpoint();
                }
                try(var g=CoopSession.restore(after)) {
                    assertEquals(11,Dungeon.depth);
                    assertEquals(rogue,g.hero(0).subClass);
                    assertEquals(cleric,g.hero(1).subClass);
                    TenguArenaTest.waitOne(g);
                    System.out.printf("ROSTER owner=%d rogue=%s cleric=%s floor=11%n",owner,rogue,cleric);
                }
            }
        }
    }
}
