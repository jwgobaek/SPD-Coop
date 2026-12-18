#!/usr/bin/env python3
"""Package a verified normal campaign and a branch using only allowlisted evidence."""
import argparse
import csv
import hashlib
from pathlib import Path
import re
import runpy
import tempfile
import zipfile

HERE = Path(__file__).resolve().parent
archive = runpy.run_path(str(HERE / 'archive-qa-evidence.py'))
describe = runpy.run_path(str(HERE / 'campaign-checkpoint.py'))['describe']
sha = lambda path: hashlib.sha256(path.read_bytes()).hexdigest()


def normal(path):
    data = describe(path)
    if (data['seed'] != 1105 or data['roster'] != ['ROGUE', 'CLERIC'] or min(data['hp']) <= 0
            or data['mask_trial'] != 'OFF' or data['crown_trial'] != 'OFF'):
        raise ValueError(path)
    return data


def pack(args, work):
    archive['verify'](args.previous)
    chain = args.alternative or 'growth'
    if args.alternative and (not args.extend_growth or not re.fullmatch('[a-z]{1,18}',chain)
                             or chain in ('growth','lineage','encounter')):
        raise ValueError('Use an independent branch name and --extend-growth')
    root = work/'resume'
    root.mkdir()
    with zipfile.ZipFile(args.previous) as src:
        for filename in src.namelist():
            if filename in ('lineage.tsv', 'encounter.tsv', 'last-duo.tsv') or re.fullmatch(
                    r'[a-z0-9-]+\.bundle|\d\d-[a-z0-9]+/(?:inputs\.tsv|guide\.txt|(?:VaultPublicRoute|ExperienceProgress)\.java\.txt)', filename):
                src.extract(filename, root)
            elif args.extend_growth and re.fullmatch(
                    r'growth-\d\d/(?:inputs\.tsv|guide\.txt|(?:VaultPublicRoute|ExperienceProgress)\.java\.txt)', filename):
                src.extract(filename, root)
        if args.extend_growth:
            src.extract('growth.tsv', work)
            if args.alternative:
                src.extract('growth.tsv',root)
    with (root/'lineage.tsv').open() as stream:
        original = list(csv.DictReader(stream, delimiter='\t'))
    base = work/'growth.tsv' if args.extend_growth else root/'lineage.tsv'
    with base.open() as stream:
        reader = csv.DictReader(stream, delimiter='\t')
        rows = list(reader)
    pivot, = [i for i,r in enumerate(rows) if r['save'] == args.branch]
    if args.extend_growth and not args.alternative and pivot != len(rows)-1:
        raise ValueError('Extend the last save of the prior growth chain')
    start_step = sum(r['inputs'].startswith('growth-') for r in rows[:pivot+1])
    parent = root/args.branch
    with (root/f'{chain}.tsv').open('x') as stream:
        table = csv.writer(stream, delimiter='\t')
        table.writerow(reader.fieldnames)
        for row in rows[:pivot+1]:
            table.writerow(row.values())
        for step,(trial, ledger, result) in enumerate(args.segment, start_step):
            trial, ledger, result = map(Path, (trial, ledger, result))
            target = root/result.name
            if target.exists() or not re.fullmatch(r'[a-z0-9-]+\.bundle', target.name):
                raise ValueError(target)
            start = normal(parent)
            end = normal(result)
            if start['turn'] >= end['turn'] or end['depth'] not in (start['depth'], start['depth']+1):
                raise ValueError(result)
            evidence = root/f'{chain}-{step:02d}'
            evidence.mkdir()
            entries = ledger.read_bytes().splitlines(keepends=True)
            if not entries or entries != (trial/'inputs.tsv').read_bytes().splitlines(keepends=True)[:len(entries)]:
                raise ValueError('Expected an exact ledger or prefix')
            for entry in entries:
                if not re.fullmatch(rb'[01](?:\t[0-9]+){3}\t[A-Z_]+\t-?[0-9]+\t[0-9]+\t[A-Z_]+',entry.strip()):
                    raise ValueError('Unexpected receipt fields')
            request = evidence/'inputs.tsv'
            request.write_bytes(ledger.read_bytes())
            target.write_bytes(result.read_bytes())
            if args.early and step==start_step:
                prefix, snapshot = args.early
                if (not re.fullmatch('[a-z0-9-]+[.]bundle',snapshot.name)
                        or (root/snapshot.name).exists() or not prefix.stat().st_size
                        or not request.read_bytes().startswith(prefix.read_bytes())
                        or not prefix.read_bytes().endswith(b'\n')
                        or not start['turn'] < normal(snapshot)['turn'] < end['turn']):
                    raise ValueError('Expected an earlier decision boundary in the first new segment')
                (root/snapshot.name).write_bytes(snapshot.read_bytes())
                (evidence/'early.tsv').write_bytes(prefix.read_bytes())
            hashes = (trial.parent/'guide.txt').read_text().splitlines()
            if not hashes or any(not re.fullmatch(r'[a-f0-9]{64}  scripts/verification/(ExperienceProgress|VaultPublicRoute)\.java', h) for h in hashes):
                raise ValueError('Missing guide identities')
            for identity in hashes:
                digest, filename = identity.split('  ')
                filename = Path(filename).name
                snapshot = trial.parent.parent/f'Guide-{trial.parent.name}.txt'
                choices = [HERE/'verification'/filename]
                if filename == 'VaultPublicRoute.java':
                    choices.insert(0, snapshot)
                choices.extend(args.guide or [])
                for src in choices:
                    if src.is_file() and sha(src) == digest:
                        (evidence/(filename+'.txt')).write_bytes(src.read_bytes())
                        break
                else:
                    if args.require_snapshots:
                        raise ValueError(f'Missing snapshot {identity}')
            flags = [o for o in (trial/'args.log').read_text().split() if re.fullmatch(r'-Dtrial\.\w+=[\w.-]+',o)
                     and not o.startswith(('-Dtrial.save','-Dtrial.resume','-Dtrial.record'))]
            (evidence/'guide.txt').write_text('\n'.join(hashes+[' '.join(flags),'last 1105 '+str(len(entries))])+'\n')
            table.writerow([args.game,parent.name,start['sha256'],start['canonical'],request.relative_to(root),
                            sha(request),len(entries),sum(l.strip().endswith(b'\tAPPLIED') for l in entries),
                            target.name,end['sha256'],end['canonical'],end['depth'],end['turn'],*end['hp']])
            parent = target
    (root/'README.md').write_text(f"""# Seed 1105 normal campaign
Game {args.game}. The original prison route ends at {original[-1]['save']}.
The {chain} branch from {args.branch} ends at {parent.name}.
Run from the matching public tools checkout with Java 21 and the game test classpath CP.
BASE_CP must match the original route reader below. Use different empty output paths. Each room is started from its predecessor's actual result.

    python3 scripts/replay-prison-chain.py "$DIR" "$BASE_CP" "$OUT/base" --reader {args.base_reader or args.game}
    python3 scripts/replay-prison-chain.py "$DIR" "$CP" "$OUT/growth" --reader {args.game} --lineage growth.tsv

The ledgers determine the inputs. The guides are historical references.
No session credentials are needed. Verify SHA256SUMS.txt after extraction.
""")
    if args.alternative:
        with (root/'README.md').open('a') as instructions:
            print(f'\nUse this additional route for the {chain} branch.\n',file=instructions)
            print(f'    python3 scripts/replay-prison-chain.py "$DIR" "$CP" "$OUT/{chain}" --reader {args.game} --lineage {chain}.tsv',file=instructions)
    selection = work/'members.txt'
    selection.write_text(''.join(str(f.relative_to(root))+'\n' for f in sorted(root.rglob('*')) if f.is_file()))
    archive['create'](root, selection, args.output)


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('previous', type=Path)
    p.add_argument('output', type=Path)
    p.add_argument('--game', required=True)
    p.add_argument('--extend-growth', action='store_true', help='Append to the previous archive growth branch')
    p.add_argument('--alternative', help='Preserve the original growth table and fork a named route')
    p.add_argument('--early', type=Path, nargs=2, metavar=('PREFIX','SNAPSHOT'))
    p.add_argument('--base-reader', help='Original route verification build')
    p.add_argument('--guide', type=Path, action='append', help='Extra source snapshot matched by recorded SHA-256')
    p.add_argument('--require-snapshots', action='store_true')
    p.add_argument('--branch', default='regroup-1.bundle')
    p.add_argument('--segment', nargs=3, metavar=('TRIAL', 'LEDGER', 'RESULT'), action='append', required=True)
    a = p.parse_args()
    if not all(re.fullmatch('[a-f0-9]{40}',v) for v in (a.game, a.base_reader or a.game)):
        p.error('full game revision required')
    with tempfile.TemporaryDirectory() as w:
        pack(a,Path(w))
