package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.*;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.AlchemistsToolkit;
import com.shatteredpixel.shatteredpixeldungeon.items.quest.Embers;
import com.shatteredpixel.shatteredpixeldungeon.items.quest.MetalShard;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.*;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ScrollOfPassage;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.*;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.StoneOfBlink;
import com.shatteredpixel.shatteredpixeldungeon.plants.Sungrass;
import com.watabou.utils.Bundle;
import java.util.*;
import static org.junit.Assert.*;

/** Offline comparison only. No spell cast, client verb or live-room recipe is added here. */
public final class SpellRecipeComparison extends HeadlessDungeon {
    static void sample(int seat,boolean portable,Recipe recipe,Class<? extends Spell> type,
                       int cost,int count,Item... units) throws Exception {
        var pay=CoopAlchemy.class.getDeclaredMethod("pay",Hero.class,AlchemistsToolkit.class,int.class);
        var collect=CoopAlchemy.class.getDeclaredMethod("collectResult",CoopSession.class,Hero.class,Item.class);
        pay.setAccessible(true);
        collect.setAccessible(true);
        int share=12-cost+(portable?Math.min(2,cost):0);
        Bundle state;
        long id;
        try(var game=SkeletonInsertTest.room()) {
            int cell=KeyAlchemyTest.station(game,seat,portable);
            Hero h=game.hero(seat);
            MultiAlchemyTest.pick(game,seat,new EnergyCrystal().quantity(6));
            var kit=CoopAlchemy.portable(game,h);
            assertEquals(12,Dungeon.energy);
            if (portable) {
                assertEquals(CoopAlchemy.PORTABLE,cell);
                assertEquals(2,kit.availableEnergy());
            } else {
                assertTrue(CoopAlchemy.atStation(game,h,cell));
                assertNull(kit);
            }
            var input=new ArrayList<Item>();
            for(Item it:units) {
                var pack=h.belongings.backpack;
                // The portable fixture already owns an upgrade page.
                Item present=h.belongings.getItem(it.getClass());
                if (present==null) {
                    assertTrue(it.identify().collect(pack));
                    game.ownership.claim(it,game.player(seat));
                    present=it;
                }
                assertEquals(it.quantity(),present.quantity());
                assertFalse(game.ownership.allowed(present,game.player(1-seat)));
                input.add(present);
            }
            if (seat==1) Collections.reverse(input);
            assertTrue(type.getName(),recipe.testIngredients(input));
            assertEquals(cost,recipe.cost(input));
            Item preview=recipe.sampleOutput(input);
            assertEquals(type,preview.getClass());
            assertEquals(count,preview.quantity());
            Item output=recipe.brew(input);
            assertEquals(type,output.getClass());
            assertEquals(count,output.quantity());
            for(Item it:input) {
                assertEquals(0,it.quantity());
                it.detachAll(h.belongings.backpack);
                assertFalse(h.belongings.backpack.contains(it));
            }
            pay.invoke(null,h,kit,cost);
            collect.invoke(null,game,h,output);
            assertEquals(share,Dungeon.energy);
            id=game.ownership.identity(output);
            assertTrue(id>0);
            assertTrue(h.belongings.backpack.contains(output));
            state=game.checkpoint();
        }
        try(var game=CoopSession.restore(state)) {
            var owner=game.hero(seat);
            var output=owner.belongings.getItem(type);
            assertNotNull(output);
            assertEquals(id,game.ownership.identity(output));
            assertEquals(count,output.quantity());
            assertEquals(game.player(seat),game.ownership.owner(output));
            assertFalse(game.ownership.allowed(output,game.player(1-seat)));
            assertEquals(share,Dungeon.energy);
            if (portable) assertEquals(Math.max(0,2-cost),CoopAlchemy.portable(game,owner).availableEnergy());
            System.out.printf("ISOLATED_RECIPE seat=%d portable=%s output=%s count=%d cost=%d shared=%d id=%d%n",
                    seat,portable,type.getSimpleName(),count,cost,share,id);
        }
    }

    public static void main(String[] args) throws Exception {
        var test=new SpellRecipeComparison();
        test.temporary.create();
        test.startBackend();
        try {
            for (int s=0;s<2;s++) for(boolean k:new boolean[]{false,true}) {
                sample(s,k,new Alchemize.Recipe(),Alchemize.class,2,8,new StoneOfBlink(),new Sungrass.Seed());
                sample(s,k,new BeaconOfReturning.Recipe(),BeaconOfReturning.class,12,5,new ScrollOfPassage());
                sample(s,k,new CurseInfusion.Recipe(),CurseInfusion.class,6,4,new ScrollOfRemoveCurse(),new MetalShard());
                sample(s,k,new MagicalInfusion.Recipe(),MagicalInfusion.class,12,1,new ScrollOfUpgrade());
                sample(s,k,new PhaseShift.Recipe(),PhaseShift.class,10,6,new ScrollOfTeleportation());
                sample(s,k,new ReclaimTrap.Recipe(),ReclaimTrap.class,8,5,new ScrollOfMagicMapping(),new MetalShard());
                sample(s,k,new Recycle.Recipe(),Recycle.class,12,12,new ScrollOfTransmutation());
                sample(s,k,new SummonElemental.Recipe(),SummonElemental.class,10,6,new Embers());
                sample(s,k,new TelekineticGrab.Recipe(),TelekineticGrab.class,10,8,new LiquidMetal().quantity(10));
                sample(s,k,new UnstableSpell.Recipe(),UnstableSpell.class,1,1,new ScrollOfRecharging(),new StoneOfBlink());
                sample(s,k,new WildEnergy.Recipe(),WildEnergy.class,4,5,new ScrollOfRecharging(),new MetalShard());
            }
        } finally { test.stopBackend(); test.temporary.delete(); }
    }
}
