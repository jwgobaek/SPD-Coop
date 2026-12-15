package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.items.*;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.*;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.*;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTransmutation;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.watabou.utils.Bundle;
import java.util.Arrays;
import org.junit.Test;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.MultiAlchemyTest.pick;
import static org.junit.Assert.*;

public class ArtifactExchangeTest extends HeadlessDungeon {
    private static ScrollOfTransmutation pages(CoopSession game,int seat,boolean known) {
        var page=new ScrollOfTransmutation();
        if(known) page.identify();
        pick(game,seat,page.quantity(2));
        return page;
    }

    static StagedInput stage(CoopSession g,int seat,String stage) {
        CoopMageTest.encounter(g,seat);
        SkeletonInsertTest.equip(g,seat,6);
        Generator.removeArtifact(SkeletonKey.class);
        if(stage.contains("spent")) Arrays.fill(Generator.Category.ARTIFACT.probs,0);
        var page=pages(g,seat,false);
        if (!stage.contains("target")) return new StagedInput(g,"READ_SCROLL",0);
        assertTrue(step(g,READ_SCROLL,0,page));
        return new StagedInput(g,"SCROLL_TARGET",0);
    }

    static boolean published(CoopSession g,int seat,String stage) {
        var h=g.hero(seat);
        if (g.reading(seat)!=null || h.buff(SkeletonKey.keyRecharge.class)!=null) return false;
        Item out=stage.contains("spent")?h.belongings.getItem(Ring.class):h.belongings.artifact;
        return out!=null && g.ownership.owner(out)==g.player(seat)
                && (stage.contains("spent") ? h.belongings.artifact==null && !out.isEquipped(h)
                : out instanceof Artifact && !(out instanceof SkeletonKey) && out.isEquipped(h));
    }

    @Test public void wornAndSharedSlotsReplaceOnlyTheReaderAndNeverAutoEquipFallback() throws Exception {
        for(int seat=0;seat<2;seat++) for(int mode=0;mode<3;mode++) for(boolean fallback:new boolean[]{true,false}) {
            Bundle saved;
            long id;
            Class<?> result;
            try(var g=SkeletonInsertTest.room()) {
                CoopMageTest.encounter(g,seat);
                var h=g.hero(seat);
                if (mode==1) {
                    var chains=new EtherealChains();
                    pick(g,seat,chains);
                    Generator.removeArtifact(EtherealChains.class);
                    assertTrue(step(g,EQUIP,0,chains));
                }
                var key=SkeletonInsertTest.equip(g,seat,10);
                Generator.removeArtifact(SkeletonKey.class);
                if(mode==2) {
                    for(Ring r:new Ring[]{new RingOfHaste(),new RingOfEnergy()}) {
                        pick(g,seat,r.identify());
                        assertTrue(step(g,EQUIP,0,r));
                    }
                }
                var misc=h.belongings.misc;
                var artifact=h.belongings.artifact;
                var ring=h.belongings.ring;
                assertSame(key,mode==1?misc:artifact);
                var page=pages(g,seat,mode!=1);
                key.cursed=true;
                if (fallback) Arrays.fill(Generator.Category.ARTIFACT.probs,0);
                id=g.ownership.identity(key);
                var old=h.buff(SkeletonKey.keyRecharge.class);
                assertTrue(step(g,READ_SCROLL,0,page));
                float[] before=Generator.Category.ARTIFACT.probs.clone();
                assertTrue(g.reading(seat).accepts(g,h,key));
                assertFalse(step(g,SCROLL_TARGET,0,g.hero(1-seat).belongings.weapon));
                var view=ProjectionChecks.decodedSeat(g,seat);
                assertTrue(view.belongings.stream().anyMatch(i->i.sprite==key.image()
                        && view.source.rows.containsKey("scrollgear"+i.id)));
                assertArrayEquals(before,Generator.Category.ARTIFACT.probs,0f);
                assertTrue(step(g,SCROLL_TARGET,0,key));
                assertFalse(com.shatteredpixel.shatteredpixeldungeon.actors.Actor.all().contains(old));
                assertNull(h.buff(SkeletonKey.keyRecharge.class));
                assertSame(ring,h.belongings.ring);
                if(mode==1) assertSame(artifact,h.belongings.artifact);
                else assertSame(misc,h.belongings.misc);
                Item out=mode==1?h.belongings.misc:h.belongings.artifact;
                if(fallback) {
                    assertNull(out);
                    for(Item it:h.belongings.backpack.items) if(g.ownership.identity(it)==id) out=it;
                    assertTrue(out instanceof Ring);
                    assertEquals(2,out.trueLevel());
                    assertFalse(out.isEquipped(h));
                } else {
                    assertTrue(out instanceof Artifact);
                    assertEquals(10,out.visiblyUpgraded());
                }
                result=out.getClass();
                assertTrue(out.cursed && out.cursedKnown);
                assertEquals(1,page.quantity());
                assertEquals(id,g.ownership.identity(out));
                assertEquals(g.player(seat),g.ownership.owner(out));
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                var h=g.hero(seat);
                int found=0;
                for(Item item:h.belongings) if(g.ownership.identity(item)==id) {
                    assertEquals(result,item.getClass());
                    assertEquals(!fallback,item.isEquipped(h));
                    assertTrue(item.cursed);
                    found++;
                }
                assertEquals(1,found);
                assertTrue(step(g,WAIT,0,null));
            }
        }
    }

