#!/usr/bin/env python3
"""Post-play metrics, never imported by a seat. Label requests from zero like ExperienceProgress."""
import argparse
from collections import Counter
import csv
import gzip
import hashlib
import json
from pathlib import Path
import re
import runpy

here = Path(__file__).resolve().parent
describe = runpy.run_path(str(here / 'campaign-checkpoint.py'))['describe']


def key(o):
    return o.get('__className', '').rsplit('.', 1)[-1]


def states(file):
    state = json.loads(gzip.decompress(file.read_bytes()))
    for h in (state['world']['hero'], state['guest']):
        tool = h.get('artifact', {})
        hunger = next((b for b in h['buffs'] if key(b) == 'Hunger'), {})
        yield [h['class'], h['lvl'], h['exp'], 5 + 5*h['lvl'], h['STR'], h['HP'], h['HT'],
               h['attackSkill'], h['defenseSkill'], key(tool), tool.get('level'), tool.get('charge'),
               tool.get('partialcharge'), tool.get('coop_recharge', {}).get('time'),
               hunger.get('level'), hunger.get('partialDamage'), state['world']['gold']]


def report(root, dest, groups):
    dest.mkdir(exist_ok=True, parents=True)
    def write(name, columns, rows):
        with (dest/(name+'70.tsv')).open('x',newline='') as out:
            w = csv.writer(out,delimiter='\t')
            w.writerow(columns.split())
            w.writerows(rows)

    summary, records, changes = [], [], []
    for file in sorted(root.glob('*.bundle')):
        info = describe(file)
        for hero in states(file):
            summary.append([file.name,info['depth'],info['turn'],*hero,info['sha256'],info['canonical']])
    write('recharge', 'save depth turn hero level xp needed str hp ht attack defense artifact rank charges partialCharge buffClock hunger hungerFraction gold raw normal',summary)
    known, controls, pure, profiles = {}, {}, set(), {}
    for group in groups:
        for args in sorted((root/group).glob('*/args.log')):
            folder = args.parent
            name = group+'/'+folder.name
            parent = Path(re.search(r'-Dtrial.resumeGame=(\S+)',args.read_text())[1]).name
            meta = describe(root/parent)
            source = meta['canonical']
            data = (folder/'inputs.tsv').read_bytes()
            ledger = data.decode().splitlines()
            rows = list(csv.reader(ledger, delimiter='\t'))
            sig = hashlib.sha256(data).hexdigest()
            pure.add(sig)
            same = known.setdefault((source,sig),name)
            control, base = controls.setdefault(source,(name,ledger))
            delta = next((i for i,(a,b) in enumerate(zip(ledger,base)) if a!=b),None)
            if delta is None and len(base)!=len(rows):
                delta = min(len(base),len(rows))
            final = describe(folder/'end.bundle')
            # A zero-time action can retain the current turn. Check receipt versions,
            # not a presumed one-to-one correspondence with Actor turn offers.
            version = 1
            turn = meta['turn']
            for index, row in enumerate(rows):
                assert int(row[2]) == version and turn <= int(row[3]) <= final['turn'], (name,index,row,version)
                version += row[7] in ('APPLIED','PARTY_DEFEATED')
                turn = int(row[3])
            public = (folder/'public.log').read_text().splitlines()
            profile = next((l.split('=',1)[1] for l in public if l.startswith('PROFILE intro=')), 'unknown')
            condition = profiles.setdefault((source,sig,profile),name)
            for i,(old,new) in enumerate(zip(states(root/parent),states(folder/'end.bundle'))):
                own = Counter(r[4] for r in rows if int(r[0])==i and r[7] in ('APPLIED','PARTY_DEFEATED'))
                trace = [dict(t.split('=',1) for t in line.split()[1:]) for line in public if line.startswith('REGROUP ')]
                trace = [d for d in trace if d['seat']==new[0]]
                before = old[11]
                for d in trace:
                    if int(d['charge'])!=before or d['reason']!='advance':
                        changes.append([name,d['n'],i,d['hp'],d['ally'],d['hungry'],d['starving'],
                                        d['charge'],d['goal'],d['reason'],d['before'],d['after']])
                    before = int(d['charge'])
                xp = new[2]-old[2]+sum(5+5*level for level in range(old[1],new[1]))
                records.append([name,parent,sig,same,control,delta,i,len(rows),sum(own.values()),
                                own['WAIT'],own['MOVE'],own['ATTACK'],own['CLOAK'],own['GUIDING_LIGHT'],
                                own['SHIELD_OF_LIGHT'],own['EAT'],xp,old[1],new[1],new[4],old[5],new[5],
                                old[11],new[11],old[12],new[12],old[14],new[14],meta['depth'],final['depth'],profile,condition])
    print('runs',len(records)//2,'unique parent+ledger',len(known),'ledger only',len(pure),'profile and parent and ledger',len(profiles))
    write('progress', 'run parent ledger unique control firstDelta seat requests ownApplied wait move attack cloak ray shield meals xp level0 level1 str hp0 hp1 initialCharge endCharge initialPartial endPartial hunger0 hunger1 depth0 depth1 intro sameProfileRoute',records)
    write('charge-decisions','run index seat hp visibleAlly hungry starving charges goal reason before after',changes)


if __name__=='__main__':
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument('root',type=Path)
    cli.add_argument('dest',type=Path)
    cli.add_argument('groups',nargs='+')
    report(**vars(cli.parse_args()))
