package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.MagicalInfusion;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.CurseInfusion;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.Alchemize;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.SummonElemental;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.Recycle;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.TelekineticGrab;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.PhaseShift;
import com.shatteredpixel.shatteredpixeldungeon.items.LiquidMetal;
import com.shatteredpixel.shatteredpixeldungeon.items.bombs.Bomb;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.Recipe;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.AlchemistsToolkit;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.Runestone;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfUpgrade;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ExoticScroll;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.ExoticPotion;

/** Station crafting on the room executor. The inventory picker never detaches ingredients. */
public final class CoopAlchemy {
    private CoopAlchemy() {}

    /** No map cell has this index. The accepted state version binds the equipped kit to the offer. */
    public static final int PORTABLE = -1;

    public static AlchemistsToolkit portable(CoopSession game, Hero hero) {
        for (Item equipped : new Item[]{hero.belongings.artifact, hero.belongings.misc}) {
            if (equipped instanceof AlchemistsToolkit && game.ownership.owner(equipped) == game.playerOf(hero)) {
                AlchemistsToolkit kit = (AlchemistsToolkit)equipped;
                if (kit.readyToBrew(hero)) return kit;
            }
        }
        return null;
    }

    private static boolean accessible(CoopSession game, Hero hero, int cell, AlchemistsToolkit kit) {
        return cell == PORTABLE ? kit != null : atStation(game, hero, cell);
    }

    private static boolean funded(AlchemistsToolkit kit, int cost) {
        return cost >= 0 && Math.max(0, cost - (kit == null ? 0 : kit.availableEnergy())) <= Dungeon.energy;
    }

    private static void pay(Hero hero, AlchemistsToolkit kit, int cost) {
        int shared = kit == null ? cost : kit.consumeEnergy(hero, cost);
        com.shatteredpixel.shatteredpixeldungeon.journal.Catalog.countUses(
                com.shatteredpixel.shatteredpixeldungeon.items.EnergyCrystal.class, shared);
        Dungeon.energy -= shared;
    }

    public static boolean atStation(CoopSession game, Hero hero, int cell) {
        if (!Dungeon.level.insideMap(cell) || Dungeon.level.map[cell] != Terrain.ALCHEMY
                || Dungeon.level.distance(hero.pos, cell) > 1 || !game.knowledge(hero).visible(cell)) return false;
        AlchemistsToolkit.kitEnergy kit = hero.buff(AlchemistsToolkit.kitEnergy.class);
        return kit == null || !kit.isCursed();
    }

    private static Scroll.ScrollToStone recipe(ArrayList<Item> ingredients) {
        for (Recipe candidate : Recipe.findRecipes(ingredients)) {
            if (candidate instanceof Scroll.ScrollToStone) return (Scroll.ScrollToStone)candidate;
        }
        return null;
    }

    private static ArrayList<Item> ingredients(Item item) {
        ArrayList<Item> ingredients = new ArrayList<>(1);
        ingredients.add(item);
        return ingredients;
    }

    public static String preview(Item item) {
        if (!(item instanceof Scroll) || !Recipe.usableInRecipe(item)) return null;
        ArrayList<Item> input = ingredients(item);
        Recipe recipe = recipe(input);
        if (recipe == null) return null;
        Item output = recipe.sampleOutput(input);
        String type = output instanceof Runestone.PlaceHolder ? "unknown" : output.getClass().getSimpleName();
        return type + "," + output.image() + "," + output.quantity() + "," + recipe.cost(input);
    }

    public static boolean isSeed(Item item) {
        return item != null && Potion.SeedToPotion.types.containsKey(item.getClass());
    }

    static boolean brewSeeds(CoopSession game, Hero hero, int cell, Item[] selected) {
        AlchemistsToolkit kit = cell == PORTABLE ? portable(game,hero) : null;
        if (selected == null || selected.length != 3 || !accessible(game, hero, cell, kit)) return false;
        Map<Item, Integer> counts = new IdentityHashMap<>();
        ArrayList<Item> units = new ArrayList<>(3);
        for (Item seed : selected) {
            if (!isSeed(seed) || game.ownership.owner(seed) != game.playerOf(hero)
                    || !hero.belongings.backpack.contains(seed)) return false;
            if (counts.merge(seed, 1, Integer::sum) > seed.quantity()) return false;
        }
        for (Item seed : selected) units.add(seed.duplicate().quantity(1));
        Potion.SeedToPotion recipe = new Potion.SeedToPotion();
        if (!recipe.testIngredients(units) || !funded(kit, recipe.cost(units))) return false;
        int cost = recipe.cost(units);
        Item result = recipe.brew(units);
        if (result == null) throw new IllegalStateException("Seed recipe yielded no output");
        for (Item seed : selected) {
            Integer count = counts.remove(seed);
            if (count == null) continue;
            seed.quantity(seed.quantity() - count);
            if (seed.quantity() == 0) seed.detachAll(hero.belongings.backpack);
        }
        pay(hero, kit, cost);
        collectResult(game, hero, result);
        return true;
    }

