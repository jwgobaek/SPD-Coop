package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Chill;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.FlavourBuff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Frost;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Paralysis;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Flow;
import com.shatteredpixel.shatteredpixeldungeon.items.EquipableItem;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.Ring;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfWealth;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfArcana;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfElements;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;

import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Lucky;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import java.util.List;
import java.util.HashSet;
import java.util.Set;

import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.EQUIP;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.UNEQUIP;
import static org.junit.Assert.*;

/** Exercise the native timed effects and water movement with two independently equipped heroes. */
public class RingEnvironmentSurvey extends HeadlessDungeon {
    private static void duration(Hero hero, Class<? extends FlavourBuff> type, float expected) {
        var effect = Buff.affect(hero, type);
        float before = effect.cooldown();
        Buff.affect(hero, type, 10f);
        assertEquals(expected, effect.cooldown() - before, .001f);
        effect.detach();
    }

    private static void check(int seat) {
        try (var game = CoopSession.open(572, 11, HeroClass.WARRIOR)) {
            game.join(22, HeroClass.WARRIOR);
            CoopMageTest.encounter(game, seat);
            var arcana = new RingOfArcana();
            arcana.upgrade().identify(false);
            MultiAlchemyTest.pick(game, seat, arcana);
            assertTrue(CoopFloorsTest.step(game, EQUIP, 0, arcana));
            var elements = new RingOfElements();
            elements.upgrade().identify(false);
            MultiAlchemyTest.pick(game, 1-seat, elements);
            assertTrue(CoopFloorsTest.step(game, EQUIP, 0, elements));
            for (int i=0; i<2; i++) {
                var hero = game.hero(i);
                hero.belongings.armor().inscribe(new Flow());
                Level.set(hero.pos, Terrain.EMPTY);
                float drySpeed = hero.speed();
                Level.set(hero.pos, Terrain.WATER);
                float wetSpeed = hero.speed();
                float expectedBoost = i==seat ? 2f*1.175f*1.175f : 2f;
                assertEquals(expectedBoost, wetSpeed/drySpeed, .001f);
                for (Class<? extends FlavourBuff> type : List.of(Paralysis.class, Chill.class, Frost.class)) {
                    duration(hero, type, i==seat ? 10f : 10f*.825f*.825f);
                }
                System.out.printf("PASS seat=%d arcanaSeat=%d flow=%.4f statuses=Paralysis,Chill,Frost%n", i, seat, wetSpeed/drySpeed);
            }
        }
    }

    private static void curses(int seat) {
        for (String stage : List.of("weararcana","wearelements","wearforce","wearaim","wearwealth")) {
            try (var game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
                game.join(22,HeroClass.WARRIOR);
                CoopMageTest.encounter(game,seat);
                Ring ring=WearableRingTest.trialRing(stage+seat);
                ring.cursed=true;
                ring.identify(false);
                MultiAlchemyTest.pick(game,seat,ring);
                long id=game.ownership.identity(ring);
                assertTrue(CoopFloorsTest.step(game,EQUIP,0,ring));
                SewerBeeTest.offer(game,seat);
                assertFalse(CoopFloorsTest.step(game,UNEQUIP,0,ring));
                assertTrue(ring.isEquipped(game.hero(seat)));
                assertFalse(ring.isEquipped(game.hero(1-seat)));
                assertEquals(id,game.ownership.identity(ring));
                System.out.printf("PASS cursed %s wearer=%d id=%d%n", stage, seat, id);
            }
        }
    }

    private static void rareAndLucky(int seat) {
        Bundle state;
        Set<Long> ids=new HashSet<>();
        int cell;
        try (var game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
            game.join(22,HeroClass.WARRIOR);
            var target=CoopMageTest.encounter(game,seat);
            var preparedRing=new RingOfWealth();
            preparedRing.upgrade().identify(false);
            MultiAlchemyTest.pick(game,seat,preparedRing);
            var owner=game.hero(seat);
            assertTrue(CoopFloorsTest.step(game,EQUIP,0,preparedRing));
            var weapon=(Weapon)owner.belongings.weapon();
            weapon.enchant(new Lucky());
            // Stage a rare drop due on this kill. Use the unmodified native Lucky roll.
            Buff.affect(owner,RingOfWealth.TriesToDropTracker.class).countUp(1);
            var rareCounter=Buff.affect(owner,RingOfWealth.DropsToEquipTracker.class);
            assertEquals(0,rareCounter.count(),0);
            cell=target.pos;
            assertNull(Dungeon.level.heaps.get(cell));
            Random.pushGenerator(572L);
            try {
                int attempts=0;
                while (target.buff(Lucky.LuckProc.class)==null && attempts++<512)
                    weapon.enchantment.proc(weapon,owner,target,1);
                assertNotNull(target.buff(Lucky.LuckProc.class));
                target.HP=1;
                target.damage(1,owner);
            } finally {
                Random.popGenerator();
            }
            assertFalse(target.isAlive());
            var heap=Dungeon.level.heaps.get(cell);
            assertEquals(2,heap.size());
            assertEquals(1,heap.items.stream().filter(i -> i instanceof EquipableItem).count());
            for (var drop : heap.items) {
                assertTrue(ids.add(game.ownership.identity(drop)));
                assertEquals(0,game.ownership.owner(drop));
            }
            assertTrue(rareCounter.count()>0);
            assertNull(game.hero(1-seat).buff(RingOfWealth.DropsToEquipTracker.class));
            state=game.checkpoint();
        }
        try (var game=CoopSession.restore(state)) {
            var heap=Dungeon.level.heaps.get(cell);
            assertEquals(2,heap.size());
            for (var drop : heap.items) assertTrue(ids.remove(game.ownership.identity(drop)));
            assertTrue(ids.isEmpty());
            System.out.printf("PASS rare equipment and Lucky consumable on one staged native kill seat=%d%n",seat);
        }
    }

    public static void main(String[] args) throws Exception {
        var backend = new RingEnvironmentSurvey();
        backend.temporary.create();
        backend.startBackend();
        try {
            check(0);
            check(1);
            for (int seat=0; seat<2; seat++) {
                curses(seat);
                rareAndLucky(seat);
            }
        } finally {
            backend.stopBackend();
            backend.temporary.delete();
        }
    }
}
