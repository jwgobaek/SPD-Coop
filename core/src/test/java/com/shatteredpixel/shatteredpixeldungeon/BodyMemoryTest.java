package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Burning;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.cleric.Trinity;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.BodyForm.BodyFormBuff;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.ClassArmor;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Flow;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.watabou.utils.Bundle;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.AntiMagic;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Obfuscation;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfMagicMissile;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Camouflage;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Viscosity;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Invisibility;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Entanglement;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Thorns;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Bleeding;
import com.shatteredpixel.shatteredpixeldungeon.plants.Earthroot;
import org.junit.Test;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Charm;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Affection;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Stone;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Potential;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

public class BodyMemoryTest extends HeadlessDungeon {
    @Test public void flowChangesOnlyTheWearersWetSpeed() throws Exception { verify("FLOW"); }
    @Test public void brimstoneGrantsOnlyTheWearerBurningImmunity() throws Exception { verify("BRIMSTONE"); }

    @Test public void obfuscationRaisesOnlyTheWearersStealth() throws Exception { verify("OBFUSCATION"); }
    @Test public void antiMagicReducesOnlyTheReadersMagicDamage() throws Exception { verify("ANTIMAGIC"); }

    @Test public void camouflageConcealsOnlyTheTramplingReader() throws Exception { verify("CAMOUFLAGE"); }
    @Test public void viscosityDefersOnlyTheReadersDamage() throws Exception { verify("VISCOSITY"); }

    @Test public void entanglementGrantsTheWearerRootArmor() throws Exception { verify("ENTANGLEMENT"); }
    @Test public void thornsMakesTheHostileAttackerBleed() throws Exception { verify("THORNS"); }

    @Test public void potentialChargesOnlyTheWearersWand() throws Exception { verify("POTENTIAL"); }

    @Test public void affectionCharmsForTheWearer() throws Exception { verify("AFFECTION"); }
    @Test public void stoneUsesTheWearersEvasion() throws Exception { verify("STONE"); }

    @Test public void projectingExtendsOnlyTheWearersReach() throws Exception { verify("PROJECTING"); }
    @Test public void vampiricHealsTheActualAttacker() throws Exception { verify("VAMPIRIC"); }
    @Test public void venomousPoisonsTheActualTarget() throws Exception { verify("VENOMOUS"); }

    @Test public void kineticCarriesOverkillForItsOwner() throws Exception { verify("KINETIC"); }
    @Test public void vorpalBleedsOnlyTheTarget() throws Exception { verify("VORPAL"); }

    @Test public void bodyLuckMarksOnlyTheTarget() throws Exception { verify("LUCKY"); }
    @Test public void bodyEldritchFrightensWitnesses() throws Exception { verify("ELDRITCH"); }

