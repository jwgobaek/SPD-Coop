package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Ghost;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose.GhostHero;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Shortsword;
import com.watabou.utils.Bundle;
import org.junit.Test;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

public class RoseCompanionTest extends HeadlessDungeon {
    private static void completeQuestFixture() {
        Bundle world = new Bundle(), quest = new Bundle();
        quest.put("spawned", true);
        quest.put("given", true);
        quest.put("processed", true);
        quest.put("depth", 2);
        quest.put("type", 1);
        world.put("sadGhost", quest);
        Ghost.Quest.restoreFromBundle(world);
        assertTrue(Ghost.Quest.completed());
    }

    static int index(Hero hero, Item item) {
        int n = 0;
        for (Item candidate : hero.belongings) {
            if (candidate == item) return n + 1;
            n++;
        }
        throw new AssertionError("Missing gear");
    }

    static StagedInput stage(CoopSession game, int seat, String feature) {
        CoopMageTest.encounter(game,seat);
        completeQuestFixture();
        Hero hero = game.hero(seat);
        DriedRose rose = new DriedRose();
        MultiAlchemyTest.pick(game,seat,rose);
        assertTrue(CoopFloorsTest.step(game,EQUIP,0,rose));
        SewerBeeTest.offer(game,seat);
        if (feature.startsWith("rosesummon")) return new StagedInput(game,"ROSE_SUMMON",0);
        assertTrue(CoopFloorsTest.step(game,ROSE_SUMMON,0,rose));
        SewerBeeTest.offer(game,seat);
        if (feature.startsWith("rosedirect")) return new StagedInput(game,"ROSE_DIRECT",hero.pos-2);
        Shortsword sword = new Shortsword();
        sword.identify();
        MultiAlchemyTest.pick(game,seat,sword);
        return new StagedInput(game,"ROSE_WEAPON",index(hero,sword));
    }

    static boolean published(CoopSession game, int seat, String feature) {
        Hero owner = game.hero(seat);
        DriedRose rose = owner.belongings.getItem(DriedRose.class);
        GhostHero ghost = rose.activeGhost(owner);
        Bundle orders = new Bundle();
        if (ghost != null) ghost.storeInBundle(orders);
        return (!feature.startsWith("rosedirect") || orders.getInt("defend_pos") == owner.pos-2)
                && ghost != null && ghost.commander() == owner && ghost.attackSkill(null) == owner.lvl+9
                && (!feature.startsWith("roseoutfit") || ghost.weapon() == rose.outfit(true)
                    && ghost.weapon() instanceof Shortsword && game.ownership.owner(ghost.weapon())==game.player(seat));
    }

    static String signature(CoopSession game,int seat) {
        Hero hero = game.hero(seat);
        DriedRose rose = hero.belongings.getItem(DriedRose.class);
        GhostHero ghost = rose.activeGhost(hero);
        return game.turn()+"/"+game.ownership.identity(rose)+"/"+ghost.id()+"/"+ghost.HP+"/"+ghost.commander().id()
                +"/"+(rose.outfit(true)==null ? 0 : game.ownership.identity(rose.outfit(true)));
    }

