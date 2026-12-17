#!/usr/bin/env python3
"""Resume each supplied normal market checkpoint in a new JVM and compare to the uninterrupted run."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import runpy
import subprocess
import tempfile

HERE = Path(__file__).resolve().parent
describe = runpy.run_path(str(HERE / 'campaign-checkpoint.py'))['describe']


def checkpoint(path, digest):
    meta = json.loads(path.with_suffix('.manifest.json').read_text(encoding='utf8'))
    if meta['checkpoint'] != describe(path) or meta['inputs_sha256'] != digest:
        raise ValueError(f'Checkpoint or input digest mismatch for {path}')
    return meta


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('classpath', help='Absolute core:test classpath including the pinned game')
    parser.add_argument('ledger', type=Path)
    parser.add_argument('output', type=Path, help='New directory outside the repository')
    parser.add_argument('reference', type=Path, help='Checkpoint after the last input of the slice')
    parser.add_argument('starts', type=Path, nargs='+', help='Earlier checkpoints of the same ledger')
    args = parser.parse_args()
    digest = hashlib.sha256(args.ledger.read_bytes()).hexdigest()
    ref = checkpoint(args.reference, digest)
    end = ref['submitted']
    out = args.output.resolve()
    out.mkdir(parents=True)
    with tempfile.TemporaryDirectory() as classes:
        subprocess.run(['javac', '--release', '11', '-cp', args.classpath, '-d', classes,
                        HERE / 'verification/MarketContinuity.java'], check=True)
        for path in args.starts:
            m = checkpoint(path, digest)
            start = m['submitted']
            if not 0 <= start < end or any(m[k] != ref[k] for k in (
                    'parent', 'engine_commit', 'front', 'partner', 'experience', 'source_manifest_sha256')):
                raise ValueError(f'Incompatible prefix {path}')
            target = out / f'{start}-to-{end}.bundle'
            with target.with_suffix('.log').open('x', encoding='utf8') as log:
                subprocess.run(['java', '-Xmx256m', '-Dorg.lwjgl.system.SharedLibraryExtractPath=' + classes,
                                '-cp', classes + os.pathsep + args.classpath,
                                'com.shatteredpixel.shatteredpixeldungeon.lan.MarketContinuity',
                                path.resolve(), args.ledger.resolve(), str(start), str(end), target,
                                ref['engine_commit'][:12]], cwd=HERE.parent / 'core/src/main/assets',
                               stdout=log, stderr=subprocess.STDOUT, check=True)
            actual = describe(target)
            if actual['canonical'] != ref['checkpoint']['canonical']:
                raise ValueError(f'Checkpoint diverged at {target}')
            print('PASS', start, end, actual['canonical'])


if __name__ == '__main__':
    main()