    public static boolean baseBomb(Item item) {
        return item!=null && item.getClass()==Bomb.class && ((Bomb)item).fuse==null && item.quantity()>0;
    }

    public static String bombPreview(Item item) {
        if (item==null || !item.isIdentified() || !Bomb.EnhanceBomb.validIngredients.containsKey(item.getClass())) return null;
        Bomb.EnhanceBomb recipe=new Bomb.EnhanceBomb();
        ArrayList<Item> input=ingredients(item);
        input.add(new Bomb());
        if (!recipe.testIngredients(input)) return null;
        Item result=recipe.sampleOutput(input);
        return CoopTrade.label(result)+","+result.image()+","+recipe.cost(input);
    }

    static boolean enhanceBomb(CoopSession game,Hero hero,int cell,Item[] selected) {
        return selected!=null && selected.length==2 && baseBomb(selected[0])
                && brewPair(game,hero,cell,selected,new Bomb.EnhanceBomb());
    }

    public static boolean shard(Item item) {
        return item instanceof com.shatteredpixel.shatteredpixeldungeon.items.quest.MetalShard;
    }

    public static boolean cursePage(Item item) {
        return item instanceof com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfRemoveCurse
                && item.isIdentified();
    }

    public static boolean alchemizeSeed(Item item) {
        return isSeed(item) && !(item instanceof com.shatteredpixel.shatteredpixeldungeon.plants.Rotberry.Seed);
    }

    static boolean brewAlchemize(CoopSession game,Hero hero,int cell,Item[] pair) {
        return pair!=null && pair.length==2 && (alchemizeSeed(pair[0]) || alchemizeSeed(pair[1]))
                && brewPair(game,hero,cell,pair,new Alchemize.Recipe());
    }

    public static boolean embers(Item item) {
        return item instanceof com.shatteredpixel.shatteredpixeldungeon.items.quest.Embers;
    }

    static boolean brewElemental(CoopSession game,Hero hero,int cell,Item material) {
        return embers(material) && craft(game,hero,cell,material,new SummonElemental.Recipe());
    }

    // A positive index in the same versioned belongings traversal as scroll selection.
    // Restrict valuation to known loose consumables. No nested bag, gear or quest sales.
    public static boolean convertible(Hero hero, Item item) {
        return item!=null && item.quantity()>0 && !item.unique && item.isIdentified()
                && (item instanceof Potion || item instanceof Scroll || item instanceof Runestone
                    || alchemizeSeed(item) || item.getClass()==com.shatteredpixel.shatteredpixeldungeon.items.food.Food.class)
                && hero.belongings.backpack.contains(item) && !item.isEquipped(hero);
    }

    public static boolean cash(Hero hero, Item item) {
        return com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Shopkeeper.canSell(hero,item);
    }

    static boolean convert(CoopSession game,Hero hero,Item spell,int index,boolean energy,boolean all) {
        if (!(spell instanceof Alchemize) || spell.quantity()<=0 || index<=0
                || hero.buff(com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune.class)!=null
                || game.ownership.owner(spell)!=game.playerOf(hero) || !hero.belongings.backpack.contains(spell)) return false;
        Item target=null;
        for (Item candidate:hero.belongings) if (--index==0) { target=candidate; break; }
        if (!convertible(hero,target) || game.ownership.owner(target)!=game.playerOf(hero)) return false;
        if (energy) {
            if (target.energyVal()<=0 || !all && target.energyVal()<target.quantity()) return false;
            Item units=all || target.quantity()==1 ? target.detachAll(hero.belongings.backpack)
                    : target.detach(hero.belongings.backpack);
            com.shatteredpixel.shatteredpixeldungeon.windows.WndEnergizeItem.energizeDetached(hero,units);
        } else {
            if (!cash(hero,target)) return false;
            if (all || target.quantity()==1) {
                if (!com.shatteredpixel.shatteredpixeldungeon.windows.WndTradeItem.sell(hero,target,null)) return false;
            } else {
                if (!CoopTrade.sellOne(target)) return false;
                com.shatteredpixel.shatteredpixeldungeon.windows.WndTradeItem.sellOne(hero,target,null);
            }
        }
        ((Alchemize)spell).consumeFor(hero);
        return true;
    }

    static boolean brewCurse(CoopSession game,Hero hero,int cell,Item[] selected) {
        return selected!=null && selected.length==2 && shard(selected[0]) && cursePage(selected[1])
                && brewPair(game,hero,cell,selected,new CurseInfusion.Recipe());
    }

