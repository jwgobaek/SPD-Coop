package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Elemental.AllyNewBornElemental;
import com.shatteredpixel.shatteredpixeldungeon.items.EnergyCrystal;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.quest.Embers;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.Alchemize;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.SummonElemental;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.StoneOfBlink;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.shatteredpixel.shatteredpixeldungeon.plants.Firebloom;
import com.watabou.utils.Bundle;
import com.watabou.utils.PathFinder;
import com.watabou.utils.Random;
import org.junit.Test;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.MultiAlchemyTest.pick;
import static org.junit.Assert.*;

public class FieldSpellTest extends HeadlessDungeon {
    static boolean brew(CoopSession g,int seat,int cell,boolean reverse) {
        var bag=g.hero(seat).belongings;
        Item seed=bag.getItem(Firebloom.Seed.class), stone=bag.getItem(StoneOfBlink.class);
        Item[] pair=reverse ? new Item[]{stone,seed} : new Item[]{seed,stone};
        return g.act(g.player(seat),g.turn(),BREW_ALCHEMIZE,cell,pair[0],pair);
    }

    static AllyNewBornElemental pet(CoopSession g,int seat) {
        for (var m:Dungeon.level.mobs)
            if (m instanceof AllyNewBornElemental && CoopSession.summonerOf(m)==g.hero(seat))
                return (AllyNewBornElemental)m;
        return null;
    }

    static StagedInput stage(CoopSession g,int seat,String scenario) {
        boolean kit=scenario.contains("kit");
        int cell=KeyAlchemyTest.station(g,seat,kit);
        var h=g.hero(seat);
        if (scenario.contains("emberbind")) {
            g.beginElementalTrial();
            var material=ElementBindingTest.reagent(scenario);
            material.identify();
            pick(g,seat,material);
            pick(g,seat,new SummonElemental().quantity(6));
            return new StagedInput(g,"IMBUE",RoseCompanionTest.index(h,material));
        }
        if (scenario.contains("ember")) {
            g.beginElementalTrial();
            pick(g,seat,new EnergyCrystal().quantity(10));
            pick(g,seat,new Embers());
            if (!scenario.contains("call")) return new StagedInput(g,"BREW_ELEMENTAL",cell);
            assertTrue(step(g,BREW_ELEMENTAL,cell,h.belongings.getItem(Embers.class)));
            SewerBeeTest.offer(g,seat);
            if (scenario.contains("recall")) {
                assertTrue(step(g,CALL_ELEMENTAL,0,h.belongings.getItem(SummonElemental.class)));
                SewerBeeTest.offer(g,seat);
            }
            return new StagedInput(g,"CALL_ELEMENTAL",0);
        }
        pick(g,seat,new Firebloom.Seed().quantity(4));
        pick(g,seat,new StoneOfBlink());
        String verb=scenario.contains("batch") ? "ENERGY_ALL" : scenario.contains("energy") ? "ENERGY_ONE"
                : scenario.contains("all") ? "CASH_ALL" : scenario.contains("one") ? "CASH_ONE" : "BREW_ALCHEMIZE";
        if (verb.equals("BREW_ALCHEMIZE")) return new StagedInput(g,verb,cell);
        assertTrue(brew(g,seat,cell,seat==1));
        SewerBeeTest.offer(g,seat);
        return new StagedInput(g,verb,RoseCompanionTest.index(h,h.belongings.getItem(Firebloom.Seed.class)));
    }

    static boolean published(CoopSession g,int seat,String mode) {
        var bag=g.hero(seat).belongings;
        int kit=mode.contains("kit")?2:0;
        if (mode.contains("emberbind")) {
            var spell=bag.getItem(SummonElemental.class);
            return spell!=null && spell.quantity()==6 && g.ownership.owner(spell)==g.player(seat)
                    && spell.image()==ElementBindingTest.image(mode)
                    && bag.getItem(ElementBindingTest.reagent(mode).getClass())==null;
        }
        if (mode.contains("ember")) {
            var spell=bag.getItem(SummonElemental.class);
            boolean call=mode.contains("call");
            var ally=pet(g,seat);
            return spell!=null && spell.quantity()==(call?5:6) && g.ownership.owner(spell)==g.player(seat)
                    && bag.getItem(Embers.class)==null && Dungeon.energy==6+kit
                    && (call ? ally!=null && ally.buff(SummonElemental.InvisAlly.class)!=null : ally==null);
        }
        var spell=bag.getItem(Alchemize.class);
        var seed=bag.getItem(Firebloom.Seed.class);
        int sold=mode.contains("one")?1:mode.contains("all")?3:0;
        int dust=mode.contains("energy")?1:mode.contains("batch")?3:0;
        return spell!=null && spell.quantity()==(sold+dust>0?7:8) && g.ownership.owner(spell)==g.player(seat)
                && (seed==null?0:seed.quantity())==3-sold-dust && bag.getItem(StoneOfBlink.class)==null
                && Dungeon.energy==4+kit+2*dust && Dungeon.gold==sold*10;
    }