    private void verify(String name) throws Exception {
        String old=System.setProperty("spd.selector.glyph",name);
        try {
            for(int seat=0;seat<2;seat++) {
                Bundle saved;
                int actor;
                try(var g=CoopSession.open(572,11,HeroClass.CLERIC)) {
                    g.join(22,HeroClass.CLERIC);
                    var rat=CoopMageTest.encounter(g,seat);
                    SewerBeeTest.offer(g,seat);
                    var pick=SealArtsTest.stage(g,"trinitybodyhistory",seat,rat);
                    var h=g.hero(seat);
                    var choice=SealArtsTest.stagedBody();
                    assertTrue(ProjectionChecks.decodedSeat(g,seat).source.rows.containsKey(choice.rowKey()));
                    assertFalse(ProjectionChecks.decodedSeat(g,1-seat).source.rows.containsKey(choice.rowKey()));
                    assertFalse(step(g,BODY_FORM,-999,h.belongings.artifact));
                    assertTrue(step(g,BODY_FORM,pick.cell,h.belongings.artifact));
                    assertTrue(SealArtsTest.published(g,"trinitybodyhistory",seat));
                    SewerBeeTest.offer(g,seat);
                    var armor=(ClassArmor)h.belongings.armor();
                    // A level-zero AntiMagic glyph can legitimately roll zero protection.
                    if (name.equals("ANTIMAGIC")) armor.upgrade(2);
                    float before=armor.charge;
                    var charger=h.buff(ClassArmor.Charger.class);
                    float chargeAt=Actor.now()+charger.cooldown();
                    float cost=Trinity.trinityChargeUsePerEffect(h,choice.effect);
                    assertTrue(step(g,ARMOR_ABILITY,h.pos,armor));
                    assertTrue(SealArtsTest.published(g,"trinity",seat));
                    float ticks=Actor.now()+charger.cooldown()-chargeAt;
                    assertTrue(ticks>=0 && ticks<=1);
                    assertEquals(before-cost+ticks*(100f/500f),armor.charge,0.001f);
                    actor=h.buff(BodyFormBuff.class).id();
                    saved=g.checkpoint();
                }
                try(var g=CoopSession.restore(saved)) {
                    var h=g.hero(seat);
                    assertEquals(actor,h.buff(BodyFormBuff.class).id());
                    assertTrue(SealArtsTest.published(g,"trinity",seat));
                    var peer=g.hero(1-seat);
                    if (name.matches("PROJECTING|VAMPIRIC|VENOMOUS|KINETIC|VORPAL|LUCKY|ELDRITCH")) {
                        var foe=CoopMageTest.encounter(g,seat);
                        var weapon=(com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon)h.belongings.weapon();
                        assertNull(peer.buff(BodyFormBuff.class));
                        if (name.equals("PROJECTING")) {
                            assertEquals(2,weapon.previewReach(h));
                            assertEquals(1,weapon.previewReach(peer));
                            foe.pos=h.pos+2;
                            assertTrue(h.canAttack(foe));
                        } else if (name.equals("LUCKY")) {
                            var mark=com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Lucky.LuckProc.class;
                            for(int i=0;i<160 && foe.buff(mark)==null;i++) weapon.proc(h,foe,1);
                            assertNotNull(foe.buff(mark));
                            assertNull(peer.buff(mark));
                        } else if (name.equals("ELDRITCH")) {
                            var witness=new com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat();
                            witness.pos=h.pos-1;
                            Dungeon.level.mobs.add(witness);
                            Actor.add(witness);
                            witness.fieldOfView=new boolean[Dungeon.level.length()];
                            witness.fieldOfView[h.pos]=true;
                            var fear=com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Terror.class;
                            for(int i=0;i<120 && witness.buff(fear)==null;i++) weapon.proc(h,foe,1);
                            assertEquals(h.id(),witness.buff(fear).object);
                            assertNull(peer.buff(fear));
                        } else if (name.equals("KINETIC")) {
                            foe.damage(weapon.proc(h,foe,foe.HT+12),h);
                            assertNotNull(h.buff(com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Kinetic.ConservedDamage.class));
                            assertNull(peer.buff(com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Kinetic.ConservedDamage.class));
                        } else if (name.equals("VORPAL")) {
                            for(int i=0;i<120 && foe.buff(com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Bleeding.class)==null;i++)
                                foe.damage(weapon.proc(h,foe,6),h);
                            assertNotNull(foe.buff(com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Bleeding.class));
                            assertNull(peer.buff(com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Bleeding.class));
                        } else if (name.equals("VAMPIRIC")) {
                            int other=peer.HP;
                            h.HP=1;
                            for (int i=0;i<120 && h.HP==1;i++) weapon.proc(h,foe,6);
                            assertEquals(4,h.HP);
                            assertEquals(other,peer.HP);
                        } else {
                            for(int i=0;i<120 && foe.buff(com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Poison.class)==null;i++)
                                weapon.proc(h,foe,6);
                            assertNotNull(foe.buff(com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Poison.class));
                            assertNull(peer.buff(com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Poison.class));
                        }
                        g.checkpoint();
                    } else if (name.equals("AFFECTION") || name.equals("STONE")) {
                        var foe=CoopMageTest.encounter(g,seat);
                        if (name.equals("AFFECTION")) {
                            assertTrue(h.glyphLevel(Affection.class)>=0);
                            for (int i=0;i<120 && foe.buff(Charm.class)==null;i++) h.belongings.armor().proc(foe,h,6);
                            assertEquals(h.id(),foe.buff(Charm.class).object);
                            assertEquals(-1,peer.glyphLevel(Affection.class));
                        } else {
                            assertTrue(h.glyphLevel(Stone.class)>=0);
                            assertTrue(h.belongings.armor().proc(foe,h,100)<100);
                            assertEquals(-1,peer.glyphLevel(Stone.class));
                        }
                    } else if (name.equals("POTENTIAL")) {
                        var own=new WandOfMagicMissile();
                        var other=new WandOfMagicMissile();
                        MultiAlchemyTest.pick(g,seat,own);
                        MultiAlchemyTest.pick(g,1-seat,other);
                        own.curCharges=other.curCharges=0;
                        assertTrue(h.glyphLevel(Potential.class)>=0);
                        assertEquals(-1,peer.glyphLevel(Potential.class));
                        var foe=new com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat();
                        for(int n=0;n<120 && own.curCharges==0;n++) h.belongings.armor().proc(foe,h,6);
                        assertTrue(own.curCharges>0);
                        assertEquals(0,other.curCharges);
                    } else if (name.equals("ENTANGLEMENT") || name.equals("THORNS")) {
                        var foe=new com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat();
                        boolean roots=name.equals("ENTANGLEMENT");
                        assertTrue(h.glyphLevel(roots?Entanglement.class:Thorns.class)>=0);
                        for(int i=0; i<100; i++) {
                            h.belongings.armor().proc(foe,h,6);
                            if (roots ? h.buff(Earthroot.Armor.class)!=null : foe.buff(Bleeding.class)!=null) break;
                        }
                        if (roots) assertNotNull(h.buff(Earthroot.Armor.class));
                        else assertNotNull(foe.buff(Bleeding.class));
                        assertNull(peer.buff(Earthroot.Armor.class));
                        assertNull(peer.buff(Bleeding.class));
                        assertEquals(-1,peer.glyphLevel(roots?Entanglement.class:Thorns.class));
                    } else if (name.equals("CAMOUFLAGE")) {
                        assertTrue(h.glyphLevel(Camouflage.class)>=0);
                        assertNull(h.buff(Invisibility.class));
                        Level.set(h.pos,Terrain.HIGH_GRASS);
                        com.shatteredpixel.shatteredpixeldungeon.levels.features.HighGrass.trample(Dungeon.level,h.pos);
                        assertNotNull(h.buff(Invisibility.class));
                        assertNull(peer.buff(Invisibility.class));
                        assertEquals(-1,peer.glyphLevel(Camouflage.class));
                    } else if (name.equals("VISCOSITY")) {
                        assertTrue(h.glyphLevel(Viscosity.class)>=0);
                        h.belongings.armor().proc(peer,h,6);
                        var tracker=h.buff(Viscosity.ViscosityTracker.class);
                        assertNotNull(tracker);
                        int immediate=tracker.deferDamage(6);
                        tracker.detach();
                        assertTrue(immediate<6);
                        assertEquals(6-immediate,h.buff(Viscosity.DeferedDamage.class).totalIncomingDMG());
                        assertNull(peer.buff(Viscosity.DeferedDamage.class));
                        assertEquals(-1,peer.glyphLevel(Viscosity.class));
                    } else if (name.equals("FLOW")) {
                        Level.set(h.pos,Terrain.EMPTY);
                        float dry=h.speed();
                        Level.set(h.pos,Terrain.WATER);
                        assertTrue(h.speed()>dry);
                        assertEquals(-1,peer.glyphLevel(Flow.class));
                    } else if (name.equals("OBFUSCATION")) {
                        assertEquals(-1,peer.glyphLevel(Obfuscation.class));
                        assertTrue(h.stealth()>peer.stealth());
                        assertEquals(Obfuscation.stealthBoost(h,h.glyphLevel(Obfuscation.class)),
                                h.stealth()-peer.stealth(),0.001f);
                    } else if (name.equals("ANTIMAGIC")) {
                        assertEquals(-1,peer.glyphLevel(AntiMagic.class));
                        int level=h.glyphLevel(AntiMagic.class);
                        assertTrue(level>=2);
                        int before=h.HP;
                        h.damage(8,new WandOfMagicMissile());
                        assertTrue(before-h.HP<=8-level);
                    } else {
                        assertTrue(h.isImmune(Burning.class));
                        assertFalse(peer.isImmune(Burning.class));
                    }
                    for (int n=0;n<110 && h.buff(BodyFormBuff.class)!=null;n++) assertTrue(step(g,WAIT,0,null));
                    assertNull(h.buff(BodyFormBuff.class));
                    assertEquals(-1,h.glyphLevel(Flow.class));
                    assertFalse(h.isImmune(Burning.class));
                    assertEquals(-1,h.glyphLevel(Obfuscation.class));
                    assertEquals(-1,h.glyphLevel(AntiMagic.class));
                    assertEquals(-1,h.glyphLevel(Camouflage.class));
                    assertEquals(-1,h.glyphLevel(Viscosity.class));
                    assertEquals(-1,h.glyphLevel(Entanglement.class));
                    assertEquals(-1,h.glyphLevel(Thorns.class));
                    assertEquals(-1,h.glyphLevel(Potential.class));
                    assertEquals(-1,h.glyphLevel(Affection.class));
                    assertEquals(-1,h.glyphLevel(Stone.class));
                }
            }
        } finally {
            if(old==null) System.clearProperty("spd.selector.glyph"); else System.setProperty("spd.selector.glyph",old);
        }
    }
}
