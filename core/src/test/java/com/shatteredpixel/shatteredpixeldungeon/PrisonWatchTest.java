package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Barrier;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Skeleton;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Swarm;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.BeaconOfReturning;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.ReclaimTrap;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.AlarmTrap;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Bundle;
import org.junit.Test;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Statue;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Burning;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Flow;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Thorns;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.WarHammer;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Blazing;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

public class PrisonWatchTest extends HeadlessDungeon {
    @Test public void beaconIsPersonalAndCannotPushOrCrossFloors() throws Exception {
        for(int seat=0;seat<2;seat++) {
            Bundle data;
            int dest;
            try(var g=SkeletonInsertTest.room()) {
                CoopMageTest.encounter(g,seat);
                g.beginElementalTrial();
                var h=g.hero(seat);
                var spell=new BeaconOfReturning();
                MultiAlchemyTest.pick(g,seat,spell);
                dest=h.pos;
                assertFalse(step(g,RETURN_BEACON,0,spell));
                assertTrue(step(g,MARK_BEACON,0,spell));
                assertEquals(1,spell.quantity());
                assertNull(g.hero(1-seat).buff(BeaconOfReturning.BeaconTracker.class));
                assertTrue(ProjectionChecks.decodedSeat(g,seat).source.rows.containsValue("here"));
                SewerBeeTest.offer(g,seat);
                assertTrue(step(g,MOVE,dest-1,null));
                data=g.checkpoint();
            }
            try(var g=CoopSession.restore(data)) {
                var h=g.hero(seat);
                var spell=h.belongings.getItem(BeaconOfReturning.class);
                var mark=h.buff(BeaconOfReturning.BeaconTracker.class);
                assertEquals(dest,mark.returnPos);
                SewerBeeTest.offer(g,seat);
                mark.returnBranch++;
                assertFalse(step(g,RETURN_BEACON,0,spell));
                mark.returnBranch--;
                int peer=g.hero(1-seat).pos;
                g.hero(1-seat).pos=dest;
                assertFalse(step(g,RETURN_BEACON,0,spell));
                g.hero(1-seat).pos=peer;
                assertTrue(step(g,RETURN_BEACON,0,spell));
                assertEquals(dest,h.pos);
                assertNull(h.buff(BeaconOfReturning.BeaconTracker.class));
                assertNull(h.belongings.getItem(BeaconOfReturning.class));
                g.checkpoint();
            }
        }
    }

    @Test public void alarmDisarmsOnceAndConsumesAtRelease() throws Exception {
        for(int seat=0;seat<2;seat++) {
            Bundle data;
            try(var g=SkeletonInsertTest.room()) {
                CoopMageTest.encounter(g,seat);
                g.beginElementalTrial();
                var h=g.hero(seat);
                var spell=new ReclaimTrap();
                MultiAlchemyTest.pick(g,seat,spell);
                int trap=h.pos+1;
                assertFalse(step(g,RECLAIM,trap,spell));
                Dungeon.level.setTrap(new AlarmTrap().reveal(),trap);
                Level.set(trap,Terrain.TRAP);
                g.observe(seat);
                assertTrue(step(g,RECLAIM,trap,spell));
                assertFalse(Dungeon.level.traps.get(trap).active);
                assertEquals(1,spell.quantity());
                assertNull(g.hero(1-seat).buff(ReclaimTrap.ReclaimedTrap.class));
                data=g.checkpoint();
            }
            try(var g=CoopSession.restore(data)) {
                var h=g.hero(seat);
                var spell=h.belongings.getItem(ReclaimTrap.class);
                assertNotNull(h.buff(ReclaimTrap.ReclaimedTrap.class));
                SewerBeeTest.offer(g,seat);
                assertTrue(step(g,RECLAIM,h.pos+2,spell));
                assertNull(h.buff(ReclaimTrap.ReclaimedTrap.class));
                assertNull(h.belongings.getItem(ReclaimTrap.class));
                g.checkpoint();
            }
        }
    }

