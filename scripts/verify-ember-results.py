#!/usr/bin/env python3
"""Rebuild the SYNC70 campaign and migration tables from the extracted private archive."""
import argparse
import hashlib
from pathlib import Path
import subprocess
import sys

HERE = Path(__file__).resolve().parent
# Keep the original execution order. The first matching run serves as the control.
GROUPS = (
    'sun70 flank70 spring70 screen70 bridge70 recover70 reserve70 escort70 follow70 '
    'brook70 ferry70 gear70 gloom70 knoll70 column70 range70 shelter70 coast70 cover70 '
    'hunger70 winter70 sleet70 glacier70 creek70 short70'
).split()
GAME = '619ac46e715e84653ee7f0c18bec820b119be2df'
LEGS = ('high-eight', 'mist-eight', 'before-mob', 'relief', 'ember-live')


def run(script, *args):
    subprocess.run([sys.executable, HERE/script, *args], check=True, cwd=HERE.parent)


def compare(path, expected):
    if path.read_bytes() != expected.read_bytes():
        raise ValueError(f'Different files: {path} and {expected}')
    print('MATCH', path.name, hashlib.sha256(path.read_bytes()).hexdigest(), flush=True)


def rebuild(root, out):
    run('join-ember-migration.py', root, out/'migration70.tsv')
    run('check-ember-order.py', root, out/'repeated70.tsv', '--gear')
    for table in ('migration70.tsv', 'repeated70.tsv'):
        compare(out/table, root/table)
    run('audit-relay-fights.py', root/'campaign', out/'fights', *GROUPS, '--revision', '70')
    run('report-ember-growth.py', root/'campaign', out/'growth', *GROUPS)
    for directory in ('fights', 'growth'):
        for table in sorted((out/directory).glob('*.tsv')):
            compare(table, root/table.name)
    run('summarize-ember-duels.py', root, out/'duels70.tsv')
    compare(out/'duels70.tsv', root/'duels70.tsv')
    compare(root/'high-eight.bundle', root/'resume/high-eight.bundle')


def replay(root, out, classpath):
    for leg in LEGS:
        flags = ['--completed-intro'] if leg in ('high-eight', 'mist-eight') else []
        run('replay-prison-chain.py', root, classpath, out/leg,
            '--reader', GAME, '--lineage', f'ember-{leg}.tsv', *flags)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('root', type=Path, help='Verified extraction, including SHA256SUMS.txt')
    cli.add_argument('out', type=Path, help='New output directory outside the archive')
    cli.add_argument('--classpath', help='Run all five replay branches with the absolute SYNC70 test classpath')
    cli.add_argument('--resume-only', action='store_true', help='Use the separate RESUME archive')
    args = cli.parse_args()
    root, out = args.root.resolve(strict=True), args.out.resolve()
    if root == out or root in out.parents:
        cli.error('Keep the extracted archive immutable')
    if args.resume_only and not args.classpath:
        cli.error('--resume-only requires --classpath')
    if not (root/'SHA256SUMS.txt').is_file():
        cli.error('Expected a verified extraction')
    out.mkdir(parents=True)
    if not args.resume_only:
        rebuild(root, out)
    if args.classpath:
        replay(root if args.resume_only else root/'resume', out, args.classpath)
    print('Verified', 'tables' if not args.resume_only else 'RESUME',
          'and five replays' if args.classpath else 'without JVM replay')


if __name__ == '__main__':
    main()