    @Test public void heldGhostKeepsItsRoseAndFreeReleaseForEachCleric() {
        for (int seat=0; seat<2; seat++) {
            Bundle save;
            int id;
            try (CoopSession game = CoopSession.open(572,11,HeroClass.CLERIC)) {
                game.join(22,HeroClass.CLERIC);
                StagedInput input = stage(game,seat,"rosesummon");
                Hero owner = game.hero(seat);
                DriedRose rose = owner.belongings.getItem(DriedRose.class);
                assertTrue(CoopFloorsTest.step(game,ROSE_SUMMON,input.cell,rose));
                GhostHero ghost = rose.activeGhost(owner);
                id = ghost.id();
                PoweredWandSummonTest.empower(game,seat,ghost);
                var tome = owner.belongings.getItem(com.shatteredpixel.shatteredpixeldungeon.items.artifacts.HolyTome.class);
                SewerBeeTest.offer(game,seat);
                int before = tome.charges();
                assertTrue(CoopFloorsTest.step(game,STASIS,owner.pos,tome));
                assertEquals(before-2,tome.charges());
                assertNull(rose.activeGhost(owner));
                save = game.checkpoint();
            }
            try (CoopSession game = CoopSession.restore(save)) {
                Hero owner = game.hero(seat);
                var held = com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.Stasis.getStasisAlly(owner);
                assertEquals(id,held.id());
                var tome = owner.belongings.getItem(com.shatteredpixel.shatteredpixeldungeon.items.artifacts.HolyTome.class);
                SewerBeeTest.offer(game,seat);
                int charge = tome.charges();
                assertTrue(CoopFloorsTest.step(game,STASIS,owner.pos,tome));
                assertEquals(charge,tome.charges());
                assertSame(held,owner.belongings.getItem(DriedRose.class).activeGhost(owner));
            }
        }
    }

    @Test public void guestAndHostBindTheirOwnPhysicalRoseAndEquipmentAcrossRestore() {
        Bundle save;
        int[] ids = new int[2];
        long[] roses = new long[2], weapons = new long[2];
        try (CoopSession game = CoopSession.open(572,11,HeroClass.WARRIOR)) {
            game.join(22,HeroClass.WARRIOR);
            CoopMageTest.encounter(game,0);
            completeQuestFixture();
            for (int seat=0; seat<2; seat++) {
                Hero owner = game.hero(seat);
                owner.lvl = 1+seat*3;
                DriedRose rose = new DriedRose();
                MultiAlchemyTest.pick(game,seat,rose);
                assertTrue(CoopFloorsTest.step(game,EQUIP,0,rose));
                MultiAlchemyTest.pick(game,seat,new DriedRose.Petal());
                assertEquals(1,rose.level());
                assertTrue(CoopFloorsTest.step(game,ROSE_SUMMON,0,rose));
                GhostHero ghost = rose.activeGhost(owner);
                assertNotNull(ghost);
                assertEquals(50,ghost.HT);
                assertEquals(owner.lvl+9,ghost.attackSkill(null));
                ids[seat] = ghost.id();
                roses[seat] = game.ownership.identity(rose);
                Shortsword sword = new Shortsword();
                sword.identify();
                MultiAlchemyTest.pick(game,seat,sword);
                weapons[seat] = game.ownership.identity(sword);
                assertTrue(CoopFloorsTest.step(game,ROSE_WEAPON,index(owner,sword),rose));
                assertSame(sword,ghost.weapon());
                assertFalse(owner.belongings.contains(sword));
                SewerBeeTest.offer(game,seat);
                assertFalse(CoopFloorsTest.step(game,ROSE_SUMMON,0,rose));
                assertTrue(CoopFloorsTest.step(game,ROSE_DIRECT,owner.pos,rose));
                SewerBeeTest.offer(game,1-seat);
                assertFalse(CoopFloorsTest.step(game,ROSE_DIRECT,owner.pos,rose));
            }
            assertNotEquals(ids[0],ids[1]);
            save = game.checkpoint();
        }
        try (CoopSession game = CoopSession.restore(save)) {
            for (int seat=0; seat<2; seat++) {
                Hero owner = game.hero(seat);
                DriedRose rose = owner.belongings.getItem(DriedRose.class);
                GhostHero ghost = rose.activeGhost(owner);
                assertNotNull(ghost);
                assertSame(owner,ghost.commander());
                assertEquals(ids[seat],ghost.id());
                assertEquals(roses[seat],game.ownership.identity(rose));
                assertEquals(weapons[seat],game.ownership.identity(ghost.weapon()));
                SewerBeeTest.offer(game,seat);
                assertTrue(CoopFloorsTest.step(game,ROSE_RETURN_WEAPON,0,rose));
                assertEquals(weapons[seat],game.ownership.identity(owner.belongings.getItem(Shortsword.class)));
                assertNull(ghost.weapon());
            }
        }
    }
}
