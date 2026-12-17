package com.shatteredpixel.shatteredpixeldungeon.lan;

import java.nio.file.Files;
import java.nio.file.Path;

/** Every replay requires all eight ledger columns and a matching receipt.
 * Re-open each room in the same JVM to detect leaked generation state. */
public final class RepeatCampaign {
    public static void main(String[] args) throws Exception {
        if (args.length!=5 || !BuildRevision.ID.equals(args[0].substring(0,12)))
            throw new IllegalArgumentException("engine parent inputs outputStem runs");
        System.setProperty("trial.front","ROGUE");
        System.setProperty("trial.partner","CLERIC");
        System.setProperty("trial.resumeGame",args[1]);
        System.setProperty("trial.replayInputs",args[2]);
        String count=String.valueOf(Files.readAllLines(Path.of(args[2])).size());
        for(int run=1;run<=Integer.parseInt(args[4]);run++) {
            System.setProperty("trial.saveGame",args[3]+"-"+run+".bundle");
            ExperienceProgress.main(new String[]{"last","1105",count});
        }
    }
}
