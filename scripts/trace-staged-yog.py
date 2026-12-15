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
    parser.add_argument("--orders", action="store_true", help="log actor and input order with world state digests")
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
        route = repo / "scripts/verification/VaultAscentRoutes.java"
        inputs = [str(probe)]
        if args.orders:
            root = source.parent.parent
            fixtures = repo / "core/src/test/java" / package.replace(".", "/")
            state = "java.util.Arrays.hashCode(com.watabou.utils.Random.worldState())"
            actor = root / "actors/Actor.java"
            # Use the stored field rather than id() to avoid allocating an ID.
            for file, key, statement in (
                (actor, "doNext = acting.act();",
                 'if (Dungeon.coop != null) System.out.printf("ORDER D%d %d %s %s %d %d%n",'
                 'Dungeon.depth,Dungeon.coop.turn(),now(),acting.getClass().getSimpleName(),acting.id,' + state + ');'),
                (fixtures / "CoopFloorsTest.java", "return game.act(game.player(game.activeSeat()),game.turn(),verb,cell,item);",
                 'System.out.printf("INPUT D%d %d %d %s %d %d %d %d %d %d%n",'
                 'Dungeon.depth,game.turn(),game.activeSeat(),verb,cell,game.hero(0).pos,game.hero(1).pos,'
                 'game.hero(0).HP,game.hero(1).HP,' + state + ');'),
                (route, "YogArenaTest.start(game);", 'actors("before_start");')
            ):
                code = file.read_text()
                if code.count(key) != 1:
                    raise ValueError(file)
                staged = Path(folder) / file.name
                staged.write_text(code.replace(key, statement + "\n" + key))
                inputs.append(str(staged))
        else:
            inputs.append(str(route))
        subprocess.run(["javac", "--release", "11", "-cp", args.classpath, "-d", folder, *inputs], check=True)
        print("Diagnostic classes only. Original damage, route, seeds and assertions retained.", flush=True)
        result = subprocess.run(["java", "-Xmx512m", "-cp", folder + os.pathsep + args.classpath,
                                 package + ".VaultAscentRoutes", *map(str, args.seeds)], cwd=assets)
        raise SystemExit(result.returncode)


if __name__ == "__main__":
    main()
