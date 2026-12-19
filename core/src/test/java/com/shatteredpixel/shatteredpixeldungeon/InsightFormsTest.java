package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Hunger;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.cleric.Trinity;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.SpiritForm;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.SpiritForm.SpiritFormBuff;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.ClassArmor;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.HolyTome;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.ChaliceOfBlood;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.shatteredpixel.shatteredpixeldungeon.TrinityDiscoveries.Choice;
import com.watabou.utils.Bundle;
import com.watabou.utils.Reflection;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;

public class InsightFormsTest extends HeadlessDungeon {
    public static StagedInput stage(CoopSession game, int seat, Choice choice, boolean cast) {
        var rat=CoopMageTest.encounter(game,seat);
        if (choice==Choice.THIEVERY) rat.pos=game.hero(seat).pos+1;
        SewerBeeTest.offer(game,seat);
        var hero=game.hero(seat);
        hero.lvl=30;
        // A tier-five hammer needs a late-game wielder for the damage fixture.
        if (choice==Choice.THROWING_HAMMER || choice==Choice.THROWING_BOLAS || choice==Choice.THROWING_KUNAI
                || choice==Choice.THROWING_JAVELIN || choice==Choice.THROWING_TOMAHAWK || choice==Choice.THROWING_TRIDENT) hero.STR=18;
        assertTrue(step(game,USE_CROWN,1,CrownAbilityTest.crown(game,seat,CoopSession.MaskTrial.OWNER)));
        SewerBeeTest.offer(game,seat);
        assertTrue(step(game,INVEST_TALENT,choice.form.ordinal(),null));
        var tome=(HolyTome)hero.belongings.artifact;
        tome.upgrade();
        tome.charge(hero,10);
        var reference=(Item)Reflection.newInstance(choice.effect);
        reference.identify();
        assertTrue(reference.collect(hero.belongings.backpack));
        game.ownership.claim(reference,game.player(seat));
        var select=SealArtsTest.historyInput(game,seat,reference,choice);
        if (!cast) return select;
        assertTrue(step(game,CoopSession.Action.valueOf(select.verb),select.cell,tome));
        SewerBeeTest.offer(game,seat);
        if (choice==Choice.HORN) hero.buff(Hunger.class).satisfy(-200);
        if(choice==Choice.FORESIGHT || choice==Choice.THIEVERY)
            return new StagedInput(game,"TRINITY_SPIRIT",rat.pos);
        return choice.form==Talent.MIND_FORM ? new StagedInput(game,"TRINITY_MIND",rat.pos)
                : new StagedInput(game,"TRINITY_SPIRIT",hero.pos);
    }

    @Test public void stoneHasNoPhysicalAmmunition() throws Exception { verify(Choice.THROWING_STONE); }
    @Test public void knifeHasNoPhysicalAmmunition() throws Exception { verify(Choice.THROWING_KNIFE); }
    @Test public void hornFeedsOnlyTheReader() throws Exception { verify(Choice.HORN); }
    @Test public void chaliceUsesTheReadersTalentAndExpires() throws Exception { verify(Choice.CHALICE); }

    @Test public void projectedSpike() throws Exception { verify(Choice.THROWING_SPIKE); }
    @Test public void projectedClub() throws Exception { verify(Choice.THROWING_CLUB); }
    @Test public void projectedSpear() throws Exception { verify(Choice.THROWING_SPEAR); }
    @Test public void projectedHammer() throws Exception { verify(Choice.THROWING_HAMMER); }

    @Test public void projectedBolas() throws Exception { verify(Choice.THROWING_BOLAS); }
    @Test public void projectedKunai() throws Exception { verify(Choice.THROWING_KUNAI); }
    @Test public void projectedJavelin() throws Exception { verify(Choice.THROWING_JAVELIN); }
    @Test public void projectedTomahawk() throws Exception { verify(Choice.THROWING_TOMAHAWK); }
    @Test public void projectedTrident() throws Exception { verify(Choice.THROWING_TRIDENT); }

    @Test public void projectedFishingSpear() throws Exception { verify(Choice.FISHING_SPEAR); }
    @Test public void scryFromMemory() throws Exception { verify(Choice.FORESIGHT); }
    @Test public void distractFromMemory() throws Exception { verify(Choice.THIEVERY); }

