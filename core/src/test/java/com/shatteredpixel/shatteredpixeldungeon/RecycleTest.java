package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import com.shatteredpixel.shatteredpixeldungeon.items.*;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.*;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.*;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.*;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.*;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.Recycle;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.*;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.darts.ChillingDart;
import com.shatteredpixel.shatteredpixeldungeon.plants.*;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import org.junit.Test;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.MultiAlchemyTest.pick;
import static org.junit.Assert.*;

public class RecycleTest extends HeadlessDungeon {
    static StagedInput stage(CoopSession g,int seat,String feature) {
        int cell=KeyAlchemyTest.station(g,seat,feature.contains("kit"));
        pick(g,seat,new EnergyCrystal().quantity(6));
        var page=new ScrollOfTransmutation();
        pick(g,seat,page.identify());
        if(!feature.contains("cast")) return new StagedInput(g,"BREW_RECYCLE",cell);
        assertTrue(step(g,BREW_RECYCLE,cell,page));
        var target=new PotionOfHealing();
        pick(g,seat,target.quantity(3));
        return new StagedInput(g,"RECYCLE",RoseCompanionTest.index(g.hero(seat),target));
    }

    static boolean published(CoopSession g,int seat,String feature) {
        var h=g.hero(seat);
        var spell=h.belongings.getItem(Recycle.class);
        boolean cast=feature.contains("cast");
        return spell!=null && spell.quantity()==(cast?11:12) && g.ownership.owner(spell)==g.player(seat)
                && h.belongings.getItem(ScrollOfTransmutation.class)==null
                && (!cast || h.belongings.getItem(PotionOfHealing.class).quantity()==2)
                && Dungeon.energy==(feature.contains("kit")?2:0);
    }

    static String signature(CoopSession g,int seat) {
        var s=new StringBuilder(g.turn()+"/"+Dungeon.energy);
        for(Item it:g.hero(seat).belongings) if(it instanceof Recycle || it instanceof Potion)
            s.append("/").append(it.getClass().getSimpleName()).append(":").append(g.ownership.identity(it)).append(":").append(it.quantity());
        return s.toString();
    }

    @Test public void identifiedPageRequiresTheWholePaymentAtEitherStation() throws Exception {
        for(int seat=0;seat<2;seat++) for(boolean kit:new boolean[]{false,true}) {
            Bundle saved;
            String feature=kit?"recyclekit":"recycle";
            try(var g=SkeletonInsertTest.room()) {
                var input=stage(g,seat,feature);
                var h=g.hero(seat);
                var page=h.belongings.getItem(ScrollOfTransmutation.class);
                var v=ProjectionChecks.decodedSeat(g,seat);
                var entry=v.belongings.stream().filter(i->v.source.rows.containsKey("recyclecost"+i.id)).findFirst().orElseThrow();
                assertEquals("12",v.source.rows.get("recyclecost"+entry.id));
                assertTrue(v.source.rows.containsKey("exoticrecipe"+entry.id));
                assertTrue(v.source.rows.containsKey("brew"+entry.id));
                Dungeon.energy=kit?9:11;
                assertFalse(step(g,BREW_RECYCLE,input.cell,page));
                assertEquals(1,page.quantity());
                if(kit) assertEquals(2,CoopAlchemy.portable(g,h).availableEnergy());
                Dungeon.energy=12;
                assertTrue(step(g,BREW_RECYCLE,input.cell,page));
                assertTrue(published(g,seat,feature));
                if(kit) assertEquals(0,CoopAlchemy.portable(g,h).availableEnergy());
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                assertTrue(published(g,seat,feature));
                assertTrue(step(g,WAIT,0,null));
            }
        }
    }

    @Test public void splitAndWholeStackFollowNativeExclusionsAndOwner() throws Exception {
        for(int seat=0;seat<2;seat++) for(Item input:new Item[]{new PotionOfHealing(),new PotionOfShielding(),
                new ScrollOfLullaby(),new ScrollOfDread(),new Sungrass.Seed(),new StoneOfBlink()}) {
            Bundle saved;
            String signature;
            try(var g=SkeletonInsertTest.room()) {
                var h=g.hero(seat);
                var setup=stage(g,seat,"recycle");
                assertTrue(step(g,BREW_RECYCLE,setup.cell,h.belongings.getItem(ScrollOfTransmutation.class)));
                var spell=h.belongings.getItem(Recycle.class);
                input.quantity(seat+1);
                assertTrue(input.collect(h.belongings.backpack));
                g.ownership.claim(input,g.player(seat));
                long id=g.ownership.identity(input);
                int target=RoseCompanionTest.index(h,input);
                var v=ProjectionChecks.decodedSeat(g,seat);
                assertTrue(v.belongings.stream().anyMatch(it->v.scrollTarget(it,"RECYCLE")==target));
                assertTrue(v.belongings.stream().anyMatch(it->v.actions(it).contains("RECYCLE")));
                assertFalse(step(g,RECYCLE,0,spell));
                assertFalse(step(g,RECYCLE,target,h.belongings.weapon));
                Buff.affect(h,MagicImmune.class,5f);
                var random=Random.worldState();
                assertFalse(step(g,RECYCLE,target,spell));
                assertArrayEquals(random,Random.worldState());
                Buff.detach(h,MagicImmune.class);
                assertEquals(12,spell.quantity());
                assertTrue(step(g,RECYCLE,target,spell));
                assertEquals(11,spell.quantity());
                if(seat==1) {
                    assertEquals(1,input.quantity());
                    assertEquals(id,g.ownership.identity(input));
                }
                Item result=null;
                for(Item it:h.belongings) if(it!=input && Recycle.selectable(h,it)) {
                    if(input instanceof Potion && it instanceof Potion || input instanceof Scroll && it instanceof Scroll ||
                            input instanceof Plant.Seed && it instanceof Plant.Seed || input instanceof Runestone && it instanceof Runestone) result=it;
                }
                assertNotNull(input.getClass().getName(),result);
                assertNotEquals(input.getClass(),result.getClass());
                assertEquals(input instanceof ExoticPotion,result instanceof ExoticPotion);
                assertEquals(input instanceof ExoticScroll,result instanceof ExoticScroll);
                assertEquals(seat==0,id==g.ownership.identity(result));
                assertEquals(g.player(seat),g.ownership.owner(result));
                signature=signature(g,seat);
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                assertEquals(signature,signature(g,seat));
                assertTrue(step(g,WAIT,0,null));
            }
        }
    }

    @Test public void unknownPageCannotRevealRecipeAndDartPolicyIsUnchanged() throws Exception {
        for(int seat=0;seat<2;seat++) try(var g=SkeletonInsertTest.room()) {
            int cell=KeyAlchemyTest.station(g,seat,false);
            var page=new ScrollOfTransmutation();
            pick(g,seat,page);
            assertFalse(CoopAlchemy.canBrewRecycle(page));
            assertFalse(step(g,BREW_RECYCLE,cell,page));
            assertFalse(ProjectionChecks.decodedSeat(g,seat).source.rows.keySet().stream().anyMatch(k->k.startsWith("recyclecost")));
            var dart=new ChillingDart();
            assertTrue(dart.collect(g.hero(seat).belongings.backpack));
            assertFalse(Recycle.selectable(g.hero(seat),dart));
        }
    }
}
