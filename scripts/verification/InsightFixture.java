package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.food.*;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Hunger;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.*;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.elixirs.*;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.*;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.brews.*;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfStrength;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfIdentify;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfUpgrade;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Shortsword;
import com.shatteredpixel.shatteredpixeldungeon.lan.PublicDungeon;
import static org.junit.Assert.*;

/** Trial arrangements. Never installed in a running campaign or shipped in the APK. */
public final class InsightFixture extends HeadlessDungeon {
    public static String verb(String op) {
        switch(op) {
            case "pasty": case "raw": case "sunfruit": case "berry": case "grilled": case "stewed": case "frozen": case "phantom": case "pie": return "EAT";
            case "bottle": return "IDENTIFY";
            case "blizzard": case "caustic": case "electric": case "inferno": case "corrosion": case "smoke": case "storm": return "THROW";
            case "icy": case "feather": case "cleanse": case "dragon": case "gas":
            case "earth": case "arcane": case "aqua": case "might": case "honey":
            case "strength": return "DRINK";
            case "forge": return "UPGRADE";
            case "swift": case "bulk": case "metabolism":
            case "mail": case "scale": case "plate":
            case "leather": case "blade": return "EQUIP";
            default: return (op.startsWith("select-")?"":"TRINITY_")
                    + (mind(op)?"MIND":"SPIRIT")+(op.startsWith("select-")?"_FORM":"");
        }
    }

    public static StagedInput stage(CoopSession game,int seat,String op) {
        if(op.contains("-")) {
            var choice=TrinityDiscoveries.Choice.valueOf(op.substring(op.indexOf('-')+1));
            return InsightFormsTest.stage(game,seat,choice,op.startsWith("cast-"));
        }
        CoopMageTest.encounter(game,seat);
        var hero=game.hero(seat);
        if (verb(op).equals("EAT")) hero.buff(Hunger.class).satisfy(-260);
        if (op.equals("honey")) {
            hero.HP=5;
            hero.buff(Hunger.class).satisfy(-220);
        }
        if (op.equals("raw") || verb(op).equals("THROW") || op.equals("dragon") || op.equals("gas")) {
            game.beginElementalTrial();
            hero.HP=hero.HT=game.hero(1-seat).HP=game.hero(1-seat).HT=1000;
        }
        Item target=null;
        switch(op) {
            case "blizzard": MultiAlchemyTest.pick(game,seat,new BlizzardBrew().identify()); break;
            case "caustic": MultiAlchemyTest.pick(game,seat,new CausticBrew().identify()); break;
            case "electric": MultiAlchemyTest.pick(game,seat,new ShockingBrew().identify()); break;
            case "inferno": MultiAlchemyTest.pick(game,seat,new InfernalBrew().identify()); break;
            case "corrosion": MultiAlchemyTest.pick(game,seat,new PotionOfCorrosiveGas().identify()); break;
            case "smoke": MultiAlchemyTest.pick(game,seat,new PotionOfShroudingFog().identify()); break;
            case "storm": MultiAlchemyTest.pick(game,seat,new PotionOfStormClouds().identify()); break;
            case "raw": MultiAlchemyTest.pick(game,seat,new MysteryMeat().identify()); break;
            case "pasty": MultiAlchemyTest.pick(game,seat,new Pasty().identify()); break;
            case "berry": MultiAlchemyTest.pick(game,seat,new Berry()); break;
            case "sunfruit": MultiAlchemyTest.pick(game,seat,new Blandfruit().imbuePotion(
                    new com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfHealing())); break;
            case "cleanse": MultiAlchemyTest.pick(game,seat,new com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfCleansing().identify()); break;
            case "icy": MultiAlchemyTest.pick(game,seat,new ElixirOfIcyTouch().identify()); break;
            case "feather": MultiAlchemyTest.pick(game,seat,new ElixirOfFeatherFall().identify()); break;
            case "dragon": MultiAlchemyTest.pick(game,seat,new ElixirOfDragonsBlood().identify()); break;
            case "gas": MultiAlchemyTest.pick(game,seat,new ElixirOfToxicEssence().identify()); break;
            case "earth": MultiAlchemyTest.pick(game,seat,new PotionOfEarthenArmor().identify()); break;
            case "arcane": MultiAlchemyTest.pick(game,seat,new ElixirOfArcaneArmor().identify()); break;
            case "aqua": MultiAlchemyTest.pick(game,seat,new ElixirOfAquaticRejuvenation().identify()); break;
            case "might": MultiAlchemyTest.pick(game,seat,new ElixirOfMight().identify()); break;
            case "honey": MultiAlchemyTest.pick(game,seat,new ElixirOfHoneyedHealing().identify()); break;
            case "grilled": MultiAlchemyTest.pick(game,seat,new ChargrilledMeat()); break;
            case "stewed": MultiAlchemyTest.pick(game,seat,new StewedMeat()); break;
            case "frozen": MultiAlchemyTest.pick(game,seat,new FrozenCarpaccio()); break;
            case "phantom": MultiAlchemyTest.pick(game,seat,new PhantomMeat()); break;
            case "pie": MultiAlchemyTest.pick(game,seat,new MeatPie()); break;
            case "bottle":
                target=new PotionOfStrength();
                assertFalse(target.isIdentified());
                MultiAlchemyTest.pick(game,seat,target);
                MultiAlchemyTest.pick(game,seat,new ScrollOfIdentify().identify());
                break;
            case "strength":
                MultiAlchemyTest.pick(game,seat,new PotionOfStrength().identify());
                break;
            case "forge":
                target=hero.belongings.armor();
                MultiAlchemyTest.pick(game,seat,new ScrollOfUpgrade().identify());
                break;
            case "swift": case "bulk": case "metabolism":
            case "mail": case "scale": case "plate":
            case "leather": case "blade":
                hero.STR=heavy(op)?18:12;
                Item gear=op.equals("blade")?new Shortsword():op.equals("mail")?new MailArmor():
                        op.equals("scale")?new ScaleArmor():op.equals("plate")?new PlateArmor():new LeatherArmor();
                if(glyph(op)) {
                    Armor armor=(Armor)gear;
                    if(op.equals("swift")) armor.inscribe(new com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Swiftness());
                    if(op.equals("bulk")) armor.inscribe(new com.shatteredpixel.shatteredpixeldungeon.items.armor.curses.Bulk());
                    if(op.equals("metabolism")) armor.inscribe(new com.shatteredpixel.shatteredpixeldungeon.items.armor.curses.Metabolism());
                    armor.cursed=armor.glyph.curse();
                }
                MultiAlchemyTest.pick(game,seat,gear.identify());
                break;
            default: throw new AssertionError(op);
        }
        SewerBeeTest.offer(game,seat);
        int cell=verb(op).equals("THROW")?hero.pos+3:0;
        if(target!=null) for(Item i:hero.belongings) { cell++; if(i==target) break; }
        return new StagedInput(game,verb(op),cell);
    }

