#!/usr/bin/env python3
"""Compare two single-run Gradle XML directories as multisets and fail on any gap."""
import argparse
from collections import Counter, defaultdict
import csv
from pathlib import Path
import sys
import xml.etree.ElementTree as ET


def read(directory):
    cases = defaultdict(Counter)
    files = sorted(directory.glob('TEST-*.xml'))
    if not files:
        raise ValueError(f'Empty result directory {directory}')
    seconds = 0.
    for path in files:
        suite = ET.parse(path).getroot()
        elements = suite.findall('testcase')
        if suite.tag != 'testsuite' or int(suite.attrib['tests']) != len(elements):
            raise ValueError(f'Incomplete XML {path}')
        seconds += float(suite.attrib['time'])
        counts = Counter()
        for test in elements:
            issues = [kind for kind in ('failure', 'error', 'skipped') if test.find(kind) is not None]
            if len(issues) > 1:
                raise ValueError(path)
            outcome = issues[0] if issues else 'passed'
            cases[test.attrib['classname'], test.attrib['name']][outcome] += 1
            counts[outcome] += 1
        for key, kind in [('failures', 'failure'), ('errors', 'error'), ('skipped', 'skipped')]:
            if counts[kind] != int(suite.attrib[key]):
                raise ValueError(f'Inconsistent {key} in {path}')
    print(directory.name, len(files), 'XML, sum of suite times', round(seconds, 3), file=sys.stderr)
    return cases


def compare(before, after, expected):
    results = Counter()
    w = csv.writer(sys.stdout, delimiter='\t')
    fields = 'baseline actual missing new passed skipped failure error'.split()
    w.writerow(['class', 'method', *fields])
    for name in sorted(before.keys() | after.keys()):
        counts = after[name].copy()
        old = sum(before[name].values())
        new = sum(counts.values())
        counts.update(baseline=old, actual=new, missing=max(0, old-new), new=max(0, new-old))
        results.update(counts)
        w.writerow([*name, *(counts[field] for field in fields)])
    print(' '.join(f'{field}={results[field]}' for field in fields), file=sys.stderr)
    if expected is not None and results['baseline'] != expected:
        raise SystemExit('Unexpected baseline count')
    if results['missing'] or results['passed'] != results['actual']:
        raise SystemExit('Missing or unsuccessful cases')


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('baseline', type=Path)
    p.add_argument('current', type=Path)
    p.add_argument('--expect-baseline', type=int)
    args = p.parse_args()
    compare(read(args.baseline), read(args.current), args.expect_baseline)
