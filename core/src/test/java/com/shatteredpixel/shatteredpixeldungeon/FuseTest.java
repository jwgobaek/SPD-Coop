package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.items.bombs.Bomb;
import com.shatteredpixel.shatteredpixeldungeon.items.bombs.Noisemaker;
import com.watabou.utils.Bundle;
import org.junit.Test;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static org.junit.Assert.*;

public class FuseTest extends HeadlessDungeon {
    private static Bomb at(int cell) { return (Bomb)Dungeon.level.heaps.get(cell).peek(); }

    private static Bomb arm(CoopSession game,int seat) {
        game.beginFuseTrial();
        CoopMageTest.encounter(game,seat);
        SewerBeeTest.offer(game,seat);
        Bomb item=new Bomb();
        assertTrue(item.collect(game.hero(seat).belongings.backpack));
        game.ownership.claim(item,game.player(seat));
        return item;
    }

    @Test public void chainKillUsesInitiatorEvenWhenPeerIsOfferedTheTurn() {
        for(int seat=0;seat<2;seat++) try(var game=CavesInteriorTest.open(572)) {
            game.beginFuseTrial();
            var rat=CoopMageTest.encounter(game,seat);
            var owner=game.hero(seat);
            var peer=game.hero(1-seat);
            SewerBeeTest.offer(game,1-seat);
            var first=new Bomb();
            var next=new Bomb();
            first.landInTrial(owner,rat.pos-1);
            next.landInTrial(peer,rat.pos);
            rat.HP=1;
            int xp=owner.exp, otherXp=peer.exp, second=next.fuse.id();
            first.fuse.timeToNow();
            for(int i=0;i<4 && first.fuse!=null;i++) SewerSpecialActorTest.waitOne(game);
            assertFalse(rat.isAlive());
            assertEquals(peer.id(),next.throwerId());
            assertSame(owner,next.damageOwner());
            assertNull(Actor.findById(second));
            assertTrue(owner.exp>xp);
            assertEquals(otherXp,peer.exp);
            game.checkpoint();
        }
    }

    @Test public void externalHeatDoesNotChangeThrowerOrCreditAnEnvironmentalBlast() {
        for(int seat=0;seat<2;seat++) try(var game=CavesInteriorTest.open(572)) {
            game.beginFuseTrial();
            int cell=CoopMageTest.encounter(game,seat).pos;
            var item=new Bomb();
            item.landInTrial(game.hero(seat),cell);
            int actor=item.fuse.id();
            Dungeon.level.heaps.get(cell).burn();
            assertEquals(game.hero(seat).id(),item.throwerId());
            assertNull(item.damageOwner());
            assertNull(Actor.findById(actor));
            game.checkpoint();
        }
    }

    @Test public void realThrowAndChainSurviveReloadExactlyOnce() {
        for(int seat=0;seat<2;seat++) {
            Bundle checkpoint;
            int actor,cell;
            long id;
            float remaining;
            try(var game=CavesInteriorTest.open(572)) {
                Bomb item=arm(game,seat);
                cell=game.hero(seat).pos+2;
                id=game.ownership.identity(item);
                assertTrue(step(game,THROW,cell,item));
                assertSame(item,at(cell));
                actor=item.fuse.id();
                remaining=item.fuse.cooldown();
                Dungeon.level.drop(new Bomb(),cell+1);
                checkpoint=game.checkpoint();
                assertEquals(31,checkpoint.getInt("schema"));
            }
            try(var game=CoopSession.restore(checkpoint)) {
                Bomb first=at(cell),other=at(cell+1);
                assertSame(first.fuse,Actor.findById(actor));
                assertEquals(remaining,first.fuse.cooldown(),0f);
                assertEquals(id,game.ownership.identity(first));
                assertEquals(game.player(seat),game.ownership.owner(first));
                var rat=Actor.findChar(cell+1);
                int before=rat.HP;
                for(int n=0;n<12 && first.fuse!=null;n++) SewerSpecialActorTest.waitOne(game);
                assertTrue(rat.HP<before);
                assertNull(Actor.findById(actor));
                assertSame(game.hero(seat),other.damageOwner());
                assertEquals(id,other.parentExplosion());
                assertEquals(id,other.rootExplosion());
                checkpoint=game.checkpoint();
            }
            try(var game=CoopSession.restore(checkpoint)) {
                assertNull(Actor.findById(actor));
                assertNull(Dungeon.level.heaps.get(cell));
                assertNull(Dungeon.level.heaps.get(cell+1));
                SewerSpecialActorTest.waitOne(game);
            }
        }
    }

