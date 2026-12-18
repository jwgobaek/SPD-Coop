package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.lan.BuildRevision;
import com.watabou.utils.Bundle;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static org.junit.Assert.*;

/** Independent passes over saved games, without the SightStages instrumentation.
 * Use a separate JVM for each pass. Keep the unmodified checkpoint even if WAIT is rejected. */
public final class RecoveryPasses extends HeadlessDungeon {
    private static void save(CoopSession game, Path destination) throws Exception {
        Files.createDirectories(destination.getParent());
        try (var out=Files.newOutputStream(destination, StandardOpenOption.CREATE_NEW)) {
            assertTrue(Bundle.write(game.checkpoint(), out));
        }
    }

    private static void process(Path source, Path checkpoint, Path waited) throws Exception {
        try (var in=Files.newInputStream(source); var game=CoopSession.restore(Bundle.read(in))) {
            game.validateActorGraph();
            save(game, checkpoint);
            if (waited != null) {
                long turn=game.turn();
                boolean confirmed=step(game, CoopSession.Action.WAIT,0,null);
                assertEquals(turn+(confirmed ? 1 : 0), game.turn());
                if (confirmed) {
                    game.validateActorGraph();
                    save(game, waited);
                }
                System.out.println("WAIT "+source.getFileName()+" "+confirmed);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length<4 || args.length>5 || !args[0].equals(BuildRevision.ID))
            throw new IllegalArgumentException("build-id paths.txt source checkpoint [waited]");
        var env=new RecoveryPasses();
        env.temporary.create();
        env.startBackend();
        int errors=0;
        try {
            for (String name: Files.readAllLines(Path.of(args[1]))) {
                Path relative=Path.of(name).normalize();
                if (relative.isAbsolute() || relative.startsWith("..") || !name.endsWith(".bundle"))
                    throw new IllegalArgumentException(name);
                try {
                    process(Path.of(args[2]).resolve(relative),Path.of(args[3]).resolve(relative),
                            args.length==5 ? Path.of(args[4]).resolve(relative) : null);
                    System.out.println("PASS "+name);
                } catch (Exception | AssertionError ex) {
                    errors++;
                    System.out.println("FAILED "+name);
                    ex.printStackTrace();
                }
            }
            assertEquals(0,errors);
        } finally {
            env.stopBackend();
            env.temporary.delete();
        }
    }
}
