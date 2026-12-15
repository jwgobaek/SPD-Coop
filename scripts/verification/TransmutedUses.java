package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.*;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.*;
import com.shatteredpixel.shatteredpixeldungeon.items.food.Food;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.*;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.plants.Sungrass;
import com.watabou.utils.Bundle;
import java.util.HashSet;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.MultiAlchemyTest.pick;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

/** Isolated two-seat trials. Each room reads one physical scroll. Never resample an outcome. */
public final class TransmutedUses extends HeadlessDungeon {
    private static int ingredient(CoopSession g,int seat, Item item) {
        pick(g,seat,item);
        int index=0;
        for (Item it:g.hero(seat).belongings) {
            index++;
            if (it.getClass()==item.getClass()) return index;
        }
        throw new AssertionError("Missing ingredient "+item.getClass());
    }

    private static void activate(CoopSession g,int seat,Artifact result) throws Exception {
        var h=g.hero(seat);
        SewerBeeTest.offer(g,seat);
        CoopSession.Action action;
        Item selected=result;
        int cell=0;
        if(result instanceof DriedRose) {
            RoseCompanionTest.completeQuestFixture();
            result.charge(h,1000);
            action=ROSE_SUMMON;
        } else if(result instanceof MasterThievesArmband) {
            result.charge(h,35);
            cell=h.pos+1;
            var rat=Dungeon.level.findMob(h.pos+3);
            rat.pos=cell;
            g.observe(seat);
            action=STEAL;
        } else if(result instanceof EtherealChains) {
            result.charge(h,20);
            cell=h.pos+3;
            action=CHAIN_CAST;
        } else if(result instanceof TalismanOfForesight) {
            result.charge(h,30);
            cell=h.pos+2;
            action=SCRY;
        } else if(result instanceof SkeletonKey) {
            cell=h.pos+1;
            Level.set(cell,Terrain.LOCKED_DOOR);
            g.observe(seat);
            result.charge(h,10);
            action=INSERT;
        } else if(result instanceof ChaliceOfBlood) {
            action=PRICK;
        } else if(result instanceof TimekeepersHourglass) {
            result.charge(h,10);
            action=TIME_STASIS;
        } else if(result instanceof HornOfPlenty) {
            cell=ingredient(g,seat,new Food());
            action=STORE_FOOD;
        } else if(result instanceof SandalsOfNature) {
            cell=ingredient(g,seat,new Sungrass.Seed());
            action=FEED_SEED;
        } else if(result instanceof UnstableSpellbook) {
            String name=((UnstableSpellbook)result).indexPreview().split(",")[0];
            var page=Class.forName(Scroll.class.getPackageName()+"."+name).asSubclass(Scroll.class)
                    .getConstructor().newInstance();
            cell=ingredient(g,seat,page.identify());
            action=BOOK_ADD;
        } else if(result instanceof AlchemistsToolkit) {
            for(int i=0;i<300 && !((AlchemistsToolkit)result).readyToBrew(h);i++)
                SewerSpecialActorTest.waitOne(g);
            assertTrue(((AlchemistsToolkit)result).readyToBrew(h));
            pick(g,seat,new EnergyCrystal().quantity(12));
            pick(g,seat,new ScrollOfTransmutation().identify());
            selected=h.belongings.getItem(ScrollOfTransmutation.class);
            action=BREW_RECYCLE;
            cell=-1;
        } else throw new AssertionError(result);
        long turn=g.turn();
        assertTrue(result.getClass()+" "+action,step(g,action,cell,selected));
        if (action==BREW_RECYCLE) {
            assertEquals(turn,g.turn());
            assertEquals(12,h.belongings.getItem(com.shatteredpixel.shatteredpixeldungeon.items.spells.Recycle.class).quantity());
        } else assertTrue(action.toString(),g.turn()>turn);
        System.out.println("USED seat="+seat+" result="+result.getClass().getSimpleName()+" action="+action+" turn="+turn+"->"+g.turn());
    }

    static void run(int seat) throws Exception {
        var covered=new HashSet<Class<?>>();
        for(int seed=570;seed<680 && covered.size()<11;seed++) {
            CoopSession room;
            try {room=CoopSession.open(seed,11,HeroClass.WARRIOR);}
            catch (CoopFloors.UnsupportedDestination cannotOpen) {continue;}
            Bundle saved;
            long id;
            Class<?> type;
            try (var g=room) {
                g.join(22,HeroClass.WARRIOR);
                CoopMageTest.encounter(g,seat);
                Artifact source=seed%2==0 ? new SkeletonKey() : new EtherealChains();
                pick(g,seat,source);
                Generator.removeArtifact(source.getClass());
                id=g.ownership.identity(source);
                assertTrue(step(g,EQUIP,0,source));
                var scroll=new ScrollOfTransmutation();
                pick(g,seat,scroll.identify());
                assertTrue(step(g,READ_SCROLL,0,scroll));
                assertTrue(step(g,SCROLL_TARGET,0,source));
                type=g.hero(seat).belongings.artifact.getClass();
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                var a=g.hero(seat).belongings.artifact;
                assertEquals(type,a.getClass());
                assertEquals(id,g.ownership.identity(a));
                assertEquals(g.player(seat),g.ownership.owner(a));
                if (!covered.add(type)) continue;
                activate(g,seat,a);
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                var a=g.hero(seat).belongings.artifact;
                assertEquals(id,g.ownership.identity(a));
                assertEquals(g.player(seat),g.ownership.owner(a));
                SewerSpecialActorTest.waitOne(g);
            }
        }
        assertEquals(11,covered.size());
    }

    public static void main(String[] args) throws Exception {
        var f=new TransmutedUses();
        f.temporary.create();
        f.startBackend();
        try {run(0);run(1);}
        finally {f.stopBackend();f.temporary.delete();}
    }
}
