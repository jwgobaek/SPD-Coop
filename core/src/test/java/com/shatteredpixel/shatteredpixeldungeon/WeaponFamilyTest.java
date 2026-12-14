package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Daze;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTransmutation;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Blocking;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.*;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import org.junit.Test;
import java.util.HashSet;
import java.util.Set;
import static org.junit.Assert.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;

public class WeaponFamilyTest extends HeadlessDungeon {
    static final String[] TYPES={"blowcudgel","blowaxe","blowmace","blowbattle","blowhammer","reachspear","reachglaive"};

    static MeleeWeapon weapon(String feature) {
        switch (feature.replace("prisonitem","").replaceAll("[01]$","")) {
            case "blowcudgel": return new Cudgel();
            case "blowaxe": return new HandAxe();
            case "blowmace": return new Mace();
            case "blowbattle": return new BattleAxe();
            case "blowhammer": return new WarHammer();
            case "reachspear": return new Spear();
            case "reachglaive": return new Glaive();
            default: throw new IllegalArgumentException(feature);
        }
    }

    private CoopSession open() {
        var game=CoopSession.open(572,11,HeroClass.DUELIST);
        game.join(22,HeroClass.DUELIST);
        return game;
    }

    static StagedInput stage(CoopSession game, int seat, String feature) {
        var rat=CoopMageTest.encounter(game,seat);
        var hero=game.hero(seat);
        hero.STR=20;
        var weapon=weapon(feature);
        weapon.identify(false);
        MultiAlchemyTest.pick(game,seat,weapon);
        assertTrue(step(game,EQUIP,0,weapon));
        SewerBeeTest.offer(game,seat);
        rat.pos=hero.pos+(feature.contains("reach")?2:1);
        game.observe(seat);
        return new StagedInput(game,"WEAPON_ABILITY",rat.pos);
    }

    static boolean published(CoopSession game,int seat,String feature) {
        var hero=game.hero(seat);
        boolean reach=feature.contains("reach");
        var target=Actor.findChar(hero.pos+(reach?3:1));
        return target instanceof Rat && target.HP<target.HT && (reach || target.buff(Daze.class)!=null)
                && hero.belongings.weapon.getClass()==weapon(feature).getClass()
                && game.ownership.owner(hero.belongings.weapon)==game.player(seat);
    }

    static String signature(CoopSession game,int seat) {
        var hero=game.hero(seat);
        var pool=hero.buff(MeleeWeapon.Charger.class);
        var rat=Dungeon.level.mobs.stream().filter(m->m instanceof Rat).findFirst().orElseThrow();
        return game.turn()+"/"+hero.id()+"/"+game.ownership.identity(hero.belongings.weapon)+"/"+
                pool.charges+"/"+pool.partialCharge+"/"+rat.id()+"/"+rat.pos+"/"+rat.HP;
    }

    @Test public void bothOwnersStrikeWithDazeOrOneCellKnockbackAndRetainTheSamePool() throws Exception {
        for(String feature:TYPES) for(int seat=0;seat<2;seat++) {
            Bundle state;
            String signature;
            try(var game=open()) {
                var request=stage(game,seat,feature);
                var hero=game.hero(seat);
                var item=(MeleeWeapon)hero.belongings.weapon;
                var peer=game.hero(1-seat);
                var pool=hero.buff(MeleeWeapon.Charger.class);
                var own=pool.charges;
                var theirs=peer.buff(MeleeWeapon.Charger.class).charges;
                assertFalse(step(game,WEAPON_ABILITY,peer.pos,item));
                assertFalse(step(game,WEAPON_ABILITY,request.cell,peer.belongings.weapon));
                hero.STR=item.STRReq()-1;
                assertFalse(step(game,WEAPON_ABILITY,request.cell,item));
                hero.STR=20;
                assertEquals(own,pool.charges);
                var view=ProjectionChecks.decodedSeat(game,seat);
                assertTrue(view.belongings.stream().anyMatch(i->i.slot.equals("WEAPON") && view.actions(i).contains("WEAPON_ABILITY")));
                assertTrue(feature,step(game,WEAPON_ABILITY,request.cell,item));
                assertTrue(feature,published(game,seat,feature));
                assertEquals(own-1,pool.charges);
                assertEquals(theirs,peer.buff(MeleeWeapon.Charger.class).charges);
                signature=signature(game,seat);
                state=game.checkpoint();
            }
            try(var game=CoopSession.restore(state)) {
                assertTrue(feature,published(game,seat,feature));
                assertEquals(signature,signature(game,seat));
                assertTrue(step(game,WAIT,0,null));
            }
        }
    }

