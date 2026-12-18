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
                if(effect==null && hero.belongings.armor!=null && hero.belongings.armor.checkSeal()!=null) {
                    assertTrue(step(g,UNEQUIP,0,hero.belongings.armor));
                    SewerBeeTest.offer(g,seat);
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
                    if(type==ElixirOfMight.class) assertEquals(19,hero.STR);
                }
                assertTrue(step(g,WAIT,0,null));
                g.validateActorGraph();
            }
        }
    }
}
