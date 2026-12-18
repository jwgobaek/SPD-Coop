#!/usr/bin/env python3
"""Summarize already replayed ledgers. Never called by a live guide."""
import argparse
import csv
from collections import Counter, defaultdict
from pathlib import Path
import runpy

trace = runpy.run_path(str(Path(__file__).with_name('trace-prison-combat.py')))


def attempts(record):
    action = None
    cumulative = [0, 0]
    for line in (record / 'trace.log').read_text().splitlines():
        if not line.startswith('TRACE '):
            continue
        event = line.split()[1:]
        if event[0] == 'INPUT':
            _, index, acting, turn, verb, cell = event[:6]
            cumulative[int(acting)] = 0
        elif event[0] == 'AIM':
            if action:
                yield action
            _, seat, src, dst, distance, accuracy, evasion, before, tick = event
            action = [record.name, index, turn, acting, verb, cell, seat, tick, src, dst,
                      distance, accuracy, evasion, before, 0, '', '', '', 0, 0, before,
                      cumulative[int(seat)], '']
        elif event[0] == 'DIRECT':
            assert action and event[1] == action[6]
            action[14:17] = [1, event[2], event[3]]
        elif event[0] == 'LOSS':
            seat = int(event[1])
            damage = int(event[2])-max(0, int(event[3]))
            cumulative[seat] += damage
            if event[5] == 'Tengu':
                assert action and action[6] == event[1] and action[14] == 1
                action[18:23] = [int(event[4]), damage, event[3], cumulative[seat], event[8:] and event[8]]
        elif event[0] == 'AFTER':
            assert action and event[1] == action[6] and action[14] == 1
            action[17] = event[2]
            action[20] = event[3]
    if action:
        yield action


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('table', type=Path, help='One row per run, with run, inputSHA and normal columns')
    cli.add_argument('folder', type=Path, help='One verified replay directory per unique input')
    cli.add_argument('dest', type=Path)
    args = cli.parse_args()
    taken = set()
    summary = defaultdict(Counter)
    with args.table.open() as stream, args.dest.open('x', newline='') as out:
        w = csv.writer(out, delimiter='\t')
        w.writerow('run input turn acting verb cell victim tick from to range skill defense before hit roll dr effective shield hpLost after sinceLastDecision effects'.split())
        for r in csv.DictReader(stream, delimiter='\t'):
            key = r['inputSHA']
            if key in taken:
                continue
            folder = args.folder / r['run']
            if trace['digest'](folder/'replayed.bundle') != r['normal']:
                raise ValueError(folder)
            taken.add(key)
            for row in attempts(folder):
                w.writerow(row)
                c = summary[row[6], 'near' if row[10]=='1' else 'far']
                c.update(attempts=1, hits=row[14], shield=row[18], damage=row[19])
    print('unique',len(taken))
    for group in sorted(summary):
        print(*group,dict(summary[group]))


if __name__ == '__main__':
    main()
