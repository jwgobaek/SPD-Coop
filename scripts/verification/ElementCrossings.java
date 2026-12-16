package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Elemental.AllyNewBornElemental;
import com.shatteredpixel.shatteredpixeldungeon.items.EnergyCrystal;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.quest.Embers;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.Alchemize;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.SummonElemental;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.StoneOfBlink;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.shatteredpixel.shatteredpixeldungeon.plants.Firebloom;
import com.watabou.utils.Bundle;
import com.watabou.utils.PathFinder;
import com.watabou.utils.Random;
import org.junit.Test;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.MultiAlchemyTest.pick;
import static org.junit.Assert.*;

import static com.shatteredpixel.shatteredpixeldungeon.ElementBindingTest.pet;

/** Staged actors and gate positions. No campaign path or public lobby switch. */
public class ElementCrossings extends HeadlessDungeon {
    @Test public void originalNonIntelligentAllySleepsOnItsFloorAndReturnsWithOwner() throws Exception {
        for(String material:new String[]{"fire","ice","shock","chaos"}) for(boolean mine:new boolean[]{false,true}) for(int seat=0;seat<2;seat++) {
            int actor, caster; long id;
            Bundle saved;
            try (var g=CavesInteriorTest.open(mine?570:572)) {
                if (mine) MiningBranchTest.prepareEntrance(g,570);
                // A gate can border pits, plants or hidden traps. This fixture
                // tests dormancy, so stage the cast on an open landing first.
                var l=Dungeon.level;
                int center=-1;
                outer: for (int p=l.width()+1; p<l.length()-l.width()-1; p++) {
                    if (l.map[p]!=com.shatteredpixel.shatteredpixeldungeon.levels.Terrain.EMPTY
                            || Actor.findChar(p)!=null || l.heaps.get(p)!=null || l.traps.get(p)!=null) continue;
                    for (int d:PathFinder.NEIGHBOURS8)
                        if (!l.passable[p+d] || l.plants.get(p+d)!=null || l.traps.get(p+d)!=null || l.pit[p+d]
                                || Actor.findChar(p+d)!=null) continue outer;
                    center=p;
                    break;
                }
                assertTrue(center>0);
                g.hero(seat).pos=center;
                g.observe(seat);
                g.beginElementalTrial();
                pick(g,seat,new SummonElemental().quantity(2));
                var reagent=ElementBindingTest.reagent(material);
                reagent.identify();
                // Stage one identified reagent in the pack. The extra PICK_UP turn in the
                // separate hazard run killed the guest before travel in the mine.
                assertTrue(reagent.collect(g.hero(seat).belongings.backpack));
                g.ownership.claim(reagent,g.player(seat));
                var stack=g.hero(seat).belongings.getItem(SummonElemental.class);
                id=g.ownership.identity(stack);
                assertTrue(step(g,IMBUE,RoseCompanionTest.index(g.hero(seat),reagent),stack));
                assertTrue(step(g,CALL_ELEMENTAL,0,stack));
                actor=pet(g,seat).id();
                System.out.printf("STAGE material=%s mine=%b seat=%d%n",material,mine,seat);
                caster=g.hero(seat).id();
                if (mine) MiningBranchTest.atBranchGate(g,Dungeon.level.getTransition(
                        com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition.Type.BRANCH_EXIT).cell());
                else SewerSpecialActorTest.atGate(g,Dungeon.level.exit());
                if (g.stairs.stair()<0) for (int s=0;s<2;s++) {
                    var h=g.hero(s);
                    System.out.printf("NO_GATE seat=%d life=%s pos=%d hp=%d root=%b paralysis=%d effects=%s%n",s,g.life(s),h.pos,h.HP,h.rooted,h.paralysed,h.buffs());
                }
                CoopFloorsTest.cross(g);
                assertNull(Actor.findById(actor));
                assertEquals(mine?1:0,Dungeon.branch);
                for (var mob:Dungeon.level.mobs) assertNotEquals(actor,mob.id());
                saved=g.checkpoint();
            }
            try (var g=CoopSession.restore(saved)) {
                assertNull(Actor.findById(actor));
                assertEquals(mine?1:0,Dungeon.branch);
                if (mine) MiningBranchTest.atBranchGate(g,Dungeon.level.entrance());
                else SewerSpecialActorTest.atGate(g,Dungeon.level.entrance());
                if (g.stairs.stair()<0) for (int s=0;s<2;s++) {
                    var h=g.hero(s);
                    System.out.printf("NO_GATE seat=%d life=%s pos=%d hp=%d root=%b paralysis=%d effects=%s%n",s,g.life(s),h.pos,h.HP,h.rooted,h.paralysed,h.buffs());
                }
                CoopFloorsTest.cross(g);
                assertEquals(0,Dungeon.branch);
                assertEquals(mine?13:1,Dungeon.depth);
                assertEquals(actor,pet(g,seat).id());
                assertEquals(caster,CoopSession.summonerOf(pet(g,seat)).id());
                var stack=g.hero(seat).belongings.getItem(SummonElemental.class);
                assertEquals(id,g.ownership.identity(stack));
                assertEquals(ElementBindingTest.image(material),stack.image());
                assertEquals(1,stack.quantity());
                g.checkpoint();
                System.out.printf("CROSS seat=%d kind=%s mine=%b actor=%d caster=%d item=%d%n",seat,material,mine,actor,caster,id);
            }
        }
    }

}
