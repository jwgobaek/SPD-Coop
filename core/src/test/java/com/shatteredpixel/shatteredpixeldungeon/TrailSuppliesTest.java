package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.*;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.*;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.elixirs.*;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfEarthenArmor;
import com.watabou.utils.Bundle;
import com.watabou.utils.Reflection;
import org.junit.Test;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static org.junit.Assert.*;

public class TrailSuppliesTest extends HeadlessDungeon {
    @Test public void mail() { verify(MailArmor.class,null); }
    @Test public void scale() { verify(ScaleArmor.class,null); }
    @Test public void plate() { verify(PlateArmor.class,null); }
    @Test public void earth() { verify(PotionOfEarthenArmor.class,Barkskin.class); }
    @Test public void arcane() { verify(ElixirOfArcaneArmor.class,ArcaneArmor.class); }
    @Test public void water() { verify(ElixirOfAquaticRejuvenation.class,ElixirOfAquaticRejuvenation.AquaHealing.class); }
    @Test public void might() { verify(ElixirOfMight.class,ElixirOfMight.HTBoost.class); }
    @Test public void honey() { verify(ElixirOfHoneyedHealing.class,Healing.class); }

    @Test public void cleansing() { verify(com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfCleansing.class,
            com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfCleansing.Cleanse.class); }
    @Test public void frost() { verify(ElixirOfIcyTouch.class,FrostImbue.class); }
    @Test public void feather() { verify(ElixirOfFeatherFall.class,ElixirOfFeatherFall.FeatherBuff.class); }
    @Test public void trialFlames() { verify(ElixirOfDragonsBlood.class,FireImbue.class); }
    @Test public void trialGas() { verify(ElixirOfToxicEssence.class,ToxicImbue.class); }

    private void verify(Class<? extends Item> type,Class<? extends Buff> effect) {
        for(int seat=0;seat<2;seat++) {
            long id;
            Bundle before,after;
            var action=effect==null ? EQUIP : DRINK;
            try(var g=SkeletonInsertTest.room()) {
                CoopMageTest.encounter(g,seat);
                var hero=g.hero(seat);
                hero.STR=18;
                hero.HP=5;
                hero.buff(Hunger.class).satisfy(-220);
                var item=Reflection.newInstance(type);
                item.identify();
                MultiAlchemyTest.pick(g,seat,item);
                id=g.ownership.identity(item);
                SewerBeeTest.offer(g,1-seat);
                assertFalse(step(g,action,0,item));
                assertFalse(CoopConsumables.throwablePotion(item));
                SewerBeeTest.offer(g,seat);
                if (effect==ToxicImbue.class) {
                    hero.HT=hero.HP=g.hero(1-seat).HT=g.hero(1-seat).HP=1000;
                }
                if(effect==null && hero.belongings.armor!=null && hero.belongings.armor.checkSeal()!=null) {
                    assertTrue(step(g,UNEQUIP,0,hero.belongings.armor));
                    SewerBeeTest.offer(g,seat);
                }
                if (effect==FireImbue.class || effect==ToxicImbue.class) {
                    assertFalse(CoopConsumables.drinkable(g,item));
                    assertFalse(step(g,DRINK,0,item));
                    assertTrue(hero.belongings.backpack.contains(item));
                    g.beginElementalTrial();
                }
                before=g.checkpoint();
            }
            try(var g=CoopSession.restore(before)) {
                var hero=g.hero(seat);
                var item=hero.belongings.getItem(type);
                assertEquals(id,g.ownership.identity(item));
                var old=hero.belongings.armor;
                long turn=g.turn();
                assertTrue(step(g,action,0,item));
                assertEquals(turn+1,g.turn());
                if(effect==null) {
                    assertSame(item,hero.belongings.armor);
                    if(old!=null) assertTrue(hero.belongings.backpack.contains(old));
                } else {
                    assertFalse(hero.belongings.backpack.contains(item));
                    assertNull(g.hero(1-seat).buff(effect));
                }
                after=g.checkpoint();
            }
            try(var g=CoopSession.restore(after)) {
                var hero=g.hero(seat);
                if(effect==null) {
                    var worn=hero.belongings.armor;
                    assertEquals(type,worn.getClass());
                    assertEquals(id,g.ownership.identity(worn));
                    assertEquals(g.player(seat),g.ownership.owner(worn));
                    SewerBeeTest.offer(g,seat);
                    assertTrue(step(g,UNEQUIP,0,worn));
                } else {
                    assertNull(hero.belongings.getItem(type));
                    assertNotNull(hero.buff(effect));
                    if(type==com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfCleansing.class)
                        assertTrue(hero.buff(Hunger.class).hunger()<5);
                    if(type==ElixirOfMight.class) assertEquals(19,hero.STR);
                }
                assertTrue(step(g,WAIT,0,null));
                g.validateActorGraph();
            }
        }
    }
    @Test public void sunfruit() {
        for(int seat=0;seat<2;seat++) {
            Bundle after;
            try(var g=SkeletonInsertTest.room()) {
                CoopMageTest.encounter(g,seat);
                var hero=g.hero(seat);
                hero.HP=5;
                hero.buff(Hunger.class).satisfy(-200);
                var food=new com.shatteredpixel.shatteredpixeldungeon.items.food.Blandfruit();
                assertFalse(CoopSession.basicFood(food));
                food.imbuePotion(new com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfHealing());
                MultiAlchemyTest.pick(g,seat,food);
                SewerBeeTest.offer(g,1-seat);
                assertFalse(step(g,EAT,0,food));
                SewerBeeTest.offer(g,seat);
                assertTrue(step(g,EAT,0,food));
                assertNotNull(hero.buff(Healing.class));
                assertNull(g.hero(1-seat).buff(Healing.class));
                assertTrue(hero.buff(Hunger.class).hunger()<5);
                after=g.checkpoint();
            }
            try(var g=CoopSession.restore(after)) {
                assertNull(g.hero(seat).belongings.getItem(com.shatteredpixel.shatteredpixeldungeon.items.food.Blandfruit.class));
                assertNotNull(g.hero(seat).buff(Healing.class));
                assertTrue(step(g,WAIT,0,null));
            }
        }
    }

