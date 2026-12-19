package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Blindness;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.TormentedSpirit;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.UnstableSpellbook;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.*;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.*;
import com.watabou.utils.Bundle;
import com.watabou.utils.Reflection;

import com.shatteredpixel.shatteredpixeldungeon.items.spells.UnstableSpell;

import java.util.Locale;

/** A single unfinished read on the offered turn. Never use InventoryScroll's static UI state. */
public final class CoopReading {
    private enum Phase { KNOWN, CONSUMED, CHOICE, ANONYMOUS, SPELL }
    private final long source;
    private final int reader;
    private final Class<? extends Scroll> type;
    private final Phase phase;
    private final long consumed;
    private long proposal;
    private boolean declined;

    boolean pendingPassage() { return proposal > 0 && !declined; }
    int destination() { return ScrollOfPassage.destination(Dungeon.depth); }
    boolean teleportChoice() { return choosing() && type == ScrollOfTeleportation.class; }

    boolean propose(CoopSession game, Hero hero, long actionId) {
        if (actionId <= 0 || proposal != 0 || !teleportChoice() || !offersExotic(game, hero)
                || !game.stairs.canReturn(destination())) return false;
        proposal = actionId;
        game.stairs.cancel();
        return true;
    }

    void decline() { declined = true; }

    void completePassage(CoopSession game, Hero reader) {
        UnstableSpellbook book = (UnstableSpellbook)owned(game, reader, source);
        Scroll effect = book.empower(new ScrollOfTeleportation());
        book.checkForArtifactProc(reader, effect);
        effect.finishReading(reader);
        Talent.onArtifactUsed(reader);
        game.stairs.returnToEntrance(game.activeSeat(), destination());
    }

    // Only an isolated trial may settle a paid draw that cannot possibly be cast.
    public boolean exhausted(CoopSession game, Hero hero) {
        return game.bookTrial() && choosing() && !pendingPassage() && !supported(hero, false)
                && !(offersExotic(game, hero) && supported(hero, true));
    }

    void finishBlocked(Hero hero) {
        Scroll effect = Reflection.newInstance(type);
        anonymous(effect);
        effect.finishReading(hero);
        Talent.onArtifactUsed(hero);
    }

    void savePassage(Bundle state) {
        if (proposal == 0) return;
        Bundle vote = new Bundle();
        vote.put("action", proposal);
        vote.put("from", Dungeon.depth);
        vote.put("branch", Dungeon.branch);
        vote.put("destination", destination());
        vote.put("declined", declined);
        state.put("passage", vote);
        state.put("schema", 30);
    }

    void restorePassage(CoopSession game, Hero hero, Bundle vote) {
        if (!game.bookTrial() || !teleportChoice() || !offersExotic(game,hero)
                || vote.getLong("action") <= 0 || vote.getInt("from") != Dungeon.depth
                || !vote.contains("branch") || vote.getInt("branch") != 0 || Dungeon.branch != 0
                || vote.getInt("destination") != destination() || !vote.contains("declined"))
            throw new IllegalArgumentException("Invalid Passage vote");
        proposal = vote.getLong("action");
        declined = vote.getBoolean("declined");
    }

    private CoopReading(Hero hero, long source, Class<? extends Scroll> type, Phase phase, long consumed) {
        this.reader = hero.id();
        this.source = source;
        this.type = type;
        this.phase = phase;
        this.consumed = consumed;
    }

    // Keep the original draw space, including outcomes with no supported room action.
    private static final Class<?>[] DRAWS = {
            ScrollOfRemoveCurse.class, ScrollOfIdentify.class, ScrollOfMirrorImage.class,
            ScrollOfTerror.class, ScrollOfMagicMapping.class, ScrollOfLullaby.class, ScrollOfRage.class,
            ScrollOfRecharging.class, ScrollOfTeleportation.class, ScrollOfRetribution.class
    };

    private static boolean inventory(Class<?> type) {
        return type == ScrollOfRemoveCurse.class || type == ScrollOfIdentify.class;
    }

