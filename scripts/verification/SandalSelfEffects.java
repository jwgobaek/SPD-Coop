package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Blindness;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.SandalsOfNature;
import com.shatteredpixel.shatteredpixeldungeon.plants.Mageroyal;
import com.shatteredpixel.shatteredpixeldungeon.plants.Plant;
import com.shatteredpixel.shatteredpixeldungeon.plants.Sungrass;
import com.watabou.utils.Bundle;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

/** Fresh-process checks of the two other self-target plant effects on the equipped sandals. */
public class SandalSelfEffects extends HeadlessDungeon {
    private static void write(Path path, int seat, boolean heal) throws Exception {
        try (CoopSession game = CoopSession.open(572, 11, HeroClass.WARRIOR)) {
            game.join(22, HeroClass.WARRIOR);
            FoodAndForesightTest.stage(game, seat, "sandalsroot");
            Hero wearer = game.hero(seat), partner = game.hero(1 - seat);
            SandalsOfNature shoes = wearer.belongings.getItem(SandalsOfNature.class);
            Plant.Seed ingredient = heal ? new Sungrass.Seed() : new Mageroyal.Seed();
            MultiAlchemyTest.pick(game, seat, ingredient);
            int slot = 0;
            for (Item item : wearer.belongings) {
                slot++;
                if (item == ingredient) break;
            }
            SewerBeeTest.offer(game, seat);
            assertTrue(CoopFloorsTest.step(game, FEED_SEED, slot, shoes));
            shoes.charge(wearer, 50);
            SewerBeeTest.offer(game, seat);
            wearer.HP = wearer.HT / 2;
            Buff.affect(wearer, Blindness.class, 100);
            Buff.affect(partner, Blindness.class, 100);
            assertEquals(100, shoes.charges());
            assertFalse(CoopFloorsTest.step(game, ROOT_SELF, partner.pos, shoes));
            assertTrue(CoopFloorsTest.step(game, ROOT_SELF, wearer.pos, shoes));
            assertEquals(heal ? 20 : 88, shoes.charges());
            assertNotNull(partner.buff(Blindness.class));
            assertNull(partner.buff(Sungrass.Health.class));
            assertEquals(heal, wearer.buff(Blindness.class) != null);
            assertEquals(heal, wearer.buff(Sungrass.Health.class) != null);
            try (OutputStream out = Files.newOutputStream(path, StandardOpenOption.CREATE_NEW)) {
                assertTrue(Bundle.write(game.checkpoint(), out));
            }
        }
    }

    private static void read(Path path, int seat, boolean heal) throws Exception {
        try (InputStream in = Files.newInputStream(path);
             CoopSession game = CoopSession.restore(Bundle.read(in))) {
            Hero wearer = game.hero(seat), partner = game.hero(1 - seat);
            SandalsOfNature shoes = wearer.belongings.getItem(SandalsOfNature.class);
            assertTrue(shoes.isEquipped(wearer));
            assertEquals(game.player(seat), game.ownership.owner(shoes));
            assertEquals(heal ? 20 : 88, shoes.charges());
            assertNotNull(partner.buff(Blindness.class));
            assertNull(partner.buff(Sungrass.Health.class));
            assertEquals(heal, wearer.buff(Blindness.class) != null);
            assertEquals(heal, wearer.buff(Sungrass.Health.class) != null);
            if (heal) {
                int before = wearer.HP, cell = wearer.pos;
                for (int t = 0; t < 12 && wearer.HP == before; t++) {
                    assertTrue(CoopFloorsTest.step(game, WAIT, 0, null));
                }
                assertEquals(cell, wearer.pos);
                assertTrue(wearer.HP > before);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        SandalSelfEffects fixture = new SandalSelfEffects();
        fixture.temporary.create();
        fixture.startBackend();
        try {
            int seat = Integer.parseInt(args[2]);
            boolean heal = args[3].equals("sungrass");
            if (!heal && !args[3].equals("mageroyal")) throw new IllegalArgumentException("Unknown seed");
            if (args[0].equals("write")) write(Path.of(args[1]), seat, heal);
            else if (args[0].equals("read")) read(Path.of(args[1]), seat, heal);
            else throw new IllegalArgumentException("Expected write or read");
            System.out.printf("PASS %s seat=%d seed=%s%n", args[0], seat, args[3]);
        } finally {
            fixture.stopBackend();
            fixture.temporary.delete();
        }
    }
}