    @Test public void swiftArmor() { glyph(com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Swiftness.class); }
    @Test public void bulkyArmor() { glyph(com.shatteredpixel.shatteredpixeldungeon.items.armor.curses.Bulk.class); }
    @Test public void metabolismArmor() { glyph(com.shatteredpixel.shatteredpixeldungeon.items.armor.curses.Metabolism.class); }

    private void glyph(Class<? extends Armor.Glyph> type) {
        for(int seat=0;seat<2;seat++) {
            Bundle after;
            long id;
            try(var g=SkeletonInsertTest.room()) {
                CoopMageTest.encounter(g,seat);
                var hero=g.hero(seat);
                SewerBeeTest.offer(g,seat);
                assertTrue(step(g,UNEQUIP,0,hero.belongings.armor));
                var armor=new LeatherArmor();
                armor.inscribe(Reflection.newInstance(type));
                armor.cursed=armor.glyph.curse();
                hero.STR=18;
                MultiAlchemyTest.pick(g,seat,armor.identify());
                id=g.ownership.identity(armor);
                var owner = com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks.seatImage(g,seat);
                var inPack = owner.belongings.stream().filter(it -> it.slot.equals("BAG")
                        && it.sprite==armor.image()).findFirst().orElseThrow();
                assertTrue(owner.actions(inPack).contains("EQUIP"));
                SewerBeeTest.offer(g,1-seat);
                assertFalse(step(g,EQUIP,0,armor));
                SewerBeeTest.offer(g,seat);
                assertTrue(step(g,EQUIP,0,armor));
                after=g.checkpoint();
            }
            try(var g=CoopSession.restore(after)) {
                var h=g.hero(seat);
                var a=h.belongings.armor;
                assertEquals(type,a.glyph.getClass());
                assertEquals(id,g.ownership.identity(a));
                assertEquals(g.player(seat),g.ownership.owner(a));
                assertEquals(-1,g.hero(1-seat).glyphLevel(type));
                if(type==com.shatteredpixel.shatteredpixeldungeon.items.armor.curses.Bulk.class) {
                    float speed=h.speed();
                    com.shatteredpixel.shatteredpixeldungeon.levels.Level.set(h.pos,com.shatteredpixel.shatteredpixeldungeon.levels.Terrain.OPEN_DOOR);
                    assertEquals(speed/3,h.speed(),0.001f);
                } else if(type==com.shatteredpixel.shatteredpixeldungeon.items.armor.curses.Metabolism.class) {
                    h.HP=4;
                    int hunger=h.buff(Hunger.class).hunger();
                    var foe=Dungeon.level.mobs.iterator().next();
                    for(int n=0;n<200 && h.HP==4;n++) a.proc(foe,h,4);
                    assertTrue(h.HP>4);
                    assertTrue(h.buff(Hunger.class).hunger()>hunger);
                } else {
                    var foe=Dungeon.level.mobs.iterator().next();
                    float speed=h.speed();
                    foe.pos=h.pos+4;
                    assertTrue(h.speed()>speed);
                }
                assertTrue(step(g,WAIT,0,null));
                g.validateActorGraph();
            }
        }
    }
}