    @Test public void projectedDart() throws Exception { verify(Choice.THROWING_DART); }
    @Test public void projectedStar() throws Exception { verify(Choice.THROWING_STAR); }
    @Test public void spiritRoseSummonsOneAlly() throws Exception { verify(Choice.ROSE); }

    private void verify(Choice choice) throws Exception {
        for(int seat=0;seat<2;seat++) {
            StagedInput cast;
            Bundle save;
            try(var game=CoopSession.open(572,11,HeroClass.CLERIC)) {
                game.join(22,HeroClass.CLERIC);
                cast=stage(game,seat,choice,true);
                assertTrue(ProjectionChecks.decodedSeat(game,seat).source.rows.containsKey(choice.rowKey()));
                assertFalse(ProjectionChecks.decodedSeat(game,1-seat).source.rows.containsKey(choice.rowKey()));
            }
            try(var game=CoopSession.restore(cast.before)) {
                var hero=game.hero(seat);
                var peer=game.hero(1-seat);
                var armor=(ClassArmor)hero.belongings.armor();
                assertFalse(step(game,CoopSession.Action.valueOf(cast.verb),choice==Choice.FORESIGHT ? hero.pos : peer.pos,armor));
                // This assertion measures impact and ammo disposal. Isolate a hit,
                // as in the broken projectile fixture, without changing gameplay.
                if(choice.form==Talent.MIND_FORM && choice!=Choice.THROWING_STONE && choice!=Choice.THROWING_KNIFE)
                    com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff.prolong(
                            Actor.findChar(cast.cell),com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Paralysis.class,20);
                float before=armor.charge;
                if (choice==Choice.THIEVERY) {
                    assertFalse(step(game,TRINITY_SPIRIT,hero.pos+3,armor));
                    assertEquals(before,armor.charge,0f);
                }
                int hunger=hero.buff(Hunger.class).hunger();
                assertTrue(step(game,CoopSession.Action.valueOf(cast.verb),cast.cell,armor));
                assertEquals(before-Trinity.trinityChargeUsePerEffect(hero,choice.effect),armor.charge,1f);
                assertNull(peer.buff(SpiritFormBuff.class));
                if(choice.form==Talent.MIND_FORM) {
                    var rat=(Rat)Actor.findChar(cast.cell);
                    assertTrue(rat.HP<rat.HT);
                    assertNull(Dungeon.level.heaps.get(rat.pos));
                    assertNull(rat.buff(com.shatteredpixel.shatteredpixeldungeon.actors.buffs.PinCushion.class));
                } else if(choice==Choice.THIEVERY) {
                    assertNotNull(Actor.findChar(cast.cell).buff(com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Cripple.class));
                    assertNull(peer.buff(com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Cripple.class));
                } else if(choice==Choice.FORESIGHT) {
                    assertNotNull(hero.buff(com.shatteredpixel.shatteredpixeldungeon.items.artifacts.TalismanOfForesight.CharAwareness.class));
                    assertNull(peer.buff(com.shatteredpixel.shatteredpixeldungeon.items.artifacts.TalismanOfForesight.CharAwareness.class));
                } else if(choice==Choice.ROSE) {
                    assertEquals(1,Dungeon.level.mobs.stream().filter(m->m instanceof com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Wraith
                            && m.HT==52 && m.alignment==hero.alignment).count());
                } else if(choice==Choice.HORN) {
                    assertTrue(hero.buff(Hunger.class).hunger()<hunger);
                    assertNull(hero.buff(SpiritFormBuff.class));
                } else {
                    assertTrue(hero.buff(SpiritFormBuff.class).artifact() instanceof ChaliceOfBlood);
                    assertEquals(4,SpiritForm.artifactLevel(hero));
                    assertEquals(2,SpiritForm.artifactLevel(peer));
                }
                save=game.checkpoint();
            }
            try(var game=CoopSession.restore(save)) {
                var hero=game.hero(seat);
                assertTrue(((Trinity)hero.armorAbility).hasForm(choice.form));
                if(choice==Choice.ROSE)
                    assertEquals(1,Dungeon.level.mobs.stream().filter(m->m instanceof com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Wraith
                            && m.HT==52 && m.alignment==hero.alignment).count());
                if(choice==Choice.CHALICE) {
                    assertNotNull(hero.buff(SpiritFormBuff.class));
                    for(int tick=0;tick<48;tick++) assertTrue(step(game,WAIT,0,null));
                    assertNull(hero.buff(SpiritFormBuff.class));
                }
                game.validateActorGraph();
            }
        }
    }
}
