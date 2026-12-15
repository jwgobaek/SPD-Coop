package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Blindness;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Bandit;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Thief;
import com.shatteredpixel.shatteredpixeldungeon.items.food.Food;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.PhaseShift;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Bundle;
import java.nio.file.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static org.junit.Assert.*;

/** Run write with the dcf0111 test runtime, read in a new VM with the candidate. */
public final class Legacy61 extends HeadlessDungeon {
    static void bandit(CoopSession game,int seat,boolean away) {
        var rat=CoopMageTest.encounter(game,seat);
        Actor.remove(rat);
        Dungeon.level.mobs.remove(rat);
        var h=game.hero(seat);
        Thief thief=new Bandit();
        thief.pos=h.pos+1;
        GameScene.add(thief,2000);
        game.observe(seat);
        SewerCrystalMimicTest.pack(game,seat,3);
        thief.attackProc(h,1);
        if (away) {
            for(int i=0;i<22 && h.buff(Blindness.class)!=null;i++) SewerSpecialActorTest.waitOne(game);
            assertNull(h.buff(Blindness.class));
            SewerDepthTest.gate(game,true);
        }
    }

    static void run(Path dir,boolean write,int seat,String feature) throws Exception {
        if (feature.startsWith("body") || feature.startsWith("reading")) {
            Legacy60.run(dir,write,seat,feature);
            return;
        }
        Path file=dir.resolve(feature+"-"+seat+".bundle");
        Path expected=Path.of(file+".txt");
        Bundle saved=null;
        if (!write) try(var in=Files.newInputStream(file)) { saved=Bundle.read(in); }
        try(var game=write?SkeletonInsertTest.room():CoopSession.restore(saved)) {
            String signature;
            if (feature.startsWith("bandit")) {
                boolean away=feature.endsWith("away");
                if (write) {
                    bandit(game,seat,away);
                    try(var out=Files.newOutputStream(file,StandardOpenOption.CREATE_NEW)) {
                        assertTrue(Bundle.write(game.checkpoint(),out));
                    }
                }
                if (away) {
                    assertEquals(2,Dungeon.depth);
                    assertFalse(Dungeon.level.mobs.stream().anyMatch(m->m instanceof Bandit));
                    SewerDepthTest.gate(game,false);
                }
                Thief thief=(Thief)Dungeon.level.mobs.stream().filter(m->m instanceof Bandit).findFirst().orElseThrow();
                assertTrue(thief.item instanceof Food);
                assertEquals(1,thief.item.quantity());
                assertEquals(game.player(seat),game.ownership.owner(thief.item));
                signature=thief.id()+"/"+game.ownership.identity(thief.item)+"/"+thief.pos;
            } else if (feature.startsWith("lock")) {
                if (write) {
                    var input=SharedLockTest.stage(game,seat,feature);
                    if (feature.contains("pick")) assertTrue(step(game,PICK_UP,input.cell,Dungeon.level.heaps.get(input.cell).peek()));
                    else assertTrue(step(game,feature.endsWith("door") ? UNLOCK : OPEN,input.cell,null));
                }
                assertTrue(SharedLockTest.published(game,seat,feature));
                signature=SharedLockTest.signature(game,seat);
            } else {
                if(write) {
                    var input=PhaseSpellTest.stage(game,seat,feature);
                    assertTrue(step(game,PHASE_SHIFT,input.cell,game.hero(seat).belongings.getItem(PhaseShift.class)));
                }
                assertTrue(PhaseSpellTest.published(game,seat,feature));
                signature=PhaseSpellTest.signature(game,seat);
            }
            signature=game.turn()+"/"+game.activeSeat()+"/"+signature;
            if (write) {
                if (!feature.startsWith("bandit")) try(var out=Files.newOutputStream(file,StandardOpenOption.CREATE_NEW)) {
                    assertTrue(Bundle.write(game.checkpoint(),out));
                }
                Files.writeString(expected,signature,StandardOpenOption.CREATE_NEW);
            } else {
                assertEquals(Files.readString(expected),signature);
                assertTrue(step(game,WAIT,0,null));
                game.checkpoint();
            }
        }
    }

    public static void main(String[] args) throws Exception {
        if(args.length!=2 || !args[0].matches("write|read")) throw new IllegalArgumentException("write|read directory");
        var backend=new Legacy61();
        backend.temporary.create();
        backend.startBackend();
        try {
            for(String feature:new String[]{"lockpickgold","lockpickcrystal","lockgold","lockcrystal","lockdoor",
                    "phasecast","bandit","banditaway","bodyANTIMAGIC","bodyOBFUSCATION",
                    "readingmorpharttarget","readingmorphspenttarget"}) for(int seat=0;seat<2;seat++) {
                run(Path.of(args[1]),args[0].equals("write"),seat,feature);
                System.out.println("VERIFIED61 "+feature+" seat="+seat);
            }
        } finally { backend.stopBackend();backend.temporary.delete(); }
    }
}
