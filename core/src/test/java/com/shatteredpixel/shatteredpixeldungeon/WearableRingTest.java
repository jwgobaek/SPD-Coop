package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.*;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.watabou.utils.Bundle;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.*;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.ThrowingStone;
import com.watabou.utils.Random;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Blocking;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.cleric.Trinity;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.SpiritForm.SpiritFormBuff;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.ClassArmor;
import java.util.List;
import org.junit.Test;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

public class WearableRingTest extends HeadlessDungeon {
    static Ring trialRing(String stage) {
        switch (stage.substring(0,stage.length()-1)) {
            case "weararcana": return new RingOfArcana();
            case "wearelements": return new RingOfElements();
            case "wearforce": return new RingOfForce();
            case "wearaim": return new RingOfSharpshooting();
            case "wearwealth": return new RingOfWealth();
            default: throw new IllegalArgumentException(stage);
        }
    }

    static StagedInput prepare(CoopSession game,int seat,String stage) {
        CoopMageTest.encounter(game,seat);
        Ring ring=trialRing(stage);
        ring.upgrade().identify(false);
        MultiAlchemyTest.pick(game,seat,ring);
        return new StagedInput(game,"EQUIP",0);
    }

    static StagedInput prepareWealthKill(CoopSession game, int seat) {
        Rat rat=CoopMageTest.encounter(game,seat);
        Hero wearer=game.hero(seat);
        RingOfWealth ring=new RingOfWealth();
        ring.identify(false);
        MultiAlchemyTest.pick(game,seat,ring);
        assertTrue(CoopFloorsTest.step(game,EQUIP,0,ring));
        Buff.affect(wearer,RingOfWealth.TriesToDropTracker.class).countUp(1);
        Buff.affect(wearer,RingOfWealth.DropsToEquipTracker.class);
        rat.pos=wearer.pos+1;
        rat.HP=1;
        rat.state=rat.SLEEPING;
        SewerBeeTest.offer(game,seat);
        game.observe(seat);
        assertNull(Dungeon.level.heaps.get(rat.pos));
        return new StagedInput(game,"ATTACK",rat.pos);
    }

    static boolean wealthKillPublished(CoopSession game, int seat) {
        Hero wearer=game.hero(seat);
        int cell=wearer.pos+1;
        var loot=Dungeon.level.heaps.get(cell);
        return loot!=null && !loot.items.isEmpty()
                && Dungeon.level.mobs.stream().noneMatch(m -> m.pos==cell && m.isAlive())
                && wearer.buff(RingOfWealth.DropsToEquipTracker.class).count()>0
                && game.hero(1-seat).buff(RingOfWealth.TriesToDropTracker.class)==null;
    }

    static String wealthKillSignature(CoopSession game, int seat) {
        Hero wearer=game.hero(seat);
        var loot=Dungeon.level.heaps.get(wearer.pos+1);
        var ids=loot.items.stream().map(item -> game.ownership.identity(item)+"/"+item.getClass().getSimpleName()
                +"/"+item.quantity()+"/"+game.ownership.owner(item)).sorted().collect(java.util.stream.Collectors.joining(","));
        return wearer.exp+"/"+wearer.buff(RingOfWealth.TriesToDropTracker.class).count()+"/"
                +wearer.buff(RingOfWealth.DropsToEquipTracker.class).count()+"/"+ids;
    }

    static boolean published(CoopSession game,int seat,String stage) {
        Ring ring=game.hero(seat).belongings.ring();
        return ring!=null && ring.getClass()==trialRing(stage).getClass()
                && ring.level()==1 && game.ownership.owner(ring)==game.player(seat);
    }