    static boolean readable(Hero hero, Item source) {
        UnstableSpellbook.bookRecharge curse = hero.buff(UnstableSpellbook.bookRecharge.class);
        return hero.buff(Blindness.class) == null && hero.buff(MagicImmune.class) == null
                && (curse == null || !curse.isCursed() || source instanceof ScrollOfRemoveCurse
                    || source instanceof ScrollOfAntiMagic);
    }

    // Preflight the whole relevant draw space before paying or consuming RNG.
    // Never reroll an unsafe effect or let a rejection reveal the chosen page.
    static boolean canCastSpell(CoopSession game, Hero hero, Item item) {
        if (!game.elementalTrial() || item.getClass()!=UnstableSpell.class
                || !hero.belongings.backpack.contains(item) || game.ownership.owner(item)!=game.playerOf(hero)
                || hero.buff(MagicImmune.class)!=null || !safeTargets(hero, ScrollOfTeleportation.class)) return false;
        return hero.visibleEnemies()==0 || (safeTargets(hero, ScrollOfRetribution.class)
                && safeTargets(hero, ScrollOfMirrorImage.class));
    }

    static CoopReading castSpell(CoopSession game, Hero hero, Item item) {
        long stack=game.ownership.identity(item);
        Item unit=item.detach(hero.belongings.backpack);
        if (unit==null) throw new IllegalStateException("Missing spell unit");
        long spent=game.ownership.identity(unit);
        Scroll effect=UnstableSpell.drawForRoom(hero);
        if (inventory(effect.getClass()) || effect instanceof ScrollOfTransmutation) {
            if (cleanseSpirit(hero,effect,false)) return null;
            return new CoopReading(hero,stack,effect.getClass(),Phase.SPELL,spent);
        }
        if (!resolve(hero,effect)) throw new IllegalStateException("Unresolved spell draw");
        return null;
    }

    static boolean instant(Class<?> type) {
        return type == ScrollOfTeleportation.class || type == ScrollOfPrismaticImage.class
                || type == ScrollOfChallenge.class || type == ScrollOfRetribution.class || type == ScrollOfPsionicBlast.class
                || type == ScrollOfRage.class || type == ScrollOfTerror.class || type == ScrollOfDread.class
                || type == ScrollOfMagicMapping.class || type == ScrollOfLullaby.class || type == ScrollOfRecharging.class
                || type == ScrollOfAntiMagic.class || type == ScrollOfMysticalEnergy.class
                || type == ScrollOfForesight.class || type == ScrollOfDivination.class || type == ScrollOfMirrorImage.class;
    }

    private static boolean safeTargets(Hero hero, Class<?> type) {
        if (type == ScrollOfTeleportation.class) return ScrollOfTeleportation.safeForParty(hero);
        if (type == ScrollOfMirrorImage.class) return ScrollOfMirrorImage.supportsImages(hero);
        if (type == ScrollOfRetribution.class || type == ScrollOfPsionicBlast.class) {
            // The native blast hits every visible Mob. Never silently drop a friendly target.
            for (var mob : Dungeon.level.mobs)
                if (Dungeon.coop.knowledge(hero).visible(mob.pos)
                        && mob.alignment != com.shatteredpixel.shatteredpixeldungeon.actors.Char.Alignment.ENEMY) return false;
        }
        return true;
    }

