package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Degrade;
import com.shatteredpixel.shatteredpixeldungeon.items.*;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.AlchemistsToolkit;
import com.shatteredpixel.shatteredpixeldungeon.items.bombs.*;
import com.shatteredpixel.shatteredpixeldungeon.items.quest.GooBlob;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfUpgrade;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.MagicalInfusion;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Blocking;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import org.junit.Test;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.MultiAlchemyTest.pick;
import static com.shatteredpixel.shatteredpixeldungeon.SkeletonInsertTest.room;
import static org.junit.Assert.*;

public class KeyAlchemyTest extends HeadlessDungeon {
    static int station(CoopSession g,int seat,boolean kit) {
        if (kit) return PortableAlchemyTest.prepare(g,seat,2).cell;
        int cell=MultiAlchemyTest.station(g,seat);
        pick(g,seat,new EnergyCrystal().quantity(6));
        return cell;
    }

    static Bomb base(CoopSession g,int seat) {
        for(Item item:g.hero(seat).belongings) if (item.getClass()==Bomb.class) return (Bomb)item;
        return null;
    }

    static boolean brew(CoopSession g,int seat,int cell,Item reagent) {
        Bomb bomb=base(g,seat);
        return g.act(g.player(seat),g.turn(),BREW_BOMB,cell,bomb,new Item[]{bomb,reagent});
    }

    static StagedInput stage(CoopSession g,int seat,String feature) {
        boolean kit=feature.contains("kit");
        int cell=station(g,seat,kit);
        var h=g.hero(seat);
        if (feature.contains("fusion")) {
            pick(g,seat,new EnergyCrystal().quantity(6));
            if (!kit) pick(g,seat,new ScrollOfUpgrade().identify());
            var scroll=h.belongings.getItem(ScrollOfUpgrade.class);
            if (!feature.contains("cast")) return new StagedInput(g,"BREW_INFUSION",cell);
            assertTrue(step(g,BREW_INFUSION,cell,scroll));
            ((Weapon)h.belongings.weapon).enchantment=new Blocking();
            return new StagedInput(g,"INFUSE",RoseCompanionTest.index(h,h.belongings.weapon));
        }
        pick(g,seat,new Bomb().quantity(2));
        pick(g,seat,new GooBlob().quantity(2));
        if(feature.contains("full")) while(new Ankh().collect(h.belongings.backpack)) {}
        return new StagedInput(g,"BREW_BOMB",cell);
    }

    static Item output(CoopSession g,int seat,String feature) {
        var h=g.hero(seat);
        if (feature.contains("cast")) return h.belongings.weapon;
        if (feature.contains("fusion")) return h.belongings.getItem(MagicalInfusion.class);
        if (feature.contains("full")) {
            var heap=Dungeon.level.heaps.get(h.pos);
            return heap==null?null:heap.peek();
        }
        return h.belongings.getItem(ArcaneBomb.class);
    }

    static boolean published(CoopSession g,int seat,String feature) {
        var h=g.hero(seat);
        Item result=output(g,seat,feature);
        if (result==null || g.ownership.owner(result)!=g.player(seat)) return false;
        if (feature.contains("fusion")) return h.belongings.getItem(ScrollOfUpgrade.class)==null
                && Dungeon.energy==(feature.contains("kit")?2:0)
                && (!feature.contains("cast") || result.trueLevel()==1 && ((Weapon)result).enchantment instanceof Blocking
                    && h.belongings.getItem(MagicalInfusion.class)==null);
        return result instanceof ArcaneBomb && base(g,seat).quantity()==1
                && h.belongings.getItem(GooBlob.class).quantity()==1
                && (feature.contains("kit") ? Dungeon.energy==2 && CoopAlchemy.portable(g,h).availableEnergy()==0 : Dungeon.energy==0);
    }

    static String signature(CoopSession g,int seat,String feature) {
        var result=output(g,seat,feature);
        return g.turn()+"/"+g.ownership.identity(result)+"/"+result.quantity()+"/"+result.trueLevel()+"/"+Dungeon.energy+"/"+Statistics.itemsCrafted;
    }

