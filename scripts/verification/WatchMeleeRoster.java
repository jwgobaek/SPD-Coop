import com.shatteredpixel.shatteredpixeldungeon.CoopSession;
import com.shatteredpixel.shatteredpixeldungeon.HeadlessDungeon;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

/** Compare the same fresh, unenchanted classes against two pinned game classpaths.
 * Action tests are still required to establish actual use for an admitted class. */
public final class WatchMeleeRoster extends HeadlessDungeon {
    public static void main(String[] args) throws Exception {
        WatchMeleeRoster fixture = new WatchMeleeRoster();
        fixture.temporary.create();
        fixture.startBackend();
        try {
            Set<String> names = new HashSet<>();
            int admitted = 0;
            var lines = Files.readAllLines(Path.of(args[0]));
            for (String row : lines.subList(1, lines.size())) {
                String type = row.split("\t")[0];
                if (!type.matches("[A-Za-z]+") || !names.add(type)) throw new IllegalArgumentException(type);
                String qualified = CoopSession.class.getPackageName() + ".items.weapon.melee." + type;
                Item item = Class.forName(qualified).asSubclass(Item.class).getDeclaredConstructor().newInstance();
                boolean supported = CoopSession.supportedWeaponAbility(item);
                System.out.println(type + " " + supported);
                if (supported) admitted++;
            }
            if (names.size()!=32) throw new AssertionError("Unexpected SYNC65 class list");
            System.out.println("admitted " + admitted);
        } finally {
            fixture.stopBackend();
            fixture.temporary.delete();
        }
    }
}
