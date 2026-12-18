package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.food.*;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Hunger;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.LeatherArmor;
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
            case "grilled": case "stewed": case "frozen": case "phantom": case "pie": return "EAT";
            case "bottle": return "IDENTIFY";
            case "strength": return "DRINK";
            case "forge": return "UPGRADE";
            case "leather": case "blade": return "EQUIP";
            default: return (op.startsWith("select-")?"":"TRINITY_")
                    + (op.contains("THROWING")?"MIND":"SPIRIT")+(op.startsWith("select-")?"_FORM":"");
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
        Item target=null;
        switch(op) {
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
            case "leather": case "blade":
                hero.STR=12;
                Item gear=op.equals("blade")?new Shortsword():new LeatherArmor();
                MultiAlchemyTest.pick(game,seat,gear.identify());
                break;
            default: throw new AssertionError(op);
        }
        SewerBeeTest.offer(game,seat);
        int cell=0;
        if(target!=null) for(Item i:hero.belongings) { cell++; if(i==target) break; }
        return new StagedInput(game,verb(op),cell);
    }

    public static boolean source(PublicDungeon v,PublicDungeon.Loot i,String op) {
        switch(op) {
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
        if(op.startsWith("cast-")) return op.contains("THROWING")?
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
        if (verb(op).equals("EAT")) return;
        switch(op) {
            case "bottle": assertTrue(v.belongings.stream().anyMatch(i->source(v,i,"strength"))); break;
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
