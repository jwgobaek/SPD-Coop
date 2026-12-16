package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import java.util.WeakHashMap;
import java.util.HashSet;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.MissileWeapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.MissileWeapon.UpgradedSetTracker;
import com.watabou.utils.Bundle;

/** Engine-thread-only session identities. Item uses identity equality; retired objects need no strong root. */
public final class ItemOwnership {
    private static final class Entry {
        final long id;
        long owner;
        Entry(long id) { this.id = id; }
    }

    private final WeakHashMap<Item, Entry> entries = new WeakHashMap<>();
    private long sequence;
    private Entry entry(Item item) {
        Entry entry = entries.get(item);
        if (entry == null) {
            if (sequence == Long.MAX_VALUE) throw new IllegalStateException("Item identity exhausted");
            entry = new Entry(++sequence);
            entries.put(item, entry);
            if (item instanceof MissileWeapon && Dungeon.coop != null && Dungeon.coop.ownership == this)
                bind((MissileWeapon)item, entry.id, 0);
        }
        return entry;
    }

    private final HashSet<Long> sets = new HashSet<>();

    void clear() { entries.clear(); sets.clear(); sequence=0; }

    void reserveSets(Bundle state) {
        // Includes parked heaps, pin cushions and stored equipment. Do not wake any Actors.
        state.collectNestedLongs("set_id", sets);
    }

    // A new set in the same physical slot must be distinct from the retired set.
    // Bind before native upgrade() writes the new key into the reader's tracker.
    public void bindReplacement(MissileWeapon old, MissileWeapon next) {
        Entry registered = entries.get(old);
        if (registered != null) bind(next, registered.id, old.setID);
    }

    private void bind(MissileWeapon item, long id, long prior) {
        if (Dungeon.coop.restoring() || !item.needsSetBinding()) {
            sets.add(item.setID);
            return;
        }
        long context = Dungeon.seed ^ ((long)Dungeon.depth << 48) ^ ((long)Dungeon.branch << 56)
                ^ id * 0x9e3779b97f4a7c15L ^ Long.rotateLeft(prior, 23);
        // The sequence belongs to the physical registry, never to constructors or previews.
        for (int i=0; i<2; i++) {
            if (Dungeon.coop.hero(i)==null) continue;
            UpgradedSetTracker history=Dungeon.coop.hero(i).buff(UpgradedSetTracker.class);
            if (history!=null) {
                sets.addAll(history.levelThresholds.keySet());
                sets.addAll(history.appliedEnchants.keySet());
            }
        }
        long key;
        do {
            long z = context++;
            z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
            z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
            key = z ^ (z >>> 31);
        } while (key == (int)key || key == prior || !sets.add(key));
        item.bindSet(key);
    }

    long sequence() { return sequence; }

    void restored(Item item,long id,long owner,long limit) {
        if (entries.containsKey(item) || id<=0 || id>limit) throw new IllegalArgumentException("Item identity");
        Entry restored=new Entry(id);
        restored.owner=owner;
        entries.put(item,restored);
        sequence=limit;
    }

    public long identity(Item item) { return entry(item).id; }
    public long owner(Item item) {
        Entry entry = entries.get(item);
        return entry == null ? 0 : entry.owner;
    }

    public boolean allowed(Item item, long player) { return owner(item) == 0 || owner(item) == player; }
    public void claim(Item item, long player) {
        if (!allowed(item, player)) throw new IllegalStateException("Item belongs to another player");
        entry(item).owner = player;
    }
    void replaceEquipped(Item original, Item replacement, long owner) {
        Entry prior = entries.get(original);
        if (prior == null || prior.owner != owner || entries.containsKey(replacement))
            throw new IllegalStateException("Armor conversion identity");
        entries.remove(original);
        entries.put(replacement,prior);
    }
    /** The entire stack changed form on the floor. Keep its existing identity and bound owner. */
    public void transform(Item original, Item replacement) {
        long owner = entry(original).owner;
        replaceEquipped(original, replacement, owner);
    }

    public void split(Item original, Item part) { claim(part, owner(original)); }
}
