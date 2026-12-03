package com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;

public interface CleavingWeapon {
    boolean cleave(Hero hero, Integer target);
}
