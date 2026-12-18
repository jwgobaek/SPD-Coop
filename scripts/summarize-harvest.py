#!/usr/bin/env python3
"""Post-play only. Require ledger, final checkpoint and independent replay to agree."""
import argparse
import csv
from collections import Counter
import hashlib
from pathlib import Path
import re
import runpy

here = Path(__file__).parent
report = runpy.run_path(str(here/'summarize-insight.py'))
helpers = report['helpers']
write = helpers['write']
damage = runpy.run_path(str(here/'summarize-tengu-damage.py'))['attempts']


def scan(campaign, out, groups, revision=68):
    out.mkdir(parents=True, exist_ok=True)
    ledgers, bosses, offers, market, gear, impacts, windows = [], [], [], [], [], [], []
    seen = set()
    bases = {}
    for group in groups:
        root = campaign/group
        fingerprint = hashlib.sha256((root/'guide.txt').read_bytes()).hexdigest()
        experiments = sorted(root.glob('*/args.log'))
        if not experiments:
            raise ValueError(group)
        for run in experiments:
            name = group+'_'+run.parent.name
            replay = campaign/('evidence-'+group)/name
            parent = Path(re.search(r'-Dtrial.resumeGame=(\S+)', run.read_text())[1]).stem
            ledger = (run.parent/'inputs.tsv').read_text().splitlines()
            control, original = bases.setdefault(parent, (name, ledger))
            route, boss = helpers['results'](run.parent, replay, original)
            suffix = [control, parent, fingerprint]
            public = (run.parent/'public.log').read_text().splitlines()
            for line in public:
                if line.startswith('OFFER68 '):
                    _, hero, pos, cell, sprite, quote, label, balance = line.split()
                    market.append([name, hero, pos, cell, sprite, *quote.split(','), label, balance])
            for i, row in enumerate(csv.reader(ledger, delimiter='\t')):
                if row[4] in ('BUY','SELL','DRINK','IDENTIFY','UPGRADE','READ_SCROLL','EAT','EQUIP',
                              'SCROLL_TARGET','SCROLL_CANCEL','UNEQUIP','PICK_UP','TRAVEL','CONSENT'):
                    gear.append([name,parent,i,*row])
            current = []
            report['windows'](run.parent, name, current)
            offers.extend(current)
            if not (revision>=69 and parent.endswith('-gate')) and parent not in ('blade-gate','blade-ten','rise-gate','rise-ten','lock-1'):
                ledgers.append(route+suffix)
                continue
            bosses.append(boss+suffix)
            frames = [r for r in current if r[3]=='Tengu' and (boss[5] is None or r[1]<=boss[5])]
            count = Counter(r[-5] for r in frames if r[-4]=='APPLIED')
            windows.append([name,parent,boss[1],len(frames),*(sum(r[k] for r in frames) for k in (-3,-2,-1)),
                            *(count[v] for v in ('ATTACK','GUIDING_LIGHT','MOVE','WAIT')),boss[19],boss[21],boss[8]])
            if (parent,boss[1]) not in seen:
                impacts.extend(damage(replay))
                seen.add((parent,boss[1]))
    prefix = 'run inputSHA requests confirmed firstDelta firstZero seat acting source depth HP0 HP1 turn normal actions0 actions1 maxWait0 maxWait1 '
    tail = ' comparison parent guideRecordSHA'
    write(out/f'campaign-policies{revision}.tsv',prefix+'xp0 xp1 kills killInputs actions incoming'+tail,ledgers)
    write(out/f'tengu{revision}.tsv',prefix+'encounter minBoth lastBeforeKO minAfter actions incoming damageBySource turnsWithBossDamage reached175 reached150 reached125 reached100 publicBoth publicAfter'+tail,bosses)
    write(out/f'market{revision}.tsv','run hero pos offerCell sprite id price quantity eligible publicLabel gold',market)
    write(out/f'equipment{revision}.tsv','run parent request seat sequence version turn verb cell argument receipt',gear)
    write(out/f'boss-windows{revision}.tsv','run parent ledger windows adjacent clearLineResource moveOrWaitWhenOffered appliedAttack appliedLight appliedMove appliedWait minBoth minAfter firstLoss',windows)
    write(out/f'opportunities{revision}.tsv','run index seat kind hero pos target hp dist peer near line light missile cloak heal before action result adjacent potentialShot movedOrWaited',offers)
    write(out/f'tengu-damage{revision}.tsv','run input turn acting verb cell victim tick from to range skill defense before hit roll dr effective shield hpLost after sinceLastDecision effects',impacts)
    write(out/f'growth{revision}.tsv','file depth turn hero level xp next hp maxHp str weapon armor artifact charges talents inventory gold canonical',
          helpers['states'](sorted(campaign.glob('*.bundle'))))
    for rows in (ledgers,bosses):
        unique = {(r[-2],r[1]):r for r in rows}
        print(len(rows),'runs',len(unique),'unique',sum(r[2] for r in rows),'submitted',
              sum(r[3] for r in rows),'confirmed',Counter(r[8] for r in unique.values()))
    for near in (True,False):
        attacks = [r for r in impacts if (int(r[10])==1)==near]
        print('near' if near else 'far',len(attacks),'attacks',sum(r[14] for r in attacks),'hits',
              sum(r[19] for r in attacks),'HP loss')


if __name__ == '__main__':
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('--revision',type=int,choices=(68,69,70),default=68)
    cli.add_argument('campaign', type=Path)
    cli.add_argument('out', type=Path)
    cli.add_argument('groups', nargs='+', help='Control group first for each parent')
    opts = cli.parse_args()
    scan(opts.campaign, opts.out, opts.groups,opts.revision)
