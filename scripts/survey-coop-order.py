#!/usr/bin/env python3
"""Index Java candidates separately from measured full-save differences."""
import argparse
import csv
import hashlib
from pathlib import Path
import re
import runpy
from collections import Counter

HERE = Path(__file__).resolve().parent
SRC = HERE.parent/'core/src/main/java/com/shatteredpixel/shatteredpixeldungeon'
CHECKPOINT = runpy.run_path(str(HERE/'campaign-checkpoint.py'))['describe']
effects = {'ScrollOfRage':'Amok','ScrollOfRetribution':'Blindness','ScrollOfPsionicBlast':'lethal',
           'ScrollOfDread':'Dread','ScrollOfTerror':'Terror','ScrollOfLullaby':'Drowsy'}
matcher = re.compile(r'\b(?:Dungeon\.level\.mobs|\w+\.mobs\b|HashMap\s*<|HashSet\s*<|\.entrySet\(\)|\.keySet\(\)|\.values\(\))')
method = re.compile(r'^\s*(?:public |private |protected |static |final |synchronized |abstract )+[\w<>.,?\[\] ]*?\s+(\w+)\s*\(')


def rows():
    for file in sorted(SRC.rglob('*.java')):
        source = file.read_text().splitlines()
        scope = '<class>'
        for n,line in enumerate(source):
            if line.lstrip().startswith(('//','*','import ', 'package ')):
                continue
            definition = method.match(line)
            if definition:
                scope = definition[1]
            match = matcher.search(line)
            if not match:
                continue
            window = '\n'.join(source[n:n+24])
            indicators = [text for text,pattern in (
                ('buff',r'Buff\.(?:affect|prolong|append)\('), ('damage',r'\bdamage(?:Target)?\('),
                ('identity',r'\b(?:id|identity)\('), ('loot', r'\bdrop\(|Generator\.'),
                ('actor',r'\b(?:GameScene|Actor)\.add\(')) if re.search(pattern,window)]
            state = 'UNVERIFIED_CANDIDATE'
            test = ''
            if file.stem in effects and 'Dungeon.level.mobs' in line:
                test = file.stem
                state = 'SEE_MEASUREMENTS'
            if file.stem=='CoopReading' and scope=='safeTargets':
                state='READ_ONLY_VETO'
            if file.stem=='CoopFloors' and 'CoopSession.floorItems(next,' in line:
                state='STABLE_FLOOR_ITEMS'
            yield [file.relative_to(SRC),n+1,scope,match[0],','.join(indicators),
                   int('Random.' in window),state,test,line.strip()[:160]]


def measure(parent, variant):
    for effect in effects:
        for seat in range(2):
            key = f'{effect}-{seat}'
            raw = parent/key/'before.bundle'
            if raw.read_bytes() != (variant/key/'before.bundle').read_bytes():
                raise ValueError('Unmatched parents '+key)
            hashes = []
            for root in (parent,variant):
                hashes.append(Counter(CHECKPOINT(root/key/f'{i}.bundle')['canonical'] for i in range(12)))
            old,new = hashes
            status = 'REPRODUCED' if len(old)>1 else ('ORDERED' if effect in ('ScrollOfTerror','ScrollOfRetribution') else 'NOT_REPRODUCED')
            yield [key,hashlib.sha256(raw.read_bytes()).hexdigest(),effects[effect],status,len(old),len(new),
                   int(effect in ('ScrollOfRage','ScrollOfDread','ScrollOfLullaby')),dict(old),dict(new)]


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('output',type=Path)
    p.add_argument('--paired',type=Path,nargs=2,metavar=('RELEASE','PROPOSAL'))
    a=p.parse_args()
    a.output.mkdir(exist_ok=True,parents=True)
    with (a.output/'determinism-audit67.tsv').open('x',newline='') as out:
        w=csv.writer(out,delimiter='\t')
        w.writerow('file line nearestDeclaration collection hintsIn24Lines randomTextIn24Lines scope measurement source'.split())
        w.writerows(rows())
    if a.paired:
        with (a.output/'order-pairs67.tsv').open('x',newline='') as out:
            w=csv.writer(out,delimiter='\t')
            w.writerow('trial beforeSHA effect observedOnRelease hashes12 proposalHashes12 changedInProposal release proposed'.split())
            w.writerows(measure(*a.paired))
