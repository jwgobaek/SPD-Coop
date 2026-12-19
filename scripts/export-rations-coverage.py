#!/usr/bin/env python3
"""Regenerate the 399-item union and keep selection, isolated draws and room policy distinct."""
import argparse
import hashlib
from collections import Counter
from pathlib import Path
import re
import runpy

parent = runpy.run_path(str(Path(__file__).with_name('export-ember-coverage.py')))
table, save, catalog = (parent[k] for k in ('table', 'save', 'catalog'))
paths = {
    'pasty': 'food/Pasty',
    'raw': 'food/MysteryMeat',
    'blizzard': 'potions/brews/BlizzardBrew',
    'caustic': 'potions/brews/CausticBrew',
    'electric': 'potions/brews/ShockingBrew',
    'inferno': 'potions/brews/InfernalBrew',
    'corrosion': 'potions/exotic/PotionOfCorrosiveGas',
    'smoke': 'potions/exotic/PotionOfShroudingFog',
    'storm': 'potions/exotic/PotionOfStormClouds',
}
selectors = ('identify', 'removecurse', 'transmutation')


def choices(root, out):
    rows = []
    draw = (root/'checks/tcpdraw3.log').read_text()
    for op in selectors:
        for suffix in ('', '-cancel'):
            feature = op+suffix
            for seat, side in enumerate(('host','guest')):
                receipt, = [r for r in draw.splitlines() if
                            r.startswith(f'PASS {feature} seat={seat} READ_SCROLL RESULT ')]
                assert ' APPLIED count=0 authenticated=2 HEAD=4->9 next=WAIT ' in receipt
                target = 'SCROLL_CANCEL' if suffix else 'SCROLL_TARGET'
                for lang in ('ko','en'):
                    base = root/'choice-ui'/feature/side/lang
                    key, result, ok = (base/'verified.txt').read_text().splitlines()
                    assert key == 'DRAW items.scrolls.scrollof'+op and ok=='PASS desktop seat UI'
                    versions = re.fullmatch(r'PASS choice '+feature+r' (\d+) -> (\d+) -> (\d+)', result)
                    start, pending, end = map(int, versions.groups())
                    assert start < pending < end
                    phases = ['source','draw','cancelled' if suffix else 'applied']
                    if seat:
                        phases.append('guest-restored-next-action')
                    for phase in phases:
                        path = base/(phase+'.png')
                        image = path.read_bytes()
                        assert image.startswith(b'\x89PNG\r\n\x1a\n')
                        rows.append(dict(suite='rations', feature=feature, seat=seat, language=lang,
                                         stage=phase, verb='READ_SCROLL', decision=target,
                                         before=start, pending=pending, after=end,
                                         file=path.relative_to(root).as_posix(),
                                         sha256=hashlib.sha256(image).hexdigest(),
                                         tcpRecord=hashlib.sha256(receipt.encode()).hexdigest()))
    assert len(rows) == 84
    save(out/'choices71.tsv', rows)


def inventory(root, out):
    choices(root, out)
    old = table(root/'baseline/content70.tsv')
    assert len(old) == len({r['v402_source'] for r in old}) == 399
    assert sum(int(r['evaluated70']) for r in old) == 250
    cases = table(root/'SYNC71-reviewed-cases.csv', ',')
    checks = Counter((r['feature'], r['test'], r['seat'], r['language']) for r in cases
                     if r['suite'] == 'insight' and r['review_status'] == 'PASS')
    draw = (root/'checks/tcpdraw3.log').read_text()
    results = Counter(re.findall(r'^PASS (\S+) seat=([01]) READ_SCROLL RESULT .* APPLIED count=0 authenticated=2 HEAD=4->9 next=WAIT ', draw, re.M))
    for name in selectors:
        for suffix in ('', '-cancel'):
            assert all(results[name+suffix, seat] == 1 for seat in '01')
    new = {'items/'+path: op for op, path in paths.items()}
    new['items/spells/UnstableSpell'] = 'spell'
    for row in old:
        op = new.pop(row['v402_source'], None)
        previous = int(row['evaluated70'])
        ui = tcp = added = 0
        scope, basis, verb = row['scope70'], row['basis70'], ''
        if op:
            assert not previous
            scope = 'TEST_ROOM'
            if op == 'spell':
                verb = 'READ_SCROLL'
                basis = 'Trial only, three inventory draws with paid cancel and post-HEAD recovery. Other draws are not released.'
                ui, tcp = 24, 12
            else:
                ui = sum(checks[op, 'Desktop', s, lang] == 1 for s in '01' for lang in ('ko', 'en'))
                tcp = sum(checks[op, 'TCP', s, ''] == 1 for s in '01')
                assert (ui, tcp) == (4, 2), (op, ui, tcp)
                verb = 'EAT' if op in ('pasty', 'raw') else 'THROW'
                basis = 'Elemental trial only'
                if op == 'pasty':
                    basis, scope = 'Seasonal serving, Lunar New Year and Pride excluded', 'CONDITIONAL_NORMAL'
            added = 1
        row.update(evaluated71=previous+added, addedUse71=added, scope71=scope, basis71=basis,
                   operation71=verb, implementation71=op or '', desktop71_new=ui, tcp71_new=tcp,
                   android71='NOT_RUN', promoted71=0, triage71=scope if added else row['triage70'])
    assert not new
    print('Union', sum(r['evaluated71'] for r in old), Counter(r['scope71'] for r in old))
    save(out/'content71.tsv', old)
    for name, header, rows in [('trinity71','form original catalog registered',catalog['trinity']()),
                               ('melee71','weapon skill restriction',catalog['weapons']())]:
        catalog['save'](out/(name+'.tsv'), header, rows)
    edges = table(root/'baseline/random-edges70.tsv')
    logs = (root/'checks/wild2.log').read_text()
    assert len(edges) == 43
    for row, src in zip(edges, catalog['random_effects']()):
        assert list(row.values())[:5] == list(map(str, src[:5]))
        name = row['draw']
        op = name.removeprefix('ScrollOf').lower()
        row.update(status71='PRIOR_ISOLATED', evidence71='', public71='NONE')
        if op in selectors:
            row.update(status71='TRIAL_TARGET', evidence71='Both seats, select and cancel. See tcpdraw3.log',
                       public71='Trial only')
        elif name == 'RandomWand':
            assert re.findall('INELIGIBLE RandomWand seat=([01])', logs) == ['0','1']
            row.update(status71='INELIGIBLE', evidence71='WildEnergy is not a Wand')
        elif name == 'RandomTransmogrify':
            assert 'RESTORED_DROP RandomTransmogrify' in logs and 'INELIGIBLE RandomTransmogrify seat=1' in logs
            row.update(status71='ISOLATED_PRIMARY', evidence71='Primary only, one native drop, no sprite')
        elif name in ('AbortRetryFail','LightningBolt'):
            assert sorted(re.findall('^RESTORED '+name+' seat=([01]) ', logs, re.M)) == ['0','1']
            row.update(status71='ISOLATED', evidence71='No client dialog or exit in co-op' if name == 'AbortRetryFail'
                       else 'Peer damage observed. No normal-room activation.')
        else:
            assert row['sample'] == 'ISOLATED_EFFECT'
    save(out/'random-edges71.tsv', edges)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('root', type=Path)
    parser.add_argument('out', type=Path)
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    inventory(args.root, args.out)