    public static boolean mind(String op) {
        return op.contains("THROWING") || op.endsWith("FISHING_SPEAR");
    }

    private static boolean glyph(String op) {
        return op.equals("swift") || op.equals("bulk") || op.equals("metabolism");
    }

    public static boolean heavy(String op) {
        return glyph(op) || op.equals("mail") || op.equals("scale") || op.equals("plate");
    }

    private static int armorSprite(String op) {
        return glyph(op)?ItemSpriteSheet.ARMOR_LEATHER:op.equals("mail")?ItemSpriteSheet.ARMOR_MAIL:
                op.equals("scale")?ItemSpriteSheet.ARMOR_SCALE:ItemSpriteSheet.ARMOR_PLATE;
    }

    public static boolean source(PublicDungeon v,PublicDungeon.Loot i,String op) {
        if (verb(op).equals("THROW")) return v.source.rows.containsKey("potionthrow"+i.id);
        switch(op) {
            case "raw": return i.kind.equals("FOOD") && i.sprite==ItemSpriteSheet.MEAT;
            case "pasty": return i.kind.equals("FOOD") && i.sprite==new Pasty().image;
            case "berry": return i.kind.equals("FOOD") && i.sprite==ItemSpriteSheet.BERRY;
            case "swift": case "bulk": case "metabolism":
            case "mail": case "scale": case "plate":
                return i.kind.equals("ARMOR") && i.slot.equals("BAG") && i.sprite==armorSprite(op);
            case "sunfruit": return i.kind.equals("FOOD") && i.sprite==ItemSpriteSheet.BLANDFRUIT;
            case "icy": return i.kind.equals("POTION") && i.sprite==ItemSpriteSheet.ELIXIR_ICY;
            case "feather": return i.kind.equals("POTION") && i.sprite==ItemSpriteSheet.ELIXIR_FEATHER;
            case "dragon": return i.kind.equals("POTION") && i.sprite==ItemSpriteSheet.ELIXIR_DRAGON;
            case "gas": return i.kind.equals("POTION") && i.sprite==ItemSpriteSheet.ELIXIR_TOXIC;
            case "cleanse":
            case "earth": return i.kind.equals("POTION");
            case "honey": return i.kind.equals("POTION") && i.sprite==ItemSpriteSheet.ELIXIR_HONEY;
            case "aqua": return i.kind.equals("POTION") && i.sprite==ItemSpriteSheet.ELIXIR_AQUA;
            case "arcane": return i.kind.equals("POTION") && i.sprite==ItemSpriteSheet.ELIXIR_ARCANE;
            case "might": return i.kind.equals("POTION") && i.sprite==ItemSpriteSheet.ELIXIR_MIGHT;
            case "grilled": return i.kind.equals("FOOD") && i.sprite==ItemSpriteSheet.STEAK;
            case "stewed": return i.kind.equals("FOOD") && i.sprite==ItemSpriteSheet.STEWED;
            case "frozen": return i.kind.equals("FOOD") && i.sprite==ItemSpriteSheet.CARPACCIO;
            case "phantom": return i.kind.equals("FOOD") && i.sprite==ItemSpriteSheet.PHANTOM_MEAT;
            case "pie": return i.kind.equals("FOOD") && i.sprite==ItemSpriteSheet.MEAT_PIE;
            case "bottle": return i.kind.equals("IDENTIFY");
            case "strength": return "strength".equals(v.source.rows.get("bottle"+i.id));
            case "forge": return i.kind.equals("UPGRADE");
            case "leather": return i.kind.equals("ARMOR") && i.slot.equals("BAG") && v.source.rows.getOrDefault("appraisal"+i.id,"").contains(",2,12,false,");
            case "blade": return i.kind.equals("MELEE") && i.slot.equals("BAG") && v.source.rows.getOrDefault("appraisal"+i.id,"").contains(",2,12,false,");
            default: return i.kind.equals(op.startsWith("cast-")?"CLASS_ARMOR":"TOME");
        }
    }