    static void nativeEffect(Ring ring, Hero owner, int bonus) {
        double actual, expected;
        if (ring instanceof RingOfEnergy) {
            expected = Math.pow(1.175, bonus);
            actual = RingOfEnergy.wandChargeMultiplier(owner);
            assertEquals(expected, RingOfEnergy.artifactChargeMultiplier(owner), 0.0001);
            assertEquals(expected, RingOfEnergy.armorChargeMultiplier(owner), 0.0001);
        } else if (ring instanceof RingOfArcana) {
            expected = Math.pow(1.175, bonus);
            actual = Weapon.Enchantment.genericProcChanceMultiplier(owner);
        } else if (ring instanceof RingOfElements) {
            expected = Math.pow(.825, bonus);
            actual = owner.resist(Corrosion.class);
            assertEquals(expected, owner.resist(Frost.class), .0001);
            assertEquals(1, owner.resist(Rat.class), 0);
        } else if (ring instanceof RingOfForce) {
            expected = bonus;
            actual = RingOfForce.armedDamageBonus(owner);
        } else if (ring instanceof RingOfSharpshooting) {
            assertEquals(bonus, RingOfSharpshooting.levelDamageBonus(owner));
            expected = Math.pow(1.2, bonus);
            actual = RingOfSharpshooting.durabilityMultiplier(owner);
        } else if (ring instanceof RingOfWealth) {
            expected = Math.pow(1.2, bonus);
            actual = RingOfWealth.dropChanceMultiplier(owner);
        } else if (ring instanceof RingOfTenacity) {
            expected = Math.pow(.85, bonus*(1d-owner.HP/(double)owner.HT));
            actual = RingOfTenacity.damageMultiplier(owner);
        } else if (ring instanceof RingOfMight) {
            assertEquals(bonus, RingOfMight.strengthBonus(owner));
            expected = Math.pow(1.035, bonus);
            actual = RingOfMight.HTMultiplier(owner);
        } else if (ring instanceof RingOfFuror) {
            expected = Math.pow(1.09051, bonus);
            actual = RingOfFuror.attackSpeedMultiplier(owner);
        } else if (ring instanceof RingOfEvasion) {
            expected = Math.pow(1.125, bonus);
            actual = RingOfEvasion.evasionMultiplier(owner);
        } else {
            expected = Math.pow(1.3, bonus);
            actual = RingOfAccuracy.accuracyMultiplier(owner);
        }
        assertEquals(expected, actual, 0.0001);
    }

