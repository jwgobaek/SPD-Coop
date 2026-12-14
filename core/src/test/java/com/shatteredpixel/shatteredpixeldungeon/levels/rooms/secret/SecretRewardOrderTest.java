package com.shatteredpixel.shatteredpixeldungeon.levels.rooms.secret;

import com.shatteredpixel.shatteredpixeldungeon.HeadlessDungeon;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.*;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.*;
import com.watabou.utils.Random;
import org.junit.Test;

import java.util.HashMap;
import static org.junit.Assert.*;

public class SecretRewardOrderTest extends HeadlessDungeon {
    @Test public void bothRoomsKeepEveryWeightAndDrawOncePerRewardWithoutReplacement() {
        verify(SecretLaboratoryRoom.weights(false), SecretLaboratoryRoom.weights(true),
                PotionOfHealing.class, PotionOfMindVision.class, PotionOfFrost.class,
                PotionOfLiquidFlame.class, PotionOfToxicGas.class, PotionOfHaste.class,
                PotionOfInvisibility.class, PotionOfLevitation.class, PotionOfParalyticGas.class,
                PotionOfPurity.class, PotionOfExperience.class);
        verify(SecretLibraryRoom.weights(false), SecretLibraryRoom.weights(true),
                ScrollOfIdentify.class, ScrollOfRemoveCurse.class, ScrollOfMirrorImage.class,
                ScrollOfRecharging.class, ScrollOfTeleportation.class, ScrollOfLullaby.class,
                ScrollOfMagicMapping.class, ScrollOfRage.class, ScrollOfRetribution.class,
                ScrollOfTerror.class, ScrollOfTransmutation.class);
    }

    private static <T> void verify(HashMap<T,Float> nativeWeights, HashMap<T,Float> ordered, Class<?>... classes) {
        assertEquals(nativeWeights,ordered);
        assertArrayEquals(classes,ordered.keySet().toArray());
        for (int seed=0;seed<128;seed++) {
            float[] weights={1,2,3,3,3,4,4,4,4,4,6};
            Class<?>[] reference=new Class<?>[3];
            long following;
            Random.pushGenerator(seed);
            try {
                for (int i=0;i<reference.length;i++) {
                    int pick=Random.chances(weights);
                    reference[i]=classes[pick];
                    weights[pick]=0;
                }
                following=Random.Long();
            } finally { Random.popGenerator(); }
            var sample=new java.util.LinkedHashMap<>(ordered);
            Random.pushGenerator(seed);
            try {
                for (var expected:reference) {
                    T chosen=Random.chances(sample);
                    assertEquals(expected, chosen);
                    sample.put(chosen,0f);
                }
                assertEquals(following,Random.Long());
            } finally { Random.popGenerator(); }
        }
    }
}
