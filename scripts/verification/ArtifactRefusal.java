package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.Stasis;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.*;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTransmutation;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Dagger;
import com.shatteredpixel.shatteredpixeldungeon.items.Ankh;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.ClothArmor;
import com.shatteredpixel.shatteredpixeldungeon.items.food.Food;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.lan.RoseShortcut;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import java.nio.file.*;

import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.MultiAlchemyTest.pick;
import static org.junit.Assert.*;

/** Start a known transmutation, refuse a protected target, then repeat in another JVM. */
public final class ArtifactRefusal extends HeadlessDungeon {
    private enum Mode { TOME_WORN, TOME_BAG, ACTIVE, HELD, PARKED }

    private static void arrange(CoopSession game, int seat, Mode mode, Path snapshot) throws Exception {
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
            var armor=new ClothArmor();
            pick(game,seat,armor.identify());
            assertTrue(rose.changeOutfit(owner,false,armor));
            assertTrue(step(game,ROSE_SUMMON,0,rose));
            if (mode==Mode.PARKED) {
                // Transfers normally move a living ghost. Save a real record separately to probe a retained reference.
                var image=new Bundle();
                var ghost=rose.activeGhost(owner);
                image.put("mobs",java.util.List.of(ghost));
                try (var out=Files.newOutputStream(snapshot,StandardOpenOption.CREATE_NEW)) {
                    assertTrue(Bundle.write(image,out));
                }
                ghost.damage(ghost.HT*10,SewerSpecialActorTest.actor(Rat.class));
                assertFalse(ghost.isAlive());
                for (int i=0;i<4;i++) assertTrue(step(game,WAIT,0,null));
            }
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
        if (target(game,seat,mode) instanceof DriedRose) {
            while (Generator.randomArtifact()!=null) {}
            while (new Ankh().collect(owner.belongings.backpack)) {}
            assertFalse(owner.belongings.backpack.canHold(new Ankh()));
            if (mode==Mode.PARKED) assertTrue(((DriedRose)target(game,seat,mode)).readyForTransmutation());
            Dungeon.level.drop(new Food(),owner.pos);
        }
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
            assertTrue(rose.ghostArmor() instanceof ClothArmor);
            assertFalse(h.belongings.backpack.contains(rose.ghostArmor()));
            assertEquals(game.player(seat),game.ownership.owner(rose.ghostArmor()));
            assertFalse(h.belongings.backpack.canHold(new Ankh()));
            var floor=Dungeon.level.heaps.get(h.pos);
            assertEquals(1,floor.items.size());
            assertTrue(floor.peek() instanceof Food);
            state+="/"+game.ownership.identity(rose.ghostArmor())+"/"+game.ownership.identity(rose.ghostWeapon());
            for(float chance:Generator.Category.ARTIFACT.probs) assertEquals(0f,chance,0f);
            assertTrue(rose.ghostWeapon() instanceof Dagger);
            assertFalse(h.belongings.backpack.contains(rose.ghostWeapon()));
            assertEquals(game.player(seat),game.ownership.owner(rose.ghostWeapon()));
            if (mode==Mode.PARKED) {
                assertNull(ghost);
                return state;
            }
            assertNotNull(ghost);
            assertSame(h,ghost.commander());
            Bundle identity=new Bundle();
            ghost.storeInBundle(identity);
            assertEquals(game.ownership.identity(rose),identity.getLong("source_rose"));
            state+="/"+ghost.id()+"/"+ghost.HP+"/"+game.ownership.identity(rose.ghostWeapon());
        }
        return state;
    }

    @SuppressWarnings("unchecked")
    private static String refuse(CoopSession game, int seat, Mode mode, Path snapshot) throws Exception {
        if(mode!=Mode.PARKED) return reject(game,seat,mode);
        var field=CoopFloors.class.getDeclaredField("dormant");
        field.setAccessible(true);
        var floors=(java.util.Map<Integer,Bundle>)field.get(game.stairs);
        assertTrue(floors.isEmpty());
        var record=new Bundle();
        try(var in=Files.newInputStream(snapshot)) { record.put("level", Bundle.read(in)); }
        floors.put(2,record);
        try {
            long source=game.ownership.identity(target(game,seat,mode));
            assertTrue(game.stairs.hasParkedGhost(game.hero(seat),source));
            String state=reject(game,seat,mode);
            assertTrue(game.stairs.hasParkedGhost(game.hero(seat),source));
            return state;
        } finally {
            // Never put a partial floor into a room checkpoint.
            floors.remove(2);
        }
    }

    private static String reject(CoopSession game, int seat, Mode mode) throws Exception {
        String state=describe(game,seat,mode);
        var selector=game.reading(seat);
        assertNotNull(selector);
        var shortcut=new RoseShortcut(game,seat,target(game,seat,mode).image());
        var rng=Random.worldState();
        var pool=Generator.Category.ARTIFACT.probs.clone();
        assertFalse(step(game,SCROLL_TARGET,0,target(game,seat,mode)));
        assertSame(selector,game.reading(seat));
        assertEquals(state,describe(game,seat,mode));
        assertArrayEquals(pool,Generator.Category.ARTIFACT.probs,0f);
        assertArrayEquals(rng,Random.worldState());
        shortcut.unchanged(game,seat);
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
                Path snapshot=Path.of(prefix+".ghost");
                if (args[0].equals("write")) {
                    try (var game=CoopSession.open(572,11,HeroClass.CLERIC)) {
                        game.join(22,HeroClass.CLERIC);
                        arrange(game,seat,mode,snapshot);
                        String signature=refuse(game,seat,mode,snapshot);
                        try (var out=Files.newOutputStream(save,StandardOpenOption.CREATE_NEW)) {
                            assertTrue(Bundle.write(game.checkpoint(),out));
                        }
                        Files.writeString(record,signature,StandardOpenOption.CREATE_NEW);
                        System.out.println("REJECT "+signature);
                    }
                } else {
                    assertEquals("read",args[0]);
                    try (var in=Files.newInputStream(save); var game=CoopSession.restore(Bundle.read(in))) {
                        String signature=refuse(game,seat,mode,snapshot);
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
