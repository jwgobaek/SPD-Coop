package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.*;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Bundle;
import org.junit.Test;

import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

public class SwordCleaveTest extends HeadlessDungeon {
    static StagedInput prepare(CoopSession game, int seat, String mode) {
        Rat rat = CoopMageTest.encounter(game, seat);
        var hero = game.hero(seat);
        rat.pos = hero.pos+1;
        rat.HP = 1;
        hero.STR = 20;
        MeleeWeapon sword;
        String variant = mode.replaceFirst("^swordcleave", "").replaceFirst("[01]$", "");
        switch (variant) {
            case "regular": sword = new Sword(); break;
            case "long": sword = new Longsword(); break;
            case "great": sword = new Greatsword(); break;
            case "worn": sword = new WornShortsword(); break;
            case "short": sword = new Shortsword(); break;
            case "": sword = seat == 0 ? new WornShortsword() : new Shortsword(); break;
            default: throw new IllegalArgumentException("Unknown Cleave fixture " + mode);
        }
        sword.identify(false);
        MultiAlchemyTest.pick(game, seat, sword);
        SewerBeeTest.offer(game, seat);
        assertTrue(CoopFloorsTest.step(game, EQUIP, 0, sword));
        SewerBeeTest.offer(game, seat);
        return new StagedInput(game, "WEAPON_ABILITY", rat.pos);
    }

    @Test public void eachSwordKillsThenUsesOnlyItsOwnersFreeFollowup() {
        for (int seat = 0; seat < 2; seat++) for (String type : new String[]{"worn", "short", "regular", "long", "great"}) {
            long itemId;
            Bundle save;
            try (CoopSession game = CoopSession.open(572, 11, HeroClass.DUELIST)) {
                game.join(22, HeroClass.DUELIST);
                StagedInput first = prepare(game, seat, type);
                var hero = game.hero(seat);
                var sword = hero.belongings.weapon();
                itemId = game.ownership.identity(sword);
                var charges = hero.buff(MeleeWeapon.Charger.class);
                int full = charges.charges;
                assertFalse(CoopFloorsTest.step(game, WEAPON_ABILITY, game.hero(1-seat).pos, sword));
                assertEquals(full, charges.charges);
                assertTrue(CoopFloorsTest.step(game, WEAPON_ABILITY, first.cell, sword));
                assertNull(Actor.findChar(first.cell));
                assertEquals(full-1, charges.charges);
                assertNotNull(hero.buff(Sword.CleaveTracker.class));
                assertNull(game.hero(1-seat).buff(Sword.CleaveTracker.class));
                save = game.checkpoint();
            }
            try (CoopSession game = CoopSession.restore(save)) {
                var hero = game.hero(seat);
                var sword = hero.belongings.weapon();
                assertEquals(itemId, game.ownership.identity(sword));
                assertNotNull(hero.buff(Sword.CleaveTracker.class));
                Rat next = new Rat();
                next.pos = hero.pos+1;
                next.HT = next.HP = 200;
                GameScene.add(next, 2000);
                SewerBeeTest.offer(game, seat);
                int before = hero.buff(MeleeWeapon.Charger.class).charges;
                assertTrue(CoopFloorsTest.step(game, WEAPON_ABILITY, next.pos, sword));
                assertTrue(next.HP > 0 && next.HP < next.HT);
                assertEquals(before, hero.buff(MeleeWeapon.Charger.class).charges);
                assertNull(hero.buff(Sword.CleaveTracker.class));
            }
        }
    }
}