    @Test public void fullBagFallbackDropsOnceBesideExistingLoot() throws Exception {
        for(int seat=0;seat<2;seat++) {
            long id;
            Bundle saved;
            try(var g=SkeletonInsertTest.room()) {
                stage(g,seat,"readingmorphspent");
                var h=g.hero(seat);
                var key=h.belongings.artifact;
                var page=h.belongings.getItem(ScrollOfTransmutation.class);
                id=g.ownership.identity(key);
                while(new Ankh().collect(h.belongings.backpack)) {}
                Dungeon.level.drop(new Ankh(),h.pos);
                assertTrue(step(g,READ_SCROLL,0,page));
                assertTrue(step(g,SCROLL_TARGET,0,key));
                assertNull(h.belongings.artifact);
                assertNull(h.belongings.ring);
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                var items=Dungeon.level.heaps.get(g.hero(seat).pos).items;
                assertEquals(2,items.size());
                var result=items.stream().filter(i->i instanceof Ring).findFirst().orElseThrow();
                assertEquals(id,g.ownership.identity(result));
                assertFalse(g.ownership.allowed(result,g.player(1-seat)));
            }
        }
    }

    @Test public void bagArtifactKeepsUnknownStateAndNoPassive() throws Exception {
        for(int seat=0;seat<2;seat++) try(var g=SkeletonInsertTest.room()) {
            CoopMageTest.encounter(g,seat);
            var h=g.hero(seat);
            var key=new SkeletonKey();
            key.upgrade(4);
            pick(g,seat,key);
            var page=pages(g,seat,true);
            assertTrue(step(g,READ_SCROLL,0,page));
            assertFalse(CoopTransmutation.artifactTarget(h,new HolyTome()));
            assertFalse(CoopTransmutation.artifactTarget(h,new CloakOfShadows()));
            assertTrue(step(g,SCROLL_TARGET,0,key));
            var out=h.belongings.getItem(Artifact.class);
            assertNotNull(out);
            assertFalse(out.levelKnown);
            assertFalse(out.isEquipped(h));
            assertTrue(h.buffs(Artifact.ArtifactBuff.class).isEmpty());
            g.checkpoint();
        }
    }
    @Test public void nativeDeckProducesEachWornResultWithItsOwnPersistentState() throws Exception {
        for(int seat=0;seat<2;seat++) {
            var covered=new java.util.HashSet<Class<?>>();
            for(int seed=570;seed<680 && covered.size()<11;seed++) {
                Bundle saved;
                Class<?> type;
                String before;
                CoopSession room;
                try { room=CoopSession.open(seed,11,com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass.WARRIOR); }
                catch (CoopFloors.UnsupportedDestination e) { continue; } // Only unopened, unsupported statue floors.
                try(var g=room) {
                    g.join(22,com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass.WARRIOR);
                    CoopMageTest.encounter(g,seat);
                    var h=g.hero(seat);
                    Artifact source=seed%2==0 ? new SkeletonKey() : new EtherealChains();
                    source.transferUpgrade(7);
                    pick(g,seat,source);
                    Generator.removeArtifact(source.getClass());
                    assertTrue(step(g,EQUIP,0,source));
                    var page=pages(g,seat,true);
                    assertTrue(step(g,READ_SCROLL,0,page));
                    assertTrue(step(g,SCROLL_TARGET,0,source));
                    var out=h.belongings.artifact;
                    type=out.getClass();
                    int index=Arrays.asList(Generator.Category.ARTIFACT.classes).indexOf(type);
                    assertEquals(0,Generator.Category.ARTIFACT.probs[index],0f);
                    assertEquals(1,h.buffs(Artifact.ArtifactBuff.class).size());
                    before=artifactState(g,seat);
                    saved=g.checkpoint();
                }
                try(var g=CoopSession.restore(saved)) {
                    assertEquals(type,g.hero(seat).belongings.artifact.getClass());
                    assertEquals(before,artifactState(g,seat));
                    assertTrue(step(g,WAIT,0,null));
                    SewerBeeTest.offer(g,seat);
                    var h=g.hero(seat);
                    var result=h.belongings.artifact;
                    assertTrue(step(g,UNEQUIP,0,result));
                    assertTrue(h.buffs(Artifact.ArtifactBuff.class).isEmpty());
                    assertTrue(h.belongings.backpack.contains(result));
                    covered.add(type);
                }
            }
            assertEquals(covered.toString(),11,covered.size());
        }
    }

