#!/usr/bin/env python3
"""Capture a normal co-op trial or replay its exact public inputs from a private parent bundle."""
import argparse
import csv
import gzip
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
DRIVER = ROOT / 'scripts/compare-play-experience.py'


def sha(data):
    return hashlib.sha256(data).hexdigest()


def describe(path):
    raw = path.read_bytes()
    game = json.loads(gzip.decompress(raw))
    world = game['world']
    canonical = json.dumps(game, sort_keys=True, ensure_ascii=False, separators=(',', ':')).encode()
    return {'file': path.name, 'bytes': len(raw), 'sha256': sha(raw), 'canonical': sha(canonical),
            'seed': world['seed'], 'depth': world['depth'], 'turn': game['turn'],
            'roster': [world['hero']['class'], game['guest']['class']],
            'mask_trial': game.get('mask_trial', 'OFF'), 'crown_trial': game.get('crown_trial', 'OFF'),
            'hp': [world['hero']['HP'], game['guest']['HP']]}


def git(*args):
    return subprocess.check_output(['git', *args], cwd=ROOT, text=True).strip()


def rows(path):
    with path.open() as stream:
        return list(csv.reader(stream, delimiter='\t'))


def run(args):
    parent = describe(args.parent)
    if parent['roster'] != [args.front, args.partner]:
        raise ValueError('Requested roster differs from the saved heroes')
    args.directory.mkdir(mode=0o700, parents=True, exist_ok=False)
    ledger = args.directory / 'inputs.tsv'
    end = args.directory / 'checkpoint.bundle'
    log = args.directory / 'public.log'
    options = ['--seeds', str(parent['seed']), '--policies', 'last', '--front', args.front,
               '--partner', args.partner, '--budget', str(args.budget), '--resume-game', str(args.parent.resolve()),
               '--save-game', str(end.resolve()), '--record-inputs', str(ledger.resolve())]
    guide = args.guide
    if guide and guide[0]=='--':
        guide=guide[1:]
    def allowed_argument(index, value):
        if index and guide[index-1] == '--third-rally':
            return value in {'off','trail','recall','pair'}
        if index and guide[index-1] in ('--survey', '--prison-survey'):
            return value in {'east','west','north','south','nearest'}
        if index and guide[index-1] == '--sewer-rally':
            return value in {'meet','cover','recall'}
        if index and guide[index-1] in ('--corridor-after', '--footwork'):
            return re.fullmatch(r'[0-9]{1,6}', value) is not None
        return re.fullmatch(r'--[a-z-]+|scout|meet|wait', value) is not None

    if any(not allowed_argument(i, x) for i, x in enumerate(guide)) or any(
            x in {'--budget','--save-game','--save-floors','--resume-game','--record-inputs','--replay-inputs',
                  '--seeds','--policies','--front','--partner','--help'} for x in guide):
        raise ValueError('Use guide flags only after --')
    with log.open('x') as output:
        subprocess.run([sys.executable, str(DRIVER), args.classpath, *options, *guide], stdout=output, check=True)
    revision = re.search(r'^ENGINE_BUILD ([a-f0-9]{7,40})$', log.read_text(), re.M)
    if not revision:
        raise ValueError('Missing engine build ID')
    inputs = rows(ledger)
    metadata = {'format': 1, 'engine_commit': git('rev-parse', revision[1]+'^{commit}'),
                'guide_commit': git('rev-parse','HEAD'), 'guide_sources': {
                    name: sha((ROOT / name).read_bytes()) for name in (
                        'scripts/compare-play-experience.py','scripts/verification/ExperienceProgress.java',
                        'scripts/verification/VaultPublicRoute.java')}, 'guide_arguments': guide,
                'front': args.front, 'partner': args.partner, 'experience': 'last', 'budget': args.budget,
                'parent': parent, 'checkpoint': describe(end), 'inputs_sha256': sha(ledger.read_bytes()),
                'submitted': len(inputs), 'confirmed': sum(r[7] in ('APPLIED','PARTY_DEFEATED') for r in inputs),
                'public_log_sha256': sha(log.read_bytes())}
    (args.directory / 'manifest.json').write_text(json.dumps(metadata, indent=2)+'\n')
    print(json.dumps(metadata['checkpoint']))