    @Test public void everyOriginalPairUsesTwoOwnedUnitsAndRestoresTheResult() throws Exception {
        for(int seat=0;seat<2;seat++) for(boolean kit:new boolean[]{false,true})
            for (var e:Bomb.EnhanceBomb.validIngredients.entrySet()) {
                long id;
                Bundle save;
                try(var g=room()) {
                    int cell=station(g,seat,kit);
                    var hero=g.hero(seat);
                    pick(g,seat,new Bomb().quantity(2));
                    Item reagent=e.getKey().getDeclaredConstructor().newInstance().identify().quantity(2);
                    pick(g,seat,reagent);
                    String preview=CoopAlchemy.bombPreview(reagent);
                    int cost=Integer.parseInt(preview.split(",")[2]);
                    var view=ProjectionChecks.decodedSeat(g,seat);
                    assertTrue(view.source.rows.containsValue(preview));
                    assertFalse(ProjectionChecks.decodedSeat(g,1-seat).source.rows.containsValue(preview));
                    assertTrue(brew(g,seat,cell,reagent));
                    assertEquals(1,base(g,seat).quantity());
                    assertEquals(1,reagent.quantity());
                    assertEquals(6-Math.max(0,cost-(kit?2:0)),Dungeon.energy);
                    if(kit) assertEquals(Math.max(0,2-cost),CoopAlchemy.portable(g,hero).availableEnergy());
                    var product=hero.belongings.getItem(e.getValue());
                    assertNotNull(product);
                    id=g.ownership.identity(product);
                    assertFalse(step(g,THROW,hero.pos+2,product));
                    save=g.checkpoint();
                }
                try(var g=CoopSession.restore(save)){
                    var item=g.hero(seat).belongings.getItem(e.getValue());
                    assertEquals(id,g.ownership.identity(item));
                    assertFalse(g.ownership.allowed(item,g.player(1-seat)));
                    assertNull(item.fuse);
                    assertTrue(step(g,WAIT,0,null));
                }
            }
    }

    @Test public void inadequateEnergyOrForeignReagentHasNoCostAndOverflowRetainsIdentity() throws Exception {
        for(int seat=0;seat<2;seat++){
            Bundle save;
            long id;
            try(var g=room()){
                var input=stage(g,seat,"kitfull");
                var h=g.hero(seat);
                Item reagent=h.belongings.getItem(GooBlob.class);
                var peer=g.hero(1-seat);
                Item other=new GooBlob();
                assertTrue(other.collect(peer.belongings.backpack));
                var kit=CoopAlchemy.portable(g,h);
                long[] rng=Random.worldState();
                assertFalse(brew(g,seat,input.cell,other));
                assertFalse(brew(g,seat,input.cell,base(g,seat)));
                Dungeon.energy=3;
                assertFalse(brew(g,seat,input.cell,reagent));
                assertArrayEquals(rng,Random.worldState());
                assertEquals(2,kit.availableEnergy());
                assertEquals(2,base(g,seat).quantity());
                assertEquals(2,reagent.quantity());
                Dungeon.energy=6;
                assertTrue(brew(g,seat,input.cell,reagent));
                assertTrue(published(g,seat,"kitfull"));
                id=g.ownership.identity(output(g,seat,"kitfull"));
                save=g.checkpoint();
            }
            try(var g=CoopSession.restore(save)){
                var h=g.hero(seat);
                var bomb=output(g,seat,"kitfull");
                assertFalse(g.ownership.allowed(bomb,g.player(1-seat)));
                assertEquals(id,g.ownership.identity(bomb));
                assertTrue(step(g,EAT,0,h.belongings.getItem(com.shatteredpixel.shatteredpixeldungeon.items.food.Food.class)));
                SewerBeeTest.offer(g,seat);
                assertTrue(step(g,PICK_UP,h.pos,bomb));
                assertEquals(id,g.ownership.identity(h.belongings.getItem(ArcaneBomb.class)));
            }
        }
    }

    @Test public void nativeInfusionRemovesDegradeAndKeepsEnchantment() throws Exception {
        for(int seat=0;seat<2;seat++) for(String path:new String[]{"fusioncast","kitfusioncast"}) {
            Bundle save;
            long original;
            try(var g=room()) {
                var input=stage(g,seat,path);
                var h=g.hero(seat);
                var spell=h.belongings.getItem(MagicalInfusion.class);
                var before=ProjectionChecks.decodedSeat(g,seat);
                assertTrue(before.belongings.stream().anyMatch(i->before.actions(i).contains("INFUSE")));
                Buff.prolong(h,Degrade.class,5f);
                assertFalse(step(g,INFUSE,-1,spell));
                original=g.ownership.identity(h.belongings.weapon);
                int count=Statistics.upgradesUsed;
                assertTrue(step(g,INFUSE,input.cell,spell));
                assertTrue(published(g,seat,path));
                assertEquals(count+1,Statistics.upgradesUsed);
                assertNull(h.buff(Degrade.class));
                assertEquals(0,g.hero(1-seat).belongings.weapon.trueLevel());
                save=g.checkpoint();
            }
            try(var g=CoopSession.restore(save)) {
                assertEquals(original,g.ownership.identity(g.hero(seat).belongings.weapon));
                assertTrue(published(g,seat,path));
            }
        }
    }
}
