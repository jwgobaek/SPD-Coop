package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.BodyForm.BodyFormBuff;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.ClassArmor;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.HolyTome;
import com.watabou.utils.Bundle;
import org.junit.Test;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

/** Isolated registration experiment. Requires a test-only registry on the class path. */
public final class FormFrontier extends HeadlessDungeon {
    @Test public void candidateHistory() {
        var choice=TrinityDiscoveries.Choice.valueOf(System.getProperty("candidate"));
        boolean body=choice.form==Talent.BODY_FORM;
        for(int seat=0;seat<2;seat++) {
            Bundle save;
            try(var room=CoopSession.open(572,11,HeroClass.CLERIC)) {
                room.join(22,HeroClass.CLERIC);
                SewerBeeTest.offer(room,seat);
                StagedInput pick=body
                        ?SealArtsTest.stage(room,"trinitybodyhistory",seat,CoopMageTest.encounter(room,seat))
                        :InsightFormsTest.stage(room,seat,choice,false);
                assertTrue(room.discoveries(seat).knows(choice));
                assertFalse(room.discoveries(1-seat).knows(choice));
                var hero=room.hero(seat);
                var book=(HolyTome)hero.belongings.artifact;
                assertTrue(CoopFloorsTest.step(room,body?BODY_FORM:SPIRIT_FORM,pick.cell,book));
                SewerBeeTest.offer(room,seat);
                save=room.checkpoint();
            }
            try(var room=CoopSession.restore(save)) {
                var h=room.hero(seat);
                var armor=(ClassArmor)h.belongings.armor();
                float charge=armor.charge;
                long turn=room.turn();
                assertEquals(body,CoopFloorsTest.step(room,body?ARMOR_ABILITY:TRINITY_SPIRIT,h.pos,armor));
                if(body) {
                    assertTrue(armor.charge<charge);
                    assertEquals(choice.effect,h.buff(BodyFormBuff.class).enchant().getClass());
                } else {
                    assertEquals(charge,armor.charge,0f);
                    assertEquals(turn,room.turn());
                }
                assertNull(room.hero(1-seat).buff(BodyFormBuff.class));
                System.out.printf("ISOLATED choice=%s seat=%d accepted=%b used=%.1f%n",choice,seat,body,charge-armor.charge);
                save=room.checkpoint();
            }
            try(var room=CoopSession.restore(save)) {
                if(body) {
                    var h=room.hero(seat);
                    assertEquals(choice.effect,h.buff(BodyFormBuff.class).enchant().getClass());
                }
                assertTrue(CoopFloorsTest.step(room,WAIT,0,null));
            }
        }
    }
}
