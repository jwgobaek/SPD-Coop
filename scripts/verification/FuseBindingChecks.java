package com.shatteredpixel.shatteredpixeldungeon;

import com.watabou.utils.Bundle;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.Assert.*;

/** Negative cases always start from a fresh copy of a real Fuse31Evidence generation. */
public class FuseBindingChecks extends HeadlessDungeon {
    private static boolean corrupt(Bundle parent,Bundle heap,Bundle raw,String test) {
        var entries=parent.getBundle("items");
        var path="f"+heap.getInt("pos")+"_0";
        var item=entries.getBundle(path);
        var link=item.getBundle("armed");
        var clock=raw.getBundle("fuse");
        if (clock.isNull()) return false;
        assertEquals(path,link.getString("path"));
        switch (test) {
            case "actorCollision":
                link.put("actor",1);
                clock.put("id",1);
                break;
            case "itemCollision":
                long id=entries.getBundle(entries.getKeys().stream()
                        .filter(k->k.startsWith("f") && !k.equals(path)).findFirst().orElseThrow()).getLong("id");
                assertNotEquals(link.getLong("item"),id);
                link.put("item",id);
                item.put("id",id);
                break;
            case "wrongFloor": link.put("depth",2); break;
            case "wrongBranch": link.put("branch",1); break;
            case "otherCaster":
                int peer=link.getInt("caster")==1?16:1;
                link.put("caster",peer);
                raw.put("coop_caster",peer);
                break;
            case "unlit": raw.put("fuse",new Bundle()); break;
            case "stack": raw.put("quantity",2); item.put("quantity",2); break;
            case "wrongHeap": heap.put("type","FOR_SALE"); break;
            case "unbound": item.put("armed",new Bundle()); break;
            case "invalidTime": clock.put("time",-1); link.put("time",-1); break;
            default: throw new AssertionError(test);
        }
        return true;
    }

    private static void probe(Path file,boolean away) throws Exception {
        for(String test:new String[]{"actorCollision","itemCollision","wrongFloor","wrongBranch","otherCaster",
                "unlit","stack","wrongHeap","unbound","invalidTime"}) {
            Bundle state;
            try(var in=Files.newInputStream(file)) { state=Bundle.read(in); }
            var parent=away ? state.getBundle("parked") : state;
            int changes=0;
            for(var heap:parent.getBundle(away?"level":"floor").getBundleArray("heaps"))
                for(var raw:heap.getBundleArray("items")) if (corrupt(parent,heap,raw,test)) changes++;
            assertEquals(1,changes);
            try(var game=CoopSession.restore(state)) {
                fail(file.getFileName()+" accepted "+test);
            } catch (IllegalStateException | IllegalArgumentException expected) {
                System.out.println("REJECT "+file.getFileName()+" "+test+" "+expected);
            }
        }
        try(var in=Files.newInputStream(file); var game=CoopSession.restore(Bundle.read(in))) {
            assertEquals(31,game.checkpoint().getInt("schema"));
            System.out.println("INTACT "+file.getFileName());
        }
    }

    public static void main(String[] args) throws Exception {
        var test=new FuseBindingChecks();
        test.temporary.create();
        test.startBackend();
        try {
            for(int seat=0;seat<2;seat++) for(String kind:new String[]{"armed","away"})
                probe(Path.of(args[0],"31-"+kind+"-"+seat+".bundle"),kind.equals("away"));
        } finally { test.stopBackend(); test.temporary.delete(); }
    }
}
