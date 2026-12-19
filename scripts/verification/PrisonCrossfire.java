package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Cripple;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.*;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Bundle;
import java.nio.file.*;
import java.util.ArrayList;
import static org.junit.Assert.*;

/** Isolated corridors, never inputs for a campaign or public route. D/G/N/S are placed actors.
 * Any NecroSkeleton in the trace must have been summoned by native AI. */
public final class PrisonCrossfire extends HeadlessDungeon {
    private static void sample(String mix,int seat,boolean wall,CoopSession g,int tick) {
        Hero hero=g.hero(seat);
        StringBuilder mobs=new StringBuilder();
        for (Mob m:Dungeon.level.mobs) {
            mobs.append(m.getClass().getSimpleName()).append('@').append(m.pos).append('/');
            for(int flags:new int[]{Ballistica.MAGIC_BOLT,Ballistica.PROJECTILE})
                mobs.append(new Ballistica(m.pos,hero.pos,flags).collisionPos==hero.pos?'1':'0');
            mobs.append(',');
        }
        System.out.printf("STAGED\t%s\t%d\t%b\t%d\t%d\t%d\t%d\t%d\t%b\t%s%n",
                mix,seat,wall,tick,g.turn(),hero.pos,hero.HP,g.hero(1-seat).HP,
                hero.buff(Cripple.class)!=null,mobs);
    }

    static void exercise(Bundle parent,String mix,int seat,boolean wall) {
        Bundle snapshot;
        int hp,cell;
        try(CoopSession g=CoopSession.restore(parent)) {
            assertEquals(7,Dungeon.depth);
            Level l=Dungeon.level;
            for(Mob m:new ArrayList<>(l.mobs)) {
                Actor.remove(m);
                l.mobs.remove(m);
            }
            int w=l.width(),center=w*(l.height()/2)+w/2;
            for (int y=-4;y<=4;y++) for (int x=-5;x<=5;x++) {
                int p=center+y*w+x;
                Level.set(p,wall && x==-2 && Math.abs(y)<2?Terrain.WALL:Terrain.EMPTY);
                l.traps.remove(p);
                l.plants.remove(p);
                l.discoverable[p]=true;
            }
            Hero target=g.hero(seat),other=g.hero(1-seat);
            target.pos=center;
            other.pos=center+3+w;
            target.HP=target.HT;
            other.HP=other.HT;
            for(char type:mix.toCharArray()) {
                Mob m;
                switch(type) {
                    case 'D':m=new DM100();m.pos=center-4;break;
                    case 'G':m=new Guard();m.pos=center-3*w;break;
                    case 'N':m=new Necromancer();m.pos=center-2*w+4;break;
                    case 'S':m=new Skeleton();m.pos=center+w-1;break;
                    default:throw new IllegalArgumentException(mix);
                }
                GameScene.add(m);
                g.attachSprite(m);
                m.aggro(target);
                if(type=='D')assertEquals(!wall,new Ballistica(m.pos,center,Ballistica.MAGIC_BOLT).collisionPos==center);
            }
            g.observe(0);
            g.observe(1);
            for(int i=0;i<=4;i++) {
                if(i>0) SewerSpecialActorTest.waitOne(g);
                sample(mix,seat,wall,g,i);
            }
            assertFalse(g.stopped());
            hp=target.HP;
            cell=target.pos;
            snapshot=g.checkpoint();
        }
        try(CoopSession restored=CoopSession.restore(snapshot)) {
            assertEquals(hp,restored.hero(seat).HP);
            assertEquals(cell,restored.hero(seat).pos);
            SewerSpecialActorTest.waitOne(restored);
            restored.validateActorGraph();
            sample(mix,seat,wall,restored,5);
        }
    }

    public static void main(String[] args)throws Exception {
        PrisonCrossfire env=new PrisonCrossfire();
        env.temporary.create();
        env.startBackend();
        try {
            SPDSettings.intro(false);
            for(String mix:new String[]{"G","D","N","DG","DS","DN","GN","DGN","DGNS"})
                for(int seat=0;seat<2;seat++)
                    for(boolean wall:new boolean[]{false,true})
                        try(var in=Files.newInputStream(Path.of(args[0]))) {
                            exercise(Bundle.read(in),mix,seat,wall);
                        }
        } finally {
            env.stopBackend();
            env.temporary.delete();
        }
    }
}
