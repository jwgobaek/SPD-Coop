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
    @Test public void normalPolicyDoesNotGateTheFirstCavesStair() {
        for(int owner=0;owner<2;owner++) {
            Bundle carried;
            long id;
            try(var g=CoopSession.open(578,11,HeroClass.ROGUE)) {
                g.join(22,HeroClass.CLERIC);
                TengusMask mask=PlayerGrowthTest.pickMask(g,owner);
                id=g.ownership.identity(mask);
                assertFalse(g.mayUseMask(owner));
                assertFalse(step(g,USE_MASK,g.hero(owner).heroClass.subClasses()[0].ordinal(),mask));
                SewerDepthTest.gate(g,true);
                assertEquals(11,Dungeon.depth);
                carried=g.checkpoint();
            }
            try(var g=CoopSession.restore(carried)) {
                assertEquals(11,Dungeon.depth);
                var mask=g.hero(owner).belongings.getItem(TengusMask.class);
                assertNotNull(mask);
                assertEquals(1,mask.quantity());
                assertEquals(id,g.ownership.identity(mask));
                assertEquals(g.player(owner),g.ownership.owner(mask));
                assertNull(g.hero(1-owner).belongings.getItem(TengusMask.class));
                for(int i=0;i<2;i++) {
                    assertEquals(HeroSubClass.NONE,g.hero(i).subClass);
                    assertFalse(g.mayUseMask(i));
                    assertFalse(g.mayClaimSubclass(i));
                }
                TenguArenaTest.waitOne(g);
                System.out.printf("OFF owner=%d physical=%d floor=11%n",owner,id);
            }
        }
    }

    @Test public void aFullBagLeavesTheSingleMaskOnTheFloor() {
        for (int seat=0;seat<2;seat++) {
            try (var g=CoopSession.open(578,11,HeroClass.ROGUE)) {
                g.join(22,HeroClass.CLERIC);
                int cell=TenguArenaTest.prepareSocket(g,"claim");
                SewerBeeTest.offer(g,seat);
                if (g.hero(1-seat).pos==cell) CavesBossTest.beside(g,1-seat,cell);
                var hero=g.hero(seat);
                hero.pos=cell;
                g.observe(seat);
                var mask=(TengusMask)Dungeon.level.heaps.get(cell).peek();
                var bag=hero.belongings.backpack;
                while (bag.items.size()<bag.capacity())
                    assertTrue(new com.shatteredpixel.shatteredpixeldungeon.items.armor.ClothArmor().collect(bag));
                long turn=g.turn();
                long id=g.ownership.identity(mask);
                assertFalse(step(g,PICK_UP,cell,mask));
                assertEquals(turn,g.turn());
                assertSame(mask,Dungeon.level.heaps.get(cell).peek());
                assertEquals(id,g.ownership.identity(mask));
                assertEquals(1,mask.quantity());
                assertFalse(hero.belongings.contains(mask));
                assertFalse(g.hero(1-seat).belongings.contains(mask));
                assertTrue(step(g,WAIT,0,null));
            }
        }
    }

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
                    // Arrangement for a single casualty. Keep the actual revival
                    // input, resource consumption and subsequent save authoritative.
                    SewerBeeTest.offer(g,owner);
                    MultiAlchemyTest.pick(g,owner,new com.shatteredpixel.shatteredpixeldungeon.items.Ankh());
                    CavesBossTest.beside(g,peer,g.hero(owner).pos);
                    var casualty=g.hero(owner);
                    casualty.damage(casualty.HP+casualty.shielding()+20,
                            new com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat());
                    g.finishEffects();
                    assertEquals(CoopSession.Life.DOWNED,g.life(owner));
                    assertEquals(peer,g.activeSeat());
                    assertTrue(step(g,REVIVE,casualty.pos,null));
                    assertEquals(CoopSession.Life.ALIVE,g.life(owner));
                    assertNull(casualty.belongings.getItem(com.shatteredpixel.shatteredpixeldungeon.items.Ankh.class));
                    after=g.checkpoint();
                }
                try(var g=CoopSession.restore(after)) {
                    assertEquals(11,Dungeon.depth);
                    assertEquals(rogue,g.hero(0).subClass);
                    assertEquals(cleric,g.hero(1).subClass);
                    assertEquals(CoopSession.Life.ALIVE,g.life(owner));
                    assertFalse(g.mayClaimSubclass(peer));
                    TenguArenaTest.waitOne(g);
                    System.out.printf("ROSTER owner=%d rogue=%s cleric=%s floor=11%n",owner,rogue,cleric);
                }
            }
        }
    }
}