    @Test public void personallyDiscoveredRingFormsWorkFromMemoryOnEitherSeat() throws Exception {
        for (int seat=0; seat<2; seat++) {
            for (TrinityDiscoveries.Choice choice : List.of(TrinityDiscoveries.Choice.ACCURACY,
                    TrinityDiscoveries.Choice.EVASION, TrinityDiscoveries.Choice.ENERGY,
                    TrinityDiscoveries.Choice.FUROR, TrinityDiscoveries.Choice.TENACITY, TrinityDiscoveries.Choice.MIGHT,
                    TrinityDiscoveries.Choice.ARCANA, TrinityDiscoveries.Choice.ELEMENTS,
                    TrinityDiscoveries.Choice.FORCE, TrinityDiscoveries.Choice.SHARPSHOOTING,
                    TrinityDiscoveries.Choice.WEALTH)) {
                Bundle saved;
                try (CoopSession game=CoopSession.open(572,11,HeroClass.CLERIC)) {
                    game.join(22,HeroClass.CLERIC);
                    CoopMageTest.encounter(game,seat);
                    Hero owner=game.hero(seat);
                    ArmorTalentsTest.invest(game,seat,1,choice.form,1);
                    TierGrowthTest.powerTome(owner);
                    Ring ring=(Ring)choice.effect.getDeclaredConstructor().newInstance();
                    ring.identify(false);
                    MultiAlchemyTest.pick(game,seat,ring);
                    StagedInput selection=SealArtsTest.historyInput(game,seat,ring,choice);
                    assertTrue(ProjectionChecks.decodedSeat(game,seat).source.rows.containsKey(choice.rowKey()));
                    assertFalse(ProjectionChecks.decodedSeat(game,1-seat).source.rows.containsKey(choice.rowKey()));
                    SewerBeeTest.offer(game,seat);
                    assertTrue(CoopFloorsTest.step(game,SPIRIT_FORM,selection.cell,owner.belongings.artifact));
                    nativeEffect(ring,owner,0);
                    saved=game.checkpoint();
                }
                try (CoopSession game=CoopSession.restore(saved)) {
                    Hero owner=game.hero(seat);
                    ClassArmor armor=(ClassArmor)owner.belongings.armor();
                    SewerBeeTest.offer(game,seat);
                    owner.updateHT(false); // Fixture grants levels directly for tier-four investment.
                    owner.HP=owner.HT/2;
                    int oldMax=owner.HT, oldStr=owner.STR(), otherMax=game.hero(1-seat).HT;
                    float charge=armor.charge;
                    float cost=Trinity.trinityChargeUsePerEffect(owner, choice.effect);
                    assertTrue(CoopFloorsTest.step(game,TRINITY_SPIRIT,owner.pos,armor));
                    assertEquals(charge-cost,armor.charge,0.5f);
                    SpiritFormBuff effect=owner.buff(SpiritFormBuff.class);
                    assertNotNull(effect);
                    assertEquals(choice.effect,effect.ring().getClass());
                    nativeEffect(effect.ring(),owner,2);
                    nativeEffect(effect.ring(),game.hero(1-seat),0);
                    if (choice==TrinityDiscoveries.Choice.MIGHT) {
                        assertEquals(oldStr+2,owner.STR());
                        assertEquals(Math.round(oldMax*(float)Math.pow(1.035,2)),owner.HT);
                        assertEquals(otherMax,game.hero(1-seat).HT);
                        owner.HP=owner.HT;
                        effect.detach();
                        assertEquals(oldMax,owner.HT);
                        assertEquals(oldMax,owner.HP);
                        assertEquals(oldStr,owner.STR());
                        assertEquals(otherMax,game.hero(1-seat).HT);
                    }
                    game.validateActorGraph();
                }
            }
        }
    }

    @Test public void sixIdentifiedRingsKeepTheirNativeEffectsAndOwnersAcrossRestore() throws Exception {
        checkWearables(List.of(RingOfEnergy.class, RingOfTenacity.class, RingOfMight.class,
                RingOfFuror.class, RingOfAccuracy.class, RingOfEvasion.class));
    }

    @Test public void remainingIdentifiedRingsEquipAndRestoreOnBothSeats() throws Exception {
        checkWearables(List.of(RingOfArcana.class,RingOfElements.class,RingOfForce.class,
                RingOfSharpshooting.class,RingOfWealth.class));
    }

    @Test public void blockingAndElementalDamageUseTheActualWearer() {
        for (int seat=0;seat<2;seat++) {
            try (CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
                game.join(22,HeroClass.WARRIOR);
                Rat target=CoopMageTest.encounter(game,seat);
                Hero owner=game.hero(seat), peer=game.hero(1-seat);
                Ring arcana=new RingOfArcana();
                arcana.upgrade(3);
                arcana.identify(false);
                MultiAlchemyTest.pick(game,seat,arcana);
                assertTrue(CoopFloorsTest.step(game,EQUIP,0,arcana));
                Weapon weapon=(Weapon)owner.belongings.weapon();
                weapon.enchant(new Blocking());
                // Select the same native roll between the base and boosted chances on both hits.
                long seed=0;
                float roll;
                do {
                    Random.pushGenerator(++seed);
                    try { roll=Random.Float(); }
                    finally { Random.popGenerator(); }
                } while (roll<.10f || roll>=.18f);
                for (Hero attacker : List.of(peer,owner)) {
                    Random.pushGenerator(seed);
                    try { weapon.enchantment.proc(weapon,attacker,target,1); }
                    finally { Random.popGenerator(); }
                }
                assertNull(peer.buff(Blocking.BlockBuff.class));
                assertEquals(2,owner.buff(Blocking.BlockBuff.class).shielding());
                owner.buff(Blocking.BlockBuff.class).detach();
                target.pos=owner.pos+1;
                SewerBeeTest.offer(game,seat);
                assertTrue(CoopFloorsTest.step(game,ATTACK,target.pos,null));

                Ring elements=new RingOfElements();
                elements.upgrade();
                elements.identify(false);
                MultiAlchemyTest.pick(game,seat,elements);
                assertTrue(CoopFloorsTest.step(game,EQUIP,0,elements));
                Buff.detach(owner,Blocking.BlockBuff.class);
                int hp=owner.HP+owner.shielding(), peerHp=peer.HP+peer.shielding();
                owner.damage(8,new Burning());
                peer.damage(8,new Burning());
                assertEquals(hp-5,owner.HP+owner.shielding());
                assertEquals(peerHp-8,peer.HP+peer.shielding());
            }
        }
    }

