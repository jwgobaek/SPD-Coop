#!/usr/bin/env python3
"""Compare every JSON leaf. Reordering is a diagnostic, never a hash exemption."""
import argparse
import csv
import gzip
import hashlib
import json
import re
from collections import Counter
from pathlib import Path

MISSING = object()


def digest(raw):
    return hashlib.sha256(raw).hexdigest()


def encode(x):
    return json.dumps(x, ensure_ascii=False, separators=(',', ':'), sort_keys=True)


def read(path):
    raw = path.read_bytes()
    state = json.loads(gzip.decompress(raw))
    return state, digest(raw), digest(encode(state).encode())


def diff(left, right, path='$', order=False):
    if isinstance(left, dict) and isinstance(right, dict):
        for key in sorted(set(left) | set(right)):
            yield from diff(left.get(key, MISSING), right.get(key, MISSING), path+'.'+key, order)
    elif isinstance(left, list) and isinstance(right, list):
        if left == right and encode(left) == encode(right):
            return
        reordered = order or (len(left) == len(right) and Counter(map(encode, left)) == Counter(map(encode, right)))
        for i in range(max(len(left), len(right))):
            yield from diff(left[i] if i < len(left) else MISSING, right[i] if i < len(right) else MISSING,
                            f'{path}[{i}]', reordered)
    elif type(left) != type(right) or left != right:
        a, b = ['<absent>' if v is MISSING else encode(v) for v in (left, right)]
        if order:
            kind = 'permutation'
        elif re.search(r'\.sight[01]\.', path):
            kind = 'knowledge'
        elif path.endswith('.seen'):
            kind = 'seen'
        elif path.endswith('.enemy_id'):
            kind = 'enemy-reference'
        elif '.buffs' in path:
            kind = 'buff'
        elif any(k in path for k in ('.owner', '.items', '.id', '.quickslot', '.nextItem')):
            kind = 'identity-review'
        elif path.endswith('schema'):
            kind = 'format'
        else:
            kind = 'review'
        yield path, kind, a, b


def environments(node, path='$'):
    if isinstance(node, dict):
        if 'blobs' in node:
            yield path, node['blobs']
        for k, child in node.items():
            if isinstance(child, (list, dict)):
                yield from environments(child, path+'.'+k)
    elif isinstance(node, list):
        for i, child in enumerate(node):
            if isinstance(child, dict):
                yield from environments(child, f'{path}[{i}]')


def write(root, runs, dest):
    dest.mkdir(parents=True, exist_ok=False)
    names = (runs[0]/'inputs.txt').read_text().splitlines()
    assert len(names) == len(set(names))
    assert all((r/'inputs.txt').read_text().splitlines() == names for r in runs)
    groups, stats = Counter(), Counter()
    with (dest/'first-roundtrip70.tsv').open('w') as first, gzip.open(dest/'all-differences.tsv.gz', 'wt') as details, \
            (dest/'blob-order70.tsv').open('w') as blobs, (dest/'roundtrip-stages.tsv').open('w') as stages:
        def table(file, columns):
            out = csv.writer(file, delimiter='\t', lineterminator='\n')
            out.writerow(columns.split())
            return out
        f = table(first, 'mode path schema original initialRoundtrip second third firstEqual secondEqual thirdEqual waitApplied sameWaitAfterRewrite categories deltaCount')
        d = table(details, 'mode path comparison field category old new')
        b = table(blobs, 'mode path stage level ordinal class actorID start length volume payloadHash')
        s = table(stages, 'mode path stage turn raw normalized rng')
        for mode in runs:
            for name in names:
                if Path(name).is_absolute() or '..' in Path(name).parts:
                    raise ValueError(name)
                values, hashes = {}, {}
                for stage in ('original','one','two','three','wait','next'):
                    p = (root if stage == 'original' else mode/stage)/name
                    if stage in ('wait','next') and not p.exists():
                        continue
                    state, raw, normalized = read(p)
                    s.writerow([mode.name,name,stage,state['turn'],raw,normalized,encode(state['random'])])
                    values[stage], hashes[stage] = state, normalized
                    for level, effects in environments(state):
                        for i, effect in enumerate(effects):
                            cells = effect.get('cur',[])
                            b.writerow([mode.name,name,stage,level,i,effect.get('__className'),effect.get('id'),
                                        effect.get('start'),len(cells),sum(cells),digest(encode(effect).encode())])
                assert ('wait' in values) == ('next' in values)
                equal = []
                summaries = []
                for a, z in [('original','one'),('one','two'),('two','three'),('wait','next')]:
                    if a not in values:
                        equal.append('')
                        continue
                    if a == 'wait':
                        assert values[a]['turn'] == values['original']['turn']+1
                    same = hashes[a] == hashes[z]
                    equal.append(int(same))
                    c = Counter()
                    if not same:
                        for field, category, x, y in diff(values[a],values[z]):
                            d.writerow([mode.name,name,a+'-'+z,field,category,x,y])
                            c[category] += 1
                            groups[mode.name,a+'-'+z,category,re.sub(r'\[\d+\]', '[]',field)] += 1
                        assert c
                    summaries.append(c)
                f.writerow([mode.name,name,values['original']['schema'],*[hashes[k] for k in ('original','one','two','three')],
                            *equal[:3],int('wait' in values),equal[3],encode(summaries[0]),sum(summaries[0].values())])
                stats[mode.name,*equal] += 1
    with (dest/'roundtrip-groups70.tsv').open('w') as handle:
        w = table(handle,'mode comparison category field differences')
        for key,count in sorted(groups.items()):
            w.writerow([*key,count])
    print(stats)


if __name__ == '__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('root', type=Path)
    parser.add_argument('dest', type=Path)
    parser.add_argument('runs', type=Path, nargs='+')
    ns=parser.parse_args()
    write(ns.root, ns.runs, ns.dest)
