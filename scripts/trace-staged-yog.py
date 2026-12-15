#!/usr/bin/env python3
"""Trace real HP loss in a disposable diagnostic build of the staged Yog route."""
import argparse
import os
from pathlib import Path
import subprocess
import tempfile


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("classpath", help="core test runtime, using absolute paths")
    parser.add_argument("seeds", nargs="+", type=int)
    args = parser.parse_args()
    repo = Path(__file__).resolve().parents[1]
    assets = repo / "core/src/main/assets"
    package = "com.shatteredpixel.shatteredpixeldungeon"
    source = repo / "core/src/main/java" / package.replace(".", "/") / "actors/Char.java"
    original = source.read_text()
    boundary = "if (Dungeon.coop != null && this instanceof Hero && HP == 0 && beforeHit > 0 && isAlive())"
    if original.count(boundary) != 1:
        raise RuntimeError("Review damage boundary before instrumenting this revision")
    trace = """if (Dungeon.coop != null && this instanceof Hero && Dungeon.depth == 25 && HP != beforeHit) {
            int seat = this == Dungeon.coop.hero(0) ? 0 : 1;
            // id() can allocate an ID. Only query actors already registered on this floor.
            int sourceActor = src instanceof Actor && Actor.all().contains(src) ? ((Actor)src).id() : -1;
            String sourceKind = src instanceof Class ? ((Class<?>)src).getName()
                    : src == null ? "null" : src.getClass().getName();
            String effects = buffs().stream().map(b -> b.getClass().getSimpleName()).sorted()
                    .collect(java.util.stream.Collectors.joining(","));
            System.out.printf("YOG_HP seed=%d seat=%d active=%d turn=%d time=%s pos=%d before=%d after=%d source=%s actor=%d victim=%d buffs=%s%n",
                    Dungeon.seed,seat,Dungeon.coop.activeSeat(),Dungeon.coop.turn(),Actor.now(),pos,
                    beforeHit,HP,sourceKind,sourceActor,id(),effects);
            if (beforeHit>0 && HP<=0) com.shatteredpixel.shatteredpixeldungeon.VaultAscentRoutes.actors("fatal_hit");
        }
        """
    with tempfile.TemporaryDirectory(prefix="spd-yog-diagnostic-") as folder:
        probe = Path(folder) / "Char.java"
        probe.write_text(original.replace(boundary, trace + boundary))
        subprocess.run(["javac", "--release", "11", "-cp", args.classpath, "-d", folder,
                        str(probe), str(repo / "scripts/verification/VaultAscentRoutes.java")], check=True)
        print("Diagnostic classes only. Original damage, route, seeds and assertions retained.", flush=True)
        result = subprocess.run(["java", "-Xmx512m", "-cp", folder + os.pathsep + args.classpath,
                                 package + ".VaultAscentRoutes", *map(str, args.seeds)], cwd=assets)
        raise SystemExit(result.returncode)


if __name__ == "__main__":
    main()
