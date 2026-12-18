#!/usr/bin/env python3
"""Post-run only. Correlate public ledgers with validated combat replays and private checkpoints."""
import argparse
import csv
import gzip
import hashlib
import json
import re
import itertools
import runpy
from collections import Counter
from pathlib import Path

describe = runpy.run_path(str(Path(__file__).with_name('campaign-checkpoint.py')))['describe']


def states(paths):
    for path in paths:
        obj = json.loads(gzip.decompress(path.read_bytes()))
        world = obj['world']
        for h in (world['hero'], obj['guest']):
            def name(item):
                return item['__className'].split('.')[-1]

            def gear(slot):
                i = h.get(slot)
                return f"{name(i)}+{i['level']}" if i else '-'

            pack = [f"{name(i)}*{i['quantity']}" for i in h['inventory']]
            yield [path.name, world['depth'], obj['turn'], h['class'], h['lvl'], h['exp'],
                   5 + 5*h['lvl'], h['HP'], h['HT'], h['STR'], gear('weapon'), gear('armor'),
                   gear('artifact'), h.get('artifact', {}).get('charge'), h['talents_tier_1'],
                   ','.join(pack), world['gold'], describe(path)['canonical']]


def results(folder, replay, base):
    ledger = folder / 'inputs.tsv'
    inputs = ledger.read_text().splitlines()
    if describe(folder/'end.bundle')['canonical'] != describe(replay/'replayed.bundle')['canonical']:
        raise ValueError(f"Replay divergence in {folder}")
    receipts = [x.split('\t') for x in inputs]
    confirmed = [r for r in receipts if r[7] in ('APPLIED', 'PARTY_DEFEATED')]
    used = Counter(x[4] for x in confirmed)
    incoming, gains, kills = Counter(), Counter(), Counter()
    index = before = after = death = cause = acting = victim = at = None
    kill_indices = []
    per_seat = [Counter(), Counter()]
    boss_hits = Counter()
    for row in confirmed:
        per_seat[int(row[0])][row[4]] += 1
    boss_turns = set()
    last_hp = 200
    for line in (replay/'trace.log').read_text().splitlines():
        if not line.startswith('TRACE '):
            continue
        r = line.split()
        if r[1] == 'INPUT':
            index = int(r[2])
            if index >= len(inputs) or r[3:7] != [receipts[index][i] for i in (0, 3, 4, 5)]:
                raise ValueError(f"Trace offset in {folder} {line}")
        elif r[1] == 'KILL':
            gains[int(r[5])] += int(r[8])
            kills[r[2]] += 1
            kill_indices.append(index)
        elif r[1] == 'BOSS':
            hp = int(r[4])
            boss_hits[r[6]] += last_hp-hp
            last_hp=hp
            if death is None:
                before = min(hp, before if before is not None else hp)
            else:
                after = min(hp, after if after is not None else hp)
        elif r[1] == 'LOSS':
            if r[6]=='Tengu':
                boss_turns.add(index)
            incoming[r[6]] += int(r[3])-max(0, int(r[4]))
            if int(r[4]) <= 0 and death is None:
                death, cause, victim, acting, at = index, r[6], r[2], receipts[index][0], before
    if index != len(inputs)-1:
        raise ValueError(f'Incomplete replay {folder}')
    observation = (folder/'public.log').read_text()
    first = re.search(r'DUEL observer=\w+ pos=(\d+) enemy=(\d+)', observation)
    # An attack and an ally's defeat can occur inside one request. A hit
    # recorded by the engine need not be shown on a live pair's next frame.
    public = [None, None]
    lost = 0
    for line in observation.splitlines():
        if line.startswith('FALL '):
            lost = 1
        elif line.startswith('DUEL '):
            match = re.search(r' hp=(\d+)/200\b', line)
            if match:
                value = int(match[1])
                public[lost] = min(public[lost] if public[lost] is not None else value, value)
    state = describe(folder/'end.bundle')
    common = [replay.name, hashlib.sha256(ledger.read_bytes()).hexdigest(), len(inputs), len(confirmed),
              next((i for i,(a,b) in enumerate(zip(inputs,base)) if a != b),
                   'same' if inputs == base else min(len(inputs),len(base))),
              death, victim, acting, cause, state['depth'], *state['hp'],
              state['turn'], state['canonical'], *[dict(x) for x in per_seat],
              *[max((sum(1 for _ in seq) for waiting,seq in itertools.groupby(
                r[4]=='WAIT' for r in confirmed if r[0]==seat) if waiting), default=0) for seat in '01']]
    return (common + [gains[0], gains[1], dict(kills), kill_indices, dict(used), dict(incoming)],
            common + [first.groups() if first else '', before, at, after, dict(used), dict(incoming),
                      dict(boss_hits), len(boss_turns), *[int(before is not None and before<=v) for v in (175,150,125,100)], *public])


