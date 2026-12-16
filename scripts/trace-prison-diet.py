#!/usr/bin/env python3
"""Replay already finished routes. Audit actual hunger damage without guiding either player."""
import argparse
import hashlib
import gzip
import json
import os
from pathlib import Path
import subprocess
import tempfile

REPO = Path(__file__).resolve().parents[1]
GAME = "com.shatteredpixel.shatteredpixeldungeon"


def digest(path):
    obj = json.loads(gzip.decompress(path.read_bytes()))
    return hashlib.sha256(json.dumps(obj, ensure_ascii=False, sort_keys=True, separators=(',', ':')).encode()).hexdigest()


def trace(args):
    src = REPO / "core/src/main/java" / GAME.replace(".", "/") / "actors/Char.java"
    original = src.read_text()
    boundary = 'if (Dungeon.coop != null && this instanceof Hero && HP == 0 && beforeHit > 0 && isAlive())'
    if original.count(boundary) != 1:
        raise RuntimeError("Inspect the lethal hit hook before using this probe")
    report = """if (Dungeon.coop != null && this instanceof Hero && HP < beforeHit) {
            System.out.printf("LOSS %d %d %d %d %s%n", Dungeon.coop.turn(),
                Dungeon.coop.hero(0)==this ? 0:1, beforeHit, HP,
                src==null ? "unknown" : src.getClass().getSimpleName());
        }
        """
    verify = REPO / 'scripts/verification'
    with tempfile.TemporaryDirectory() as d:
        patched = Path(d) / 'Char.java'
        patched.write_text(original.replace(boundary, report + boundary))
        subprocess.run(['javac', '--release', '11', '-cp', args.cp, '-d', d, patched,
                        verify/'ExperienceProgress.java', verify/'VaultPublicRoute.java'], check=True)
        for child in args.routes:
            folder = child.resolve()
            meta = json.loads((folder/'manifest.json').read_text())
            inputs = folder/'inputs.tsv'
            if (digest(args.parent) != meta['parent']['canonical']
                    or hashlib.sha256(inputs.read_bytes()).hexdigest() != meta['inputs_sha256']):
                raise ValueError(folder)
            target = Path(d) / (folder.name + '.bundle')
            with (args.out / (folder.name + '.log')).open('x') as f:
                subprocess.run(['java', '-Xmx384m', '-cp', d+os.pathsep+args.cp,
                    '-Dtrial.front=ROGUE', '-Dtrial.partner=CLERIC',
                    '-Dtrial.resumeGame='+str(args.parent.resolve()), '-Dtrial.replayInputs='+str(inputs),
                    '-Dtrial.saveGame='+str(target), GAME+'.lan.ExperienceProgress', 'last',
                    str(meta['parent']['seed']), str(meta['submitted'])],
                    stdout=f, check=True, cwd=REPO/'core/src/main/assets')
            if digest(target) != meta['checkpoint']['canonical']:
                raise ValueError("Diagnostic run diverged on " + folder.name)
            print(folder.name, digest(target), flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('cp')
    parser.add_argument('out', type=Path)
    parser.add_argument('parent', type=Path)
    parser.add_argument('routes', nargs='+', type=Path)
    trace(parser.parse_args())
