#!/usr/bin/env python3
"""Join reviewed transactions to unique v4.0.2 paths. Never promote a whole random pool."""
import argparse
from collections import Counter
import csv
from pathlib import Path
import re
import runpy

catalog = runpy.run_path(str(Path(__file__).with_name('export-watch-scope.py')))
foods = dict(grilled='ChargrilledMeat', stewed='StewedMeat', pie='MeatPie',
             frozen='FrozenCarpaccio', phantom='PhantomMeat')
throws = {name:'Throwing'+name.title() for name in ('Spike','Spear','Club','Hammer')}
extra = {
    'ScrollOfTeleportation':'reader relocated, peer stationary',
    'ScrollOfMagicMapping':'reader floor knowledge, peer map unchanged',
    'ScrollOfMirrorImage':'mirror images spawned',
    'Bubbles':'occupied impact, no hit damage',
    'HealthTransfer':'damage to one of caster and target',
    'RandomPlant':'plant at impact',
    'LightningBolt':'electricity, peer recharge and paralysis',
    'Explosion':'conjured bomb impact damage',
    'SummonSheep':'flock created',
    'CurseEquipment':'caster gear cursed',
    'RandomAreaEffect':'fire, freezing or electricity seeded',
}


def table(file, sep='\t'):
    with file.open(encoding='utf-8-sig', newline='') as stream:
        return list(csv.DictReader(stream, delimiter=sep))


def save(file, rows):
    with file.open('x', newline='') as stream:
        writer = csv.DictWriter(stream, fieldnames=list(rows[0]), delimiter='\t')
        writer.writeheader()
        writer.writerows(rows)


def export(previous, reviewed, random_log, out):
    out.mkdir(parents=True, exist_ok=True)
    old = table(previous/'content67.tsv')
    assert len(old)==len({r['v402_source'] for r in old})==399
    assert sum(int(r['evaluated67']) for r in old)==227
    cases = table(reviewed, ',')
    evidence = Counter()
    for row in cases:
        if row['suite']=='insight' and row['review_status']=='PASS':
            evidence[row['feature'],row['test'],row['seat'],row['language']]+=1
    groups = {'items/food/'+name:[key] for key,name in foods.items()}
    for key,name in throws.items():
        groups['items/weapon/missiles/'+name]=[v+'-THROWING_'+key.upper() for v in ('select','cast')]
    for row in old:
        path = row['v402_source']
        features = groups.pop(path, [])
        prior = int(row['evaluated67'])
        ui=tcp=0
        status = row['scope67']
        if features:
            for seat in ('0','1'):
                for lang in ('ko','en'):
                    assert evidence[features[-1].removeprefix("cast-"),'Desktop',seat,lang]==1, (path, seat, lang)
                    ui+=1
                for f in features:
                    assert evidence[f,'TCP',seat,'']==1, (f, seat)
                    tcp+=1
            status='CONDITIONAL_NORMAL'
        row.update(evaluated68=int(prior or bool(features)),scope68=status,
                   addedUse68=int(not prior and bool(features)),
                   operation68='EAT' if len(features)==1 else 'Trinity Mind' if features else '',
                   desktop68_new=ui,tcp68_new=tcp,android68='NOT_RUN')
    assert not groups
    print('Unique use',sum(r['evaluated68'] for r in old),Counter(r['scope68'] for r in old))
    save(out/'content68.tsv',old)
    for name, header, rows in [('trinity68','form original catalog registered',catalog['trinity']()),
                               ('melee68','weapon skill restriction',catalog['weapons']())]:
        catalog['save'](out/(name+'.tsv'),header,rows)
    edges=table(previous/'random-edges67.tsv')
    logs=random_log.read_text()
    assert 'OK (21 tests)' in logs
    assert len(edges)==43
    for row,src in zip(edges,catalog['random_effects']()):
        assert list(row.values())[:5]==list(map(str,src[:5]))
        key=row['draw']
        if key in extra:
            for seat in (0,1):
                assert re.search(rf'seat={seat} seed=\d+ effect={key} consumed=1 time=1',logs)
            row.update(sample='ISOLATED_EFFECT',seats='0,1',effect=extra[key],
                       target='caster or room' if key.startswith('Scroll') else 'occupied impact')
    print('Isolated',Counter(r['spell'] for r in edges if r['sample']=='ISOLATED_EFFECT'))
    save(out/'random-edges68.tsv',edges)


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    for arg in ('previous','reviewed','random_log','out'):
        p.add_argument(arg,type=Path)
    export(**vars(p.parse_args()))