    @Test public void sharpshootingUsesTheThrowersRingOnARealHit() {
        for (int seat=0;seat<2;seat++) {
            try (CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
                game.join(22,HeroClass.WARRIOR);
                Rat rat=CoopMageTest.encounter(game,seat);
                Ring ring=new RingOfSharpshooting();
                ring.upgrade().identify(false);
                MultiAlchemyTest.pick(game,seat,ring);
                assertTrue(CoopFloorsTest.step(game,EQUIP,0,ring));
                ThrowingStone stones=new ThrowingStone();
                stones.quantity(10).identify(false);
                MultiAlchemyTest.pick(game,seat,stones);
                long id=game.ownership.identity(stones);
                int hp=rat.HP;
                while (rat.HP==hp && stones.quantity()>1) {
                    SewerBeeTest.offer(game,seat);
                    assertTrue(CoopFloorsTest.step(game,THROW,rat.pos,stones));
                }
                assertTrue(rat.HP<hp);
                assertEquals(100-(100f/7+.001f),stones.durabilityLeft(),.001);
                assertEquals(id,game.ownership.identity(stones));
            }
        }
    }

    @Test public void unarmedForceUsesTheOwnersStrengthAndClover() {
        for (int seat=0;seat<2;seat++) {
            try (CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
                game.join(22,HeroClass.WARRIOR);
                CoopMageTest.encounter(game,seat);
                var owner=game.hero(seat);
                var peer=game.hero(1-seat);
                var ring=new RingOfForce();
                ring.upgrade().identify(false);
                MultiAlchemyTest.pick(game,seat,ring);
                assertTrue(CoopFloorsTest.step(game,EQUIP,0,ring));
                SewerBeeTest.offer(game,seat);
                assertTrue(CoopFloorsTest.step(game,UNEQUIP,0,owner.belongings.weapon()));
                owner.STR=14;
                peer.STR=10;
                var clover=new com.shatteredpixel.shatteredpixeldungeon.items.trinkets.ThirteenLeafClover();
                // The guest's roll must stay independent of the fixed Dungeon.hero anchor.
                clover.upgrade(3);
                assertTrue(clover.collect(game.hero(0).belongings.backpack));
                for (int seed=0;seed<32;seed++) {
                    int expected;
                    Random.pushGenerator(seed);
                    try { expected=Hero.heroDamageIntRange(owner,5,28); }
                    finally { Random.popGenerator(); }
                    Random.pushGenerator(seed);
                    try { assertEquals(expected,owner.damageRoll()); }
                    finally { Random.popGenerator(); }
                }
            }
        }
    }

    @Test public void forceAddsItsBonusToTheOwnersArmedDamageRoll() {
        for (int seat=0;seat<2;seat++) {
            try (CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
                game.join(22,HeroClass.WARRIOR);
                CoopMageTest.encounter(game,seat);
                Ring ring=new RingOfForce();
                ring.upgrade().identify(false);
                MultiAlchemyTest.pick(game,seat,ring);
                Hero owner=game.hero(seat), peer=game.hero(1-seat);
                int bareOwner=rollDamage(owner), barePeer=rollDamage(peer);
                assertTrue(CoopFloorsTest.step(game,EQUIP,0,ring));
                assertEquals(bareOwner+2,rollDamage(owner));
                assertEquals(barePeer,rollDamage(peer));
            }
        }
    }

