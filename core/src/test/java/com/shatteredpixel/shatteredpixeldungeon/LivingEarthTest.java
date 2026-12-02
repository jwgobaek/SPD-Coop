package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Paralysis;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.*;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.ClassArmor;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfLivingEarth;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfLivingEarth.EarthGuardian;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfLivingEarth.RockArmor;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.MagesStaff;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Bundle;
import org.junit.Test;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.AlarmTrap;
import static org.junit.Assert.*;

public class LivingEarthTest extends HeadlessDungeon {
    @Test public void rememberedEarthCreatesOnlyTheCastersGuardianAfterReload() {
        for (int seat = 0; seat < 2; seat++) {
            Bundle memory;
            int enemy;
            try (CoopSession game = CoopSession.open(572, 11, HeroClass.CLERIC)) {
                game.join(22, HeroClass.CLERIC);
                StagedInput cast = PlayerGrowthTest.stage(game, "trinitymindearthcast" + seat);
                enemy = Actor.findChar(cast.cell).id();
                assertNull(game.hero(seat).belongings.getItem(WandOfLivingEarth.class));
                assertFalse(game.discoveries(1-seat).knows(TrinityDiscoveries.Choice.LIVING_EARTH));
                memory = game.checkpoint();
            }
            Bundle summoned;
            int guardianId;
            try (CoopSession game = CoopSession.restore(memory)) {
                Hero hero = game.hero(seat);
                ClassArmor armor = (ClassArmor)hero.belongings.armor();
                Rat target = (Rat)Actor.findById(enemy);
                armor.charge = 100; // Full armor at the start of this encounter fixture.
                int initialHp = target.HP;
                for (int shot = 0; shot < 4 && WandOfLivingEarth.activeGuardian(hero) == null; shot++) {
                    SewerBeeTest.offer(game, seat);
                    float charge = armor.charge;
                    assertTrue(CoopFloorsTest.step(game, TRINITY_MIND, target.pos, armor));
                    assertEquals(25, charge - armor.charge, 1);
                    assertTrue(target.HP < initialHp);
                    assertNull(WandOfLivingEarth.activeGuardian(game.hero(1-seat)));
                }
                EarthGuardian guardian = WandOfLivingEarth.activeGuardian(hero);
                assertNotNull(guardian);
                assertSame(hero, guardian.owner());
                guardianId = guardian.id();
                summoned = game.checkpoint();
            }
            try (CoopSession game = CoopSession.restore(summoned)) {
                Hero hero = game.hero(seat);
                assertSame(Actor.findById(guardianId), WandOfLivingEarth.activeGuardian(hero));
                assertSame(hero, WandOfLivingEarth.activeGuardian(hero).owner());
                assertNull(WandOfLivingEarth.activeGuardian(game.hero(1-seat)));
            }
        }
    }

    static StagedInput prepare(CoopSession game, int seat) {
        CoopMageTest.encounter(game,seat);
        Hero owner=game.hero(seat);
        WandArtsTest.give(game,seat,new WandOfLivingEarth());
        EarthGuardian guardian=new EarthGuardian();
        guardian.setInfo(owner,1,1);
        guardian.pos=owner.pos+1;
        GameScene.add(guardian,100);
        game.observe(seat);
        SewerBeeTest.offer(game,seat);
        return new StagedInput(game,"ZAP",guardian.pos);
    }

    static StagedInput prepareTrap(CoopSession game, int seat) {
        CoopMageTest.encounter(game, seat);
        WandArtsTest.give(game, seat, new WandOfLivingEarth());
        int cell = game.hero(seat).pos+1;
        assertNull(Actor.findChar(cell));
        assertNull(Actor.findChar(cell+1));
        Level.set(cell+1, Terrain.WALL);
        var trap = new AlarmTrap();
        Dungeon.level.setTrap(trap, cell);
        trap.reveal();
        Level.set(cell, Terrain.TRAP);
        game.observe(seat);
        SewerBeeTest.offer(game, seat);
        return new StagedInput(game, "ZAP", cell);
    }

    static boolean trapPublished(CoopSession game, int seat) {
        var hero = game.hero(seat);
        var wand = hero.belongings.getItem(WandOfLivingEarth.class);
        var trap = Dungeon.level.traps.get(hero.pos+1);
        return trap instanceof AlarmTrap && !trap.active
                && wand.curCharges == wand.maxCharges-1 && game.ownership.owner(wand) == game.player(seat);
    }