    public static PublicDungeon.Loot target(PublicDungeon v,String op) {
        if(!op.equals("bottle") && !op.equals("forge")) return null;
        return v.belongings.stream().filter(i->op.equals("bottle")
                ? "unknown".equals(v.source.rows.get("bottle"+i.id)) : i.slot.equals("ARMOR")).findFirst().orElseThrow();
    }

    public static int cell(PublicDungeon v,String op) {
        if(op.startsWith("select-")) {
            var c=TrinityDiscoveries.Choice.valueOf(op.substring(7));
            assertTrue(v.source.rows.containsKey(c.rowKey()));
            return c.target;
        }
        if(verb(op).equals("THROW")) return v.pos+3;
        if(op.startsWith("cast-")) return mind(op) || v.source.rows.containsKey("aimspirit") ?
                v.monsters.entrySet().stream().filter(e->e.getValue().equals("Rat")).findFirst().orElseThrow().getKey():v.pos;
        var item=target(v,op);
        if(item==null) return 0;
        int cell=v.scrollTarget(item,verb(op));
        assertTrue(cell>0);
        return cell;
    }

    public static int balance(PublicDungeon v,String op) {
        return v.belongings.stream().filter(it->source(v,it,op)).mapToInt(it->it.quantity).sum();
    }

    public static void result(PublicDungeon v,String op) {
        assertEquals(op.contains("-")?1:0,balance(v,op));
        if (verb(op).equals("EAT") || verb(op).equals("THROW")) return;
        switch(op) {
            case "bottle": assertTrue(v.belongings.stream().anyMatch(i->source(v,i,"strength"))); break;
            case "swift": case "bulk": case "metabolism":
            case "mail": case "scale": case "plate":
                assertTrue(v.belongings.stream().anyMatch(i->i.slot.equals("ARMOR") && i.sprite==armorSprite(op)));
                break;
            case "might": assertEquals("11",v.source.rows.get("strength")); break;
            case "icy": case "cleanse": case "feather": case "dragon": case "gas":
            case "honey": case "earth": case "aqua": case "arcane": break;
            case "strength": assertEquals("11",v.source.rows.get("strength")); break;
            case "leather": case "blade":
                assertTrue(v.belongings.stream().anyMatch(i->i.slot.equals(op.equals("blade")?"WEAPON":"ARMOR")
                        && v.source.rows.getOrDefault("appraisal"+i.id,"").contains(",2,12,false,")));
                break;
            case "forge": assertEquals("1",target(v,op).upgrade); break;
            default:
                var c=TrinityDiscoveries.Choice.valueOf(op.substring(op.indexOf('-')+1));
                assertTrue(v.source.rows.containsKey("trinity"+c.form.ordinal()));
                if(op.startsWith("cast-")) assertTrue(v.belongings.stream().anyMatch(i->i.slot.equals("ARMOR")
                        && Integer.parseInt(v.source.rows.get("armorcharge"+i.id))<50));
        }
    }
}
