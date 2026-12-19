package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Swiftness;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.HolyTome;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.Ring;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfHaste;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfMight;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfAccuracy;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfEvasion;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfEnergy;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfFuror;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfTenacity;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfLightning;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Blazing;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Blocking;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Chilling;
import com.shatteredpixel.shatteredpixeldungeon.journal.Catalog;
import com.watabou.utils.Bundlable;
import com.watabou.utils.Bundle;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;

/** Native types personally witnessed by one player. Class names on disk are data, never loaded by reflection. */
public final class TrinityDiscoveries {
    public enum Choice {
        CHILLING(-101, Talent.BODY_FORM, Chilling.class),
        SWIFTNESS(-102, Talent.BODY_FORM, Swiftness.class),
        LIGHTNING(-103, Talent.MIND_FORM, WandOfLightning.class),
        HASTE(-104, Talent.SPIRIT_FORM, RingOfHaste.class),
        BLAZING(-105, Talent.BODY_FORM, Blazing.class),
        BLOCKING(-106, Talent.BODY_FORM, Blocking.class),
        MAGIC_MISSILE(-107, Talent.MIND_FORM, com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfMagicMissile.class),
        FROST(-108, Talent.MIND_FORM, com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfFrost.class),
        FIREBLAST(-109, Talent.MIND_FORM, com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfFireblast.class),
        PRISMATIC_LIGHT(-110, Talent.MIND_FORM, com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfPrismaticLight.class),
        BLOOMING(-111, Talent.BODY_FORM, com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Blooming.class),
        DISINTEGRATION(-112, Talent.MIND_FORM, com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfDisintegration.class),
        TRANSFUSION(-113, Talent.MIND_FORM, com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfTransfusion.class),
        CORRUPTION(-114, Talent.MIND_FORM, com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfCorruption.class),
        ACCURACY(-115, Talent.SPIRIT_FORM, RingOfAccuracy.class),
        EVASION(-116, Talent.SPIRIT_FORM, RingOfEvasion.class),
        ENERGY(-117, Talent.SPIRIT_FORM, RingOfEnergy.class),
        FUROR(-118, Talent.SPIRIT_FORM, RingOfFuror.class),
        TENACITY(-119, Talent.SPIRIT_FORM, RingOfTenacity.class),
        MIGHT(-120, Talent.SPIRIT_FORM, RingOfMight.class),
        LIVING_EARTH(-121, Talent.MIND_FORM, com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfLivingEarth.class),
        REGROWTH(-122, Talent.MIND_FORM, com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfRegrowth.class),
        WARDING(-123, Talent.MIND_FORM, com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfWarding.class),
        ARCANA(-124, Talent.SPIRIT_FORM, com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfArcana.class),
        ELEMENTS(-125, Talent.SPIRIT_FORM, com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfElements.class),
        FORCE(-126, Talent.SPIRIT_FORM, com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfForce.class),
        SHARPSHOOTING(-127, Talent.SPIRIT_FORM, com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfSharpshooting.class),
        WEALTH(-128, Talent.SPIRIT_FORM, com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfWealth.class),
        FLOW(-129, Talent.BODY_FORM, com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Flow.class),
        BRIMSTONE(-130, Talent.BODY_FORM, com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Brimstone.class),
        OBFUSCATION(-131, Talent.BODY_FORM, com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Obfuscation.class),
        ANTIMAGIC(-132, Talent.BODY_FORM, com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.AntiMagic.class),
        CAMOUFLAGE(-133, Talent.BODY_FORM, com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Camouflage.class),
        VISCOSITY(-134, Talent.BODY_FORM, com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Viscosity.class),
        ENTANGLEMENT(-135, Talent.BODY_FORM, com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Entanglement.class),
        THORNS(-136, Talent.BODY_FORM, com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Thorns.class),
        POTENTIAL(-137, Talent.BODY_FORM, com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Potential.class),
        AFFECTION(-138, Talent.BODY_FORM, com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Affection.class),
        STONE(-139, Talent.BODY_FORM, com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Stone.class),
        PROJECTING(-140, Talent.BODY_FORM, com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Projecting.class),
        VAMPIRIC(-141, Talent.BODY_FORM, com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Vampiric.class),
        VENOMOUS(-142, Talent.BODY_FORM, com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Venomous.class),
        THROWING_STONE(-143, Talent.MIND_FORM, com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.ThrowingStone.class),
        THROWING_KNIFE(-144, Talent.MIND_FORM, com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.ThrowingKnife.class),
        CHALICE(-145, Talent.SPIRIT_FORM, com.shatteredpixel.shatteredpixeldungeon.items.artifacts.ChaliceOfBlood.class),
        HORN(-146, Talent.SPIRIT_FORM, com.shatteredpixel.shatteredpixeldungeon.items.artifacts.HornOfPlenty.class),
        THROWING_SPIKE(-147, Talent.MIND_FORM, com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.ThrowingSpike.class),
        THROWING_CLUB(-148, Talent.MIND_FORM, com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.ThrowingClub.class),
        THROWING_SPEAR(-149, Talent.MIND_FORM, com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.ThrowingSpear.class),
        THROWING_HAMMER(-150, Talent.MIND_FORM, com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.ThrowingHammer.class),
        THROWING_BOLAS(-151, Talent.MIND_FORM, com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.Bolas.class),
        THROWING_KUNAI(-152, Talent.MIND_FORM, com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.Kunai.class),
        THROWING_JAVELIN(-153, Talent.MIND_FORM, com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.Javelin.class),
        THROWING_TOMAHAWK(-154, Talent.MIND_FORM, com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.Tomahawk.class),
        THROWING_TRIDENT(-155, Talent.MIND_FORM, com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.Trident.class),
        KINETIC(-156, Talent.BODY_FORM, com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Kinetic.class),
        VORPAL(-157, Talent.BODY_FORM, com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Vorpal.class),
        FISHING_SPEAR(-158, Talent.MIND_FORM, com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.FishingSpear.class),
        FORESIGHT(-159, Talent.SPIRIT_FORM, com.shatteredpixel.shatteredpixeldungeon.items.artifacts.TalismanOfForesight.class),
        THIEVERY(-160, Talent.SPIRIT_FORM, com.shatteredpixel.shatteredpixeldungeon.items.artifacts.MasterThievesArmband.class),
        LUCKY(-161, Talent.BODY_FORM, com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Lucky.class),
        ELDRITCH(-162, Talent.BODY_FORM, com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Eldritch.class),
        THROWING_DART(-163, Talent.MIND_FORM, com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.darts.Dart.class),
        THROWING_STAR(-164, Talent.MIND_FORM, com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.Shuriken.class),
        ROSE(-165, Talent.SPIRIT_FORM, com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose.class);