    static String signature(CoopSession g,int seat) {
        var h=g.hero(seat);
        var ally=pet(g,seat);
        var s=new StringBuilder().append(g.turn()).append('/').append(Dungeon.energy).append('/').append(Dungeon.gold);
        for(Item i:h.belongings) if (i instanceof Alchemize || i instanceof Firebloom.Seed || i instanceof SummonElemental)
            s.append('/').append(g.ownership.identity(i)).append(':').append(i.quantity());
        for(Item i:h.belongings) if (i instanceof SummonElemental) s.append(':').append(i.image());
        if (ally!=null) s.append('/').append(ally.id()).append(':').append(ally.HP).append(':').append(ally.pos)
                .append(':').append(ally.buff(SummonElemental.InvisAlly.class).id());
        return s.toString();
    }

    @Test public void seedStoneBothOrdersAndToolkitBalance() throws Exception {
        for(int seat=0;seat<2;seat++) for(String mode:new String[]{"mint","mintkit"}) {
            Bundle saved;
            try(var g=SkeletonInsertTest.room()) {
                var input=stage(g,seat,mode);
                var v=ProjectionChecks.decodedSeat(g,seat);
                assertTrue(v.source.rows.keySet().stream().anyMatch(k->k.startsWith("alstone")));
                assertFalse(ProjectionChecks.decodedSeat(g,1-seat).source.rows.keySet().stream().anyMatch(k->k.startsWith("alstone")));
                var rng=Random.worldState();
                if (mode.equals("mint")) {
                    Dungeon.energy=1;
                    assertFalse(brew(g,seat,input.cell,false));
                    Dungeon.energy=6;
                }
                var seed=g.hero(seat).belongings.getItem(Firebloom.Seed.class);
                assertFalse(g.act(g.player(seat),g.turn(),BREW_ALCHEMIZE,input.cell,seed,new Item[]{seed,seed}));
                assertEquals(4,seed.quantity());
                assertArrayEquals(rng,Random.worldState());
                assertTrue(brew(g,seat,input.cell,seat==1));
                assertTrue(published(g,seat,mode));
                if (mode.contains("kit")) assertEquals(0,CoopAlchemy.portable(g,g.hero(seat)).availableEnergy());
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) { assertTrue(published(g,seat,mode)); }
        }
    }

    @Test public void convertOnceOrEntireStackAndRestorePhysicalRemainder() throws Exception {
        for(int seat=0;seat<2;seat++) for(String mode:new String[]{"mintone","mintall","mintenergy","mintbatch"}) {
            Bundle saved;
            String signature;
            try(var g=SkeletonInsertTest.room()) {
                var input=stage(g,seat,mode);
                var h=g.hero(seat);
                var other=g.hero(1-seat);
                var spell=h.belongings.getItem(Alchemize.class);
                var seed=h.belongings.getItem(Firebloom.Seed.class);
                long id=g.ownership.identity(seed);
                var command=CoopSession.Action.valueOf(input.verb);
                var rng=Random.worldState();
                assertFalse(step(g,command,0,spell));
                assertFalse(step(g,command,input.cell,other.belongings.weapon));
                assertFalse(step(g,command,RoseCompanionTest.index(h,spell),spell));
                assertArrayEquals(rng,Random.worldState());
                assertEquals(8,spell.quantity());
                assertEquals(3,seed.quantity());
                assertTrue(step(g,command,input.cell,spell));
                assertTrue(published(g,seat,mode));
                if (h.belongings.backpack.contains(seed)) assertEquals(id,g.ownership.identity(seed));
                assertNull(other.belongings.getItem(Alchemize.class));
                signature=signature(g,seat);
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                assertTrue(published(g,seat,mode));
                assertEquals(signature,signature(g,seat));
            }
        }
    }