    private static boolean brewPair(CoopSession game,Hero hero,int cell,Item[] selected,Recipe recipe) {
        AlchemistsToolkit kit=cell==PORTABLE ? portable(game,hero) : null;
        if (!accessible(game,hero,cell,kit)) return false;
        var input=new ArrayList<Item>(2);
        for (Item unit:selected) {
            if (unit==null || unit.quantity()<1 || game.ownership.owner(unit)!=game.playerOf(hero)
                    || !hero.belongings.backpack.contains(unit)) return false;
            input.add(unit);
        }
        if (!recipe.testIngredients(input)) return false;
        int cost=recipe.cost(input);
        if (!funded(kit,cost)) return false;
        Item result=recipe.brew(input);
        if (result==null) throw new IllegalStateException("Missing pair recipe result");
        for (Item unit:selected) if (unit.quantity()==0) unit.detachAll(hero.belongings.backpack);
        pay(hero,kit,cost);
        collectResult(game,hero,result);
        return true;
    }

    public static boolean canBrewPhase(Item page) {
        return page instanceof com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTeleportation
                && ((Scroll)page).isKnown();
    }

    static boolean brewPhase(CoopSession game,Hero hero,int cell,Item page) {
        return canBrewPhase(page) && craft(game,hero,cell,page,new PhaseShift.Recipe());
    }

    public static boolean canBrewRecycle(Item page) {
        return page instanceof com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTransmutation
                && ((Scroll)page).isKnown();
    }

    static boolean brewGrab(CoopSession game,Hero hero,int cell,Item metal) {
        return metal instanceof LiquidMetal && craft(game,hero,cell,metal,new TelekineticGrab.Recipe());
    }

    static boolean brewRecycle(CoopSession game,Hero hero,int cell,Item page) {
        return canBrewRecycle(page) && craft(game,hero,cell,page,new Recycle.Recipe());
    }

    static boolean infuse(CoopSession game,Hero hero,int cell,Item page) {
        return canBrewEnchantment(page) && craft(game,hero,cell,page,new MagicalInfusion.Recipe());
    }

    public static boolean canBrewEnchantment(Item item) {
        return item instanceof ScrollOfUpgrade && ((ScrollOfUpgrade)item).isKnown();
    }

    private static Recipe exoticRecipe(Item item) {
        if (item == null || !item.isIdentified() || !Recipe.usableInRecipe(item)
                || !(item instanceof Potion || item instanceof Scroll)) return null;
        ArrayList<Item> input = ingredients(item);
        for (Recipe candidate : Recipe.findRecipes(input)) {
            if (candidate instanceof ExoticPotion.PotionToExotic || candidate instanceof ExoticScroll.ScrollToExotic)
                return candidate;
        }
        return null;
    }

    public static String exoticPreview(Item item) {
        Recipe recipe = exoticRecipe(item);
        if (recipe == null) return null;
        ArrayList<Item> input = ingredients(item);
        Item output = recipe.sampleOutput(input);
        String key = CoopTrade.label(output);
        return key.isEmpty() ? null : key + "," + output.image() + "," + recipe.cost(input);
    }

    static boolean brewExotic(CoopSession game, Hero hero, int cell, Item item) {
        return craft(game, hero, cell, item, exoticRecipe(item));
    }

    static boolean brew(CoopSession game, Hero hero, int cell, Item item) {
        return brew(game, hero, cell, item, false);
    }

    static boolean brew(CoopSession game, Hero hero, int cell, Item item, boolean exotic) {
        if (!(item instanceof Scroll) || exotic && !canBrewEnchantment(item)) return false;
        return craft(game, hero, cell, item, exotic ? new ExoticScroll.ScrollToExotic() : recipe(ingredients(item)));
    }

    private static boolean craft(CoopSession game, Hero hero, int cell, Item item, Recipe recipe) {
        AlchemistsToolkit kit = cell == PORTABLE ? portable(game,hero) : null;
        if (recipe == null || item == null || item.quantity() <= 0 || !accessible(game, hero, cell, kit)
                || !Recipe.usableInRecipe(item) || !hero.belongings.backpack.contains(item)
                || game.ownership.owner(item) != game.playerOf(hero)) return false;
        ArrayList<Item> input = ingredients(item);
        if (!recipe.testIngredients(input)) return false;
        int cost = recipe.cost(input);
        if (!funded(kit, cost)) return false;
        Item output = recipe.brew(input);
        if (output == null) throw new IllegalStateException("Accepted alchemy recipe yielded no output");
        pay(hero, kit, cost);
        if (item.quantity() == 0) item.detachAll(hero.belongings.backpack);
        collectResult(game, hero, output);
        return true;
    }

    private static void collectResult(CoopSession game, Hero hero, Item output) {
        game.ownership.claim(output, game.playerOf(hero));
        if (!output.collect(hero.belongings.backpack)) Dungeon.level.drop(output, hero.pos);
        Statistics.itemsCrafted++;
        Badges.validateItemsCrafted();
    }
}