    static boolean resolve(Hero hero, Scroll effect) {
        if (!safeTargets(hero, effect.getClass())) return false;
        if (effect instanceof ScrollOfLullaby) ((ScrollOfLullaby) effect).readFor(hero);
        else if (effect instanceof ScrollOfRecharging) ((ScrollOfRecharging) effect).readFor(hero);
        else if (effect instanceof ScrollOfRage) ((ScrollOfRage) effect).readFor(hero);
        else if (effect instanceof ScrollOfTerror) ((ScrollOfTerror) effect).readFor(hero);
        else if (effect instanceof ScrollOfDread) ((ScrollOfDread) effect).readFor(hero);
        else if (effect instanceof ScrollOfMagicMapping) ((ScrollOfMagicMapping) effect).readFor(hero);
        else if (effect instanceof ScrollOfAntiMagic) ((ScrollOfAntiMagic) effect).readFor(hero);
        else if (effect instanceof ScrollOfMysticalEnergy) ((ScrollOfMysticalEnergy) effect).readFor(hero);
        else if (effect instanceof ScrollOfForesight) ((ScrollOfForesight) effect).readFor(hero);
        else if (effect instanceof ScrollOfDivination) ((ScrollOfDivination) effect).readFor(hero);
        else if (effect instanceof ScrollOfTeleportation) ((ScrollOfTeleportation) effect).readFor(hero);
        else if (effect instanceof ScrollOfPrismaticImage) ((ScrollOfPrismaticImage) effect).readFor(hero);
        else if (effect instanceof ScrollOfChallenge) ((ScrollOfChallenge) effect).readFor(hero);
        else if (effect instanceof ScrollOfRetribution) ((ScrollOfRetribution) effect).readFor(hero);
        else if (effect instanceof ScrollOfPsionicBlast) ((ScrollOfPsionicBlast) effect).readFor(hero);
        else if (effect instanceof ScrollOfMirrorImage)
            ((ScrollOfMirrorImage) effect).readFor(hero);
        else return false;
        return true;
    }

    private static boolean cleanseSpirit(Hero hero, Scroll scroll, boolean physical) {
        if (!(scroll instanceof ScrollOfRemoveCurse)) return false;
        TormentedSpirit spirit = ScrollOfRemoveCurse.adjacentSpirit(hero);
        if (spirit == null) return false;
        scroll.identify();
        scroll.finishReading(hero);
        ScrollOfRemoveCurse.removeDegrade(hero);
        if (physical) consume(hero, scroll);
        spirit.cleanseFor(hero);
        return true;
    }

    private static Scroll consume(Hero hero, Scroll scroll) {
        Scroll unit = (Scroll)scroll.detach(hero.belongings.backpack);
        if (unit == null) throw new IllegalStateException("Missing physical scroll");
        return unit;
    }

    // null means the adjacent spirit already resolved this read.
    static CoopReading begin(CoopSession game, Hero hero, Scroll scroll) {
        if (cleanseSpirit(hero, scroll, true)) return null;
        long id = game.ownership.identity(scroll);
        boolean known = scroll.isKnown();
        long unit = 0;
        if (!known) {
            scroll.identify();
            unit = game.ownership.identity(consume(hero, scroll));
        }
        return new CoopReading(hero, id, scroll.getClass(), known ? Phase.KNOWN : Phase.CONSUMED, unit);
    }

    public boolean aiming() { return type == ScrollOfSirensSong.class; }

    boolean aim(CoopSession game, Hero hero, int cell) {
        if (!aiming() || reader != hero.id() || !Dungeon.level.insideMap(cell)
                || !game.knowledge(hero).visible(cell)) return false;
        Mob target = (Mob)game.abilityTarget(hero,cell);
        // A known physical scroll can be put away. A spent or anonymous scroll
        // can still charm the other visible mobs when the reader picks an empty cell.
        if (target != null && CoopSession.disguised(target)) target = null;
        if (target == null) {
            var occupant = Actor.findChar(cell);
            if (phase == Phase.KNOWN || occupant != null && occupant.invisible <= 0 && !CoopSession.disguised(occupant))
                return false;
        }
        Scroll scroll = takePage(game,hero);
        if (scroll == null) return false;
        ScrollOfSirensSong.sing(hero,target);
        scroll.finishReading(hero);
        return true;
    }

