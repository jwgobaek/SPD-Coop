package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Degrade;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.MirrorImage;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.ClothArmor;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.curses.AntiEntropy;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfRemoveCurse;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.curses.Wayward;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Dagger;
import com.watabou.utils.Bundle;

import static org.junit.Assert.*;

/** Native comparison, separate from room action tests. */
public class SpellbookScrollBoundaries extends HeadlessDungeon {
    private static void inspect(CoopSession game, int seat) {
        Hero reader = game.hero(seat);
        Hero companion = game.hero(1 - seat);
        reader.lvl = seat == 0 ? 1 : 4;
        Dagger blade = new Dagger();
        blade.identify();
        reader.belongings.weapon = blade;
        Buff.affect(reader, Degrade.class);
        boolean offered = ScrollOfRemoveCurse.uncursable(reader, blade);
        assertTrue(offered);
        assertFalse(ScrollOfRemoveCurse.uncursable(companion, blade));
        assertSame(blade, reader.belongings.weapon());
        System.out.printf("NATIVE RemoveCurse equipped degraded seat=%d expected=true observed=%s%n", seat, offered);
        reader.buff(Degrade.class).detach();

        blade.enchant(new Wayward());
        blade.cursed = true;
        ClothArmor armor = new ClothArmor();
        armor.inscribe(new AntiEntropy());
        armor.cursedKnown = false;
        assertTrue(ScrollOfRemoveCurse.uncursable(blade));
        assertTrue(ScrollOfRemoveCurse.uncursable(armor));
        // The real reader also updates personal HP without a rendering callback.
        assertTrue(ScrollOfRemoveCurse.uncurse(reader, blade, armor));
        assertTrue(blade.cursedKnown && armor.cursedKnown);
        assertFalse(blade.cursed || blade.hasCurseEnchant() || armor.hasCurseGlyph());
        assertFalse(ScrollOfRemoveCurse.uncurse(reader, blade, armor));

        MirrorImage image = new MirrorImage();
        image.duplicate(reader);
        assertEquals(1, image.HP);
        assertEquals(9 + reader.lvl, image.attackSkill(companion));
        Bundle original = new Bundle();
        image.storeInBundle(original);
        assertEquals(reader.id(), original.getInt("hero_id"));
        MirrorImage restored = new MirrorImage();
        restored.restoreFromBundle(original);
        Bundle saved = new Bundle();
        restored.storeInBundle(saved);
        assertEquals(reader.id(), saved.getInt("hero_id"));
        System.out.printf("ISOLATED MirrorImage seat=%d source=%d hp=%d attack=%d restoredSource=%d%n",
                seat, reader.id(), image.HP, image.attackSkill(companion), saved.getInt("hero_id"));
    }

    public static void main(String[] args) throws Exception {
        var fixture = new SpellbookScrollBoundaries();
        fixture.temporary.create();
        fixture.startBackend();
        try (CoopSession game = CoopSession.open(572, 11, HeroClass.WARRIOR)) {
            game.join(22, HeroClass.WARRIOR);
            inspect(game, 0);
            inspect(game, 1);
        } finally {
            fixture.stopBackend();
            fixture.temporary.delete();
        }
    }
}
