#!/usr/bin/env python3
"""Offline summaries. Read the original ledger, actor trace and both players' previous observations."""
from pathlib import Path
import re, csv, sys
from collections import Counter

def report(fallback_width, traces, output):
    with output.open('x') as stream:
        w=csv.writer(stream,delimiter='\t')
        w.writerow('run index requestSeat action fallen class actor mode hpBefore rawHPAfter lossOnHit damageSinceOffer totalDamage blastDamage splits seenMax newContact maxAdjacent attacks0 attacks1 shields'.split())
        for folder in sorted(traces.glob('*/trace.log')):
            totals=[0,0]
            since=[0,0]
            attacks=[0,0]
            shield=blast=splits=seen=adjacent=0
            prior=[set(),set()]
            joined=0
            pending=None
            result=None
            for line in folder.read_text().splitlines():
                if not line.startswith('TRACE '): continue
                fields=line.split()
                kind=fields[1]
                if kind=='INPUT':
                    request,seat=map(int,fields[2:4])
                    pos=int(fields[7])
                    width=re.search(r'width=(\d+)',line)
                    root=int(width[1]) if width else fallback_width
                    if root < 1:
                        raise ValueError('Missing historical width')
                    action=fields[5]
                    attacks[seat]+=action in ('ATTACK','THROW','ZAP','GUIDING_LIGHT','SHOOT')
                    since[seat]=0
                    cells={int(m) for m,c in re.findall(r'(\d+)=(\w+)',line) if c not in ('Shopkeeper','Ghost','Sheep','MirrorImage','Wandmaker','Blacksmith','Imp','ImpShopkeeper')}
                    joined+=bool(prior[seat] and len(cells)>len(prior[seat]))
                    prior[seat]=cells
                    seen=max(seen,len(cells))
                    adjacent=max(adjacent,sum(max(abs(pos%root-x%root),abs(pos//root-x//root))==1 for x in cells))
                if kind=='SPLIT':splits+=1
                if kind=='BLAST':pending=(fields[2],fields[5])
                if kind=='LOSS':
                    who,a,b,absorbed=map(int,fields[2:6])
                    cause,actor,where=fields[6:9]
                    amount=a-max(0,b)
                    totals[who]+=amount
                    since[who]+=amount
                    shield+=absorbed
                    mode='explosion' if pending==(actor,where) and cause=='Skeleton' else 'attack' if cause in ('Skeleton','Swarm','Thief','Guard','DM100') else 'other'
                    if mode=='explosion':blast+=amount
                    if a>0 and b<=0:
                        result=[folder.parent.name,request,seat,action,who,cause,actor,mode,a,b,amount,since[who],sum(totals),blast,splits,seen,joined,adjacent,*attacks,shield]
                        break
                if kind!='BLAST':pending=None
            if result:w.writerow(result)
    rows=list(csv.DictReader(output.open(),delimiter='\t'))
    print('falls',len(rows),'cases',Counter((r['class'],r['mode']) for r in rows))
    print('other action',sum(r['requestSeat']!=r['fallen'] for r in rows),'splits',sum(int(r['splits']) for r in rows),'blast damage',sum(int(r['blastDamage']) for r in rows))
    print('positive blast',sum(int(r['blastDamage'])>0 for r in rows),'other explosion',sum(r['requestSeat']!=r['fallen'] and r['mode']=='explosion' for r in rows))
if __name__=='__main__':
    report(int(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3]))
