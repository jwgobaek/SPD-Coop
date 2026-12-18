package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.*;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Bundle;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class EnvironmentOrderTest extends HeadlessDungeon {
    private static final List<Class<? extends Blob>> TYPES = Arrays.asList(
            Web.class, ToxicGas.class, SmokeScreen.class, ParalyticGas.class, Freezing.class, Fire.class);

    private Bundle mixed(int seat, boolean duplicate) {
        try (var room = SkeletonInsertTest.room()) {
            int base = CoopMageTest.encounter(room, seat).pos;
            for (var type : TYPES) GameScene.add(Blob.seed(base, 3, type));
            var runtime = new ArrayList<>(Dungeon.level.blobs.values());
            var state = room.checkpoint();
            assertEquals(runtime, new ArrayList<>(Dungeon.level.blobs.values()));
            var legacy = new ArrayList<>(runtime);
            Collections.reverse(legacy);
            if (duplicate) legacy.add(legacy.get(0));
            else {
                var expected = records(state);
                assertTrue(expected.size() >= TYPES.size());
                Collections.sort(expected);
                assertEquals(expected, records(state));
            }
            state.getBundle("floor").put("blobs", legacy);
            return state;
        }
    }

    private List<String> records(Bundle state) {
        List<String> out = new ArrayList<>();
        for (Bundle blob : state.getBundle("floor").getBundleArray("blobs")) {
            out.add(blob.getString("__className")+"#"+blob.getInt("id")+"#"+blob.getFloat("time")
                    +"#"+blob.getInt("start")+"#"+Arrays.toString(blob.getIntArray("cur")));
        }
        return out;
    }

    @Test public void mixedEffectsRetainIdentityAfterUnorderedLegacyReadAndFirstTick() {
        for (int seat=0; seat<2; seat++) {
            Bundle state = mixed(seat, false);
            var expected = records(state);
            Collections.sort(expected);
            Bundle post;
            try (var room = CoopSession.restore(state)) {
                assertEquals(expected, records(room.checkpoint()));
                room.validateActorGraph();
                assertTrue(CoopFloorsTest.step(room, CoopSession.Action.WAIT, 0, null));
                post = room.checkpoint();
            }
            try (var room = CoopSession.restore(post)) {
                assertEquals(records(post), records(room.checkpoint()));
                room.validateActorGraph();
            }
        }
    }

    @Test public void duplicateBlobCannotSilentlyReplaceAnActor() {
        var state = mixed(0, true);
        try (var ignored = CoopSession.restore(state)) {
            fail("duplicate effect accepted");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("Duplicate"));
        }
        assertNull(Dungeon.coop);
    }
}
