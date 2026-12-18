#!/usr/bin/env python3
"""Join both retained-writer matrices without losing first rewrites or pending choices."""
import argparse
from collections import Counter
import csv
import hashlib
import json
from pathlib import Path


def index(file, mode=None):
    entries = {}
    with file.open() as source:
        for row in csv.DictReader(source, delimiter='\t'):
            if mode and row['mode'] != mode:
                continue
            path = row.pop('path')
            if path in entries:
                raise ValueError(path)
            entries[path] = row
    return entries


def join(root, output):
    records = []
    for mode, expected, folder, summaries, actions in [
        ('passes-C', 321, root, root/'survey', root/'action70.tsv'),
        ('writer-m1', 35, root/'writer-m1', root/'writer-m1/results', root/'writer-m1/action.tsv'),
    ]:
        first = index(summaries/'first-roundtrip70.tsv', mode)
        receipts = index(actions)
        if len(first) != expected or first.keys() != receipts.keys():
            raise ValueError(f'Incomplete matrix {mode}')
        for path, summary in first.items():
            resolved = (folder/path).resolve(strict=True)
            if folder.resolve() not in resolved.parents:
                raise ValueError(path)
            digest = hashlib.sha256(resolved.read_bytes()).hexdigest()
            action = receipts[path]
            if (action['immediateWait'] != summary['waitApplied'] or
                    not action['receipt'].endswith(' APPLIED') or
                    action['s6same'] != summary['secondEqual']):
                raise ValueError(path)
            group = '+'.join(sorted(json.loads(summary['categories']))) or 'unchanged'
            records.append(dict(source=mode,path=path,raw=digest,group=group,**summary,**action))
        sample = records[-expected:]
        print(mode, len(sample), Counter(r['group'] for r in sample))
        print('first actions', Counter(r['verb'] for r in sample))
        print('matches', {field: sum(int(r[field]) for r in sample)
                          for field in ('firstEqual','secondEqual','thirdEqual','s5same','s8same')})
    with output.open('x', newline='') as out:
        writer = csv.DictWriter(out, records[0], delimiter='\t', lineterminator='\n')
        writer.writeheader()
        writer.writerows(records)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('root',type=Path)
    parser.add_argument('output',type=Path)
    join(**vars(parser.parse_args()))
