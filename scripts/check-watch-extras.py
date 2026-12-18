#!/usr/bin/env python3
"""Check trial-only inputs separately from the versioned Desktop and TCP list."""
import argparse
from collections import Counter
import csv
import json
from pathlib import Path
import runpy

SCENARIOS = {'mark': 'MARK_BEACON', 'return': 'RETURN_BEACON', 'alarm': 'RECLAIM', 'alarm-release': 'RECLAIM'}


def check_receipt(path, scenario, verb, seat):
    data = json.loads(path.read_text())
    assert data['scenario'] == scenario and data['verb'] == verb and data['seat'] == seat, path
    word, req, origin, actor, turn, old, new, outcome = data['receipt'].split()
    assert (word, outcome) == ('RESULT', 'APPLIED') and int(origin) == seat
    assert min(int(req), int(actor), int(data['handle'])) > 0 and int(turn) >= 0
    assert (int(data['cell']) > 0) == (verb == 'RECLAIM')
    assert int(new) == int(old) + 1 and int(data['resumed']) >= int(new)
    assert int(data['final']) == int(data['resumed']) + 1
    assert int(data['count']) == int(scenario in ('mark', 'alarm'))
    before, after = map(int, data['HEAD'].split('->'))
    assert before > 0 and before < after
    assert data['authenticated'] == '2' and data['next'] == 'WAIT'


def check(root):
    png = runpy.run_path(str(Path(__file__).with_name('audit-content-evidence.py')))['png']
    rows = {}
    with (root/'checks/field-trials.tsv').open() as stream:
        for item in csv.DictReader(stream, delimiter='\t'):
            key = item['scenario'], int(item['seat']), item['language']
            assert key not in rows and item['result'] == 'PASS'
            rows[key] = item
    screens = 0
    lines = (root/'checks/field-tcp-4.log').read_text().splitlines()
    for scenario, verb in SCENARIOS.items():
        for seat, role in enumerate(['host', 'guest']):
            record = rows.pop((scenario, seat, ''))
            path = root/'field/tcp'/f'{scenario}-{seat}.json'
            assert (record['mode'], record['action'], root/record['path']) == ('TCP', verb, path)
            check_receipt(path, scenario, verb, seat)
            receipt = json.loads(path.read_text())['receipt']
            start = f'PASS {scenario} seat={seat} {verb} {receipt} '
            assert sum(line.startswith(start) for line in lines) == 1
            for lang in ['ko', 'en']:
                record = rows.pop((scenario, seat, lang))
                folder = root/'field/desktop'/scenario/role/lang
                assert (record['mode'], record['action'], root/record['path']) == ('Desktop', verb, folder)
                log = (folder/'verified.txt').read_text().splitlines()
                assert sum(l.startswith(f'PASS trial {scenario} {verb} ') for l in log) == 1
                assert log.count('PASS desktop seat UI') == 1
                stages = ['ready', 'applied']
                if seat:
                    stages.append('guest-restored-next-action')
                if verb == 'RECLAIM':
                    stages.append('aim')
                assert len(stages) == int(record['files'])
                for stage in stages:
                    png(folder/(stage + '.png'))
                    screens += 1
    assert not rows and screens == 48
    print('PASS trial-only Desktop 16, screenshots', screens, 'TCP 8')
    for category, count, images, label in [('pair-b', 16, 72, 'PAIR '), ('idle-a', 4, 12, 'IDLE ')]:
        runs = Counter()
        for log in (root/category).rglob('*.txt'):
            lines = log.read_text().splitlines()
            assert sum(line.startswith(label) for line in lines) == 1
            assert lines.count('PASS desktop seat UI') == 1
            runs['log'] += 1
            for image in log.with_suffix('').glob('*.png'):
                png(image)
                runs['image'] += 1
        assert runs == Counter(log=count, image=images), (category, runs)
        print('PASS', category, dict(runs))


if __name__ == '__main__':
    if not __debug__:
        raise SystemExit('This audit requires assertions enabled')
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('root', type=Path)
    check(cli.parse_args().root)
