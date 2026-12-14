package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.*;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Frost;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Paralysis;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Sheep;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.bombs.*;
import com.watabou.utils.Bundle;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Isolated native Recipe and scheduler. This probe bypasses the UI. Throwing stays isolated. */
public class EnhancedBombTest extends HeadlessDungeon {
    @Test public void enhancementsKeepTheirNativeClockAndPayload() throws Exception {
        for(int seat=0;seat<2;seat++) {
            int n=0;
            for(var entry:Bomb.EnhanceBomb.validIngredients.entrySet()) {
                int cell,actor,ratId;
                long id;
                Bundle state;
                try(var game=CavesInteriorTest.open(572)) {
                    game.beginFuseTrial();
                    var rat=CoopMageTest.encounter(game,seat);
                    ratId=rat.id();
                    cell=rat.pos;
                    var owner=game.hero(seat);
                    var recipe=new Bomb.EnhanceBomb();
                    var base=new Bomb();
                    var reagent=entry.getKey().getDeclaredConstructor().newInstance().identify();
                    var inputs=new ArrayList<Item>(List.of(base,reagent));
                    for(var it:inputs) {
                        assertTrue(it.collect(owner.belongings.backpack));
                        game.ownership.claim(it,game.player(seat));
                        assertFalse(game.ownership.allowed(it,game.player(1-seat)));
                        assertSame(it,it.detach(owner.belongings.backpack));
                    }
                    assertTrue(recipe.testIngredients(inputs));
                    int cost=recipe.cost(inputs);
                    assertEquals(new int[]{0,0,1,1,2,2,3,3,6,6}[n++],cost);
                    var bomb=(Bomb)recipe.brew(inputs);
                    assertEquals(entry.getValue(),bomb.getClass());
                    assertEquals(0,base.quantity());
                    assertEquals(0,reagent.quantity());
                    bomb.landInTrial(owner,cell);
                    actor=bomb.fuse.id();
                    id=game.ownership.identity(bomb);
                    state=game.checkpoint();
                }
                try(var game=CoopSession.restore(state)) {
                    var bomb=(Bomb)Dungeon.level.heaps.get(cell).peek();
                    assertEquals(entry.getValue(),bomb.getClass());
                    assertEquals(id,game.ownership.identity(bomb));
                    assertEquals(game.player(seat),game.ownership.owner(bomb));
                    assertSame(Actor.findById(actor),bomb.fuse);
                    var rat=Actor.findChar(cell);
                    assertEquals(ratId,rat.id());
                    int before=rat.HP;
                    for(int i=0;i<15 && bomb.fuse!=null;i++) SewerSpecialActorTest.waitOne(game);
                    assertNull(entry.getValue().getName(),Actor.findById(actor));
                    assertNull(Dungeon.level.heaps.get(cell));
                    if (bomb instanceof FrostBomb) assertTrue(Blob.volumeAt(cell,Freezing.class)>0 || rat.buff(Frost.class)!=null);
                    if (bomb instanceof Firebomb) assertTrue(Blob.volumeAt(cell,Fire.class)>0);
                    if (bomb instanceof FlashBangBomb) assertNotNull(rat.buff(Paralysis.class));
                    if (bomb instanceof SmokeBomb) assertTrue(Blob.volumeAt(cell,SmokeScreen.class)>0);
                    if (bomb instanceof WoollyBomb) assertTrue(Dungeon.level.mobs.stream().anyMatch(m->m instanceof Sheep));
                    if (bomb instanceof RegrowthBomb) assertTrue(Dungeon.level.plants.valueList().size()>0);
                    else assertTrue(entry.getValue().getName(),rat.HP<before);
                    state=game.checkpoint();
                }
                try(var game=CoopSession.restore(state)) {
                    assertNull(Actor.findById(actor));
                    assertNull(Dungeon.level.heaps.get(cell));
                    SewerSpecialActorTest.waitOne(game);
                }
            }
            assertEquals(10,n);
        }
    }
}