    @Test public void ordinaryAttacksUseNativeReachDelayAccuracyAndEquippedOwner() throws Exception {
        for(String feature:TYPES) for(int seat=0;seat<2;seat++) try(var game=open()) {
            var request=stage(game,seat,feature);
            var hero=game.hero(seat);
            var weapon=(MeleeWeapon)hero.belongings.weapon;
            var rat=Actor.findChar(request.cell);
            assertEquals(feature.contains("reach")?2:1,weapon.reachFactor(hero));
            assertEquals(weapon.reachFactor(hero),CoopSession.attackReach(hero));
            assertEquals(weapon.delayFactor(hero),hero.attackDelay(),0.001f);
            assertTrue(weapon.accuracyFactor(hero,rat)>0);
            assertTrue(hero.canAttack(rat));
            int pool=hero.buff(MeleeWeapon.Charger.class).charges;
            assertTrue(feature,step(game,ATTACK,rat.pos,null));
            assertTrue(feature,rat.HP<rat.HT);
            assertEquals(pool,hero.buff(MeleeWeapon.Charger.class).charges);
        }
    }

    @Test public void spikeRejectsAdjacentAndUnsafePushBeforeCost() {
        for(int seat=0;seat<2;seat++) try(var game=open()) {
            var req=stage(game,seat,"reachspear");
            var hero=game.hero(seat);
            var weapon=hero.belongings.weapon;
            var rat=Actor.findChar(req.cell);
            int start=hero.buff(MeleeWeapon.Charger.class).charges;
            rat.pos=hero.pos+1;
            assertFalse(step(game,WEAPON_ABILITY,rat.pos,weapon));
            rat.pos=req.cell;
            Level.set(req.cell+1,Terrain.CHASM);
            assertFalse(step(game,WEAPON_ABILITY,rat.pos,weapon));
            assertEquals(rat.HT,rat.HP);
            assertEquals(start,hero.buff(MeleeWeapon.Charger.class).charges);
        }
    }

    @Test public void tierTwoHasEveryWeightedOutcomeWithoutFilteringTheDraw() throws Exception {
        var category=Generator.Category.WEP_T2;
        Set<Class<?>> expected=new HashSet<>();
        for (int i=0;i<category.classes.length;i++) if(category.defaultProbs[i]>0) expected.add(category.classes[i]);
        assertEquals(6,expected.size());
        for(int seat=0;seat<2;seat++) {
            Set<Class<?>> seen=new HashSet<>();
            for(int seed=0;seed<80 && !seen.equals(expected);seed++) {
                Bundle save;
                long id;
                Class<?> result;
                try(var game=open()) {
                    stage(game,seat,seed%2==0?"reachspear":"blowaxe");
                    var hero=game.hero(seat);
                    var original=(MeleeWeapon)hero.belongings.weapon;
                    original.upgrade();
                    original.augment=Weapon.Augment.SPEED;
                    original.enchantment=new Blocking();
                    id=game.ownership.identity(original);
                    var page=new ScrollOfTransmutation();
                    page.identify();
                    MultiAlchemyTest.pick(game,seat,page);
                    assertTrue(step(game,READ_SCROLL,0,page));
                    Random.pushGenerator(seed);
                    try {assertTrue(step(game,SCROLL_TARGET,0,original));}
                    finally {Random.popGenerator();}
                    var current=(MeleeWeapon)hero.belongings.weapon;
                    result=current.getClass();
                    assertNotEquals(original.getClass(),result);
                    assertTrue(expected.contains(result));
                    assertEquals(id,game.ownership.identity(current));
                    assertEquals(1,current.trueLevel());
                    assertEquals(Weapon.Augment.SPEED,current.augment);
                    assertTrue(current.enchantment instanceof Blocking);
                    assertNull(game.carrierOf(original));
                    seen.add(result);
                    save=game.checkpoint();
                }
                try(var game=CoopSession.restore(save)) {
                    var hero=game.hero(seat);
                    assertEquals(id,game.ownership.identity(hero.belongings.weapon));
                    assertEquals(result,hero.belongings.weapon.getClass());
                    assertEquals(game.player(seat),game.ownership.owner(hero.belongings.weapon));
                    SewerBeeTest.offer(game,seat);
                    var view=ProjectionChecks.decodedSeat(game,seat);
                    assertTrue(view.belongings.stream().anyMatch(i->i.slot.equals("WEAPON") && i.kind.equals("MELEE")));
                    var rat=Dungeon.level.mobs.stream().filter(m->m instanceof Rat).findFirst().orElseThrow();
                    rat.pos=hero.pos+1;
                    game.observe(seat);
                    assertTrue(step(game,ATTACK,rat.pos,null));
                    assertTrue(rat.HP<rat.HT);
                }
            }
            assertEquals(expected,seen);
        }
    }
}
