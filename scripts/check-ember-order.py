#!/usr/bin/env python3
"""Inspect repeated restores and equipment routes, retaining the original digests."""
import argparse
from collections import Counter
import csv
from pathlib import Path
import runpy

lib = runpy.run_path(str(Path(__file__).with_name('audit-ember-restores.py')))
read, diff = lib['read'], lib['diff']


def inspect(root, destination, gear):
    stats = Counter()
    with destination.open('x', newline='') as f:
        out = csv.writer(f, delimiter='\t', lineterminator='\n')
        out.writerow('reader source execution index raw canonical comparison firstField differences'.split())
        def batch(reader, source, mode, reference, trials):
            original, _, expected = read(reference)
            hashes = set()
            for index, path in enumerate(trials, 1):
                state, raw, normal = read(path)
                hashes.add(normal)
                delta = list(diff(original,state)) if normal != expected else []
                if bool(delta) != (normal != expected):
                    raise ValueError(path)
                if not delta:
                    kind = 'equal'
                elif all('.blobs[' in field and typ == 'permutation' for field,typ,_,_ in delta):
                    kind = 'blob-order'
                else:
                    kind = 'other'
                stats[reader,mode,kind] += 1
                out.writerow([reader,source,mode,index,raw,normal,kind,delta[0][0] if delta else '',len(delta)])
            print(reader,mode,source,'distinct',len(hashes))
        for reader in 'ABC':
            folder = (root if reader=='C' else root/'archives')/('repeat-'+reader)
            parents = (folder/'list').read_text().splitlines()
            if len(set(parents)) != 17 or len(parents)!=17:
                raise ValueError(folder)
            for name in parents:
                if Path(name).is_absolute() or '..' in Path(name).parts:
                    raise ValueError(name)
                for mode in ('run','same'):
                    batch(reader,name,mode,folder/'run1'/name,
                          [folder/(mode+str(i))/name for i in range(1,7)])
        if gear:
            for trial in ('axe-strongR','leather'):
                folder = root/'campaign'/('affected-'+trial)
                for mode, files in [('run',[folder/f'test{i}-1.bundle' for i in range(1,5)]),
                                    ('same',[folder/f'testsame-{i}.bundle' for i in range(1,7)])]:
                    batch('gear',trial,mode,folder/'reference.bundle',files)
    print(stats)


if __name__ == '__main__':
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('root',type=Path)
    cli.add_argument('destination',type=Path)
    cli.add_argument('--gear',action='store_true')
    inspect(**vars(cli.parse_args()))