    @Test public void lastSpellAndLastUnitOnlyOnce() {
        for(int seat=0;seat<2;seat++) try(var g=SkeletonInsertTest.room()) {
            var input=stage(g,seat,"mintone");
            var bag=g.hero(seat).belongings;
            Item spell=bag.getItem(Alchemize.class).quantity(1);
            Item seed=bag.getItem(Firebloom.Seed.class).quantity(1);
            Buff.affect(g.hero(seat),MagicImmune.class);
            assertFalse(step(g,ENERGY_ONE,input.cell,spell));
            Buff.detach(g.hero(seat),MagicImmune.class);
            assertTrue(step(g,ENERGY_ONE,input.cell,spell));
            assertEquals(6,Dungeon.energy);
            assertFalse(bag.contains(seed));
            assertFalse(bag.contains(spell));
            assertFalse(step(g,ENERGY_ONE,input.cell,spell));
            assertEquals(6,Dungeon.energy);
        }
    }

    @Test public void elementalRecipeSpawnAndRecallAreDistinct() throws Exception {
        for(int seat=0;seat<2;seat++) for(String mode:new String[]{"ember","emberkit","embercall","emberrecall"}) {
            Bundle saved;
            String signature;
            try(var g=SkeletonInsertTest.room()) {
                var input=stage(g,seat,mode);
                var h=g.hero(seat);
                var first=pet(g,seat);
                var spell=h.belongings.getItem(SummonElemental.class);
                assertTrue(step(g,CoopSession.Action.valueOf(input.verb),input.cell,
                        spell==null?h.belongings.getItem(Embers.class):spell));
                assertTrue(published(g,seat,mode));
                if (first!=null) assertSame(first,pet(g,seat));
                signature=signature(g,seat);
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                assertTrue(published(g,seat,mode));
                assertEquals(signature,signature(g,seat));
            }
        }
    }

    @Test public void twoSummonersDoNotBorrowTheOtherElemental() throws Exception {
        for (int start=0;start<2;start++) {
            Bundle saved;
            int[] ids=new int[2];
            try(var g=SkeletonInsertTest.room()) {
                g.beginElementalTrial();
                for(int seat:new int[]{start,1-start,start,1-start}) {
                    if (ids[seat]==0) pick(g,seat,new SummonElemental().quantity(6));
                    SewerBeeTest.offer(g,seat);
                    var spell=g.hero(seat).belongings.getItem(SummonElemental.class);
                    assertTrue(step(g,CALL_ELEMENTAL,0,spell));
                    assertEquals(5,spell.quantity());
                    var ally=pet(g,seat);
                    if(ids[seat]!=0) assertEquals(ids[seat],ally.id());
                    ids[seat]=ally.id();
                    assertSame(g.hero(seat),CoopSession.summonerOf(ally));
                }
                assertNotEquals(ids[0],ids[1]);
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                for(int i=0;i<2;i++) assertEquals(ids[i],pet(g,i).id());
            }
        }
    }

    @Test public void originalNonIntelligentAllySleepsOnItsFloorAndReturnsWithOwner() throws Exception {
        for(boolean mine:new boolean[]{false,true}) for(int seat=0;seat<2;seat++) {
            int actor, caster;
            Bundle saved;
            try (var g=CavesInteriorTest.open(mine?570:572)) {
                if (mine) MiningBranchTest.prepareEntrance(g,570);
                // A gate can border pits, plants or hidden traps. This fixture
                // tests dormancy, so stage the cast on an open landing first.
                var l=Dungeon.level;
                int center=-1;
                outer: for (int p=l.width()+1; p<l.length()-l.width()-1; p++) {
                    if (l.map[p]!=com.shatteredpixel.shatteredpixeldungeon.levels.Terrain.EMPTY
                            || Actor.findChar(p)!=null || l.heaps.get(p)!=null || l.traps.get(p)!=null) continue;
                    for (int d:PathFinder.NEIGHBOURS8)
                        if (!l.passable[p+d] || l.plants.get(p+d)!=null || l.traps.get(p+d)!=null || l.pit[p+d]
                                || Actor.findChar(p+d)!=null) continue outer;
                    center=p;
                    break;
                }
                assertTrue(center>0);
                g.hero(seat).pos=center;
                g.observe(seat);
                g.beginElementalTrial();
                pick(g,seat,new SummonElemental().quantity(2));
                assertTrue(step(g,CALL_ELEMENTAL,0,g.hero(seat).belongings.getItem(SummonElemental.class)));
                actor=pet(g,seat).id();
                caster=g.hero(seat).id();
                if (mine) MiningBranchTest.atBranchGate(g,Dungeon.level.getTransition(
                        com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition.Type.BRANCH_EXIT).cell());
                else SewerSpecialActorTest.atGate(g,Dungeon.level.exit());
                CoopFloorsTest.cross(g);
                assertNull(Actor.findById(actor));
                assertEquals(mine?1:0,Dungeon.branch);
                assertNull(pet(g,seat));
                saved=g.checkpoint();
            }
            try (var g=CoopSession.restore(saved)) {
                assertNull(Actor.findById(actor));
                assertEquals(mine?1:0,Dungeon.branch);
                if (mine) MiningBranchTest.atBranchGate(g,Dungeon.level.entrance());
                else SewerSpecialActorTest.atGate(g,Dungeon.level.entrance());
                CoopFloorsTest.cross(g);
                assertEquals(0,Dungeon.branch);
                assertEquals(mine?13:1,Dungeon.depth);
                assertEquals(actor,pet(g,seat).id());
                assertEquals(caster,CoopSession.summonerOf(pet(g,seat)).id());
                g.checkpoint();
            }
        }
    }