def replay(args):
    metadata = json.loads((args.directory/'manifest.json').read_text())
    ledger = args.directory/'inputs.tsv'
    parent = describe(args.parent)
    if any(parent[k] != metadata['parent'][k] for k in ('sha256', 'canonical')):
        raise ValueError('Parent checkpoint does not match the recorded bytes')
    if sha(ledger.read_bytes()) != metadata['inputs_sha256'] or len(rows(ledger)) != metadata['submitted']:
        raise ValueError('Recorded request count or ledger checksum differs')
    for name, checksum in metadata['guide_sources'].items():
        if name not in ('scripts/compare-play-experience.py', 'scripts/verification/ExperienceProgress.java',
                        'scripts/verification/VaultPublicRoute.java') or sha((ROOT / name).read_bytes()) != checksum:
            raise ValueError('Replay needs the recorded guide sources')
    n = metadata['submitted'] if args.prefix is None else args.prefix
    if not 0 <= n <= metadata['submitted']:
        raise ValueError('Prefix outside recorded run')
    cmd = [sys.executable, str(DRIVER), args.classpath, '--seeds', str(metadata['parent']['seed']),
           '--policies','last','--front',metadata['front'],'--partner',metadata['partner'],
           '--resume-game',str(args.parent.resolve()),'--save-game',str(args.output.resolve()),'--budget',str(n),
           '--replay-inputs',str(ledger.resolve())]
    output = subprocess.check_output(cmd,text=True)
    print(output,end='')
    build=re.search(r'^ENGINE_BUILD ([a-f0-9]{7,40})$',output,re.M)
    if not build or not metadata['engine_commit'].startswith(build[1]):
        raise ValueError('Runtime build differs from the recorded engine')
    state=describe(args.output)
    if args.prefix is None and state['canonical'] != metadata['checkpoint']['canonical']:
        raise ValueError('Receipts matched but the normalized checkpoint diverged')
    same_bytes = state['sha256'] == metadata['checkpoint']['sha256'] if args.prefix is None else None
    if args.exact_bytes and same_bytes is not True:
        raise ValueError('The full checkpoint bytes do not match')
    evidence={'parent':metadata['parent'], 'engine_commit':metadata['engine_commit'],
              'guide_commit':metadata['guide_commit'], 'front':metadata['front'],'partner':metadata['partner'],
              'experience':'last','inputs_sha256':metadata['inputs_sha256'],'submitted':n,
              'confirmed':sum(r[7] in ('APPLIED','PARTY_DEFEATED') for r in rows(ledger)[:n]),
              'checkpoint':state, 'same_file_bytes':same_bytes,
              'source_manifest_sha256':sha((args.directory/'manifest.json').read_bytes())}
    with args.output.with_suffix('.manifest.json').open('x') as out:
        json.dump(evidence,out,indent=2)
    print(json.dumps(state))


if __name__ == '__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    commands=parser.add_subparsers(dest='command',required=True)
    capture=commands.add_parser('record')
    repeat=commands.add_parser('replay')
    for cmd in (capture,repeat):
        cmd.add_argument('classpath')
        cmd.add_argument('parent',type=Path)
        cmd.add_argument('directory',type=Path)
    capture.add_argument('--front',required=True)
    capture.add_argument('--partner',required=True)
    capture.add_argument('--budget',required=True,type=int)
    repeat.add_argument('output',type=Path)
    repeat.add_argument('--prefix',type=int)
    repeat.add_argument('--exact-bytes',action='store_true',help='Also require the original compressed bytes')
    if '--' in sys.argv[1:]:
        idx=sys.argv.index('--')
        args=parser.parse_args(sys.argv[1:idx])
        if args.command!='record': parser.error('Guide options are only valid for record')
        args.guide=sys.argv[idx+1:]
    else:
        args=parser.parse_args()
        args.guide=[]
    (run if args.command=='record' else replay)(args)
