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
import org.junit.Test;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

public class BodyMemoryTest extends HeadlessDungeon {
    @Test public void flowChangesOnlyTheWearersWetSpeed() throws Exception { verify("FLOW"); }
    @Test public void brimstoneGrantsOnlyTheWearerBurningImmunity() throws Exception { verify("BRIMSTONE"); }

    @Test public void obfuscationRaisesOnlyTheWearersStealth() throws Exception { verify("OBFUSCATION"); }
    @Test public void antiMagicReducesOnlyTheReadersMagicDamage() throws Exception { verify("ANTIMAGIC"); }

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
                    if (name.equals("FLOW")) {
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
                }
            }
        } finally {
            if(old==null) System.clearProperty("spd.selector.glyph"); else System.setProperty("spd.selector.glyph",old);
        }
    }
}