    static boolean published(CoopSession game, int seat) {
        Hero owner=game.hero(seat);
        EarthGuardian guardian=WandOfLivingEarth.activeGuardian(owner);
        WandOfLivingEarth wand=owner.belongings.getItem(WandOfLivingEarth.class);
        return guardian!=null && guardian.HP>1 && guardian.owner()==owner && wand!=null
                && wand.curCharges==wand.maxCharges-1 && game.ownership.owner(wand)==game.player(seat);
    }

    @Test public void originalGuardianRemainsBoundAcrossCasualtyAndAnkhRevival() throws Exception {
        for (int seat=0; seat<2; seat++) for (boolean hasAnkh : new boolean[]{true,false}) {
            Bundle image;
            int[] ids = new int[2];
            int[] hp = new int[2];
            try(CoopSession game=CoopSession.open(572,11,HeroClass.MAGE)) {
                game.join(22,HeroClass.MAGE);
                CoopMageTest.encounter(game,seat);
                for (int s=0;s<2;s++) {
                    Hero owner=game.hero(s);
                    EarthGuardian g=new EarthGuardian();
                    g.setInfo(owner,s+1,7+s);
                    g.pos=owner.pos-1;
                    GameScene.add(g,100);
                    ids[s]=g.id();
                    hp[s]=g.HP;
                }
                Hero fallen=game.hero(seat);
                if (hasAnkh) MultiAlchemyTest.pick(game,seat,new com.shatteredpixel.shatteredpixeldungeon.items.Ankh());
                fallen.damage(fallen.HP+fallen.shielding()+20, new Rat());
                game.finishEffects();
                assertEquals(hasAnkh ? CoopSession.Life.DOWNED : CoopSession.Life.DEAD,game.life(seat));
                image=game.checkpoint();
            }
            try(CoopSession game=CoopSession.restore(image)) {
                Hero fallen=game.hero(seat);
                SewerBeeTest.offer(game,1-seat);
                int before=game.preDeathHP(seat);
                assertEquals(hasAnkh, CoopFloorsTest.step(game,REVIVE,fallen.pos,null));
                assertEquals(hasAnkh ? CoopSession.reviveHP(before,fallen.HT) : 0,fallen.HP);
                for(int s=0;s<2;s++) {
                    EarthGuardian guardian=WandOfLivingEarth.activeGuardian(game.hero(s));
                    assertSame(Actor.findById(ids[s]),guardian);
                    assertSame(game.hero(s),guardian.owner());
                    assertEquals(hp[s],guardian.HP);
                }
                game.validateActorGraph();
            }
        }
    }

    @Test public void distantGuardianPreventsASecondSummonUntilOriginalFloorReturns() throws Exception {
        for (int seat=0;seat<2;seat++) {
            Bundle image;
            int id;
            try(CoopSession game=CoopSession.open(572,11,HeroClass.MAGE)) {
                game.join(22,HeroClass.MAGE);
                WandArtsTest.give(game,seat,new WandOfLivingEarth());
                SewerSpecialActorTest.atGate(game,Dungeon.level.exit());
                Hero owner=game.hero(seat);
                EarthGuardian guardian=new EarthGuardian();
                guardian.setInfo(owner,2,11);
                for(int c=0;c<Dungeon.level.length();c++) {
                    if(Dungeon.level.passable[c] && Dungeon.level.distance(owner.pos,c)>5 && Actor.findChar(c)==null) {
                        guardian.pos=c;
                        break;
                    }
                }
                assertTrue(Dungeon.level.distance(owner.pos,guardian.pos)>5);
                GameScene.add(guardian,100);
                id=guardian.id();
                CoopFloorsTest.cross(game);
                assertTrue(game.stairs.hasParkedGuardian(owner));
                assertNull(Actor.findById(id));
                image=game.checkpoint();
            }
            try(CoopSession game=CoopSession.restore(image)) {
                Hero owner=game.hero(seat);
                assertTrue(game.stairs.hasParkedGuardian(owner));
                assertFalse(game.stairs.hasParkedGuardian(game.hero(1-seat)));
                SewerBeeTest.offer(game,seat);
                WandOfLivingEarth wand=owner.belongings.getItem(WandOfLivingEarth.class);
                int charge=wand.curCharges;
                int target=-1;
                for(int dir:com.watabou.utils.PathFinder.NEIGHBOURS8) {
                    int c=owner.pos+dir;
                    if(Dungeon.level.passable[c] && game.knowledge(owner).visible(c) && Actor.findChar(c)==null) {target=c;break;}
                }
                assertTrue(target>=0);
                assertFalse(CoopFloorsTest.step(game,ZAP,target,wand));
                assertEquals(charge,wand.curCharges);
                SewerSpecialActorTest.atGate(game,Dungeon.level.entrance());
                CoopFloorsTest.cross(game);
                assertEquals(1,Dungeon.depth);
                EarthGuardian guardian=WandOfLivingEarth.activeGuardian(owner);
                assertSame(Actor.findById(id),guardian);
                assertEquals(11,guardian.HP);
                assertFalse(game.stairs.hasParkedGuardian(owner));
            }
        }
    }

