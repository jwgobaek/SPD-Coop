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
    parser.add_argument("--vault-gear",action="store_true",help="Staged 572 vault only. Use level 14, STR 16 and +3 gear.")
    parser.add_argument("--vault", action="store_true", help="Trace the separate seed 572 vault fixture only.")
    parser.add_argument("--orders", action="store_true", help="log actor and input order with world state digests")
    order = parser.add_mutually_exclusive_group()
    order.add_argument("--ordered-subjects", action="store_true", help="Explicitly select the default lowest-cell rule.")
    order.add_argument("--legacy-subjects", action="store_true", help="Comparison only: first live marked mob in set order.")
    origin = parser.add_mutually_exclusive_group()
    origin.add_argument("--save-start", type=Path, help="Capture a new synthetic D1 fixture before any staged actions.")
    origin.add_argument("--resume-start", type=Path, help="Repeat from the same synthetic D1 file with its original RNG stream.")
    args = parser.parse_args()
    if args.vault_gear and not args.vault:
        parser.error("--vault-gear requires --vault")
    if args.vault and (args.seeds != [572] or args.save_start or args.resume_start):
        parser.error("Vault uses its fixed 572 fixture and has no D1 checkpoint option.")
    if (args.ordered_subjects or args.legacy_subjects) and not args.resume_start:
        parser.error("Use a fixed --resume-start fixture to compare the staged D20 tie-break.")
    if (args.save_start or args.resume_start) and (not args.orders or len(args.seeds) != 1):
        parser.error("Start checkpoint comparison requires --orders and one seed.")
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
    if args.vault:
        trace = trace.replace("Dungeon.depth == 25", "Dungeon.level instanceof "+package+".levels.VaultLevel").replace("YOG_HP", "VAULT_HP")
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
            king = fixtures / "CityKingTest.java"
            if "trace.legacySubjects" not in king.read_text():
                raise ValueError("Need the staged target selection hook")
            inputs.append(str(king))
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
                if file == route and (args.save_start or args.resume_start):
                    setup = 'try (CoopSession game=CavesInteriorTest.open(seed)) {'
                    if code.count(setup) != 1:
                        raise ValueError("Review staged starting fixture")
                    code = code.replace(setup, """
    try (CoopSession game=initialRoom(seed)) {
        assertEquals(1, Dungeon.depth);
        assertEquals(seed, Dungeon.seed);
        assertEquals(0, Dungeon.branch);
        actors("starting_room");""")
                    code = code.replace("    static boolean seededRoute", """
    private static CoopSession initialRoom(int seed) {
        java.nio.file.Path path = java.nio.file.Paths.get(System.getProperty("trace.start"));
        try {
            if (Boolean.getBoolean("trace.save")) {
                try (CoopSession game=CavesInteriorTest.open(seed);
                     java.io.OutputStream out=java.nio.file.Files.newOutputStream(path, java.nio.file.StandardOpenOption.CREATE_NEW)) {
                    assertTrue(com.watabou.utils.Bundle.write(game.checkpoint(),out));
                }
            }
            try (java.io.InputStream in=java.nio.file.Files.newInputStream(path)) {
                return CoopSession.restore(com.watabou.utils.Bundle.read(in));
            }
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    static boolean seededRoute""")
                if code.count(key) != 1:
                    raise ValueError(file)
                staged = Path(folder) / file.name
                staged.write_text(code.replace(key, statement + "\n" + key))
                inputs.append(str(staged))
        else:
            inputs.append(str(route))
        subprocess.run(["javac", "--release", "11", "-cp", args.classpath, "-d", folder, *inputs], check=True)
        print("Diagnostic classes only. Original damage, route, seeds and assertions retained.", flush=True)
        startup = []
        if args.save_start or args.resume_start:
            startup = ["-Dtrace.start=" + str((args.save_start or args.resume_start).resolve()),
                       "-Dtrace.save=" + ("true" if args.save_start else "false")]
        if args.orders:
            startup.append("-Dtrace.subjects=true")
        if args.legacy_subjects:
            startup.append("-Dtrace.legacySubjects=true")
        if args.vault_gear:
            startup.append("-Dtrace.vaultGear=true")
        targets = ["--vault"] if args.vault else list(map(str, args.seeds))
        result = subprocess.run(["java", "-Xmx512m", *startup, "-cp", folder + os.pathsep + args.classpath,
                                 package + ".VaultAscentRoutes", *targets], cwd=assets)
        raise SystemExit(result.returncode)


if __name__ == "__main__":
    main()