    private static String artifactState(CoopSession g,int seat) {
        var h=g.hero(seat);
        var out=h.belongings.artifact;
        Bundle state=new Bundle();
        out.storeInBundle(state);
        assertEquals(g.player(seat),g.ownership.owner(out));
        assertEquals(1,h.buffs(Artifact.ArtifactBuff.class).size());
        return g.ownership.identity(out)+"/"+out.trueLevel()+"/"+state.getInt("exp")+"/"+state.getInt("charge")
                +"/"+state.getFloat("partialcharge")+"/"+h.buffs(Artifact.ArtifactBuff.class).iterator().next().id();
    }

    @Test public void idleRoseReturnsBothOwnedPiecesInTheTransaction() throws Exception {
        for(int seat=0;seat<2;seat++) {
            Bundle saved;
            long swordId,armorId;
            try(var g=SkeletonInsertTest.room()) {
                CoopMageTest.encounter(g,seat);
                RoseCompanionTest.completeQuestFixture();
                var h=g.hero(seat);
                var rose=new DriedRose();
                var sword=new com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Dagger();
                var armor=new com.shatteredpixel.shatteredpixeldungeon.items.armor.ClothArmor();
                for (Item unit:new Item[]{rose,sword,armor}) pick(g,seat,unit.identify());
                swordId=g.ownership.identity(sword);
                armorId=g.ownership.identity(armor);
                assertTrue(rose.changeOutfit(h,true,sword));
                assertTrue(rose.changeOutfit(h,false,armor));
                var page=pages(g,seat,true);
                assertTrue(step(g,READ_SCROLL,0,page));
                assertTrue(step(g,SCROLL_TARGET,0,rose));
                assertEquals(1,page.quantity());
                assertNull(h.belongings.getItem(DriedRose.class));
                assertNull(rose.ghostArmor());
                assertNull(rose.ghostWeapon());
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                var gear=Dungeon.level.heaps.get(g.hero(seat).pos).items;
                assertEquals(2,gear.size());
                var ids=new java.util.HashSet<Long>();
                for(Item item:gear) {
                    assertEquals(g.player(seat),g.ownership.owner(item));
                    ids.add(g.ownership.identity(item));
                }
                assertTrue(ids.contains(swordId) && ids.contains(armorId));
                assertTrue(step(g,WAIT,0,null));
            }
        }
    }
}
