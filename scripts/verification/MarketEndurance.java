package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfFrost;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.SummonElemental;
import com.shatteredpixel.shatteredpixeldungeon.lan.MixedRoomStability;
import static org.junit.Assert.assertTrue;

/** Opt-in isolated fixture. No changes once the first request is accepted. */
public final class MarketEndurance {
    private static void supply(CoopSession room) {
        room.beginElementalTrial();
        boolean imbue = !Boolean.getBoolean("stability.untypedSummon");
        System.out.println("ELEMENT_FIXTURE frostReagent="+imbue);
        for (int seat=0;seat<2;seat++) {
            Item stack = new SummonElemental().quantity(6);
            Item[] materials = imbue ? new Item[]{stack,new PotionOfFrost().identify(false)} : new Item[]{stack};
            for (Item item : materials) {
                assertTrue(item.collect(room.hero(seat).belongings.backpack));
                room.ownership.claim(item,room.player(seat));
            }
        }
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("stability.timedMine","true");
        System.setProperty("stability.compound","true");
        System.setProperty("stability.partyCare","true");
        MixedRoomStability.furnish = MarketEndurance::supply;
        try { MixedRoomStability.main(args); }
        finally { MixedRoomStability.furnish=null; }
    }
}
