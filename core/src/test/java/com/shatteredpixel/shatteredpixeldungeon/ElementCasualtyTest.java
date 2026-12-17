package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.Ankh;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.SummonElemental;
import com.watabou.utils.Bundle;
import org.junit.Test;

import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.ElementBindingTest.*;
import static org.junit.Assert.*;

/** Trial only. The lethal event is staged in the same manner as LivingEarthTest. */
public final class ElementCasualtyTest extends HeadlessDungeon {
    private static final String[] FORMS={"ice","shock","chaos","fire"};

    static SummonElemental spawn(CoopSession room,int seat,String form) {
        FieldSpellTest.stage(room,seat,"emberbind"+form);
        var hero=room.hero(seat);
        var spell=hero.belongings.getItem(SummonElemental.class);
        var ingredient=hero.belongings.getItem(reagent(form).getClass());
        assertTrue(step(room,IMBUE,RoseCompanionTest.index(hero,ingredient),spell));
        assertTrue(step(room,CALL_ELEMENTAL,0,spell));
        assertSame(hero,CoopSession.summonerOf(pet(room,seat)));
        assertEquals(5,spell.quantity());
        return spell;
    }

    @Test public void ownerLostOrRevived() {
        for(String form:FORMS) for(int seat=0;seat<2;seat++) for(boolean rescue:new boolean[]{false,true}) {
            Bundle image;
            int actor;
            try(var room=SkeletonInsertTest.room()) {
                spawn(room,seat,form);
                actor=pet(room,seat).id();
                if (rescue) MultiAlchemyTest.pick(room,seat,new Ankh());
                var hero=room.hero(seat);
                hero.damage(hero.HP+hero.shielding()+20,new Rat());
                room.finishEffects();
                assertEquals(rescue ? CoopSession.Life.DOWNED : CoopSession.Life.DEAD,room.life(seat));
                image=room.checkpoint();
            }
            try(var room=CoopSession.restore(image)) {
                var hero=room.hero(seat);
                SewerBeeTest.offer(room,1-seat);
                int before=room.preDeathHP(seat);
                assertEquals(rescue,step(room,REVIVE,hero.pos,null));
                assertEquals(rescue ? CoopSession.reviveHP(before,hero.HT) : 0,hero.HP);
                assertSame(pet(room,seat),Actor.findById(actor));
                assertSame(hero,CoopSession.summonerOf(pet(room,seat)));
                room.validateActorGraph();
                System.out.printf("CASUALTY %s seat=%d actor=%d rescued=%b hp=%d%n",form,seat,actor,rescue,hero.HP);
            }
        }
    }

    @Test public void defeatedElementalIsNotRecalled() {
        for(String form:FORMS) for(int seat=0;seat<2;seat++) {
            int old;
            Bundle saved;
            try(var room=SkeletonInsertTest.room()) {
                spawn(room,seat,form);
                var ally=pet(room,seat);
                old=ally.id();
                ally.damage(ally.HP+ally.shielding()+50,new Rat());
                room.finishEffects();
                assertFalse(ally.isAlive());
                saved=room.checkpoint();
            }
            try(var room=CoopSession.restore(saved)) {
                SewerBeeTest.offer(room,seat);
                assertNull(Actor.findById(old));
                var spell=room.hero(seat).belongings.getItem(SummonElemental.class);
                assertTrue(step(room,CALL_ELEMENTAL,0,spell));
                assertNotEquals(old,pet(room,seat).id());
                assertEquals(4,spell.quantity());
                assertSame(room.hero(seat),CoopSession.summonerOf(pet(room,seat)));
                System.out.printf("RESPAWN %s seat=%d old=%d new=%d%n",form,seat,old,pet(room,seat).id());
            }
        }
    }
}