    @Test public void nearGuardiansTravelAndReturnWithTheirOriginalOwners() throws Exception {
        int[] ids=new int[2];
        Bundle save;
        try(CoopSession game=CoopSession.open(572,11,HeroClass.MAGE)) {
            game.join(22,HeroClass.MAGE);
            int exit=Dungeon.level.exit();
            SewerSpecialActorTest.atGate(game,exit);
            for(int seat=0;seat<2;seat++) {
                Hero hero=game.hero(seat);
                EarthGuardian guardian=new EarthGuardian();
                guardian.setInfo(hero,seat+1,10);
                int pos=-1;
                for(int offset:com.watabou.utils.PathFinder.NEIGHBOURS8) {
                    int c=hero.pos+offset;
                    if (Dungeon.level.passable[c] && Actor.findChar(c)==null && c!=exit) {pos=c;break;}
                }
                assertTrue(pos>=0);
                guardian.pos=pos;
                GameScene.add(guardian,100);
                ids[seat]=guardian.id();
            }
            CoopFloorsTest.cross(game);
            assertEquals(2,Dungeon.depth);
            for(int seat=0;seat<2;seat++) {
                EarthGuardian g=WandOfLivingEarth.activeGuardian(game.hero(seat));
                assertNotNull(g);
                assertEquals(ids[seat],g.id());
                assertFalse(game.stairs.hasParkedGuardian(game.hero(seat)));
            }
            save=game.checkpoint();
        }
        try (CoopSession game=CoopSession.restore(save)) {
            int entry=Dungeon.level.entrance();
            SewerSpecialActorTest.atGate(game,entry);
            CoopFloorsTest.cross(game);
            assertEquals(1,Dungeon.depth);
            for(int seat=0;seat<2;seat++) assertEquals(ids[seat],WandOfLivingEarth.activeGuardian(game.hero(seat)).id());
        }
    }

    @Test public void paidShotsAndPreservedStaffRestoreTwoIndependentGuardians() throws Exception {
        Bundle save;
        int[] ids = new int[2], hp = new int[2];
        long[] wands = new long[2];
        try (CoopSession game = CoopSession.open(572,11,HeroClass.MAGE)) {
            game.join(22,HeroClass.MAGE);
            Rat rat = CoopMageTest.encounter(game,0);
            rat.HT = rat.HP = 2000;
            Buff.prolong(rat,Paralysis.class,100);
            for (int seat=0;seat<2;seat++) {
                Hero hero = game.hero(seat);
                if (seat==1) TierGrowthTest.prepare(game,seat,HeroSubClass.BATTLEMAGE,Talent.WAND_PRESERVATION,2);
                WandOfLivingEarth wand = WandArtsTest.give(game,seat,new WandOfLivingEarth());
                wand.level(seat+2);
                wand.curCharges = wand.maxCharges;
                wands[seat] = game.ownership.identity(wand);
                MagesStaff staff = (MagesStaff)hero.belongings.weapon();
                if (seat==1) {
                    SewerBeeTest.offer(game,seat);
                    assertTrue(CoopFloorsTest.step(game,IMBUE,WandArtsTest.choice(game,seat,wand),staff));
                }
                for (int i=0;i<10 && WandOfLivingEarth.activeGuardian(hero)==null;i++) {
                    SewerBeeTest.offer(game,seat);
                    if (seat==1) {
                        // Give the second owner a separate line of fire past the first guardian.
                        int dest=hero.pos+Dungeon.level.width();
                        if (Actor.findChar(dest)==null && Dungeon.level.passable[dest]) rat.pos=dest;
                        game.observe(seat);
                        Dungeon.level.updateFieldOfView(hero,hero.fieldOfView);
                    }
                    int charges = wand.curCharges;
                    int before = rat.HP;
                    assertTrue("paid shot seat "+seat+" offer="+game.activeSeat()+" ownerPos="+hero.pos+" target="+rat.pos+" visible="+hero.fieldOfView[rat.pos]+" charges="+charges+" staff="+staff.imbuedWand(),CoopFloorsTest.step(game,ZAP,rat.pos,seat==1?staff:wand));
                    assertTrue(rat.HP<before);
                    assertEquals(charges-1,wand.curCharges);
                    assertTrue(hero.buff(RockArmor.class)!=null || WandOfLivingEarth.activeGuardian(hero)!=null);
                }
                EarthGuardian guardian = WandOfLivingEarth.activeGuardian(hero);
                assertNotNull(guardian);
                ids[seat] = guardian.id();
                assertSame(hero,guardian.owner());
                assertEquals(16+8*wand.buffedLvl(),guardian.HT);
            }
            assertNotEquals(ids[0],ids[1]);
            for (int seat=0;seat<2;seat++) {
                EarthGuardian guardian=(EarthGuardian)Actor.findById(ids[seat]);
                hp[seat]=guardian.HP;
                assertSame(game.hero(seat),CoopSession.summonerOf(guardian));
            }
            save=game.checkpoint();
        }
        try (CoopSession game=CoopSession.restore(save)) {
            for (int seat=0;seat<2;seat++) {
                Hero hero=game.hero(seat);
                EarthGuardian g = WandOfLivingEarth.activeGuardian(hero);
                assertEquals(ids[seat],g.id());
                assertEquals(hp[seat],g.HP);
                assertSame(hero,g.owner());
                assertEquals(wands[seat],game.ownership.identity(seat==0?hero.belongings.getItem(WandOfLivingEarth.class):((MagesStaff)hero.belongings.weapon()).imbuedWand()));
            }
        }
    }

