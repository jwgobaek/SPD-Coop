package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.bombs.Bomb;
import com.watabou.utils.Bundle;
import java.util.Set;

/** An armed heap item owns the only instance of its clock. The schedule is a cross-check. */
final class CoopFuses {
    private CoopFuses() {}

    static boolean allowed(Item item) {
        return item instanceof Bomb && Bomb.fuseType(item.getClass().getName())!=null;
    }

    private static void require(boolean ok) {
        if (!ok) throw new IllegalArgumentException("Invalid floor fuse binding");
    }

    private static boolean validCaster(CoopSession game,int actor,long owner) {
        if (actor==0) return true; // environment, never infer a hero from the current turn
        for(int seat=0;seat<2;seat++)
            if (game.hero(seat).id()==actor) return game.player(seat)==owner;
        return false;
    }

    static void expect(CoopSession game, Set<Actor> graph) {
        for (Heap heap:Dungeon.level.heaps.valueList()) for (Item item:heap.items) {
            if (!(item instanceof Bomb) || ((Bomb)item).fuse==null) continue;
            Bomb bomb=(Bomb)item;
            Bomb.Fuse fuse=bomb.fuse;
            if (!allowed(item) || item.getClass()!=Bomb.class && !game.fuseTrial() || !bomb.boundFuse() || !game.fuseFormat || item.quantity()!=1
                    || heap.type!=Heap.Type.HEAP || Dungeon.level.heaps.get(heap.pos)!=heap
                    || Actor.findById(fuse.id())!=fuse || fuse.frozenInCoop()
                    || !(fuse.cooldown()>=0 && fuse.cooldown()<=Float.MAX_VALUE)
                    || !validCaster(game,bomb.throwerId(),game.ownership.owner(item)) || !graph.add(fuse))
                throw new IllegalStateException("Unbound or duplicate floor fuse");
        }
    }

    static void write(Bundle entry, String path, Bomb bomb) {
        if (bomb.fuse==null) return;
        require(path.startsWith("f") && allowed(bomb) && bomb.quantity()==1 && bomb.boundFuse());
        Bundle binding=new Bundle();
        binding.put("actor",bomb.fuse.id());
        binding.put("item",entry.getLong("id"));
        binding.put("owner",entry.getLong("owner"));
        binding.put("caster",bomb.throwerId());
        binding.put("path",path);
        binding.put("depth",Dungeon.depth);
        binding.put("branch",Dungeon.branch);
        Bundle clock=new Bundle();
        bomb.fuse.storeInBundle(clock);
        binding.put("time",clock.getFloat("time"));
        entry.put("armed",binding);
    }

    /** Inspect serialized records without constructing dormant items or scheduling their actors. */
    static void inspect(CoopSession game, Bundle heap, Bundle raw, Bundle entry, String path, int depth, int branch) {
        if (!raw.contains("fuse") && !entry.contains("armed") && !raw.contains("coop_caster")) return;
        Bundle clock=raw.getBundle("fuse"), binding=entry.getBundle("armed");
        String type=raw.getString("__className");
        Class<?> fuseType=Bomb.fuseType(type);
        require(fuseType!=null && (Bomb.class.getName().equals(type) || game.fuseTrial()));
        String expected=fuseType.getName();
        if (fuseType==com.shatteredpixel.shatteredpixeldungeon.items.bombs.Noisemaker.NoisemakerFuse.class) {
            require(clock.contains("triggered") && clock.contains("left") && clock.getInt("left")>=0
                    && clock.getInt("left")<=6 && (clock.getBoolean("triggered") || clock.getInt("left")==0));
        }
        require(game.fuseFormat && !clock.isNull() && !binding.isNull() && !expected.isEmpty()
                && expected.equals(clock.getString("__className")) && "HEAP".equals(heap.getString("type"))
                && raw.getInt("quantity")==1 && raw.contains("coop_caster")
                && clock.contains("time") && clock.getInt("id")>0
                && clock.getFloat("time")<=Float.MAX_VALUE && clock.getFloat("time")>=0
                && binding.getKeys().size()==8 && binding.contains("time") && binding.contains("branch")
                && binding.contains("owner") && binding.contains("caster")
                && binding.getInt("actor")==clock.getInt("id") && binding.getLong("item")==entry.getLong("id")
                && binding.getLong("owner")==entry.getLong("owner") && binding.getFloat("time")==clock.getFloat("time")
                && binding.getInt("caster")==raw.getInt("coop_caster")
                && validCaster(game,binding.getInt("caster"),entry.getLong("owner"))
                && path.equals(binding.getString("path")) && binding.getInt("depth")==depth
                && binding.getInt("branch")==branch);
    }

    static void register(CoopSession game, Bundle floor, Bundle entries) {
        for (Bundle heap:floor.getBundleArray("heaps")) {
            int i=0, pos=heap.getInt("pos");
            for (Bundle raw:heap.getBundleArray("items")) {
                String path="f"+pos+"_"+i++;
                inspect(game,heap,raw,entries.getBundle(path),path,Dungeon.depth,Dungeon.branch);
            }
        }
        for (Heap heap:Dungeon.level.heaps.valueList()) for (Item item:heap.items) {
            if (!(item instanceof Bomb) || ((Bomb)item).fuse==null) continue;
            Bomb bomb=(Bomb)item;
            require(allowed(bomb) && bomb.boundFuse() && heap.type==Heap.Type.HEAP
                    && Actor.findById(bomb.fuse.id())==null && Actor.now()==0);
            Actor.add(bomb.fuse);
        }
    }

    static void restored(Item item,String path,Bundle entry) {
        boolean armed=item instanceof Bomb && ((Bomb)item).fuse!=null;
        require(armed==entry.contains("armed"));
        if (armed) {
            Bomb bomb=(Bomb)item;
            Bundle binding=entry.getBundle("armed");
            require(Dungeon.coop.fuseFormat && path.startsWith("f") && binding.getInt("actor")==bomb.fuse.id()
                    && binding.getInt("caster")==bomb.throwerId() && binding.getFloat("time")==bomb.fuse.cooldown());
        }
    }
}
