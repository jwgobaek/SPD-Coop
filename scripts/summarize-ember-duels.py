#!/usr/bin/env python3
"""Summarize first-loss windows with per-parent deduplication, excluding solo combat."""
from pathlib import Path
from collections import Counter, defaultdict
import argparse
import csv


def analyze(root, output):
    def read(name):
        with (root / (name + '70.tsv')).open() as source:
            yield from csv.DictReader(source, delimiter='\t')

    def group(name):
        rows = defaultdict(list)
        for item in read(name):
            rows[item['run']].append(item)
        return rows

    impacts, spells = group('tengu-defense'), group('light-casts')
    sources = set()
    ledgers = set()
    first = {}
    totals = Counter()
    by_parent = defaultdict(list)
    for r in read('tengu'):
        name = r['run']
        key = r['parent'], r['inputSHA']
        ledgers.add(key[1])
        if key in sources:
            if first[key] != (r['minBoth'], r['firstZero'], r['normal']):
                raise ValueError('Different outcomes from an identical route '+name)
            continue
        sources.add(key)
        first[key] = r['minBoth'], r['firstZero'], r['normal']
        row = Counter()
        for event in impacts[name]:
            if r['firstZero'] and int(event['index']) > int(r['firstZero']):
                raise ValueError('Hit beyond first loss '+name)
            row['attempts'] += 1
            for column in ('hit', 'lightReduction', 'barrier', 'armorAbsorbed', 'hpLost'):
                row[column] += int(event[column])
            if int(event['lightReduction']) > 0:
                assert event['attacker'] == event['designated']
                row['shieldProcs'] += 1
        for cast in spells[name]:
            row[cast['action']] += 1
        for stat in ('hit', 'SHIELD_OF_LIGHT', 'shieldProcs', 'GUIDING_LIGHT', 'lightReduction', 'barrier'):
            row.setdefault(stat, 0)
        totals.update(row)
        by_parent[key[0]].append((name, key[1], r['minBoth'], r['firstZero'], row))
    fields = ('attempts hit hpLost armorAbsorbed barrier SHIELD_OF_LIGHT shieldProcs '
              'lightReduction GUIDING_LIGHT').split()
    with output.open('x', newline='') as target:
        emit = csv.writer(target, delimiter='\t', lineterminator='\n').writerow
        emit(['parent','run','ledger','minBoth','zeroIndex',*fields])
        for parent, cases in by_parent.items():
            for name, ledger, hp, zero, row in cases:
                emit([parent,name,ledger,hp,zero,*(row[col] for col in fields)])
            print(parent, len(cases), min(int(c[2]) for c in cases if c[2]))
    print('Parent and input',len(first),'input only',len(ledgers),totals)


if __name__ == '__main__':
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('root', type=Path)
    cli.add_argument('output', type=Path)
    analyze(**vars(cli.parse_args()))
