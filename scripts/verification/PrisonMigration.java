package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Blob;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Freezing;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Terror;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mimic;
import com.shatteredpixel.shatteredpixeldungeon.items.TengusMask;
import com.shatteredpixel.shatteredpixeldungeon.items.food.MysteryMeat;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTerror;
import com.shatteredpixel.shatteredpixeldungeon.lan.BuildRevision;
import com.shatteredpixel.shatteredpixeldungeon.levels.PrisonBossLevel;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Bundle;
import java.nio.file.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static org.junit.Assert.*;

/** Staged native transitions. Keep this corpus separate from the seed 1105 ledger. */
public final class PrisonMigration extends HeadlessDungeon {
    static void stage(CoopSession game,String label,int seat) {
        switch(label) {
            case "mimic":
                SewerBeeTest.cross(game,Dungeon.level.exit());
                break;
            case "ice":
                int cell=CoopMageTest.encounter(game,seat).pos;
                var meat=new MysteryMeat();
                game.ownership.claim(meat,game.player(1-seat));
                Dungeon.level.drop(meat,cell);
                GameScene.add(Blob.seed(cell,3,Freezing.class));
                break;
            case "terror":
                CoopMageTest.encounter(game,seat);
                var page=new ScrollOfTerror();
                MultiAlchemyTest.pick(game,seat,page);
                SewerBeeTest.offer(game,seat);
                assertTrue(step(game,READ_SCROLL,0,page));
                break;
            case "pause":
                TenguArenaTest.arrive(game);
                TenguArenaTest.enter(game,false);
                TenguArenaTest.fight(game,PrisonBossLevel.State.FIGHT_START);
                assertEquals(PrisonBossLevel.State.FIGHT_PAUSE,TenguArenaTest.floor().state());
                break;
            case "arena":
                TenguArenaTest.prepareSocket(game,"devices");
                break;
            case "mask":
                PlayerGrowthTest.pickMask(game,seat);
                break;
            default: throw new IllegalArgumentException(label);
        }
    }

    static String facts(CoopSession game,String label,int seat) {
        switch(label) {
            case "mimic":
                var mimic=SewerSpecialActorTest.actor(Mimic.class);
                assertFalse(mimic.items.isEmpty());
                StringBuilder ids=new StringBuilder().append(mimic.id());
                for(var it:mimic.items) ids.append('/').append(it.getClass().getName()).append('/')
                        .append(it.quantity()).append('/').append(game.ownership.identity(it));
                return ids.toString();
            case "ice":
                var ice=Dungeon.level.blobs.get(Freezing.class);
                assertTrue(ice.volume>0);
                var meat=CoopSession.floorItems(Dungeon.level).values().stream().filter(MysteryMeat.class::isInstance)
                        .filter(it->game.ownership.owner(it)==game.player(1-seat)).findFirst().orElseThrow();
                return ice.id()+"/"+ice.volume+"/"+game.ownership.identity(meat);
            case "terror":
                var effects=new java.util.TreeMap<Integer,Integer>();
                for(var mob:Dungeon.level.mobs) {
                    Terror fear=mob.buff(Terror.class);
                    if(fear!=null) {
                        assertEquals(game.hero(seat).id(),fear.object);
                        effects.put(mob.id(),fear.id());
                    }
                }
                assertFalse(effects.isEmpty());
                return effects.toString();
            case "mask":
                var mask=game.hero(seat).belongings.getItem(TengusMask.class);
                assertNotNull(mask);
                assertEquals(1,mask.quantity());
                assertEquals(game.player(seat),game.ownership.owner(mask));
                assertFalse(game.mayUseMask(seat));
                assertFalse(game.mayClaimSubclass(1-seat));
                return game.ownership.identity(mask)+"/"+seat;
            default:
                return TenguArenaTest.signature(game);
        }
    }

    static void check(Path dir,boolean write,int seat,String name) throws Exception {
        Path file=dir.resolve(name+"-"+seat+".bundle"), expected=Path.of(file+".txt");
        Bundle image=null;
        if (!write) try (var in=Files.newInputStream(file)) { image=Bundle.read(in); }
        boolean boss=name.matches("mask|pause|arena");
        try (var g=write ? CoopSession.open(name.equals("mimic")?408:boss?578:572,11,
                boss?HeroClass.WARRIOR:HeroClass.MAGE) : CoopSession.restore(image)) {
            if(write) {
                g.join(22,boss?HeroClass.HUNTRESS:HeroClass.MAGE);
                stage(g,name,seat);
            }
            Bundle snapshot=g.checkpoint();
            String signature=g.turn()+"/"+g.activeSeat()+"/"+facts(g,name,seat);
            if(write) {
                try(var out=Files.newOutputStream(file,StandardOpenOption.CREATE_NEW)) {
                    assertTrue(Bundle.write(snapshot,out));
                }
                Files.writeString(expected,signature,StandardOpenOption.CREATE_NEW);
            } else {
                assertEquals(Files.readString(expected),signature);
                assertTrue(step(g,WAIT,0,null));
                g.validateActorGraph();
                g.checkpoint();
            }
        }
    }

    public static void main(String[] args) throws Exception {
        if(args.length!=2 || !args[0].matches("write|read")) throw new IllegalArgumentException("write|read directory");
        boolean write=args[0].equals("write");
        if(write) assertEquals("7c2087f36edd",BuildRevision.ID);
        System.out.println("ENGINE_BUILD "+BuildRevision.ID);
        var env=new PrisonMigration();
        env.temporary.create();
        env.startBackend();
        try {
            for(String name:new String[]{"mimic","ice","terror","mask","pause","arena"}) {
                int seats=name.matches("ice|terror|mask")?2:1;
                for(int seat=0;seat<seats;seat++) {
                    check(Path.of(args[1]),write,seat,name);
                    System.out.println("VERIFIED65 "+name+" seat="+seat);
                }
            }
        } finally { env.stopBackend();env.temporary.delete(); }
    }
}
