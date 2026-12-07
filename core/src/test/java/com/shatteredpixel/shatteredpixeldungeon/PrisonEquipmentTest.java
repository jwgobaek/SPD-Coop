package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.*;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.EtherealChains;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.SandalsOfNature;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.*;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.plants.*;
import com.watabou.utils.Bundle;
import org.junit.Test;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

public class PrisonEquipmentTest extends HeadlessDungeon {
    static StagedInput prepare(CoopSession game, int seat, String feature) {
        Hero owner = game.hero(seat);
        var enemy = CoopMageTest.encounter(game, seat);
        if (feature.startsWith("prisonitemstamina")) {
            var haste = new com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfHaste();
            haste.setKnown();
            MultiAlchemyTest.pick(game, seat, haste);
            int station = MultiAlchemyTest.station(game, seat);
            Dungeon.energy = 4;
            assertTrue(CoopFloorsTest.step(game, BREW_EXOTIC, station, haste));
            SewerBeeTest.offer(game, seat);
            return new StagedInput(game, "DRINK", 0);
        }
        if (feature.startsWith("prisonitemchain")) {
            EtherealChains chains = new EtherealChains();
            MultiAlchemyTest.pick(game, seat, chains);
            assertTrue(CoopFloorsTest.step(game, EQUIP, 0, chains));
            SewerBeeTest.offer(game, seat);
            return new StagedInput(game, "CHAIN_CAST", enemy.pos);
        }
        if (feature.startsWith("prisonitemblind")) {
            SandalsOfNature shoes = new SandalsOfNature();
            MultiAlchemyTest.pick(game, seat, shoes);
            assertTrue(CoopFloorsTest.step(game, EQUIP, 0, shoes));
            Plant.Seed seed = new Blindweed.Seed();
            MultiAlchemyTest.pick(game, seat, seed);
            assertTrue(CoopFloorsTest.step(game, FEED_SEED, RoseCompanionTest.index(owner,seed), shoes));
            shoes.charge(owner, 100);
            SewerBeeTest.offer(game, seat);
            return new StagedInput(game, "ROOT_AIM", enemy.pos);
        }
        MeleeWeapon weapon;
        if (feature.startsWith("prisonitemdagger")) weapon=new Dagger();
        else if (feature.startsWith("prisonitemassassin")) weapon=new AssassinsBlade();
        else if (feature.startsWith("prisonitemscythe")) weapon=new WarScythe();
        else weapon=feature.startsWith("prisonitemdirk") ? new Dirk() : new Sickle();
        boolean sneak = !(weapon instanceof WarScythe || weapon instanceof Sickle);
        owner.STR = 20;
        enemy.pos = owner.pos + 1;
        weapon.identify(false);
        MultiAlchemyTest.pick(game, seat, weapon);
        assertTrue(CoopFloorsTest.step(game, EQUIP, 0, weapon));
        SewerBeeTest.offer(game, seat);
        return new StagedInput(game, "WEAPON_ABILITY", sneak ? owner.pos-2 : enemy.pos);
    }

    static boolean published(CoopSession game, int seat, String feature) {
        Hero hero = game.hero(seat);
        if (feature.startsWith("prisonitemstamina")) {
            return hero.buff(Stamina.class) != null && game.hero(1-seat).buff(Stamina.class) == null
                    && hero.belongings.getItem(com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfStamina.class) == null
                    && Dungeon.energy == 0;
        }
        if (feature.startsWith("prisonitemassassin")) return hero.invisible>0 && hero.belongings.weapon instanceof AssassinsBlade;
        if (feature.startsWith("prisonitemdagger")) return hero.invisible>0 && hero.belongings.weapon instanceof Dagger;
        if (feature.startsWith("prisonitemdirk")) return hero.invisible > 0 && hero.belongings.weapon instanceof Dirk;
        return Dungeon.level.mobs.stream().anyMatch(mob -> {
            if (!(mob instanceof com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat)) return false;
            if (feature.startsWith("prisonitemchain")) return mob.pos == hero.pos+1;
            if (feature.startsWith("prisonitemblind")) return mob.buff(Blindness.class) != null;
            return mob.buff(Bleeding.class) != null && (feature.startsWith("prisonitemscythe") ? hero.belongings.weapon instanceof WarScythe : hero.belongings.weapon instanceof Sickle);
        });
    }