    @Test public void blastChecksBothVictimsDiagonalRangeAndShieldAfterRestore() {
        for(int seat=0;seat<2;seat++) for(int mode=0;mode<4;mode++) {
            Bundle data;
            int pos;
            try(var g=SkeletonInsertTest.room()) {
                CoopMageTest.encounter(g,seat);
                var skeleton=new Skeleton();
                pos=skeleton.pos=g.hero(seat).pos+1;
                GameScene.add(skeleton,100);
                var peer=g.hero(1-seat);
                if(mode==1) peer.pos--;
                if(mode==2) Buff.affect(peer,Barrier.class).setShield(30);
                if(mode==3) peer.HP=1;
                data=g.checkpoint();
            }
            try(var g=CoopSession.restore(data)) {
                var h=g.hero(seat);
                var peer=g.hero(1-seat);
                if(mode==3) assertTrue(peer.belongings.armor().doUnequip(peer,true,false));
                int a=h.HP, b=peer.HP;
                System.out.printf("blast seat=%d mode=%d peer=%d shield=%d%n",seat,mode,b,peer.shielding());
                ((Skeleton)Actor.findChar(pos)).die(h);
                System.out.printf("post own=%d peer=%d shield=%d%n",h.HP,peer.HP,peer.shielding());
                assertTrue(h.HP<a);
                if(mode==0) assertTrue(peer.HP<b);
                if(mode==1 || mode==2) assertEquals(b,peer.HP);
                if(mode==2) assertTrue(peer.shielding()<30);
                if(mode==3) assertFalse(peer.isAlive());
            }
        }
    }

    @Test public void swarmCanOnlySplitIntoAnUnoccupiedCardinalCell() {
        for(int seat=0;seat<2;seat++) {
            Bundle data;
            int cell;
            try(var g=SkeletonInsertTest.room()) {
                CoopMageTest.encounter(g,seat);
                var swarm=new Swarm();
                swarm.pos=g.hero(seat).pos+1;
                cell=swarm.pos+1;
                GameScene.add(swarm,100);
                int hp=swarm.HP;
                for(int offset:new int[]{1,Dungeon.level.width(),-Dungeon.level.width()})
                    Level.set(swarm.pos+offset,Terrain.WALL);
                swarm.defenseProc(g.hero(seat),2);
                assertEquals(hp,swarm.HP);
                Level.set(cell,Terrain.EMPTY);
                swarm.defenseProc(g.hero(seat),2);
                var copy=(Swarm)Actor.findChar(cell);
                assertEquals((hp-2)/2,copy.HP);
                assertEquals(hp,swarm.HP+copy.HP);
                data=g.checkpoint();
            }
            try(var g=CoopSession.restore(data)) {
                assertTrue(Actor.findChar(cell) instanceof Swarm);
                g.validateActorGraph();
            }
        }
    }

    @Test public void rollbackReplacesHistoryButRejectsDuplicatesWithinOneImage() {
        var seen=new TrinityDiscoveries();
        seen.record(Flow.class);
        var history=new Bundle();
        seen.save(history,"mine");
        seen.record(Thorns.class);
        seen.restore(history,"mine");
        assertTrue(seen.knows(TrinityDiscoveries.Choice.FLOW));
        assertFalse(seen.knows(TrinityDiscoveries.Choice.THORNS));
        for(var invalid:new String[][]{{Thorns.class.getName(),Thorns.class.getName()},{"invalid"}}) {
            history.put("mine",invalid);
            try {
                seen.restore(history,"mine");
                fail("Invalid discovery list");
            } catch(IllegalArgumentException expected) {
                assertEquals("Invalid discovered type",expected.getMessage());
            }
            assertTrue(seen.knows(TrinityDiscoveries.Choice.FLOW));
            assertFalse(seen.knows(TrinityDiscoveries.Choice.THORNS));
        }
    }

    @Test public void nativeStatueUsesItsHammerAndRestoresTheActualVictimsFire() {
        for(int seat=0;seat<2;seat++) {
            Bundle data;
            int id;
            long gear;
            try(var g=SkeletonInsertTest.room()) {
                CoopMageTest.encounter(g,seat);
                var statue=new Statue();
                var source=new Bundle();
                statue.storeInBundle(source);
                var hammer=new WarHammer();
                assertFalse(CoopSession.statueWeapon(hammer));
                hammer.enchant(new Blazing());
                source.put("weapon",hammer);
                statue.restoreFromBundle(source);
                statue.pos=g.hero(seat).pos+1;
                assertTrue(CoopSession.basicMob(statue));
                GameScene.add(statue,100);
                id=statue.id();
                gear=g.ownership.identity(statue.weapon());
                var h=g.hero(seat);
                assertTrue(statue.attackSkill(h)>0);
                assertTrue(statue.attackDelay()>0);
                for(int i=0;i<80 && h.buff(Burning.class)==null;i++) statue.attackProc(h,statue.damageRoll());
                assertNotNull(h.buff(Burning.class));
                assertNull(g.hero(1-seat).buff(Burning.class));
                data=g.checkpoint();
            }
            try(var g=CoopSession.restore(data)) {
                var statue=(Statue)Actor.findById(id);
                assertEquals(gear,g.ownership.identity(statue.weapon()));
                assertTrue(statue.weapon().enchantment instanceof Blazing);
                assertNotNull(g.hero(seat).buff(Burning.class));
                assertNull(g.hero(1-seat).buff(Burning.class));
                g.validateActorGraph();
            }
        }
    }
}