def write(path, fields, rows):
    with path.open('x', newline='', encoding='utf-8') as f:
        writer = csv.writer(f,delimiter='\t')
        writer.writerow(fields.split())
        writer.writerows(rows)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('campaign', type=Path)
    cli.add_argument('resume', type=Path)
    cli.add_argument('output', type=Path)
    cli.add_argument('batches', nargs='+')
    cli.add_argument('--checkpoint', type=Path, action='append')
    cli.add_argument('--record-divergence', action='store_true', help='Separate mismatches from the verified table and return a failing status')
    args = cli.parse_args()
    root = args.campaign
    args.output.mkdir(parents=True,exist_ok=True)
    with (args.resume/'lineage.tsv').open() as stream:
        segments = list(csv.DictReader(stream,delimiter='\t'))
    parent = args.resume/segments[0]['parent']
    saves = [parent, *(args.resume/r['save'] for r in segments)]
    growth, bosses, mismatches = [], [], []
    for extra in args.checkpoint or []:
        saves.append(extra)
    for batch in args.batches:
        for ledger in sorted((root/batch).glob('*/inputs.tsv')):
            name = ledger.parent.name
            if batch.startswith('duel'):
                baseline = root/'duel0'/name/'inputs.tsv'
                trace = root/'evidence-watch'/(batch+'_'+name)
            else:
                label = re.sub(r'[B-E]$', 'A', name)
                if name.startswith('boss'):
                    baseline = root/'training/boss0/inputs.tsv'
                elif batch in ('unstick','regain','retreat'):
                    baseline = root/'return/seekE/inputs.tsv'
                elif batch=='flank':
                    baseline = root/'training/gearA/inputs.tsv'
                elif (root/'training'/label/'inputs.tsv').exists():
                    baseline = root/'training'/label/'inputs.tsv'
                elif (root/batch/label/'inputs.tsv').exists() and label != name:
                    baseline = root/batch/label/'inputs.tsv'
                elif (root/batch/name.replace('AB','A')/'inputs.tsv').exists() and name.endswith('AB'):
                    baseline = root/batch/name[:-1]/'inputs.tsv'
                elif 'rise-eight.bundle' in (ledger.parent/'args.log').read_text():
                    baseline = root/'climb'/('eastA' if name.startswith('east') else 'southA')/'inputs.tsv'
                else:
                    baseline = ledger
                trace = root/('evidence-'+batch)/(batch+'_'+name)
            if args.record_divergence:
                check = describe(ledger.parent/'end.bundle')['canonical']
                other = describe(trace/'replayed.bundle')['canonical']
                if check != other:
                    mismatches.append([trace.name,hashlib.sha256(ledger.read_bytes()).hexdigest(),check,other])
                    continue
            policy, boss = results(ledger.parent,trace,baseline.read_text().splitlines())
            relative = baseline.relative_to(root).as_posix()
            policy.append(relative)
            boss.append(relative)
            if batch.startswith('duel') or name.startswith('boss'):
                bosses.append(boss)
            else:
                growth.append(policy)
    common = 'run inputSHA requests confirmed firstDelta firstZero seat acting source depth HP0 HP1 turn normal actions0 actions1 maxWait0 maxWait1 '
    write(args.output/'growth.tsv', 'file depth turn hero level xp next hp maxHp str weapon armor artifact charges talents inventory gold canonical', states(saves))
    write(args.output/'campaign-policies.tsv', common+'xp0 xp1 kills killInputs actions incoming comparison', growth)
    write(args.output/'tengu.tsv', common+'encounter minBoth lastBeforeKO minAfter actions incoming damageBySource turnsWithBossDamage reached175 reached150 reached125 reached100 publicBoth publicAfter comparison', bosses)
    write(args.output/'divergences.tsv', 'run inputSHA original replay', mismatches)
    for table in (growth,bosses):
        print('trials',len(table),'unique ledgers',len(set(row[1] for row in table)))
    if mismatches:
        raise SystemExit(f'{len(mismatches)} divergent replays. See divergences.tsv')


if __name__ == '__main__':
    main()
