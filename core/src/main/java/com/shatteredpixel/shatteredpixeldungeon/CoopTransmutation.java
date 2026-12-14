package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.EquipableItem;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.KindOfWeapon;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.ExoticPotion;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.Ring;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTransmutation;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ExoticScroll;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.Runestone;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.MagesStaff;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.MeleeWeapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.MissileWeapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.darts.Dart;

/** Only admit whole output families. Never roll to decide if a target should be shown. */
final class CoopTransmutation {
    private CoopTransmutation() {}

    static boolean accepts(Hero hero, Item item, boolean stillNeedsPage) {
        if (!item.isEquipped(hero) && !hero.belongings.backpack.contains(item)) return false;
        if (stillNeedsPage && item.quantity() < 2) return false;
        if (item instanceof Ring) return CoopSession.supportedWearableRing(item);
        if (item instanceof MeleeWeapon) {
            // All positive-weight results in the five regular tiers have native combat, equip and projection paths.
            return !(item instanceof MagesStaff) && ((MeleeWeapon)item).tier>=1 && ((MeleeWeapon)item).tier<=5 && CoopSession.basicWeaponType(item)
                    && (!item.isEquipped(hero) || item.cursedKnown);
        }
        if (item instanceof MissileWeapon)
            return !(item instanceof Dart) && ((MissileWeapon)item).tier>=1 && ((MissileWeapon)item).tier<=5 && CoopSession.basicMissile(item);
        if (item.quantity()>1) {
            // A split stack may need a real owner-bound floor drop.
            Heap heap=Dungeon.level.heaps.get(hero.pos);
            if (!CoopSession.supportedLanding(hero.pos) || heap!=null && heap.type!=Heap.Type.HEAP) return false;
        }
        Class<?> cls=item.getClass();
        return ExoticPotion.regToExo.containsKey(cls) || ExoticPotion.exoToReg.containsKey(cls)
                || ExoticScroll.regToExo.containsKey(cls) || ExoticScroll.exoToReg.containsKey(cls)
                || item instanceof Runestone || CoopAlchemy.isSeed(item);
    }

    static void apply(CoopSession game, Hero hero, Item item, Scroll page) {
        Item result=ScrollOfTransmutation.changeItem(item);
        if (result==null) {
            // InventoryScroll still applies the read animation and time on a failed conversion.
            game.ownership.claim(page,game.playerOf(hero));
            if (!page.collect(hero.belongings.backpack)) Dungeon.level.drop(page,hero.pos);
        } else if (result!=item) {
            if (item.isEquipped(hero)) {
                boolean secondary=hero.belongings.secondWep==item;
                item.cursed=false; // Original scroll explicitly permits replacing a cursed item.
                if (!((EquipableItem)item).doUnequip(hero,false)) throw new IllegalStateException("Lost equipment slot");
                game.ownership.transform(item,result);
                boolean equipped=secondary ? ((KindOfWeapon)result).equipSecondary(hero) : ((EquipableItem)result).doEquip(hero);
                if (!equipped) throw new IllegalStateException("Equipment replacement failed");
                hero.spend(-hero.cooldown());
                game.witnessOwned(result);
            } else {
                Item unit=item instanceof MissileWeapon ? item.detachAll(hero.belongings.backpack)
                        : item.detach(hero.belongings.backpack);
                if (unit==null) throw new IllegalStateException("Missing transmutation target");
                // A whole item's shortcut follows its physical ID. A split leaves the original behind.
                game.ownership.transform(unit,result);
                if (!result.collect(hero.belongings.backpack)) Dungeon.level.drop(result,hero.pos);
            }
        }
        page.finishReading(hero);
    }
}
