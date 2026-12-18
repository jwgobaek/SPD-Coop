package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.*;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.*;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfRetribution;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

/** Supplemental fixtures, independent of the single full Gradle report. */
public final class BlastEdges extends HeadlessDungeon {
    @Test public void snapshotBeforeKillAndRestore() {
        for(int seat=0;seat<2;seat++) for(String mode:Arrays.asList("empty","single","mixed","lethal","explosion","swarm","necromancer")) {
            com.watabou.utils.Bundle before,after;
            try(var g=CoopSession.open(572,11,HeroClass.ROGUE)) {
                g.join(22,HeroClass.CLERIC);
                var h=g.hero(seat);
                var rat=CoopMageTest.encounter(g,seat);
                h.HP=mode.equals("explosion")?h.HT:Math.max(2,h.HT/5);
                if(mode.equals("empty")) {
                    Actor.remove(rat);
                    Dungeon.level.mobs.remove(rat);
                } else if(!mode.equals("single")) {
                    Mob left;
                    switch(mode) {
                        case "explosion": left=new Skeleton(); break;
                        case "swarm": left=new Swarm(); break;
                        case "necromancer": left=new Necromancer(); break;
                        default: left=new Rat(); break;
                    }
                    left.pos=h.pos-(mode.equals("explosion")?1:3);
                    if(mode.matches("explosion|mixed|lethal")) left.HP=1;
                    if(mode.equals("lethal")) rat.HP=1;
                    GameScene.add(left,2000);
                }
                g.observe(seat);
                SewerBeeTest.offer(g,seat);
                var page=new ScrollOfRetribution();
                MultiAlchemyTest.pick(g,seat,page);
                before=g.checkpoint();
            }
            try(var g=CoopSession.restore(before)) {
                var h=g.hero(seat);
                int visible=0;
                for(var m:Dungeon.level.mobs) if(g.knowledge(h).visible(m.pos)) visible++;
                assertEquals(mode,mode.equals("empty")?0:mode.equals("single")?1:2,visible);
                int hp=h.HP;
                var page=h.belongings.getItem(ScrollOfRetribution.class);
                assertTrue(CoopFloorsTest.step(g,CoopSession.Action.READ_SCROLL,0,page));
                int alive=0;
                for(Mob m:Dungeon.level.mobs) if(m.isAlive()) {
                    alive++;
                    assertNotNull(mode,m.buff(Blindness.class));
                }
                assertEquals(mode,mode.matches("empty|lethal")?0:mode.matches("swarm|necromancer")?2:1,alive);
                if(mode.equals("explosion")) assertTrue(h.HP<hp);
                assertNull(h.belongings.getItem(ScrollOfRetribution.class));
                assertNotNull(h.buff(Weakness.class));
                after=g.checkpoint();
                System.out.printf("BLAST seat=%d mode=%s hp=%d-%d alive=%d%n",seat,mode,hp,h.HP,alive);
            }
            try(var g=CoopSession.restore(after)) {
                assertNotNull(g.hero(seat).buff(Blindness.class));
                assertNull(g.hero(1-seat).buff(Blindness.class));
                assertTrue(CoopFloorsTest.step(g,CoopSession.Action.WAIT,0,null));
            }
        }
    }

    @Test public void rejectRatherThanFilterNonHostiles() {
        for(int seat=0;seat<2;seat++) for(var side:Arrays.asList(Char.Alignment.NEUTRAL,Char.Alignment.ALLY)) {
            try(var g=CoopSession.open(572,11,HeroClass.ROGUE)) {
                g.join(22,HeroClass.CLERIC);
                var target=CoopMageTest.encounter(g,seat);
                target.alignment=side;
                var h=g.hero(seat);
                var page=new ScrollOfRetribution();
                page.identify();
                MultiAlchemyTest.pick(g,seat,page);
                SewerBeeTest.offer(g,seat);
                long turn=g.turn();
                assertFalse(CoopFloorsTest.step(g,CoopSession.Action.READ_SCROLL,0,page));
                assertEquals(turn,g.turn());
                assertSame(page,h.belongings.getItem(ScrollOfRetribution.class));
                assertEquals(target.HT,target.HP);
                assertNull(target.buff(Blindness.class));
                assertTrue(CoopFloorsTest.step(g,CoopSession.Action.WAIT,0,null));
            }
        }
    }
}