    @Test public void chainsPullOnlyTheEligibleEnemyOrWearerAtNativeDistanceCost() {
        for (int seat=0; seat<2; seat++) {
            Bundle save;
            long id;
            int pos;
            try (CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
                game.join(22,HeroClass.WARRIOR);
                var rat=CoopMageTest.encounter(game,seat);
                Hero hero=game.hero(seat), peer=game.hero(1-seat);
                EtherealChains chains=new EtherealChains();
                MultiAlchemyTest.pick(game,seat,chains);
                assertTrue(CoopFloorsTest.step(game,EQUIP,0,chains));
                SewerBeeTest.offer(game,seat);
                int start=hero.pos, charge=chains.charges(), peerPos=peer.pos;
                assertFalse(CoopFloorsTest.step(game,CHAIN_CAST,peer.pos,chains));
                assertEquals(charge,chains.charges());
                assertEquals(peerPos,peer.pos);
                assertTrue(CoopFloorsTest.step(game,CHAIN_CAST,rat.pos,chains));
                assertEquals(start+1,rat.pos);
                assertEquals(charge-2,chains.charges());
                SewerBeeTest.offer(game,seat);
                pos=start-2;
                Level.set(pos-1,Terrain.WALL);
                game.observe(seat);
                assertTrue(CoopFloorsTest.step(game,CHAIN_CAST,pos,chains));
                assertEquals(pos,hero.pos);
                assertEquals(charge-4,chains.charges());
                id=game.ownership.identity(chains);
                save=game.checkpoint();
            }
            try (CoopSession game=CoopSession.restore(save)) {
                Hero hero=game.hero(seat);
                assertEquals(pos,hero.pos);
                assertEquals(id,game.ownership.identity(hero.belongings.getItem(EtherealChains.class)));
                assertNotNull(hero.buff(EtherealChains.chainsRecharge.class));
            }
        }
    }

    @Test public void aimedSeedsConsumeTheOriginalCostAndRejectTheOtherHero() {
        Plant.Seed[] seeds={new Blindweed.Seed(),new Sorrowmoss.Seed(),new Stormvine.Seed(),new Starflower.Seed(),new Fadeleaf.Seed()};
        Class<?>[] effects={Blindness.class,Poison.class,Vertigo.class,Bless.class,null};
        int[] costs={12,20,20,40,12};
        for (int seat=0;seat<2;seat++) for (int i=0;i<seeds.length;i++) {
            try (CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
                game.join(22,HeroClass.WARRIOR);
                Hero hero=game.hero(seat);
                var rat=CoopMageTest.encounter(game,seat);
                SandalsOfNature shoes=new SandalsOfNature();
                MultiAlchemyTest.pick(game,seat,shoes);
                assertTrue(CoopFloorsTest.step(game,EQUIP,0,shoes));
                Plant.Seed seed=com.watabou.utils.Reflection.newInstance(seeds[i].getClass());
                MultiAlchemyTest.pick(game,seat,seed);
                assertTrue(CoopFloorsTest.step(game,FEED_SEED,RoseCompanionTest.index(hero,seed),shoes));
                shoes.charge(hero,100);
                SewerBeeTest.offer(game,seat);
                int before=shoes.charges(), old=rat.pos;
                assertFalse(CoopFloorsTest.step(game,ROOT_AIM,game.hero(1-seat).pos,shoes));
                assertEquals(before,shoes.charges());
                assertTrue(CoopFloorsTest.step(game,ROOT_AIM,old,shoes));
                assertEquals(before-costs[i],shoes.charges());
                if (effects[i]==null) assertNotEquals(old,rat.pos);
                else { Class<?> effectClass=effects[i]; assertTrue(rat.buffs().stream().anyMatch(e -> e.getClass()==effectClass)); }
            }
        }
    }

    @Test public void nativeStaminaRecipeSpendsSharedEnergyAndTheDrinkStaysWithItsOwner() {
        for (int seat=0;seat<2;seat++) {
            Bundle save;
            try (CoopSession game=CoopSession.open(572,11,HeroClass.WARRIOR)) {
                game.join(22,HeroClass.WARRIOR);
                Hero owner=game.hero(seat);
                var haste=new com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfHaste();
                haste.setKnown();
                MultiAlchemyTest.pick(game,seat,haste);
                int pot=MultiAlchemyTest.station(game,seat);
                Dungeon.energy=4;
                assertTrue(CoopFloorsTest.step(game,BREW_EXOTIC,pot,haste));
                assertEquals(0,Dungeon.energy);
                var result=owner.belongings.getItem(com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfStamina.class);
                assertNotNull(result);
                assertTrue(result.isKnown());
                assertEquals(game.player(seat),game.ownership.owner(result));
                SewerBeeTest.offer(game,seat);
                assertTrue(CoopFloorsTest.step(game,DRINK,0,result));
                assertFalse(owner.belongings.contains(result));
                assertTrue(owner.buff(Stamina.class).cooldown() >= Stamina.DURATION-2);
                save=game.checkpoint();
            }
            try (CoopSession game=CoopSession.restore(save)) {
                assertNotNull(game.hero(seat).buff(Stamina.class));
                assertNull(game.hero(1-seat).buff(Stamina.class));
            }
        }
    }