    @Test public void blastAndBattlemageHealOnlyTheCastersGuardianAndWildMagicFires() {
        for (int seat=0;seat<2;seat++) for (int mode=0;mode<3;mode++) {
            try(CoopSession game=CoopSession.open(572,11,HeroClass.MAGE)) {
                game.join(22,HeroClass.MAGE);
                Rat rat=CoopMageTest.encounter(game,seat);
                Hero owner=game.hero(seat);
                WandOfLivingEarth wand=WandArtsTest.give(game,seat,new WandOfLivingEarth());
                MagesStaff staff=(MagesStaff)owner.belongings.weapon();
                rat.HT=rat.HP=700;
                Buff.prolong(rat,Paralysis.class,100);
                if (mode==2) {
                    TierGrowthTest.prepare(game,seat,HeroSubClass.BATTLEMAGE,Talent.WAND_PRESERVATION,2);
                    rat.pos=owner.pos+1;
                }
                if (mode!=1) {
                    SewerBeeTest.offer(game,seat);
                    assertTrue(CoopFloorsTest.step(game,IMBUE,WandArtsTest.choice(game,seat,wand),staff));
                }
                ClassArmor armor=mode==2 ? null : ArmorTalentsTest.invest(game,seat,mode,
                        mode==0 ? Talent.ELEMENTAL_POWER : Talent.WILD_POWER,1);
                EarthGuardian[] allies=new EarthGuardian[2];
                for(int s=0;s<2;s++) {
                    allies[s]=new EarthGuardian();
                    allies[s].setInfo(game.hero(s),2,1);
                    allies[s].pos=game.hero(s).pos-1;
                    GameScene.add(allies[s],100);
                }
                game.observe(seat);
                Dungeon.level.updateFieldOfView(owner, owner.fieldOfView);
                int before=rat.HP;
                float charges=wand.curCharges+wand.partialCharge;
                if (mode==2) {
                    for(int i=0;i<30 && allies[seat].HP==1;i++) {
                        SewerBeeTest.offer(game,seat);
                        assertTrue("melee owner="+owner.pos+" rat="+rat.pos+" hp="+owner.HP+" ratHP="+rat.HP+" offered="+game.activeSeat()+" sees="+owner.fieldOfView[rat.pos],CoopFloorsTest.step(game,ATTACK,rat.pos,null));
                    }
                } else {
                    SewerBeeTest.offer(game,seat);
                    float charge=armor.charge;
                    assertTrue(CoopFloorsTest.step(game,ARMOR_ABILITY,mode==0?owner.pos:rat.pos,armor));
                    assertTrue(armor.charge<charge);
                    if (mode==1) assertTrue(wand.curCharges+wand.partialCharge<charges);
                }
                assertTrue("paid damage mode="+mode,rat.HP<before);
                assertTrue("guardian healing mode="+mode,allies[seat].HP>1);
                assertEquals(1,allies[1-seat].HP);
            }
        }
    }
}
