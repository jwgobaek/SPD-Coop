#!/usr/bin/env python3
"""Join instrumented, plain and receipt replay runs by their full relative path."""
import argparse
from collections import Counter, defaultdict
import csv
from pathlib import Path
import runpy

helpers = runpy.run_path(str(Path(__file__).with_name('audit-ember-restores.py')))
read = helpers['read']


def run(passes, states, log, output):
    receipts = {}
    for line in log.read_text().splitlines():
        if line.startswith('RESUME\t'):
            _, name, verb, result = line.split('\t')
            assert name not in receipts and result.endswith(' APPLIED')
            receipts[name] = (verb, result)
    changes = defaultdict(Counter)
    with (states/'stages.tsv').open() as f:
        for row in csv.DictReader(f, delimiter='\t'):
            data = changes[row['source']]
            data[row['seat']+row['phase']] += 1
            data['early'] += int(row['updated']) if row['phase'] != 'S4' else 0
            data['new'] += int(row['updated']) if row['phase'] == 'S4' else 0
            data['unseen'] += int(row['unseen'])
    paths = (passes/'inputs.txt').read_text().splitlines()
    assert set(paths) == set(changes) == set(receipts)
    stats = Counter()
    with output.open('x') as f:
        w = csv.writer(f, delimiter='\t', lineterminator='\n')
        w.writerow('path early observation unseen s5same s6same immediateWait verb receipt s7 s8 s8same replayDelta'.split())
        for name in paths:
            c = changes[name]
            assert all(c[str(i)+'S'+str(phase)] == 1 for i in range(2) for phase in range(1, 5))
            s5, one, two, act, end = [read(d/name) for d in (
                states/'S5', passes/'one', passes/'two', states/'S7', states/'S8')]
            verb, result = receipts[name]
            ok = (passes/'wait'/name).exists()
            assert (verb == 'WAIT') == ok
            if ok:
                assert read(passes/'wait'/name)[2] == act[2], name
            assert act[0]['turn'] == end[0]['turn']
            assert act[0]['random'] == end[0]['random']
            delta = Counter(kind for _, kind, *_ in helpers['diff'](act[0],end[0]))
            stats[verb, one[2] == s5[2], one[2] == two[2], act[2] == end[2]] += 1
            w.writerow([name,c['early'],c['new'],c['unseen'],int(one[2]==s5[2]),int(one[2]==two[2]),
                        int(ok),verb,result,act[2],end[2],int(act[2]==end[2]),helpers['encode'](delta)])
    print(stats)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    for key in ('passes', 'states', 'log', 'output'):
        parser.add_argument(key, type=Path)
    run(**vars(parser.parse_args()))