    @Test public void questSeedRootUsesTheWardensNativeSurgeWithoutSeedingGas() {
        for (int seat=0;seat<2;seat++) {
            try (CoopSession game=CoopSession.open(572,11,HeroClass.HUNTRESS)) {
                game.join(22,HeroClass.HUNTRESS);
                Hero owner=game.hero(seat);
                CoopMageTest.encounter(game,seat);
                owner.subClass=com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroSubClass.WARDEN;
                SandalsOfNature shoes=new SandalsOfNature();
                MultiAlchemyTest.pick(game,seat,shoes);
                assertTrue(CoopFloorsTest.step(game,EQUIP,0,shoes));
                Rotberry.Seed seed=new Rotberry.Seed();
                MultiAlchemyTest.pick(game,seat,seed);
                assertTrue(CoopFloorsTest.step(game,FEED_SEED,RoseCompanionTest.index(owner,seed),shoes));
                assertFalse(owner.belongings.contains(seed));
                shoes.charge(owner,20);
                SewerBeeTest.offer(game,seat);
                int before=shoes.charges();
                assertTrue(CoopFloorsTest.step(game,ROOT_SELF,owner.pos,shoes));
                assertEquals(before-8,shoes.charges());
                assertNotNull(owner.buff(AdrenalineSurge.class));
                assertNull(game.hero(1-seat).buff(AdrenalineSurge.class));
                assertEquals(0,com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Blob.volumeAt(owner.pos,
                        com.shatteredpixel.shatteredpixeldungeon.actors.blobs.ToxicGas.class));
            }
        }
    }

    @Test public void dirkSneaksAndSickleConvertsItsStrikeToBleeding() {
        for (int seat=0;seat<2;seat++) for (boolean sneak:new boolean[]{true,false}) {
            try (CoopSession game=CoopSession.open(572,11,HeroClass.DUELIST)) {
                game.join(22,HeroClass.DUELIST);
                Hero hero=game.hero(seat);
                hero.STR=20;
                var rat=CoopMageTest.encounter(game,seat);
                rat.pos=hero.pos+1;
                MeleeWeapon weapon=sneak ? new Dirk() : new Sickle();
                weapon.identify(false);
                MultiAlchemyTest.pick(game,seat,weapon);
                assertTrue(CoopFloorsTest.step(game,EQUIP,0,weapon));
                SewerBeeTest.offer(game,seat);
                var pool=hero.buff(MeleeWeapon.Charger.class);
                int before=pool.charges, peer=game.hero(1-seat).pos, target=sneak ? hero.pos-2 : rat.pos;
                assertFalse(CoopFloorsTest.step(game,WEAPON_ABILITY,peer,weapon));
                assertEquals(before,pool.charges);
                assertTrue(CoopFloorsTest.step(game,WEAPON_ABILITY,target,weapon));
                assertEquals(before-1,pool.charges);
                assertEquals(peer,game.hero(1-seat).pos);
                if (sneak) {
                    assertEquals(target,hero.pos);
                    assertTrue(hero.invisible>0);
                } else assertNotNull(rat.buff(Bleeding.class));
                game.checkpoint();
            }
        }
    }

    @Test public void extraSneakWeaponsAndWarScytheSpendTheWearersAbilityChargeAndRestore() {
        for (int seat=0;seat<2;seat++) {
            for (MeleeWeapon weapon : new MeleeWeapon[]{new Dagger(),new AssassinsBlade(),new WarScythe()}) {
                Bundle save;
                long id;
                int dest, remaining;
                try (CoopSession game=CoopSession.open(572,11,HeroClass.DUELIST)) {
                    game.join(22,HeroClass.DUELIST);
                    var enemy=CoopMageTest.encounter(game,seat);
                    Hero owner=game.hero(seat);
                    owner.STR=20;
                    weapon.identify(false);
                    MultiAlchemyTest.pick(game,seat,weapon);
                    assertTrue(CoopFloorsTest.step(game,EQUIP,0,weapon));
                    SewerBeeTest.offer(game,seat);
                    enemy.pos=owner.pos+1;
                    dest=weapon instanceof WarScythe ? enemy.pos : owner.pos-2;
                    var charger=owner.buff(MeleeWeapon.Charger.class);
                    int initial=charger.charges;
                    assertTrue(CoopFloorsTest.step(game,WEAPON_ABILITY,dest,weapon));
                    assertTrue(charger.charges<initial);
                    if (weapon instanceof WarScythe) assertNotNull(enemy.buff(Bleeding.class));
                    else { assertEquals(dest,owner.pos); assertTrue(owner.invisible>0); }
                    assertEquals(0,game.hero(1-seat).invisible);
                    remaining=charger.charges;
                    id=game.ownership.identity(weapon);
                    save=game.checkpoint();
                }
                try (CoopSession game=CoopSession.restore(save)) {
                    Hero owner=game.hero(seat);
                    assertEquals(id,game.ownership.identity(owner.belongings.weapon));
                    assertEquals(weapon.getClass(),owner.belongings.weapon.getClass());
                    assertEquals(remaining,owner.buff(MeleeWeapon.Charger.class).charges);
                    if (weapon instanceof WarScythe)
                        assertTrue(Dungeon.level.mobs.stream().anyMatch(m -> m.buff(Bleeding.class)!=null));
                    else { assertTrue(owner.invisible>0); assertEquals(dest,owner.pos); }
                }
            }
        }
    }
}