    @Test public void dormantClockResumesOnOriginalFloorOnly() {
        for(int seat=0;seat<2;seat++) {
            Bundle checkpoint;
            int actor,cell;
            try(var game=CavesInteriorTest.open(572)) {
                game.beginFuseTrial();
                SewerSpecialActorTest.atGate(game,Dungeon.level.exit());
                cell=game.hero(seat).pos;
                var bomb=new Bomb();
                bomb.landInTrial(game.hero(seat),cell);
                actor=bomb.fuse.id();
                CoopFloorsTest.cross(game);
                assertNull(Actor.findById(actor));
                checkpoint=game.checkpoint();
            }
            try(var game=CoopSession.restore(checkpoint)) {
                assertNull(Actor.findById(actor));
                SewerBeeTest.cross(game,Dungeon.level.entrance());
                var item=at(cell);
                assertSame(item.fuse,Actor.findById(actor));
                assertEquals(2f,item.fuse.cooldown(),0f);
                assertEquals(game.hero(seat).id(),item.throwerId());
                game.checkpoint();
            }
        }
    }

    @Test public void frostPickupAndDirectSnuffRemoveOnlyOneClock() {
        for(int seat=0;seat<2;seat++) for(int mode=0;mode<3;mode++) {
            Bundle checkpoint;
            int actor,cell;
            try(var game=CavesInteriorTest.open(572)) {
                game.beginFuseTrial();
                SewerBeeTest.offer(game,seat);
                cell=game.hero(seat).pos;
                var item=new Bomb();
                item.landInTrial(game.hero(seat),cell);
                actor=item.fuse.id();
                if (mode==0) assertTrue(step(game,PICK_UP,cell,item));
                if (mode==1) Dungeon.level.heaps.get(cell).freeze();
                if (mode==2) item.fuse.snuff();
                assertNull(item.fuse);
                assertNull(Actor.findById(actor));
                assertEquals(0,item.throwerId());
                checkpoint=game.checkpoint();
            }
            try(var game=CoopSession.restore(checkpoint)) {
                assertNull(Actor.findById(actor));
                Bomb item=mode==0 ? game.hero(seat).belongings.getItem(Bomb.class) : at(cell);
                assertNull(item.fuse);
                assertEquals(game.player(seat),game.ownership.owner(item));
            }
        }
    }

    @Test public void rejectDetachedClocksBadLedgersAndWrongSchedules() {
        for(String key:new String[]{"actor","item","caster","owner","depth","branch","time","schedule","path"}) {
            Bundle state;
            try(var game=CavesInteriorTest.open(572)) {
                game.beginFuseTrial();
                int cell=game.hero(0).pos;
                var bomb=new Bomb();
                bomb.landInTrial(game.hero(0),cell);
                state=game.checkpoint();
                Bundle binding=state.getBundle("items").getBundle("f"+cell+"_0").getBundle("armed");
                assertFalse(binding.isNull());
                if (key.equals("schedule")) state.getBundle("schedule").getBundle("a"+bomb.fuse.id()).put("time",99f);
                else binding.put(key,-5);
            }
            assertThrows(key,IllegalArgumentException.class,()->{
                try(var invalid=CoopSession.restore(state)) { fail("Accepted "+key); }
            });
        }
        try(var game=CavesInteriorTest.open(572)) {
            game.beginFuseTrial();
            int cell=game.hero(0).pos;
            var bomb=new Bomb();
            bomb.landInTrial(game.hero(0),cell);
            var fuse=bomb.fuse;
            bomb.fuse=null;
            assertThrows(IllegalStateException.class,game::checkpoint);
            bomb.fuse=fuse;
            Actor.remove(fuse);
            assertThrows(IllegalStateException.class,game::checkpoint);
        }
    }

    @Test public void alarmCounterSurvivesFirstTriggerWithoutDetonating() {
        Bundle state;
        int id,cell;
        try(var game=CavesInteriorTest.open(572)) {
            game.beginFuseTrial();
            cell=CoopMageTest.encounter(game,1).pos-1;
            var item=new Noisemaker();
            item.landInTrial(game.hero(1),cell);
            id=item.fuse.id();
            for(int n=0;n<7;n++) SewerSpecialActorTest.waitOne(game);
            assertFalse(item.fuse.freeze());
            state=game.checkpoint();
        }
        try(var game=CoopSession.restore(state)) {
            assertSame(Actor.findById(id),at(cell).fuse);
            assertTrue(at(cell).fuse instanceof Noisemaker.NoisemakerFuse);
            assertFalse(at(cell).fuse.freeze());
            SewerSpecialActorTest.waitOne(game);
            game.checkpoint();
        }
    }

