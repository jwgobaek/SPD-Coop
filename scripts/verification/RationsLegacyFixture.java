package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion;
import com.shatteredpixel.shatteredpixeldungeon.lan.BuildRevision;
import com.watabou.utils.Bundle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import static org.junit.Assert.*;

/** Compile with the SYNC70 engine and its version of InsightFixture. */
public final class RationsLegacyFixture extends HeadlessDungeon {
    private static void write(Path out, int seat, String op) throws Exception {
        try(var g=CoopSession.open(572,11,HeroClass.CLERIC)) {
            g.join(22,HeroClass.CLERIC);
            var action=InsightFixture.stage(g,seat,op);
            Item source=null;
            var bag=g.hero(seat).belongings;
            if(op.startsWith("cast-")) source=bag.armor();
            else for(Item it:bag)
                if(it instanceof com.shatteredpixel.shatteredpixeldungeon.items.food.Blandfruit || it instanceof Potion || it instanceof Armor && it!=bag.armor()) source=it;
            assertNotNull(source);
            assertTrue(CoopFloorsTest.step(g,CoopSession.Action.valueOf(action.verb),action.cell,source));
            assertTrue(g.turn()>1);
            g.validateActorGraph();
            try(var file=Files.newOutputStream(out.resolve(op+"-"+seat+".bundle"),StandardOpenOption.CREATE_NEW)) {
                assertTrue(Bundle.write(g.checkpoint(),file));
            }
            System.out.printf("WRITER %s %d %s %s %s%n", BuildRevision.ID,seat,op,action.verb,source.getClass().getSimpleName());
        }
    }

    public static void main(String[] args) throws Exception {
        assertEquals("619ac46e715e",BuildRevision.ID);
        var env=new RationsLegacyFixture();
        env.temporary.create();
        env.startBackend();
        try {
            Path dir=Files.createDirectory(Path.of(args[0]));
            for(int seat=0;seat<2;seat++) for(String op:new String[]{"sunfruit","icy","feather","cleanse","dragon","gas",
                    "bulk","swift","metabolism","cast-FISHING_SPEAR","cast-FORESIGHT","cast-THIEVERY"})
                write(dir,seat,op);
        } finally {env.stopBackend();env.temporary.delete();}
    }
}