    public boolean accepts(CoopSession game, Hero hero, Item target) {
        if (aiming() || reader != hero.id() || phase == Phase.CHOICE || target == null
                || game.ownership.owner(target) != game.playerOf(hero) || !hero.belongings.contains(target)) return false;
        if (type == ScrollOfTransmutation.class && target instanceof com.shatteredpixel.shatteredpixeldungeon.items.artifacts.Artifact)
            return CoopTransmutation.artifactTarget(hero,(com.shatteredpixel.shatteredpixeldungeon.items.artifacts.Artifact)target);
        if (type == ScrollOfTransmutation.class)
            return CoopTransmutation.accepts(hero, target, phase == Phase.KNOWN && source == game.ownership.identity(target));
        if (type == ScrollOfUpgrade.class) return CoopSession.upgradeTarget(target);
        return type == ScrollOfRemoveCurse.class ? ScrollOfRemoveCurse.uncursable(hero, target) : CoopSession.identifyTarget(target);
    }

    private Item owned(CoopSession game, Hero hero, long id) {
        for (Item item : hero.belongings)
            if (game.ownership.owner(item) == game.playerOf(hero) && game.ownership.identity(item) == id) return item;
        return null;
    }

    private Scroll takePage(CoopSession game, Hero hero) {
        Scroll scroll;
        if (phase == Phase.KNOWN) {
            Item held = owned(game, hero, source);
            if (!type.isInstance(held) || !hero.belongings.backpack.contains(held)) return null;
            scroll = consume(hero, (Scroll)held);
        } else {
            scroll = Reflection.newInstance(type);
            if (phase == Phase.ANONYMOUS) anonymous(scroll);
            if (phase == Phase.SPELL) {
                scroll.anonymize();
                scroll.talentChance = scroll.talentFactor = 1;
            }
        }
        return scroll;
    }

    boolean target(CoopSession game, Hero hero, Item target) {
        if (!accepts(game, hero, target)) return false;
        Scroll scroll = takePage(game,hero);
        if (scroll == null) return false;
        if (type == ScrollOfTransmutation.class) {
            CoopTransmutation.apply(game, hero, target, scroll);
            return true;
        }
        if (type == ScrollOfUpgrade.class) {
            scroll.finishReading(hero);
            ((ScrollOfUpgrade)scroll).upgradeFor(hero, target);
            return true;
        }
        if (type == ScrollOfRemoveCurse.class) {
            ScrollOfRemoveCurse.uncurse(hero, target);
            ScrollOfRemoveCurse.removeDegrade(hero);
        } else ScrollOfIdentify.IDItem(target);
        game.witnessOwned(target);
        scroll.finishReading(hero);
        return true;
    }

    public String phase() { return phase.name(); }
    public String key(boolean exotic) {
        Class<?> cls = exotic ? ExoticScroll.regToExo.get(type) : type;
        String name = cls.getName();
        return name.substring(name.indexOf(".items.")+1).toLowerCase(Locale.ROOT);
    }

    boolean choosing() { return phase == Phase.CHOICE; }
    boolean cancel(Hero hero) {
        // The song uses the cell selector, whose null selection returns immediately.
        // Any identification, physical page, or book charge spent before aiming stays spent.
        if (phase == Phase.KNOWN || aiming()) return false;
        hero.spendAndNext(Actor.TICK);
        return true;
    }

    private static void anonymous(Scroll effect) {
        effect.anonymize();
        effect.talentChance = 0;
    }

    // Host-only isolated trial. No production room opts in until every draw is supported.
    static CoopReading draw(CoopSession game, Hero hero, UnstableSpellbook book) {
        Scroll roll = book.beginReading();
        return new CoopReading(hero, game.ownership.identity(book), roll.getClass(), Phase.CHOICE, 0);
    }

    public boolean offersExotic(CoopSession game, Hero hero) {
        return choosing() && ((UnstableSpellbook)owned(game, hero, source)).offersEmpowered(Reflection.newInstance(type));
    }

    public boolean supported(Hero hero, boolean exotic) {
        if (pendingPassage()) return false;
        if (exotic && teleportChoice()) return !declined && Dungeon.coop.stairs.canReturn(destination());
        Class<?> effect = exotic ? ExoticScroll.regToExo.get(type) : type;
        return effect == ScrollOfSirensSong.class || inventory(effect) || instant(effect) && safeTargets(hero, effect);
    }

