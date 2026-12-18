#!/usr/bin/env python3
"""Replay a private sequence of normal floors across replica resets.

Run in the public checkout after verifying and extracting the private archive.
Each predecessor is the output of the preceding Java process. The reference
file is used only for comparison, never substituted for a divergent result.
"""
import argparse
import csv
import hashlib
from pathlib import Path
import runpy
import subprocess
import os

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
PKG = 'com.shatteredpixel.shatteredpixeldungeon.lan.'
describe = runpy.run_path(str(HERE / 'campaign-checkpoint.py'))['describe']


def member(root, name):
    p = root / name
    if p.is_symlink() or p.resolve() != p or root not in p.parents or not p.is_file():
        raise ValueError(name)
    return p


def main(args):
    root = args.resume.resolve(strict=True)
    work = args.out.resolve()
    work.mkdir(parents=True)
    cp = os.pathsep.join(str(Path(s).resolve()) for s in args.classpath.split(os.pathsep))
    classes = work / 'classes'

    files = ('ComboSlots', 'VaultPublicRoute', 'ExperienceProgress', 'RepeatCampaign', 'ArrivalCheck')
    subprocess.run(['javac', '--release', '11', '-cp', cp, '-d', classes,
                    *(HERE/'verification'/(name+'.java') for name in files)], check=True)
    java = ['java', '-Xmx448m', '-cp', str(classes) + os.pathsep + cp]
    if args.completed_intro:
        java.insert(1, "-Dtrial.completedIntro=true")
    cwd = ROOT / 'core/src/main/assets'
    with member(root, args.lineage).open() as stream:
        chain = list(csv.DictReader(stream, delimiter='\t'))
    if not chain:
        raise ValueError('No replay segments')
    parent = member(root, chain[0]['parent'])
    total = 0
    for i, row in enumerate(chain):
        if i and row['parent'] != chain[i-1]['save']:
            raise ValueError('Discontinuous lineage')
        supplied = member(root, row['parent'])
        if describe(supplied)['sha256'] != row['parent_raw'] or describe(parent)['canonical'] != row['parent_normal']:
            raise ValueError('Unexpected parent for segment %d' % i)
        ledger = member(root, row['inputs'])
        if hashlib.sha256(ledger.read_bytes()).hexdigest() != row['inputs_hash']:
            raise ValueError(ledger)
        with ledger.open() as stream:
            events = list(csv.reader(stream, delimiter='\t'))
        if any(len(event) != 8 for event in events) or sum(event[7] == 'APPLIED' for event in events) != int(row['confirmed']):
            raise ValueError(f'Receipt count mismatch in {ledger}')
        requests = len(events)
        if requests != int(row['requests']) or not requests:
            raise ValueError('Incomplete ledger')
        total += requests
        stem = work / f'run-{i:02d}'
        with stem.with_suffix('.log').open('x') as log:
            subprocess.run([*java, PKG+'RepeatCampaign', args.reader or row['engine'], parent, ledger, stem, '1'],
                           cwd=cwd, stdout=log, stderr=subprocess.STDOUT, check=True)
        parent = Path(f'{stem}-1.bundle')
        fresh = describe(parent)
        baseline = describe(member(root, row['save']))
        if ([int(row[k]) for k in ('depth', 'turn', 'hp0', 'hp1')] !=
                [fresh['depth'], fresh['turn'], *fresh['hp']]):
            raise ValueError(f'Arrival metadata mismatch in segment {i}')
        if (baseline['sha256'] != row['raw'] or baseline['canonical'] != row['normal']
                or fresh['canonical'] != baseline['canonical']):
            raise ValueError(f'State mismatch at segment {i}: {fresh}')
        print(i, requests, row['save'], fresh['depth'], fresh['turn'], fresh['hp'],
              fresh['sha256'], fresh['canonical'], flush=True)
    subprocess.run([*java, PKG+'ArrivalCheck', args.reader or chain[-1]['engine'], parent, str(fresh['depth']),
                    work/'after-wait.bundle'], cwd=cwd, check=True)
    print('MATCH', total, 'requests including rejected actions')


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('resume', type=Path)
    p.add_argument('classpath', help='Game + test runtime from :core:coopTestClasspath')
    p.add_argument('out', type=Path, help='New directory for this run')
    p.add_argument('--lineage', default='lineage.tsv', help='Relative path of the selected branch table')
    p.add_argument('--reader', help='Replay immutable writer records with this game build and enforce the same hashes')
    p.add_argument("--completed-intro", action="store_true",
                   help="Only for paths explicitly recorded with the intro already completed")
    main(p.parse_args())
