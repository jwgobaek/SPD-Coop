#!/usr/bin/env python3
"""Read private campaign artifacts without rewriting any saved field."""
import argparse
import csv
import gzip
import hashlib
import json
from pathlib import Path
import runpy
import sys

describe = runpy.run_path(str(Path(__file__).with_name('campaign-checkpoint.py')))['describe']


def compare(a,b,path='$'):
    if type(a) != type(b):
        return path
    if isinstance(a,dict):
        for k in sorted(a.keys()|b.keys()):
            if k not in a or k not in b:
                return path+'.'+k
            found=compare(a[k], b[k], path+'.'+k)
            if found: return found
    elif isinstance(a,list):
        if len(a)!=len(b):
            return path+'.length'
        for n,(x,y) in enumerate(zip(a,b)):
            found=compare(x,y,path+f'[{n}]')
            if found: return found
    elif a!=b:
        return path
    return ''


def audit(paths,expected=None):
    witness=None
    count=0
    w=csv.writer(sys.stdout,delimiter='\t')
    w.writerow('source bytes raw canonical seed depth turn hp0 hp1 world firstDiff'.split())
    failures=0
    for path in paths:
        meta=describe(path)
        data=json.loads(gzip.decompress(path.read_bytes()))
        if witness is None:
            witness=data
        diff=compare(witness,data)
        if diff or expected and meta['canonical']!=expected:
            failures+=1
        world=hashlib.sha256(json.dumps(data['world'],ensure_ascii=False,sort_keys=True,separators=(',',':')).encode()).hexdigest()
        w.writerow([path.name,meta['bytes'],meta['sha256'],meta['canonical'],meta['seed'],meta['depth'],meta['turn'],*meta['hp'],world,diff])
        count+=1
    if failures:
        raise SystemExit(f'{failures}/{count} canonical mismatches')


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('saves',type=Path,nargs='+')
    parser.add_argument('--expected')
    args=parser.parse_args()
    audit(args.saves,args.expected)
