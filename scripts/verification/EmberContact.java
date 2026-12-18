package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.watabou.utils.PathFinder;
import com.watabou.utils.Random;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import static org.junit.Assert.*;
import static com.shatteredpixel.shatteredpixeldungeon.TenguArenaTest.*;

/**
 * Isolated, adjacent, mutually visible first exchanges. No campaign file is read or written.
 * Pair the rolls per direction so an extra strength roll cannot shift the counterattack.
 * This samples Char.attack directly. There is no scheduler, path choice, spell or resource cycle.
 */
public final class EmberContact extends HeadlessDungeon {
    private static void sample(PrintWriter out, int seat, String factor, int pairs) throws Exception {
        try (var game=CoopSession.open(578,11,HeroClass.ROGUE)) {
            game.join(22,HeroClass.CLERIC);
            arrive(game);
            enter(game,false);
            Hero hero=game.hero(seat);
            var enemy=boss();
            int level=(seat==0?4:3)+(factor.equals("level")?1:0);
            assertTrue(hero.lvl<=level);
            while (hero.lvl<level) hero.earnExp(hero.maxExp()-hero.exp,enemy.getClass());
            hero.updateHT(false);
            hero.STR=10+(factor.equals("strength")?1:0);
            hero.belongings.weapon().level((seat==0?1:0)+(factor.equals("weapon")?1:0));
            hero.belongings.armor().level(factor.equals("armor")?1:0);
            for(int offset:PathFinder.NEIGHBOURS8) {
                int pos=enemy.pos+offset;
                if(floor().passable[pos] && !floor().pit[pos] && pos!=game.hero(1-seat).pos) {
                    hero.pos=pos;
                    break;
                }
            }
            var view=game.observe(seat);
            var seen=Mob.class.getDeclaredField("enemySeen");
            seen.setAccessible(true);
            seen.setBoolean(enemy,true);
            enemy.fieldOfView=new boolean[floor().length()];
            floor().updateFieldOfView(enemy,enemy.fieldOfView);
            assertTrue(floor().adjacent(enemy.pos,hero.pos));
            assertTrue(enemy.fieldOfView[hero.pos] && view.visible(enemy.pos));
            assertTrue(enemy.defenseSkill(hero)>0 && hero.defenseSkill(enemy)>0);
            assertEquals(15+level*5,hero.HT);
            int hit=0,taken=0,damage=0,loss=0;
            for (int n=0;n<pairs;n++) {
                hero.HP=hero.HT;
                enemy.HP=enemy.HT-1;
                Random.pushGenerator(0x5a71cL+n*15485863L);
                try {
                    if (hero.attack(enemy)) hit++;
                } finally {
                    Random.popGenerator();
                }
                assertTrue(enemy.HP>=175);
                damage+=enemy.HT-1-enemy.HP;
                Random.pushGenerator(0x7b81dL+n*32452843L);
                try {
                    if (enemy.attack(hero)) taken++;
                } finally {
                    Random.popGenerator();
                }
                loss+=hero.HT-hero.HP;
            }
            out.printf("%d\t%s\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d%n",
                    seat,factor,hero.lvl,hero.STR(),hero.HT,hero.belongings.weapon().level(),
                    hero.belongings.armor().level(),pairs,hit,damage,taken,loss);
            out.flush();
        }
    }
    public static void main(String[] args) throws Exception {
        var test=new EmberContact();
        test.temporary.create();
        test.startBackend();
        try (var out=new PrintWriter(Files.newBufferedWriter(Path.of(args[0]),StandardOpenOption.CREATE_NEW))) {
            out.println("seat\tfactor\tlvl\tstr\tht\tweapon\tarmor\tpairs\theroHits\tdealt\ttenguHits\tlost");
            for(int seat=0;seat<2;seat++)
                for(String factor:new String[]{"base","level","strength","weapon","armor"})
                    sample(out,seat,factor,Integer.parseInt(args[1]));
            assertFalse(out.checkError());
        } finally {
            test.stopBackend();
            test.temporary.delete();
        }
    }
}
