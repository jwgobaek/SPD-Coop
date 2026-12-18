package com.shatteredpixel.shatteredpixeldungeon;

import java.nio.file.Path;

/** Reopen each unchanged parent in the same JVM, rotating through unrelated sessions. */
public final class RepeatRecovery {
    public static void main(String[] args) throws Exception {
        if (args.length != 5) throw new IllegalArgumentException("buildID list parents out count");
        int count = Integer.parseInt(args[4]);
        if (count < 2) throw new IllegalArgumentException("Need repeated passes");
        for (int i=1; i<=count; i++) {
            String out = Path.of(args[3]).resolve("same"+i).toString();
            RecoveryPasses.main(new String[]{args[0], args[1], args[2], out});
        }
    }
}