    // The outcome and the first charge already belong to this turn, including after reconnect.
    CoopReading choose(CoopSession game, Hero hero, boolean exotic) {
        UnstableSpellbook book = (UnstableSpellbook)owned(game, hero, source);
        Scroll effect = Reflection.newInstance(type);
        if (exotic) effect = book.empower(effect);
        else anonymous(effect);
        book.checkForArtifactProc(hero, effect);
        CoopReading next = null;
        if (effect instanceof ScrollOfSirensSong) {
            next = new CoopReading(hero, source, effect.getClass(), Phase.ANONYMOUS, 0);
        } else if (inventory(effect.getClass())) {
            if (!cleanseSpirit(hero, effect, false))
                next = new CoopReading(hero, source, type, Phase.ANONYMOUS, 0);
        } else if (!resolve(hero, effect)) throw new IllegalStateException("Unresolved native draw");
        Talent.onArtifactUsed(hero);
        return next;
    }

    Bundle save() {
        Bundle out = new Bundle();
        out.put("reader", reader);
        out.put("source", source);
        out.put("type", type.getSimpleName());
        out.put("phase", phase.name());
        out.put("consumed", consumed);
        return out;
    }

    static CoopReading restore(Bundle data, CoopSession game, Hero hero, long ceiling, boolean trial) {
        long source = data.getLong("source"), consumed = data.getLong("consumed");
        Phase phase = Phase.valueOf(data.getString("phase"));
        Class<? extends Scroll> type = null;
        for (Class<?> cls : DRAWS) if (cls.getSimpleName().equals(data.getString("type"))) type = cls.asSubclass(Scroll.class);
        if (phase != Phase.CHOICE && ScrollOfSirensSong.class.getSimpleName().equals(data.getString("type")))
            type = ScrollOfSirensSong.class;
        // Transmutation is never a book outcome, even in an isolated trial.
        if ((phase == Phase.KNOWN || phase == Phase.CONSUMED || phase == Phase.SPELL)
                && ScrollOfTransmutation.class.getSimpleName().equals(data.getString("type")))
            type = ScrollOfTransmutation.class;
        // Only a previously unknown physical upgrade can leave this pending
        // selector. Never make it a book draw or an anonymous free upgrade.
        if (phase == Phase.CONSUMED && ScrollOfUpgrade.class.getSimpleName().equals(data.getString("type")))
            type = ScrollOfUpgrade.class;
        if (hero == null || hero.id() != data.getInt("reader") || source <= 0 || source > ceiling || type == null
                || !data.contains("consumed") || consumed < 0 || consumed > ceiling || (phase == Phase.CONSUMED || phase == Phase.SPELL) != (consumed > 0)
                || phase != Phase.CHOICE && type != ScrollOfSirensSong.class && type != ScrollOfTransmutation.class && type != ScrollOfUpgrade.class && !inventory(type))
            throw new IllegalArgumentException("Invalid pending reader");
        CoopReading result = new CoopReading(hero, source, type, phase, consumed);
        Item item = result.owned(game, hero, source);
        if (phase == Phase.SPELL) {
            if (!game.elementalTrial() || (!inventory(type) && type != ScrollOfTransmutation.class)
                    || result.owned(game,hero,consumed)!=null
                    || source!=consumed && (!(item instanceof UnstableSpell) || !hero.belongings.backpack.contains(item)))
                throw new IllegalArgumentException("Invalid pending spell");
        } else if (phase == Phase.ANONYMOUS || phase == Phase.CHOICE) {
            if (!trial || !(item instanceof UnstableSpellbook) || !item.isEquipped(hero))
                throw new IllegalArgumentException("Invalid pending book");
        } else if (consumed != 0 && result.owned(game, hero, consumed) != null
                || source != consumed && (!type.isInstance(item) || !hero.belongings.backpack.contains(item) || !((Scroll)item).isKnown()))
            throw new IllegalArgumentException("Invalid physical scroll");
        return result;
    }
}
