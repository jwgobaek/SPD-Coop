#!/usr/bin/env python3
"""Check every saved field and each transient seat snapshot captured by SightStages."""
import argparse,csv,gzip,json,runpy
from pathlib import Path

helpers=runpy.run_path(str(Path(__file__).with_name('check-campaign-saves.py')))

def load(path):
    return json.loads(gzip.decompress(path.read_bytes()))

def bits(words):
    return {64*j+k for j,x in enumerate(words) for k in range(64) if int(x)&(1<<k)}

def inspect(source, folder):
    original=load(source)
    first,frame,wait,second=[load(folder/(s+'.bundle')) for s in ('beforeFrame','S4','S5','S6')]
    assert first==frame==second,source
    assert wait['turn']==frame['turn']+1,source
    added=[]
    for seat in (0,1):
        name='sight'+str(seat)
        stages=[]
        for label in ['S1','S2','S3','frame']:
            cur=load(folder/f'{label}-{seat}.bundle')
            visible=cur.pop('visible')
            stages.append(cur)
        assert original[name]==stages[0]==stages[1],(source,seat,'pre-observation')
        assert first[name]==stages[2]==stages[3],(source,seat,'projection')
        a,b=stages[0],stages[2]
        assert a['mapped']==b['mapped']
        assert bits(a['visited'])<=bits(b['visited'])
        cells=bits(b['visited'])-bits(a['visited'])
        changed={i for i,pair in enumerate(zip(a['terrain'],b['terrain'])) if pair[0]!=pair[1]}
        assert changed==cells,(source,cells,changed)
        assert all(visible[p] and b['terrain'][p] in (4,12) for p in cells),(source,seat,[(i,b['terrain'][i]) for i in cells])
        added.append(','.join(map(str,sorted(cells))))
    diff=helpers['compare'](original,first)
    # Account for only the exact fields checked above. Never omit sight from the hash.
    assert dict(original,sight0=first['sight0'],sight1=first['sight1'])==first,source
    digest=lambda path:helpers['describe'](path)['canonical']
    keys=[digest(source)]+[digest(folder/(key+'.bundle')) for key in ['S4','S5','S6']]
    return [source.name,diff,*added,int(original==first),int(frame==second),int(wait['turn'])-int(frame['turn']),*keys]

def main():
    ap=argparse.ArgumentParser()
    ap.add_argument('writer',type=Path)
    ap.add_argument('results',type=Path)
    ap.add_argument('tsv',type=Path)
    a=ap.parse_args()
    with a.tsv.open('x') as stream:
        out=csv.writer(stream,delimiter='\t',lineterminator='\n')
        out.writerow('cohort source firstDiff newVisible0 newVisible1 firstEqual secondEqual waitDelta S0 S4 S5 S6'.split())
        for group,root in [('new',a.writer),('again',a.results/'writer68'),('corrected',a.results/'writer69')]:
            rows=[]
            for path in sorted(root.glob('*.bundle')):
                row=inspect(path,a.results/group/path.name)
                if group=='new':
                    assert row==inspect(path,a.results/'old'/path.name)
                rows.append(row)
                out.writerow([group]+row)
            assert rows
            print(group,len(rows),sum(r[4] for r in rows),sum(r[5] for r in rows))
if __name__=='__main__':main()