    @Test public void remoteSaleLeavesTheShopStockAndBuybackUntouched() {
        for (int seat=0;seat<2;seat++) try(var g=SkeletonInsertTest.room()) {
            var input=stage(g,seat,"mintone");
            var merchant=new com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Shopkeeper();
            merchant.pos=g.hero(seat).pos-3;
            com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene.add(merchant,1000);
            var stock=new StoneOfBlink();
            Dungeon.level.drop(stock,merchant.pos+1).type=com.shatteredpixel.shatteredpixeldungeon.items.Heap.Type.FOR_SALE;
            var h=g.hero(seat);
            var other=g.hero(1-seat);
            var seed=h.belongings.getItem(Firebloom.Seed.class);
            var spell=h.belongings.getItem(Alchemize.class);
            assertTrue(h.belongings.backpack.items.stream().anyMatch(i ->
                    i instanceof com.shatteredpixel.shatteredpixeldungeon.items.bags.Bag
                            && ((com.shatteredpixel.shatteredpixeldungeon.items.bags.Bag)i).contains(seed)));
            float peer=Actor.now()+other.cooldown(), start=Actor.now();
            assertTrue(step(g,CASH_ONE,input.cell,spell));
            assertEquals(peer,Actor.now()+other.cooldown(),0.0001f);
            assertEquals(start+new com.shatteredpixel.shatteredpixeldungeon.items.Gold().pickupDelay(),
                    Actor.now()+h.cooldown(),0.0001f);
            assertTrue(merchant.buybackItems.isEmpty());
            assertSame(stock,Dungeon.level.heaps.get(merchant.pos+1).peek());
            assertEquals(2,seed.quantity());
            assertEquals(10,Dungeon.gold);
        }
    }

    @Test public void deadElementalDoesNotInterceptTheNextCast() throws Exception {
        for(int seat=0;seat<2;seat++) try(var g=SkeletonInsertTest.room()) {
            stage(g,seat,"emberrecall");
            var old=pet(g,seat);
            int actor=old.id();
            old.die(g.hero(seat));
            assertNull(pet(g,seat));
            assertNull(Actor.findById(actor));
            assertTrue(step(g,CALL_ELEMENTAL,0,g.hero(seat).belongings.getItem(SummonElemental.class)));
            assertNotEquals(actor,pet(g,seat).id());
            assertEquals(4,g.hero(seat).belongings.getItem(SummonElemental.class).quantity());
            g.checkpoint();
        }
    }

    @Test public void noLandingAndOrdinaryRoomRejectWithoutDrawing() {
        for(int seat=0;seat<2;seat++) try(var g=SkeletonInsertTest.room()) {
            pick(g,seat,new SummonElemental().quantity(2));
            var h=g.hero(seat);
            var spell=h.belongings.getItem(SummonElemental.class);
            assertFalse(step(g,CALL_ELEMENTAL,0,spell));
            g.beginElementalTrial();
            for(int offset:PathFinder.NEIGHBOURS8) Dungeon.level.passable[h.pos+offset]=false;
            var before=Random.worldState();
            long turn=g.turn();
            assertFalse(step(g,CALL_ELEMENTAL,0,spell));
            assertEquals(2,spell.quantity());
            assertEquals(turn,g.turn());
            assertArrayEquals(before,Random.worldState());
            assertNull(pet(g,seat));
        }
    }
}
