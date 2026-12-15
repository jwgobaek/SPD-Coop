package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.Stasis;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.*;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTransmutation;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Dagger;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import java.nio.file.*;

import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.MultiAlchemyTest.pick;
import static org.junit.Assert.*;

/** Start a known transmutation, refuse a protected target, then repeat in another JVM. */
public final class ArtifactRefusal extends HeadlessDungeon {
    private enum Mode { TOME_WORN, TOME_BAG, ACTIVE, HELD }

    private static void arrange(CoopSession game, int seat, Mode mode) {
        var owner=game.hero(seat);
        var tome=owner.belongings.getItem(HolyTome.class);
        if (mode==Mode.TOME_WORN || mode==Mode.TOME_BAG) {
            CoopMageTest.encounter(game,seat);
            SewerBeeTest.offer(game,seat);
            if (mode==Mode.TOME_BAG) assertTrue(step(game,UNEQUIP,0,tome));
        } else {
            RoseCompanionTest.stage(game,seat,"rosesummon");
            var rose=owner.belongings.getItem(DriedRose.class);
            var dagger=new Dagger();
            pick(game,seat,dagger.identify());
            assertTrue(rose.changeOutfit(owner,true,dagger));
            assertTrue(step(game,ROSE_SUMMON,0,rose));
            if (mode==Mode.HELD) {
                PoweredWandSummonTest.empower(game,seat,rose.activeGhost(owner));
                SewerBeeTest.offer(game,seat);
                assertTrue(step(game,STASIS,owner.pos,tome));
            }
            SewerBeeTest.offer(game,seat);
            assertTrue(step(game,UNEQUIP,0,rose));
        }
        var scroll=new ScrollOfTransmutation();
        pick(game,seat,scroll.identify());
        assertTrue(step(game,READ_SCROLL,0,scroll));
    }

    private static Artifact target(CoopSession game, int seat, Mode mode) {
        var owner=game.hero(seat);
        if (mode==Mode.TOME_BAG || mode==Mode.TOME_WORN) return owner.belongings.getItem(HolyTome.class);
        return owner.belongings.getItem(DriedRose.class);
    }

    private static String describe(CoopSession game, int seat, Mode mode) {
        var h=game.hero(seat);
        Artifact item=target(game,seat,mode);
        assertEquals(mode==Mode.TOME_WORN,item.isEquipped(h));
        assertEquals(game.player(seat),game.ownership.owner(item));
        var scroll=h.belongings.getItem(ScrollOfTransmutation.class);
        assertEquals(1,scroll.quantity());
        Bundle b=new Bundle();
        item.storeInBundle(b);
        String state=seat+"/"+mode+"/"+game.turn()+"/"+game.ownership.identity(scroll)+"/"
                +game.ownership.identity(item)+"/"+item.trueLevel()+"/"+b.getInt("charge")+"/"+b.getFloat("partialcharge");
        if (item instanceof DriedRose) {
            var rose=(DriedRose)item;
            var ghost=mode==Mode.HELD ? (DriedRose.GhostHero)Stasis.getStasisAlly(h) : rose.activeGhost(h);
            assertNotNull(ghost);
            assertSame(h,ghost.commander());
            assertTrue(rose.ghostWeapon() instanceof Dagger);
            assertFalse(h.belongings.backpack.contains(rose.ghostWeapon()));
            assertEquals(game.player(seat),game.ownership.owner(rose.ghostWeapon()));
            Bundle identity=new Bundle();
            ghost.storeInBundle(identity);
            assertEquals(game.ownership.identity(rose),identity.getLong("source_rose"));
            state+="/"+ghost.id()+"/"+ghost.HP+"/"+game.ownership.identity(rose.ghostWeapon());
        }
        return state;
    }

    private static String refuse(CoopSession game, int seat, Mode mode) {
        String state=describe(game,seat,mode);
        var selector=game.reading(seat);
        assertNotNull(selector);
        var rng=Random.worldState();
        var pool=Generator.Category.ARTIFACT.probs.clone();
        assertFalse(step(game,SCROLL_TARGET,0,target(game,seat,mode)));
        assertSame(selector,game.reading(seat));
        assertEquals(state,describe(game,seat,mode));
        assertArrayEquals(pool,Generator.Category.ARTIFACT.probs,0f);
        assertArrayEquals(rng,Random.worldState());
        return state;
    }

    public static void main(String[] args) throws Exception {
        var test=new ArtifactRefusal();
        test.temporary.create();
        test.startBackend();
        try {
            for (Mode mode:Mode.values()) for (int seat=0;seat<2;seat++) {
                Path prefix=Path.of(args[1],mode+"-"+seat);
                Path save=Path.of(prefix+".bundle"), record=Path.of(prefix+".txt");
                if (args[0].equals("write")) {
                    try (var game=CoopSession.open(572,11,HeroClass.CLERIC)) {
                        game.join(22,HeroClass.CLERIC);
                        arrange(game,seat,mode);
                        String signature=refuse(game,seat,mode);
                        try (var out=Files.newOutputStream(save,StandardOpenOption.CREATE_NEW)) {
                            assertTrue(Bundle.write(game.checkpoint(),out));
                        }
                        Files.writeString(record,signature,StandardOpenOption.CREATE_NEW);
                        System.out.println("REJECT "+signature);
                    }
                } else {
                    assertEquals("read",args[0]);
                    try (var in=Files.newInputStream(save); var game=CoopSession.restore(Bundle.read(in))) {
                        String signature=refuse(game,seat,mode);
                        assertEquals(Files.readString(record),signature);
                        assertTrue(step(game,SCROLL_CANCEL,0,null));
                        assertNull(game.reading(seat));
                        assertEquals(signature,describe(game,seat,mode));
                        assertTrue(step(game,WAIT,0,null));
                        game.checkpoint();
                        System.out.println("RESTORED "+signature);
                    }
                }
            }
        } finally {
            test.stopBackend();
            test.temporary.delete();
        }
    }
}
