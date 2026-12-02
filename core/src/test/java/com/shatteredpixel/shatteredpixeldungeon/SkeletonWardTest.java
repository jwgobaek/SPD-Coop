package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroSubClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.HolyWard;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Skeleton;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Random;
import org.junit.Test;

import static org.junit.Assert.*;

public class SkeletonWardTest extends HeadlessDungeon {
    private int boneDamage(boolean paladinGuest, boolean paladinHost) {
        try (CoopSession game = CoopSession.open(572, 11, HeroClass.CLERIC)) {
            game.join(22, HeroClass.CLERIC);
            CoopMageTest.encounter(game, 1);
            var defender = game.hero(1);
            defender.subClass = paladinGuest ? HeroSubClass.PALADIN : HeroSubClass.PRIEST;
            game.hero(0).subClass = paladinHost ? HeroSubClass.PALADIN : HeroSubClass.PRIEST;
            game.hero(0).pos = defender.pos-3;
            defender.belongings.armor = null;
            Buff.prolong(defender, HolyWard.HolyArmBuff.class, 10);
            Skeleton skeleton = new Skeleton();
            skeleton.pos = defender.pos+1;
            GameScene.add(skeleton, 100);
            int hp = defender.HP;
            Random.pushGenerator(572);
            try {
                skeleton.die(defender);
            } finally {
                Random.popGenerator();
            }
            return hp - defender.HP;
        }
    }

    @Test public void nativeBoneExplosionUsesTheWardOfTheAdjacentDefender() {
        int guestPriest = boneDamage(false, false);
        assertEquals(guestPriest, boneDamage(false, true));
        int guestPaladin = boneDamage(true, false);
        assertEquals(guestPaladin, boneDamage(true, true));
        assertEquals(4, guestPriest - guestPaladin);
    }
}
