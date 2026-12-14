#!/usr/bin/env python3
"""Probe the unmodified cave test assertions and original RNG rolls in temporary class files."""
import argparse
import subprocess
import tempfile
from pathlib import Path

root = Path(__file__).resolve().parents[1]
pkg = "com.shatteredpixel.shatteredpixeldungeon"
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("classpath")
parser.add_argument("--attempts", type=int, default=1)
parser.add_argument("--shock-only", action="store_true", help="Investigate only the native electricity branches")
parser.add_argument("--initial", type=int, help="Recreate a recorded 48-bit test-world state immediately after open")
args = parser.parse_args()

def replace(file, old, new):
    src = file.read_text()
    if src.count(old) != 1:
        raise RuntimeError(f"Review the original boundary in {file.name}")
    out = Path(folder)/file.name
    out.write_text(src.replace(old, new))
    return out

with tempfile.TemporaryDirectory() as folder:
    base = root/"core/src"
    tests = base/"test/java"/pkg.replace(".", "/")
    main = base/"main/java"/pkg.replace(".", "/")
    wait = "for(int i=0;i<5;i++) TenguArenaTest.waitOne(g);"
    test = replace(tests/"CavesTrapsTest.java", wait, """
                for(int i=0;i<=5;i++) {
                    if(i>0) TenguArenaTest.waitOne(g);
                    var victim=g.hero(seat);
                    String buffs=victim.buffs().stream().map(b->b.getClass().getSimpleName()+"/"+b.cooldown())
                            .sorted().collect(java.util.stream.Collectors.joining(","));
                    System.out.printf("CAVE seat=%d cloud=%s i=%d turn=%d active=%d time=%.2f id=%d cell=%d pos=%d volume=%d hp=%d/%d buffs=%s%n",
                            seat,type.getSimpleName(),i,g.turn(),g.activeSeat(),Actor.now(),victim.id(),cell,
                            victim.pos,Blob.volumeAt(cell,type),victim.HP,victim.HT,buffs);
                }
    """)
    # Remove only the test fixture's positive control to sample or replay the historical failure.
    test = replace(test, "if(n==1) com.watabou.utils.Random.restoreWorld(new long[]{173619399075139L});", "")
    marker = '                CavesInteriorTest.arrive(g,12);\n'
    test = replace(test, marker, """
                System.out.printf("ROUTE seat=%d n=%d initial=%s%n", seat,n,
                        java.util.Arrays.toString(com.watabou.utils.Random.worldState()));
    """+marker)
    if args.shock_only:
        test = replace(test, "for(int n=0;n<3;n++)", "for(int n=1;n<2;n++)")
    if args.initial is not None:
        if not 0 <= args.initial < 2**48:
            raise ValueError("Not a recorded world state")
        test = replace(test, '                System.out.printf("ROUTE',
                       '                com.watabou.utils.Random.restoreWorld(new long[]{%dL});\n' % args.initial
                       + '                System.out.printf("ROUTE')
    shock = "ch.damage(Math.round(Random.Float(2 + Dungeon.scalingDepth() / 5f)), this);"
    electricity = replace(main/"actors/blobs/Electricity.java", shock, """
                            int before=ch.HP;
                            int sampled=Math.round(Random.Float(2 + Dungeon.scalingDepth() / 5f));
                            ch.damage(sampled,this);
                            if (Dungeon.depth==12) System.out.printf("SHOCK pos=%d cur=%d roll=%d before=%d after=%d%n",
                                    cell,cur[cell],sampled,before,ch.HP);
    """)
    runner = Path(folder)/"CaveProbe.java"
    runner.write_text("""
import org.junit.runner.*;
public class CaveProbe {
    public static void main(String[] args) throws Exception {
        for (int i=0; i<Integer.parseInt(args[0]);i++) {
            System.out.println("ATTEMPT "+i);
            Result r = new JUnitCore().run(Request.method(Class.forName(
                    "com.shatteredpixel.shatteredpixeldungeon.CavesTrapsTest"),
                    "nativeAreaCloudsFromBothSeatsPersistAndContinueAfterSave"));
            for (var f:r.getFailures()) System.err.println(f.getTrace());
            if (!r.wasSuccessful()) System.exit(1);
        }
    }
}
    """)
    subprocess.run(["javac","--release","11","-cp",args.classpath,"-d",folder,test,electricity,runner], check=True)
    result = subprocess.run(["java","-Xmx512m","-cp",folder+":"+args.classpath,"CaveProbe",str(args.attempts)],
                            cwd=base/"main/assets")
    raise SystemExit(result.returncode)