    private int rollDamage(Hero hero) {
        Random.pushGenerator(4419);
        try { return hero.damageRoll(); }
        finally { Random.popGenerator(); }
    }

    @Test public void wealthRewardsFollowTheKillerAndKeepTheOtherCounterAcrossSave() {
        for (int seat=0;seat<2;seat++) {
            Bundle after;
            try (CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
                game.join(22,HeroClass.WARRIOR);
                Rat rat=CoopMageTest.encounter(game,seat);
                for (int i=0;i<2;i++) {
                    Ring ring=new RingOfWealth();
                    ring.identify(false);
                    MultiAlchemyTest.pick(game,i,ring);
                    assertTrue(CoopFloorsTest.step(game,EQUIP,0,ring));
                    Buff.affect(game.hero(i),RingOfWealth.TriesToDropTracker.class).countUp(i==seat ? 1 : 7);
                }
                Hero owner=game.hero(seat);
                rat.pos=owner.pos+1;
                rat.HP=1;
                assertNull(Dungeon.level.heaps.get(rat.pos));
                for (int i=0;i<30 && rat.isAlive();i++) {
                    SewerBeeTest.offer(game,seat);
                    assertTrue(CoopFloorsTest.step(game,ATTACK,rat.pos,null));
                }
                assertFalse(rat.isAlive());
                assertNotNull(Dungeon.level.heaps.get(rat.pos).peek());
                assertNotNull(owner.buff(RingOfWealth.DropsToEquipTracker.class));
                assertNull(game.hero(1-seat).buff(RingOfWealth.DropsToEquipTracker.class));
                after=game.checkpoint();
            }
            try (CoopSession game=CoopSession.restore(after)) {
                assertEquals(7,game.hero(1-seat).buff(RingOfWealth.TriesToDropTracker.class).count(),0);
                assertNotNull(game.hero(seat).buff(RingOfWealth.DropsToEquipTracker.class));
                game.validateActorGraph();
            }
        }
    }

    private void checkWearables(List<Class<? extends Ring>> types) throws Exception {
        for (int seat=0; seat<2; seat++) {
            for (Class<? extends Ring> type : types) {
                Bundle state;
                long id;
                try (CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
                    game.join(22,HeroClass.WARRIOR);
                    CoopMageTest.encounter(game,seat);
                    Hero owner=game.hero(seat);
                    Ring ring=type.getDeclaredConstructor().newInstance();
                    ring.upgrade(); ring.identify(false);
                    MultiAlchemyTest.pick(game,seat,ring);
                    owner.HP=owner.HT/2;
                    var view=ProjectionChecks.decodedSeat(game,seat);
                    assertTrue(view.belongings.stream().anyMatch(i -> i.kind.equals("RING") && view.actions(i).contains("EQUIP")));
                    id=game.ownership.identity(ring);
                    assertTrue(CoopFloorsTest.step(game,EQUIP,0,ring));
                    nativeEffect(ring,owner,2);
                    nativeEffect(ring,game.hero(1-seat),0);
                    state=game.checkpoint();
                }
                try (CoopSession game=CoopSession.restore(state)) {
                    Hero owner=game.hero(seat);
                    Ring ring=owner.belongings.getItem(type);
                    assertEquals(id,game.ownership.identity(ring));
                    assertTrue(ring.isEquipped(owner));
                    nativeEffect(ring,owner,2);
                    SewerBeeTest.offer(game,seat);
                    assertTrue(CoopFloorsTest.step(game,UNEQUIP,0,ring));
                    nativeEffect(ring,owner,0);
                    assertTrue(owner.belongings.backpack.contains(ring));
                }
            }
        }
    }
}
