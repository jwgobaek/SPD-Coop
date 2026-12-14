package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.MasterThievesArmband;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.TimekeepersHourglass;
import com.shatteredpixel.shatteredpixeldungeon.items.food.SmallRation;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfExperience;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;

import static org.junit.Assert.*;

/** Run separately from JUnit. The freeze and shop fixtures have no public room input. */
public class SpellbookArtifactBoundaries extends HeadlessDungeon {
    private static Bundle state(com.watabou.utils.Bundlable item) {
        Bundle saved=new Bundle();
        item.storeInBundle(saved);
        return saved;
    }

    private static void frozenPair() {
        Bundle checkpoint;
        int[][] tiles=new int[2][];
        int[] ids=new int[2];
        try (CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
            game.join(22,HeroClass.WARRIOR);
            for (int seat=0;seat<2;seat++) {
                Hero owner=game.hero(seat);
                TimekeepersHourglass glass=new TimekeepersHourglass();
                tiles[seat]=new int[]{owner.pos,owner.pos+1};
                var pending=glass.new timeFreeze();
                for (int cell:tiles[seat]) pending.setDelayedPress(cell);
                pending.setDelayedPress(owner.pos);
                Bundle original=state(glass);
                original.put("buff",pending);
                glass.restoreFromBundle(original);
                owner.belongings.artifact=glass;
                game.ownership.claim(glass,game.player(seat));
                glass.activate(owner);
                var freeze=owner.buff(TimekeepersHourglass.timeFreeze.class);
                ids[seat]=freeze.id();
                freeze.processTime(2.75f);
                assertEquals(4,glass.charges());
                assertEquals(1.25f,state(freeze).getFloat("turnsToCost"),0f);
                assertArrayEquals(tiles[seat],state(freeze).getIntArray("presses"));
            }
            assertNotEquals(ids[0],ids[1]);
            checkpoint=game.checkpoint();
        }
        try (CoopSession game=CoopSession.restore(checkpoint)) {
            for (int seat=0;seat<2;seat++) {
                Hero owner=game.hero(seat);
                var freeze=owner.buff(TimekeepersHourglass.timeFreeze.class);
                assertEquals(ids[seat],freeze.id());
                assertSame(owner,freeze.target);
                assertArrayEquals(tiles[seat],state(freeze).getIntArray("presses"));
                assertEquals(1.25f,state(freeze).getFloat("turnsToCost"),0f);
                assertEquals(4,owner.belongings.getItem(TimekeepersHourglass.class).charges());
                System.out.printf("ISOLATED freeze seat=%d actor=%d charge=4 remainder=1.25 uniquePresses=2%n",seat,freeze.id());
            }
            // Exercise the native release callback with real level objects on an isolated test floor.
            CoopMageTest.encounter(game,0);
            int plantCell=game.hero(0).pos-2, trapCell=game.hero(0).pos+2;
            var plant=Dungeon.level.plant(new com.shatteredpixel.shatteredpixeldungeon.plants.Earthroot.Seed(),plantCell);
            var alarm=Dungeon.level.setTrap(new com.shatteredpixel.shatteredpixeldungeon.levels.traps.AlarmTrap(),trapCell);
            com.shatteredpixel.shatteredpixeldungeon.levels.Level.set(trapCell,com.shatteredpixel.shatteredpixeldungeon.levels.Terrain.TRAP);
            assertNotNull(plant);
            var freeze=game.hero(0).buff(TimekeepersHourglass.timeFreeze.class);
            freeze.setDelayedPress(plantCell);
            freeze.setDelayedPress(trapCell);
            freeze.setDelayedPress(trapCell);
            assertSame(plant,Dungeon.level.plants.get(plantCell));
            assertTrue(alarm.active);
            freeze.detach();
            for (int i=0;i<6 && alarm.active;i++)
                assertTrue(CoopFloorsTest.step(game,CoopSession.Action.WAIT,0,null));
            assertNull(Dungeon.level.plants.get(plantCell));
            assertFalse(alarm.active);
            System.out.println("ISOLATED manual freeze release triggered native Earthroot and AlarmTrap");
        }
    }