        public final int target;
        public final Talent form;
        public final Class<? extends Bundlable> effect;

        Choice(int target, Talent form, Class<? extends Bundlable> effect) {
            this.target = target;
            this.form = form;
            this.effect = effect;
        }

        public String rowKey() { return "discovery" + (-target); }

        public boolean matches(Item item) {
            return item.isIdentified() && (effect == item.getClass() || effect == inscription(item));
        }
    }

    private static final Set<String> NATIVE_TYPES = new HashSet<>();
    static {
        for (Catalog group : Arrays.asList(Catalog.ENCHANTMENTS, Catalog.GLYPHS, Catalog.WANDS,
                Catalog.THROWN_WEAPONS, Catalog.TIPPED_DARTS, Catalog.RINGS, Catalog.ARTIFACTS)) {
            for (Class<?> type : group.items()) if (type != HolyTome.class) NATIVE_TYPES.add(type.getName());
        }
    }

    public static boolean supportsSpiritRing(Ring ring) {
        for (Choice choice : Choice.values()) {
            if (choice.form == Talent.SPIRIT_FORM && choice.effect == ring.getClass()) return true;
        }
        return false;
    }

    private final Set<String> seen = new TreeSet<>();

    private static Class<?> inscription(Item item) {
        if (item instanceof Armor && ((Armor)item).glyph != null) return ((Armor)item).glyph.getClass();
        if (item instanceof Weapon && ((Weapon)item).enchantment != null) return ((Weapon)item).enchantment.getClass();
        return null;
    }

    void witness(Item item) {
        if (!item.isIdentified()) return;
        record(item.getClass());
        record(inscription(item));
    }

    void record(Class<?> type) {
        if (type != null && NATIVE_TYPES.contains(type.getName())) seen.add(type.getName());
    }

    public boolean knows(Choice choice) { return seen.contains(choice.effect.getName()); }
    boolean isEmpty() { return seen.isEmpty(); }

    void save(Bundle bundle, String key) { bundle.put(key, seen.toArray(new String[0])); }

    void restore(Bundle bundle, String key) {
        if (!bundle.contains(key)) throw new IllegalArgumentException("Missing discovery history");
        String[] names = bundle.getStringArray(key);
        if (names == null || names.length > NATIVE_TYPES.size()) throw new IllegalArgumentException("Invalid discovery count");
        // A rejected destination reloads the checkpoint into this same
        // session. Validate the incoming history separately from live data.
        Set<String> incoming=new TreeSet<>();
        for (String name : names) {
            if (!NATIVE_TYPES.contains(name) || !incoming.add(name)) throw new IllegalArgumentException("Invalid discovered type");
        }
        seen.clear();
        seen.addAll(incoming);
    }
}
