package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.watabou.utils.BArray;
import com.watabou.utils.PathFinder;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.*;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.elixirs.*;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.*;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.brews.*;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.*;

public final class CoopConsumables {
    private CoopConsumables() {}

    /** Environmental imbues can reach a partner. Keep these in the elemental laboratory. */
    public static boolean drinkable(CoopSession room, Item item) {
        return drinkable(item) || room.elementalTrial() && item instanceof Elixir && ((Elixir)item).isKnown()
                && (item.getClass()==ElixirOfDragonsBlood.class || item.getClass()==ElixirOfToxicEssence.class);
    }

    public static boolean drinkable(Item item) {
        if (!(item instanceof Potion)) return false;
        // Identified, self-applied elixirs only. Their shatter effects are separate.
        if (item instanceof Elixir) {
            Class<?> type=item.getClass();
            return ((Elixir)item).isKnown() && (type==ElixirOfArcaneArmor.class
                    || type==ElixirOfAquaticRejuvenation.class || type==ElixirOfMight.class
                    || type==ElixirOfHoneyedHealing.class || type==ElixirOfIcyTouch.class
                    || type==ElixirOfFeatherFall.class);
        }
        if (item instanceof com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.ExoticPotion)
            return ((Potion)item).isKnown() && (item instanceof com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfShielding
                    || item instanceof com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfStamina
                    || item.getClass()==PotionOfEarthenArmor.class
                    || item.getClass()==com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfCleansing.class);
        if (!((Potion)item).isKnown()) {
            // Use only party identification knowledge to decide an unknown regular bottle's menu.
            java.util.Set<Class<? extends Potion>> unknown = Potion.getUnknown();
            if (unknown.contains(PotionOfLiquidFlame.class) || unknown.contains(PotionOfFrost.class)
                    || unknown.contains(PotionOfToxicGas.class) || unknown.contains(PotionOfParalyticGas.class))
                return false;
        }
        return item instanceof PotionOfHealing || item instanceof PotionOfHaste
                || item instanceof PotionOfInvisibility || item instanceof PotionOfPurity
                || item instanceof PotionOfLevitation || item instanceof PotionOfMindVision
                || item instanceof PotionOfExperience || item instanceof PotionOfStrength;
    }

    /** Only the opt-in environmental trial permits persistent area hazards. */
    public static boolean throwablePotion(CoopSession game, Item item) {
        if (throwablePotion(item)) return true;
        if (!game.elementalTrial() || !(item instanceof Potion) || !((Potion)item).isKnown()) return false;
        Class<?> type=item.getClass();
        return type==BlizzardBrew.class || type==CausticBrew.class || type==ShockingBrew.class
                || type==InfernalBrew.class || type==PotionOfCorrosiveGas.class
                || type==PotionOfShroudingFog.class || type==PotionOfStormClouds.class;
    }

    public static boolean throwablePotion(Item item) {
        return item instanceof Potion && !(item instanceof Elixir) && ((Potion)item).isKnown() && !(item instanceof com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.ExoticPotion) && drinkable(item) && !(item instanceof PotionOfLevitation);
    }

    public static boolean canEnchantFromPack(com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero hero, Item item) {
        return hero.belongings.backpack.contains(item) && CoopEnchantScroll.eligible(hero, item);
    }

    public static int augment(Item gear) {
        return gear instanceof com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon
                ? ((com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon)gear).augment.ordinal()
                : ((com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor)gear).augment.ordinal();
    }

    static boolean areaAllowed(Item item, int cell, Hero peer) {
        boolean blast = item instanceof StoneOfBlast;
        if (!blast && !(item instanceof StoneOfFlock)) return true;
        Level level = Dungeon.level;
        boolean[] open = BArray.not(level.solid,null);
        if (blast) BArray.or(open,level.flamable,open);
        PathFinder.buildDistanceMap(cell,open,blast ? 1 : 2);
        if (blast && peer.isAlive() && PathFinder.distance[peer.pos]!=Integer.MAX_VALUE) return false;
        for (int pos=0; pos<level.length(); pos++) {
            if (PathFinder.distance[pos]==Integer.MAX_VALUE) continue;
            if (blast) {
                // Heap explosions may trigger another bomb or shatter a hazardous potion.
                if (level.heaps.get(pos)!=null) return false;
            } else if (level.insideMap(pos) && !level.pit[pos] && Actor.findChar(pos)==null
                    && (level.traps.get(pos)!=null || level.plants.get(pos)!=null)) return false;
        }
        return true;
    }

    public static boolean thrownStone(Item item) {
        return item instanceof StoneOfFlock || item instanceof StoneOfBlast || item instanceof StoneOfDeepSleep || item instanceof StoneOfFear
                || item instanceof StoneOfBlink || item instanceof StoneOfClairvoyance
                || item instanceof StoneOfShock || item instanceof StoneOfAggression;
    }
}
