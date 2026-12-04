package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.Ankh;
import com.shatteredpixel.shatteredpixeldungeon.items.BrokenSeal;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.ClothArmor;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.PlateArmor;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Flow;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose.GhostHero;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Shortsword;
import com.watabou.utils.Bundle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

/** Write and read isolated casualty, travel and ghost-equipment boundaries in separate VMs. */
public class RoseLifecycle extends HeadlessDungeon {
    private static void run(String mode, Path save, int seat, String event) throws Exception {
        if (mode.equals("write")) {
            try (CoopSession room=CoopSession.open(572,11,HeroClass.WARRIOR)) {
                room.join(22,HeroClass.WARRIOR);
                StagedInput input=RoseCompanionTest.stage(room,seat,"roseoutfit");
                Hero owner=room.hero(seat);
                DriedRose rose=owner.belongings.getItem(DriedRose.class);
                assertTrue(CoopFloorsTest.step(room,ROSE_WEAPON,input.cell,rose));
                GhostHero ghost=rose.activeGhost(owner);
                Bundle evidence=new Bundle();
                evidence.put("ghost",ghost.id());
                evidence.put("rose",room.ownership.identity(rose));
                evidence.put("gear",room.ownership.identity(rose.outfit(true)));
                if (event.equals("petal")) {
                    DriedRose otherRose = new DriedRose();
                    MultiAlchemyTest.pick(room,1-seat,otherRose);
                    DriedRose.Petal petal = new DriedRose.Petal();
                    petal.bindToRose(rose);
                    assertSame(rose,petal.roseFor(owner));
                    assertNull(petal.roseFor(room.hero(1-seat)));
                    Dungeon.level.drop(petal,owner.pos);
                    evidence.put("petal",room.ownership.identity(petal));
                    evidence.put("cell",owner.pos);
                    evidence.put("level",rose.level());
                    evidence.put("other_level",otherRose.level());
                } else if (event.equals("armor")) {
                    ClothArmor cloth = new ClothArmor();
                    cloth.inscribe(new Flow());
                    cloth.augment = Armor.Augment.DEFENSE;
                    cloth.identify(false);
                    // The native selector rejects actual curses, unknown curse state and seals.
                    cloth.cursed = true;
                    assertFalse(rose.acceptsGear(cloth));
                    cloth.cursed = false;
                    cloth.cursedKnown = false;
                    assertFalse(rose.acceptsGear(cloth));
                    cloth.cursedKnown = true;
                    ClothArmor sealed = new ClothArmor();
                    sealed.identify(false);
                    sealed.affixSeal(new BrokenSeal(), owner);
                    assertFalse(rose.acceptsGear(sealed));
                    PlateArmor heavy = new PlateArmor();
                    heavy.cursedKnown = true;
                    assertFalse(rose.acceptsGear(heavy));
                    MultiAlchemyTest.pick(room,seat,cloth);
                    assertTrue(CoopFloorsTest.step(room,ROSE_ARMOR,RoseCompanionTest.index(owner,cloth),rose));
                    assertFalse(owner.belongings.contains(cloth));
                    assertSame(cloth,ghost.armor());
                    evidence.put("armor",room.ownership.identity(cloth));
                } else if (event.equals("travel")) {
                    SewerSpecialActorTest.atGate(room,Dungeon.level.exit());
                    CoopFloorsTest.cross(room);
                    assertEquals(2,Dungeon.depth);
                    assertSame(ghost,rose.activeGhost(owner));
                } else if (event.equals("return")) {
                    SewerBeeTest.offer(room,seat);
                    while (owner.belongings.backpack.items.size()<owner.belongings.backpack.capacity()) {
                        Shortsword filler=new Shortsword();
                        assertTrue(filler.collect(owner.belongings.backpack));
                    }
                    assertTrue(CoopFloorsTest.step(room,ROSE_RETURN_WEAPON,0,rose));
                    assertNull(rose.outfit(true));
                    evidence.put("cell",owner.pos);
                } else if (event.equals("ghostdeath")) {
                    ghost.die(new Rat());
                    assertNull(rose.activeGhost(owner));
                    assertEquals(0,rose.charges());
                } else if (event.equals("unequip")) {
                    SewerBeeTest.offer(room,seat);
                    assertTrue(CoopFloorsTest.step(room,UNEQUIP,0,rose));
                    int hp=ghost.HP;
                    for (int n=0;n<8 && ghost.HP==hp;n++) {
                        assertTrue(CoopFloorsTest.step(room,WAIT,0,null));
                    }
                    assertTrue(ghost.HP<hp);
                } else {
                    if (event.equals("revive")) MultiAlchemyTest.pick(room,seat,new Ankh());
                    else assertEquals("dead",event);
                    owner.damage(owner.HP+owner.shielding()+20,new Rat());
                    room.finishEffects();
                    assertEquals(event.equals("revive") ? CoopSession.Life.DOWNED : CoopSession.Life.DEAD,room.life(seat));
                }
                evidence.put("room",room.checkpoint());
                try (var out=Files.newOutputStream(save,StandardOpenOption.CREATE_NEW)) {
                    assertTrue(Bundle.write(evidence,out));
                }
            }
        } else {
            Bundle evidence;
            try (var in=Files.newInputStream(save)) { evidence=Bundle.read(in); }
            try (CoopSession room=CoopSession.restore(evidence.getBundle("room"))) {
                Hero owner=room.hero(seat);
                DriedRose rose=owner.belongings.getItem(DriedRose.class);
                assertEquals(evidence.getLong("rose"),room.ownership.identity(rose));
                if (event.equals("return")) {
                    var weapon=Dungeon.level.heaps.get(evidence.getInt("cell")).peek();
                    assertNull(rose.outfit(true));
                    assertEquals(evidence.getLong("gear"),room.ownership.identity(weapon));
                    assertEquals(room.player(seat),room.ownership.owner(weapon));
                } else {
                    assertEquals(evidence.getLong("gear"),room.ownership.identity(rose.outfit(true)));
                    if (event.equals("ghostdeath")) {
                        assertNull(rose.activeGhost(owner));
                        assertNull(Actor.findById(evidence.getInt("ghost")));
                        for (int n=0;n<6 && !rose.canSummon(owner);n++) {
                            rose.charge(owner,25f);
                            assertTrue(CoopFloorsTest.step(room,WAIT,0,null));
                        }
                        SewerBeeTest.offer(room,seat);
                        assertTrue(CoopFloorsTest.step(room,ROSE_SUMMON,0,rose));
                        assertNotEquals(evidence.getInt("ghost"),rose.activeGhost(owner).id());
                    } else {
                        if (event.equals("travel")) {
                            assertEquals(2,Dungeon.depth);
                            SewerSpecialActorTest.atGate(room,Dungeon.level.entrance());
                            CoopFloorsTest.cross(room);
                            assertEquals(1,Dungeon.depth);
                        }
                        if (event.equals("dead") || event.equals("revive")) {
                            SewerBeeTest.offer(room,1-seat);
                            int hp=CoopSession.reviveHP(room.preDeathHP(seat),owner.HT);
                            assertEquals(event.equals("revive"),CoopFloorsTest.step(room,REVIVE,owner.pos,null));
                            assertEquals(event.equals("revive") ? hp : 0,owner.HP);
                        }
                        GhostHero ghost=rose.activeGhost(owner);
                        assertSame(owner,ghost.commander());
                        assertEquals(evidence.getInt("ghost"),ghost.id());
                    }
                    if (event.equals("petal")) {
                        DriedRose.Petal petal = (DriedRose.Petal)Dungeon.level.heaps.get(evidence.getInt("cell")).peek();
                        assertEquals(evidence.getLong("petal"),room.ownership.identity(petal));
                        assertEquals(room.player(seat),room.ownership.owner(petal));
                        assertNull(petal.roseFor(room.hero(1-seat)));
                        SewerBeeTest.offer(room,seat);
                        assertTrue(CoopFloorsTest.step(room,PICK_UP,owner.pos,petal));
                        assertEquals(evidence.getInt("level")+1,rose.level());
                        assertEquals(evidence.getInt("other_level"),room.hero(1-seat).belongings.getItem(DriedRose.class).level());
                    }
                    if (event.equals("armor")) {
                        GhostHero ghost = rose.activeGhost(owner);
                        Armor restored = ghost.armor();
                        assertTrue(restored instanceof ClothArmor && restored.glyph instanceof Flow);
                        assertEquals(Armor.Augment.DEFENSE, restored.augment);
                        assertEquals(evidence.getLong("armor"), room.ownership.identity(restored));
                        assertEquals(room.player(seat), room.ownership.owner(restored));
                        var enemy = Dungeon.level.mobs.stream().filter(m -> m instanceof Rat).findFirst().orElseThrow();
                        int before = enemy.HP;
                        com.watabou.utils.Random.pushGenerator(55103L);
                        try {
                            for (int n=0; n<16 && enemy.HP==before; n++) ghost.attack(enemy);
                            assertTrue("Actual ghost attack must deal damage", enemy.HP<before);
                            assertTrue(ghost.drRoll() >= restored.DRMin());
                        } finally {
                            com.watabou.utils.Random.popGenerator();
                        }
                        SewerBeeTest.offer(room,seat);
                        assertTrue(CoopFloorsTest.step(room,ROSE_RETURN_ARMOR,0,rose));
                        assertNull(ghost.armor());
                        assertTrue(owner.belongings.contains(restored));
                        assertEquals(evidence.getLong("armor"),room.ownership.identity(restored));
                    }
                    assertSame(rose.outfit(true),rose.activeGhost(owner).weapon());
                }
                room.validateActorGraph();
                System.out.println("PASS "+event+" seat="+seat+" originalGhost="+evidence.getInt("ghost")
                        +" rose="+evidence.getLong("rose")+" gear="+evidence.getLong("gear"));
            }
        }
    }

    public static void main(String[] args) throws Exception {
        RoseLifecycle fixture=new RoseLifecycle();
        fixture.temporary.create();
        fixture.startBackend();
        try { run(args[0],Path.of(args[1]),Integer.parseInt(args[2]),args[3]); }
        finally { fixture.stopBackend(); fixture.temporary.delete(); }
    }
}
