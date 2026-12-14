package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.darts.*;
import com.shatteredpixel.shatteredpixeldungeon.plants.Plant;

/** Direct tipping from the wearer's pack. No cauldron and no shared energy. */
public final class CoopDarts {
    private CoopDarts() {}

    public static boolean supported(Class<?> type) {
        return type==PoisonDart.class || type==BlindingDart.class || type==ChillingDart.class
                || type==ParalyticDart.class || type==ShockingDart.class;
    }

    public static String preview(Item seed) {
        Class<?> type=TippedDart.types.get(seed.getClass());
        return supported(type) ? type.getSimpleName().toLowerCase(java.util.Locale.ROOT) : null;
    }

    static boolean tip(CoopSession game, Hero hero, Item darts, int index, boolean all) {
        long player=game.playerOf(hero);
        var pack=hero.belongings.backpack;
        if (darts.getClass()!=Dart.class || !CoopSession.basicMissile(darts) || !pack.contains(darts)
                || game.ownership.owner(darts)!=player || index<1) return false;
        Item seed=null;
        for (Item candidate:hero.belongings) if (--index==0) { seed=candidate; break; }
        if (!(seed instanceof Plant.Seed) || preview(seed)==null || !pack.contains(seed)
                || game.ownership.owner(seed)!=player || darts.quantity()<1 || seed.quantity()<1) return false;
        int maximum=(int)Math.min(darts.quantity(), 2L*seed.quantity());
        if (all && maximum<=2) return false;
        int count=all ? maximum : Math.min(2,maximum);
        int used=count/2+count%2;
        // A split result may need a new owner's heap. Reject unsafe cells before spending.
        Heap floor=Dungeon.level.heaps.get(hero.pos);
        if (!CoopSession.supportedLanding(hero.pos) || floor!=null && floor.type!=Heap.Type.HEAP) return false;
        if (!all) seed.detach(pack);
        else if (used==seed.quantity()) seed.detachAll(pack);
        else seed.quantity(seed.quantity()-used);
        if (count==darts.quantity()) darts.detachAll(pack);
        else darts.quantity(darts.quantity()-count);
        TippedDart made=TippedDart.getTipped((Plant.Seed)seed,count);
        game.ownership.claim(made,player);
        if (!made.collect(pack)) Dungeon.level.drop(made,hero.pos);
        hero.spendAndNext(1f);
        return true;
    }
}