    @Test public void mineAndMainFloorNeverRunEachOthersFuse() {
        Bundle state;
        int id,cell;
        try(var game=CavesInteriorTest.open(570)) {
            MiningBranchTest.prepareEntrance(game,570);
            game.beginFuseTrial();
            cell=game.hero(1).pos;
            var item=new Bomb();
            item.landInTrial(game.hero(1),cell);
            id=item.fuse.id();
            CoopFloorsTest.cross(game);
            assertEquals(1,Dungeon.branch);
            assertNull(Actor.findById(id));
            state=game.checkpoint();
        }
        try(var game=CoopSession.restore(state)) {
            assertNull(Actor.findById(id));
            MiningBranchTest.atBranchGate(game,Dungeon.level.entrance());
            CoopFloorsTest.cross(game);
            assertEquals(0,Dungeon.branch);
            assertSame(Actor.findById(id),at(cell).fuse);
            assertEquals(game.hero(1).id(),at(cell).throwerId());
            game.checkpoint();
        }
    }

    static StagedInput stage(CoopSession game,int seat,String feature) {
        game.beginFuseTrial();
        if (feature.contains("away") || feature.contains("return")) {
            SewerBeeTest.offer(game,seat);
            SewerSpecialActorTest.atGate(game,Dungeon.level.exit());
            new Bomb().landInTrial(game.hero(seat),game.hero(seat).pos);
            if (feature.contains("return")) {
                CoopFloorsTest.cross(game);
                SewerBeeTest.offer(game,seat);
                SewerSpecialActorTest.atGate(game,Dungeon.level.entrance());
            }
            return new StagedInput(game,"TRAVEL",game.stairs.stair());
        }
        Bomb bomb=arm(game,seat);
        var owner=game.hero(seat);
        if (feature.contains("ignite")) return new StagedInput(game,"THROW",owner.pos+2);
        assertSame(bomb,bomb.detach(owner.belongings.backpack));
        if (feature.contains("pickup")) {
            bomb.landInTrial(owner,owner.pos);
            return new StagedInput(game,"PICK_UP",owner.pos);
        }
        bomb.landInTrial(owner,owner.pos+2);
        if (feature.contains("blast")) {
            Dungeon.level.drop(new Bomb(),owner.pos+3);
            bomb.fuse.timeToNow();
        }
        return new StagedInput(game,"WAIT",0);
    }

    private static Bomb live() {
        Bomb found=null;
        for (var heap:Dungeon.level.heaps.valueList()) for(var item:heap.items)
            if (item instanceof Bomb && ((Bomb)item).fuse!=null) {
                assertNull(found);
                found=(Bomb)item;
            }
        return found;
    }

    static boolean published(CoopSession game,int seat,String feature) {
        var hero=game.hero(seat);
        var held=hero.belongings.getItem(Bomb.class);
        var bomb=live();
        if (feature.contains("away")) return Dungeon.depth==2 && bomb==null;
        if (feature.contains("pickup")) return bomb==null && held!=null && held.fuse==null
                && game.ownership.owner(held)==game.player(seat);
        if (feature.contains("blast")) {
            var rat=Actor.findChar(hero.pos+3);
            return rat!=null && rat.HP<rat.HT && bomb==null && Dungeon.level.heaps.get(hero.pos+2)==null
                    && Dungeon.level.heaps.get(hero.pos+3)==null;
        }
        return Dungeon.depth==1 && held==null && bomb!=null && bomb.boundFuse()
                && bomb.throwerId()==hero.id() && game.ownership.owner(bomb)==game.player(seat);
    }

    static String signature(CoopSession game,int seat) {
        var hero=game.hero(seat);
        var item=live();
        if (item==null) item=hero.belongings.getItem(Bomb.class);
        var rat=Actor.findChar(hero.pos+3);
        return Dungeon.depth+"/"+game.turn()+"/"+hero.id()+"/"+hero.HP+"/"+(rat==null?0:rat.HP)+"/"+
                (item==null ? "-" : game.ownership.identity(item)+"/"+item.quantity()+"/"+
                (item.fuse==null ? "-" : item.fuse.id()+"/"+item.fuse.cooldown()+"/"+item.throwerId()));
    }
}
