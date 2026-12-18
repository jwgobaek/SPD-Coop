#!/usr/bin/env python3
"""Replay distinct boss ledgers in fresh JVMs. Ray access is not target selection."""
import argparse
from collections import Counter
import csv
from pathlib import Path
import runpy

trace = runpy.run_path(str(Path(__file__).with_name('trace-prison-combat.py')))


def measure(cp, campaign, results, output):
    classes = output/'classes'
    trace['compile_trace'](cp, classes, exposure=True)
    seen = set()
    with results.open() as runs, (output/'exposure68.tsv').open('x') as stream:
        writer = csv.writer(stream, delimiter='\t')
        fields = 'total adjacent ranged clear blocked invisible clearVisible'.split()
        writer.writerow(['run', 'seat', *fields, 'normal'])
        for row in csv.DictReader(runs, delimiter='\t'):
            identity = (row['parent'], row['inputSHA'])
            if identity in seen:
                continue
            seen.add(identity)
            group, trial = row['run'].split('_', 1)
            dest = output / row['run']
            ledger = campaign / group / trial / 'inputs.tsv'
            trace['run'](cp, classes, campaign/(row['parent']+'.bundle'), ledger, dest, row['normal'])
            summaries = [Counter(),Counter()]
            for line in (dest/'trace.log').read_text().splitlines():
                if line.startswith('TRACE LANE '):
                    _, _, duration, seat, gap, line_of_fire, hidden = line.split()
                    T, dt = summaries[int(seat)], float(duration)
                    T['total'] += dt
                    T['adjacent' if int(gap)==1 else 'ranged'] += dt
                    T['clear' if line_of_fire=='true' else 'blocked'] += dt
                    if hidden=='true':
                        T['invisible'] += dt
                    elif line_of_fire=='true':
                        T['clearVisible'] += dt
            for seat, values in enumerate(summaries):
                assert values['total'] > 0, row['run']
                writer.writerow([row['run'], seat, *(round(values[k],5) for k in fields), row['normal']])
            stream.flush()


if __name__=='__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('cp')
    for key in ('campaign','results','output'):
        parser.add_argument(key, type=Path)
    measure(**vars(parser.parse_args()))
