package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.bombs.Bomb;
import com.watabou.utils.Bundle;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import static org.junit.Assert.*;

/** Synthetic engine-only saves. Run write and read in separate JVMs, without any seat credentials. */
public final class Fuse31Evidence extends HeadlessDungeon {
    static final String[] MODES={"armed","frost","chain","away","returned"};

    static void write(int seat, String mode, Path file) throws Exception {
        try (var game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
            game.join(22,HeroClass.WARRIOR);
            game.beginFuseTrial();
            boolean crossing=mode.equals("away") || mode.equals("returned");
            if (crossing) SewerSpecialActorTest.atGate(game,Dungeon.level.exit());
            else CoopMageTest.encounter(game,seat);
            int cell=game.hero(seat).pos+(crossing ? 0:2);
            var item=new Bomb();
            item.landInTrial(game.hero(seat),cell);
            int actor=item.fuse.id();
            long source=game.ownership.identity(item);
            if (crossing) {
                CoopFloorsTest.cross(game);
                assertNull(Actor.findById(actor));
                if (mode.equals("returned")) SewerBeeTest.cross(game,Dungeon.level.entrance());
            } else if (mode.equals("chain")) {
                var other=new Bomb();
                other.landInTrial(game.hero(1-seat),cell+1);
                item.fuse.timeToNow();
                for(int i=0;i<8 && item.fuse!=null;i++) SewerSpecialActorTest.waitOne(game);
                assertEquals(source,other.rootExplosion());
                assertSame(game.hero(seat),other.damageOwner());
            } else if (mode.equals("frost")) {
                Dungeon.level.heaps.get(cell).freeze();
            }
            Bundle state=game.checkpoint();
            try (var out=Files.newOutputStream(file,StandardOpenOption.CREATE_NEW)) {
                assertTrue(Bundle.write(state,out));
            }
            Files.writeString(Path.of(file+".txt"),cell+" "+actor+" "+source+" "+game.hero(seat).id()+"\n",
                    StandardOpenOption.CREATE_NEW);
        }
    }

    static void read(int seat,String mode,Path file) throws Exception {
        String[] ids=Files.readString(Path.of(file+".txt")).trim().split(" ");
        int cell=Integer.parseInt(ids[0]), actor=Integer.parseInt(ids[1]);
        long id=Long.parseLong(ids[2]);
        try(var in=Files.newInputStream(file)) {
            var state=Bundle.read(in);
            assertEquals(31,state.getInt("schema"));
            try(var game=CoopSession.restore(state)) {
                assertEquals(Integer.parseInt(ids[3]),game.hero(seat).id());
                if (mode.equals("away")) {
                    assertEquals(2,Dungeon.depth);
                    assertNull(Actor.findById(actor));
                    for (int i=0;i<6;i++) SewerSpecialActorTest.waitOne(game);
                    SewerBeeTest.cross(game,Dungeon.level.entrance());
                }
                assertEquals(1,Dungeon.depth);
                var heap=Dungeon.level.heaps.get(cell);
                if (mode.equals("chain")) {
                    assertNull(heap);
                    assertNull(Dungeon.level.heaps.get(cell+1));
                    assertNull(Actor.findById(actor));
                    var rat=Actor.findChar(cell+1);
                    assertTrue(rat.HP<rat.HT);
                } else {
                    var bomb=(Bomb)heap.peek();
                    assertEquals(id,game.ownership.identity(bomb));
                    assertEquals(game.player(seat),game.ownership.owner(bomb));
                    if (mode.equals("frost")) {
                        assertNull(bomb.fuse);
                        assertNull(Actor.findById(actor));
                    } else {
                        assertSame(bomb.fuse,Actor.findById(actor));
                        assertTrue(bomb.boundFuse());
                        assertEquals(2f,bomb.fuse.cooldown(),0f);
                        assertEquals(game.hero(seat).id(),bomb.throwerId());
                    }
                }
                SewerSpecialActorTest.waitOne(game);
                game.checkpoint();
                System.out.printf("RESTORED %s item=%d actor=%d caster=%s nextTurn=%d%n",
                        file.getFileName(),id,actor,ids[3],game.turn());
            }
        }
    }

    public static void main(String[] args) throws Exception {
        var fixture=new Fuse31Evidence();
        fixture.temporary.create();
        fixture.startBackend();
        try {
            for(int seat=0;seat<2;seat++) for(String mode:MODES) {
                var file=Path.of(args[1],"31-"+mode+"-"+seat+".bundle");
                if ("write".equals(args[0])) write(seat,mode,file); else read(seat,mode,file);
            }
        } finally { fixture.stopBackend(); fixture.temporary.delete(); }
    }
}
