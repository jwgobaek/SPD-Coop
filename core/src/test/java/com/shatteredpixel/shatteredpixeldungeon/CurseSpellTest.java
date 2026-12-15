package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.quest.MetalShard;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfRemoveCurse;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.CurseInfusion;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Shortsword;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfMight;
import org.junit.Test;

import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.MultiAlchemyTest.pick;
import static org.junit.Assert.*;

public class CurseSpellTest extends HeadlessDungeon {
    static boolean brew(CoopSession g,int seat,int cell,Item page) {
        var shard=g.hero(seat).belongings.getItem(MetalShard.class);
        return g.act(g.player(seat),g.turn(),BREW_CURSE,cell,shard,new Item[]{shard,page});
    }

    static StagedInput stage(CoopSession g,int seat,String feature) {
        int cell=KeyAlchemyTest.station(g,seat,feature.contains("kit"));
        var h=g.hero(seat);
        pick(g,seat,new Shortsword().identify());
        pick(g,seat,new MetalShard());
        pick(g,seat,new ScrollOfRemoveCurse().identify());
        if (!feature.contains("cast")) return new StagedInput(g,"BREW_CURSE",cell);
        assertTrue(brew(g,seat,cell,h.belongings.getItem(ScrollOfRemoveCurse.class)));
        SewerBeeTest.offer(g,seat);
        return new StagedInput(g,"CURSE_INFUSE",RoseCompanionTest.index(h,h.belongings.getItem(Shortsword.class)));
    }

    static boolean published(CoopSession g,int seat,String feature) {
        var h=g.hero(seat);
        var spell=h.belongings.getItem(CurseInfusion.class);
        boolean cast=feature.contains("cast");
        var weapon=h.belongings.getItem(Shortsword.class);
        return spell!=null && spell.quantity()==(cast?3:4) && g.ownership.owner(spell)==g.player(seat)
                && h.belongings.getItem(MetalShard.class)==null && h.belongings.getItem(ScrollOfRemoveCurse.class)==null
                && Dungeon.energy==(feature.contains("kit")?2:0)
                && (!cast || weapon.cursed && weapon.curseInfusionBonus && weapon.hasCurseEnchant());
    }

    static String signature(CoopSession g,int seat) {
        var h=g.hero(seat);
        var spell=h.belongings.getItem(CurseInfusion.class);
        var weapon=h.belongings.getItem(Shortsword.class);
        return g.turn()+"/"+Dungeon.energy+"/"+g.ownership.identity(spell)+"/"+spell.quantity()+"/"+
                g.ownership.identity(weapon)+"/"+weapon.cursed+"/"+weapon.level()+"/"+
                (weapon.enchantment==null?"-":weapon.enchantment.getClass().getSimpleName());
    }

    @Test public void shardAndKnownPageUsePersonalEnergyFirst() throws Exception {
        for(int seat=0;seat<2;seat++) for(String mode:new String[]{"curse","cursekit"}) {
            Bundle saved;
            String state;
            try(var g=SkeletonInsertTest.room()) {
                var input=stage(g,seat,mode);
                var h=g.hero(seat);
                var page=h.belongings.getItem(ScrollOfRemoveCurse.class);
                var v=ProjectionChecks.decodedSeat(g,seat);
                assertTrue(v.source.rows.keySet().stream().anyMatch(k->k.startsWith("cursepage")));
                assertFalse(ProjectionChecks.decodedSeat(g,1-seat).source.rows.keySet().stream().anyMatch(k->k.startsWith("cursepage")));
                long[] rng=Random.worldState();
                long turn=g.turn(); int energy=Dungeon.energy;
                Dungeon.energy=0;
                assertFalse(brew(g,seat,input.cell,page));
                Dungeon.energy=energy;
                assertFalse(brew(g,seat,input.cell,g.hero(1-seat).belongings.weapon));
                assertEquals(turn,g.turn());
                assertEquals(1,page.quantity());
                assertArrayEquals(rng,Random.worldState());
                assertTrue(brew(g,seat,input.cell,page));
                if (mode.contains("kit")) assertEquals(0,CoopAlchemy.portable(g,h).availableEnergy());
                assertTrue(published(g,seat,mode));
                state=signature(g,seat);
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                assertTrue(published(g,seat,mode));
                assertEquals(state,signature(g,seat));
            }
        }
    }

    @Test public void wornMightRecalculatesOnlyTheReadersHealth() throws Exception {
        for(int seat=0;seat<2;seat++) try(var g=SkeletonInsertTest.room()) {
            stage(g,seat,"cursecast");
            var h=g.hero(seat);
            var peer=g.hero(1-seat);
            var ring=new RingOfMight();
            pick(g,seat,ring.upgrade(3).identify());
            assertTrue(step(g,EQUIP,0,ring));
            SewerBeeTest.offer(g,seat);
            int own=h.HT, other=peer.HT;
            var spell=h.belongings.getItem(CurseInfusion.class);
            assertTrue(step(g,CURSE_INFUSE,RoseCompanionTest.index(h,ring),spell));
            assertTrue(ring.cursed);
            assertTrue(h.HT<own);
            assertTrue(h.HP<=h.HT);
            assertEquals(other,peer.HT);
            assertEquals(3,spell.quantity());
            g.checkpoint();
        }
    }

    @Test public void firstCurseRetainsExistingCurseThenReplacesItOnRepeat() throws Exception {
        for(int seat=0;seat<2;seat++) {
            Bundle saved;
            String state;
            try(var g=SkeletonInsertTest.room()) {
                var input=stage(g,seat,"cursecast");
                var h=g.hero(seat);
                var spell=h.belongings.getItem(CurseInfusion.class);
                var w=h.belongings.getItem(Shortsword.class);
                var v=ProjectionChecks.decodedSeat(g,seat);
                assertTrue(v.belongings.stream().anyMatch(i->v.scrollTarget(i,"CURSE_INFUSE")==input.cell));
                var immune=Buff.affect(h,MagicImmune.class,5);
                long[] rng=Random.worldState();
                assertFalse(step(g,CURSE_INFUSE,input.cell,spell));
                immune.detach();
                assertFalse(step(g,CURSE_INFUSE,-1,spell));
                assertFalse(step(g,CURSE_INFUSE,RoseCompanionTest.index(h,h.belongings.weapon),spell));
                assertArrayEquals(rng,Random.worldState());
                assertEquals(4,spell.quantity());
                var old=Weapon.Enchantment.randomCurse();
                w.enchant(old);
                float at=Actor.now()+h.cooldown();
                int level=w.level();
                assertTrue(step(g,CURSE_INFUSE,input.cell,spell));
                assertEquals(at+1,Actor.now()+h.cooldown(),0.001f);
                assertTrue(w.level()>level);
                assertTrue(published(g,seat,"cursecast"));
                assertSame(old,w.enchantment);
                assertFalse(g.hero(1-seat).belongings.weapon.cursed);
                state=signature(g,seat);
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)) {
                assertEquals(state,signature(g,seat));
                SewerBeeTest.offer(g,seat);
                var h=g.hero(seat);
                var w=h.belongings.getItem(Shortsword.class);
                var old=w.enchantment.getClass();
                var spell=h.belongings.getItem(CurseInfusion.class);
                assertTrue(step(g,CURSE_INFUSE,RoseCompanionTest.index(h,w),spell));
                assertNotEquals(old,w.enchantment.getClass());
                assertEquals(2,spell.quantity());
            }
        }
    }
}