    /** Charge boundaries through Char.spendConstant, without enabling a party freeze command. */
    private static void overlap(int seat) {
        Bundle checkpoint;
        int actor;
        try (var game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
            game.join(22,HeroClass.WARRIOR);
            Hero owner=game.hero(seat), other=game.hero(1-seat);
            TimekeepersHourglass glass=new TimekeepersHourglass();
            Bundle equipped=state(glass);
            equipped.put("buff",glass.new timeFreeze());
            glass.restoreFromBundle(equipped);
            owner.belongings.artifact=glass;
            game.ownership.claim(glass,game.player(seat));
            glass.activate(owner);
            actor=owner.buff(TimekeepersHourglass.timeFreeze.class).id();
            var bubble=Buff.affect(owner,com.shatteredpixel.shatteredpixeldungeon.plants.Swiftthistle.TimeBubble.class);
            bubble.reset();
            float start=owner.cooldown(), peer=other.cooldown();
            int charge=glass.charges();
            owner.spend(2);
            assertEquals(charge,glass.charges());
            owner.spend(.5f);
            assertEquals(charge-1,glass.charges());
            assertEquals("7",bubble.iconTextDisplay());
            assertEquals(start,owner.cooldown(),0);
            assertEquals(peer,other.cooldown(),0);
            checkpoint=game.checkpoint();
        }
        try (var game=CoopSession.restore(checkpoint)) {
            Hero owner=game.hero(seat), other=game.hero(1-seat);
            var freeze=owner.buff(TimekeepersHourglass.timeFreeze.class);
            assertEquals(actor,freeze.id());
            assertEquals(1.5f,state(freeze).getFloat("turnsToCost"),0f);
            var bubble=owner.buff(com.shatteredpixel.shatteredpixeldungeon.plants.Swiftthistle.TimeBubble.class);
            assertEquals("7",bubble.iconTextDisplay());
            var glass=owner.belongings.getItem(TimekeepersHourglass.class);
            int charged=glass.charges();
            float peer=other.cooldown();
            owner.spend(1.5f + 2*charged);
            assertEquals(0,glass.charges());
            assertNull(owner.buff(TimekeepersHourglass.timeFreeze.class));
            assertEquals("7",bubble.iconTextDisplay());
            owner.spend(1);
            assertEquals("6",bubble.iconTextDisplay());
            assertEquals(peer,other.cooldown(),0f);
            assertNull(other.buff(TimekeepersHourglass.timeFreeze.class));
            System.out.printf("ISOLATED freeze seat=%d actor=%d remainder=1.5 exhausted=0 bubble=7->6 peerClockUnchanged%n",seat,actor);
        }
    }

    private static void nativeShopRolls() {
        try (CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
            game.join(22,HeroClass.WARRIOR);
            for (int seat=0;seat<2;seat++) {
                Hero wearer=game.hero(seat);
                MasterThievesArmband band=new MasterThievesArmband();
                wearer.belongings.artifact=band;
                band.activate(wearer);
                band.charge(wearer,35);
                assertEquals(3,state(band).getInt("charge"));
                assertEquals(.5f,state(band).getFloat("partialcharge"),.0001f);
                assertTrue(band.actions(wearer).contains(MasterThievesArmband.AC_STEAL));
                assertFalse(band.actions(game.hero(1-seat)).contains(MasterThievesArmband.AC_STEAL));
                Buff.affect(wearer,MagicImmune.class);
                assertFalse(band.actions(wearer).contains(MasterThievesArmband.AC_STEAL));
                wearer.buff(MagicImmune.class).detach();
                var thievery=wearer.buff(MasterThievesArmband.Thievery.class);
                Item pricey=new PotionOfExperience().quantity(20);
                float chance=thievery.stealChance(pricey);
                assertTrue(chance>0f && chance<1f);
                Random.pushGenerator(12345);
                try { assertFalse(thievery.steal(pricey)); } finally { Random.popGenerator(); }
                assertEquals(3,state(band).getInt("charge"));
                SmallRation food=new SmallRation();
                int cost=thievery.chargesToUse(food);
                assertEquals(1f,thievery.stealChance(food),0f);
                assertTrue(thievery.steal(food));
                assertEquals(3-cost,state(band).getInt("charge"));
                System.out.printf("ISOLATED armband seat=%d foodValue=%d cost=%d expensiveChance=%.5f remaining=%d%n",
                        seat,food.value(),cost,chance,3-cost);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        var fixture=new SpellbookArtifactBoundaries();
        fixture.temporary.create();
        fixture.startBackend();
        try {
            frozenPair();
            nativeShopRolls();
            overlap(0);
            overlap(1);
        } finally {
            fixture.stopBackend();
            fixture.temporary.delete();
        }
    }
}
