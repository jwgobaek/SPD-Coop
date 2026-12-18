#!/usr/bin/env python3
"""Check retained evidence identities and count actual issuing seats from reviewed CSV."""
import argparse
import csv
from collections import Counter
from pathlib import Path


def load(file):
    with file.open(encoding="utf-8-sig", newline="") as source:
        rows = list(csv.DictReader(source))
    data = {}
    for row in rows:
        key = tuple(row[field] for field in ('test','suite','form','seat','language','feature'))
        if key in data:
            raise ValueError(f"Duplicate {key}")
        data[key] = row
    return data


def compare(expected, reviewed):
    old, current = load(expected), load(reviewed)
    if not old or not old.keys() <= current.keys():
        raise ValueError(f"Missing cases {old.keys() - current.keys()}")
    for identity in old:
        for key in ('since', 'expected_relative_paths', 'expected_request_seat', 'expected_verb'):
            if old[identity][key] != current[identity][key]:
                raise ValueError((identity, key))
    for group, ids in [('prior', old.keys()), ('added', current.keys()-old.keys()), ('all', current.keys())]:
        paths = set()
        counts = Counter()
        for case in ids:
            row = current[case]
            if row['review_status']!='PASS':
                raise ValueError(case)
            batch = row['expected_relative_paths'].split('|')
            if len(batch)!=int(row['expected_files']) or len(set(batch))!=len(batch) or not paths.isdisjoint(batch):
                raise ValueError(f"Duplicate or missing paths {case}")
            paths.update(batch)
            if row['test']=='TCP':
                seat=row['actual_request_seat']
                if seat not in ('0','1') or row['expected_request_seat'] not in (seat,'either'):
                    raise ValueError(case)
                counts['issued'+seat] += 1
            else:
                counts[row['language']+row['seat']] += 1
        print(group,len(ids),'cases',len(paths),'paths',dict(sorted(counts.items())))


if __name__=='__main__':
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument('expected',type=Path)
    cli.add_argument('reviewed',type=Path)
    compare(**vars(cli.parse_args()))
