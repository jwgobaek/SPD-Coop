#!/usr/bin/env python3
"""Verify and summarize completed public-guide experiments. Never imported by the game."""
import argparse
import csv
import hashlib
from collections import Counter
from pathlib import Path
import re
import runpy

helpers = runpy.run_path(str(Path(__file__).with_name('summarize-prison-growth.py')))


def windows(folder, label, rows):
    # Associate only an explicit public offer with the next decision index.
    # A clear geometric path does not prove the server would accept the shot.
    ledger = list(csv.reader((folder/'inputs.tsv').read_text().splitlines(), delimiter='\t'))
    pending = None
    # CONSENT may be sent by the other seat inside the same guide decision.
    # Match the recorded input by order, never the raw decision index.
    decisions = [i for i, r in enumerate(ledger) if r[4] != 'CONSENT']
    for line in (folder/'public.log').read_text().splitlines():
        if line.startswith('WINDOW '):
            if pending:
                raise ValueError('Unpaired public offer in '+label)
            pending = dict(token.split('=',1) for token in line.split()[1:])
        if pending and line.startswith('MEAL '):
            i = decisions[int(line.split()[1].split('=')[1])]
            r = ledger[i]
            if r[0] != str(['ROGUE','CLERIC'].index(pending['hero'])):
                raise ValueError((label,i,r[0],pending))
            near = int(pending['dist']) == 1
            shot = pending['line']=='true' and (pending['light']=='true' or pending['missile']=='true')
            rows.append([label,i,r[0],*pending.values(),r[4],r[7],int(near),int(shot),
                         int((near or shot) and r[4] in ('MOVE','WAIT'))])
            pending = None
    if pending:
        raise ValueError('Missing final decision '+label)


def summarize(campaign, out):
    out.mkdir(parents=True, exist_ok=True)
    saves = [campaign/(n+'.bundle') for n in ('regroup-1','rise-eight','rise-armor','rise-nine','rise-ten','rise-gate','blade-nine','blade-ten','blade-gate','lock-1')]
    write = helpers['write']
    write(out/'growth67.tsv','file depth turn hero level xp next hp maxHp str weapon armor artifact charges talents inventory gold canonical',
          helpers['states'](saves))
    plans = {'rise-eight':'first/guardA','lock-1':'first/bossA','rise-nine':'delve67/regular0',
             'rise-ten':'lock67/scout0','rise-gate':'gate67/bossA','blade-ten':'edge67/boss124','blade-gate':'stalk67/blade-0-0-false'}
    growth, bosses, offers, errors = [], [], [], []
    for log in sorted(campaign.glob('*/*/inputs.tsv')):
        folder = log.parent
        if not (folder/'args.log').exists():
            continue
        tag = folder.parent.name
        label = tag+'_'+folder.name
        replay = campaign/('evidence-'+tag)/label
        parent = Path(re.search(r'-Dtrial.resumeGame=(\S+)', (folder/'args.log').read_text())[1]).stem
        ref = plans.setdefault(parent,tag+'/'+folder.name)
        if tag=='sentry' and folder.name.startswith(('watch','fire')):
            ref = 'sentry/watch0'
        base = (campaign/ref/'inputs.tsv').read_text().splitlines()
        try:
            g,b = helpers['results'](folder, replay, base)
        except (ValueError, FileNotFoundError) as exc:
            errors.append([label, hashlib.sha256(log.read_bytes()).hexdigest(), str(exc)])
            continue
        extra = [ref,parent,hashlib.sha256((folder.parent/'guide.txt').read_bytes()).hexdigest()]
        if parent in ('rise-gate','rise-ten','lock-1','blade-ten','blade-gate'):
            bosses.append(b+extra)
        else:
            growth.append(g+extra)
        windows(folder,label,offers)
    common = 'run inputSHA requests confirmed firstDelta firstZero seat acting source depth HP0 HP1 turn normal actions0 actions1 maxWait0 maxWait1 '
    suffix = ' comparison parent guideRecordSHA'
    write(out/'guard67.tsv', common+'xp0 xp1 kills killInputs actions incoming'+suffix, growth)
    write(out/'tengu67.tsv', common+'encounter minBoth lastBeforeKO minAfter actions incoming damageBySource turnsWithBossDamage reached175 reached150 reached125 reached100 publicBoth publicAfter'+suffix, bosses)
    write(out/'opportunities67.tsv','run index seat kind hero pos target hp dist peer near line light missile cloak heal before action result adjacent potentialShot movedOrWaited',offers)
    write(out/'unmatched67.tsv','run inputSHA issue',errors)
    for rows in (growth,bosses):
        by_path = {(r[-2],r[1]):r for r in rows}
        print(len(rows), 'trials', len(by_path), 'distinct ledgers within parents',
              'first losses', Counter(r[8] for r in by_path.values()))
    if errors:
        raise SystemExit(f'Unverified runs {len(errors)}')


if __name__=='__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('campaign', type=Path)
    p.add_argument('output', type=Path)
    a = p.parse_args()
    summarize(a.campaign,a.output)
