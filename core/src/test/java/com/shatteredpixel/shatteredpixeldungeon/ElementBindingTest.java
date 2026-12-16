package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Elemental;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.*;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.*;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.SummonElemental;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import org.junit.Test;

import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.MultiAlchemyTest.pick;
import static com.shatteredpixel.shatteredpixeldungeon.RoseCompanionTest.index;
import static org.junit.Assert.*;

public class ElementBindingTest extends HeadlessDungeon {
    static Item reagent(String mode) {
        if (mode.contains("fire")) return new PotionOfLiquidFlame();
        if (mode.contains("ice")) return new PotionOfFrost();
        if (mode.contains("shock")) return new ScrollOfRecharging();
        if (mode.contains("chaos")) return new ScrollOfTransmutation();
        throw new IllegalArgumentException(mode);
    }

    public static int image(String mode) {
        if (mode.contains("fire")) return ItemSpriteSheet.SUMMON_ELE_FIRE;
        if (mode.contains("ice")) return ItemSpriteSheet.SUMMON_ELE_FROST;
        if (mode.contains("shock")) return ItemSpriteSheet.SUMMON_ELE_SHOCK;
        if (mode.contains("chaos")) return ItemSpriteSheet.SUMMON_ELE_CHAOS;
        throw new IllegalArgumentException(mode);
    }

    static Elemental pet(CoopSession g,int seat) {
        for(var m:Dungeon.level.mobs)
            if (m instanceof Elemental && CoopSession.summonerOf(m)==g.hero(seat)) return (Elemental)m;
        throw new AssertionError("No pet "+seat);
    }

    @Test public void fourImbuesNoTimeLastReagentAndNativeSummon() throws Exception {
        for(int seat=0;seat<2;seat++) for(String form:new String[]{"fire","ice","shock","chaos"}) {
            Bundle state;
            long identity;
            int actor;
            try(var g=SkeletonInsertTest.room()) {
                var h=g.hero(seat);
                var mode="emberbind"+form;
                FieldSpellTest.stage(g,seat,mode);
                var spell=h.belongings.getItem(SummonElemental.class);
                var item=h.belongings.getItem(reagent(form).getClass());
                identity=g.ownership.identity(spell);
                var rng=Random.worldState();
                long turn=g.turn();
                float cooldown=h.cooldown();
                int selection=index(h,item);
                assertTrue(step(g,IMBUE,selection,spell));
                assertTrue(FieldSpellTest.published(g,seat,mode));
                assertEquals(turn,g.turn());
                assertEquals(cooldown,h.cooldown(),0);
                assertArrayEquals(rng,Random.worldState());
                assertFalse(step(g,IMBUE,selection,spell));
                assertTrue(step(g,CALL_ELEMENTAL,0,spell));
                assertEquals(5,spell.quantity());
                Elemental m=pet(g,seat);
                assertEquals(form.equals("ice") ? "FrostElemental" : Character.toUpperCase(form.charAt(0))+form.substring(1)+"Elemental",m.getClass().getSimpleName());
                actor=m.id();
                state=g.checkpoint();
            }
            try(var g=CoopSession.restore(state)) {
                var spell=g.hero(seat).belongings.getItem(SummonElemental.class);
                assertEquals(image(form),spell.image());
                assertEquals(identity,g.ownership.identity(spell));
                SewerBeeTest.offer(g,seat);
                assertTrue(step(g,CALL_ELEMENTAL,0,spell));
                assertEquals(5,spell.quantity());
                assertEquals(actor,pet(g,seat).id());
                assertSame(g.hero(seat),CoopSession.summonerOf(pet(g,seat)));
            }
        }
    }

    @Test public void replacementDoesNotRetypeLivingCompanionOrConsumePartnerItems() throws Exception {
        for (int start=0;start<2;start++) try(var g=SkeletonInsertTest.room()) {
            g.beginElementalTrial();
            for(int s:new int[]{start,1-start}) {
                var spell=new SummonElemental();
                pick(g,s,spell.quantity(3));
                assertTrue(step(g,CALL_ELEMENTAL,0,spell));
                var material=reagent(s==0?"ice":"shock");
                material.identify();
                pick(g,s,material.quantity(2));
                var h=g.hero(s);
                if (s!=start) assertFalse(step(g,IMBUE,index(h,material),g.hero(start).belongings.getItem(SummonElemental.class)));
                assertTrue(step(g,IMBUE,index(h,material),spell));
                assertEquals(1,material.quantity());
                assertTrue(step(g,CALL_ELEMENTAL,0,spell));
                assertEquals(2,spell.quantity());
                assertTrue(pet(g,s) instanceof Elemental.AllyNewBornElemental);
            }
            assertNotSame(pet(g,0),pet(g,1));
        }
    }

    @Test public void unknownAndOutOfRangeTargetsPreserveStack() throws Exception {
        try(var g=SkeletonInsertTest.room()) {
            g.beginElementalTrial();
            var h=g.hero(0);
            var spell=new SummonElemental();
            var cold=new PotionOfFrost();
            pick(g,0,spell);
            pick(g,0,cold);
            assertFalse(cold.isIdentified());
            var prior=g.checkpoint().toString();
            assertFalse(step(g,IMBUE,index(h,cold),spell));
            assertFalse(step(g,IMBUE,Integer.MAX_VALUE,spell));
            assertEquals(prior,g.checkpoint().toString());
        }
    }
}
