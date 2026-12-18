#!/usr/bin/env python3
"""Join reviewed transactions to unique v4.0.2 paths. Never promote a whole random pool."""
import argparse
from collections import Counter
import csv
from pathlib import Path
import re
import runpy

catalog = runpy.run_path(str(Path(__file__).with_name('export-watch-scope.py')))
uses = {
    'berry':('items/food/Berry','EAT'),
    'mail':('items/armor/MailArmor','EQUIP'),
    'scale':('items/armor/ScaleArmor','EQUIP'),
    'plate':('items/armor/PlateArmor','EQUIP'),
    'earth':('items/potions/exotic/PotionOfEarthenArmor','DRINK'),
    'arcane':('items/potions/elixirs/ElixirOfArcaneArmor','DRINK'),
    'aqua':('items/potions/elixirs/ElixirOfAquaticRejuvenation','DRINK'),
    'might':('items/potions/elixirs/ElixirOfMight','DRINK'),
    'honey':('items/potions/elixirs/ElixirOfHoneyedHealing','DRINK'),
}
throws = ('Bolas','Kunai','Javelin','Tomahawk','Trident')
extra = {
    'ScrollOfIdentify':'native draw, selector eligibility and IDItem, render callback omitted',
    'ScrollOfRemoveCurse':'native draw, selector eligibility and uncurse, render callback omitted',
    'ScrollOfTransmutation':'native draw, selector eligibility and conversion result only, no replacement UI',
    'RandomTeleport':'caster or rat relocated',
    'Geyser':'dry impact tile changed to water',
    'InterFloorTeleport':'depth one teleport fallback only',
    'SummonMonsters':'floor mob count increased',
    'Petrify':'TimeStasis on primary hero only',
    'ForestFire':'regrowth and fire blobs',
    'SpawnGoldenMimic':'golden mimic joined level',
    'HeroShapeShift':'HeroDisguise on caster',
    'SuperNova':'tracker on primary hero even for guest',
    'SinkHole':'delayed pit on primary hero even for guest',
    'GravityChaos':'gravity tracker on caster',
}

def table(file, sep='\t'):
    with file.open(encoding='utf-8-sig', newline='') as stream:
        return list(csv.DictReader(stream, delimiter=sep))


def save(file, rows):
    with file.open('x', newline='') as stream:
        writer = csv.DictWriter(stream, fieldnames=list(rows[0]), delimiter='\t')
        writer.writeheader()
        writer.writerows(rows)


def triage(path, status):
    name = path.split('/')[-1]
    if status == 'ISOLATED':
        return 'ISOLATED', 'Native draws only. The complete authority pool needs a policy review.'
    if name in ('Pasty', 'Blandfruit', 'MysteryMeat'):
        return 'UNSUPPORTED_ACTION', 'Outside CoopSession.basicFood. Seasonal or mixed effects need review.'
    if path.startswith('levels/rooms/') or path == 'Challenges':
        return 'NOT_AN_ITEM_ACTION', 'Measure room generation or challenge rules separately.'
    if name in {'Armor', 'ClassArmor', 'NPC', 'Artifact', 'InventoryScroll', 'Scroll', 'ExoticScroll',
                'Brew', 'Elixir', 'ExoticPotion', 'Ring', 'InventorySpell', 'Spell', 'TargetedSpell',
                'InventoryStone', 'Runestone', 'DamageWand', 'Wand', 'MeleeWeapon', 'MissileWeapon', 'Plant'}:
        return 'BASE_TYPE', 'Audit concrete instances separately. Keep the original denominator.'
    if path.startswith('items/potions/brews/') or name in {'Displacement','Multiplicity','Stench',
            'Overgrowth','PotionOfDragonsBreath','PotionOfCorrosiveGas','PotionOfSnapFreeze',
            'PotionOfStormClouds','PotionOfShroudingFog','CursedWand','Repulsion'}:
        return 'POLICY_REVIEW', 'Check movement, map or party effects before adding authority.'
    if path.startswith('items/potions/'):
        return 'UNSUPPORTED_DRINK', 'Outside current cooperative drink list. Other actions unclassified.'
    return 'NOT_EVALUATED', 'Needs individual evidence. No general support inferred.'


def export(previous, reviewed, random_log, out):
    out.mkdir(parents=True, exist_ok=True)
    old = table(previous/'content68.tsv')
    assert len(old)==len({r['v402_source'] for r in old})==399
    assert sum(int(r['evaluated68']) for r in old)==232
    cases = table(reviewed, ',')
    evidence = Counter()
    for row in cases:
        if row['suite']=='insight' and row['review_status']=='PASS':
            evidence[row['feature'],row['test'],row['seat'],row['language']]+=1
    groups = {path:[key] for key,(path,verb) in uses.items()}
    for name in throws:
        groups['items/weapon/missiles/'+name]=[v+'-THROWING_'+name.upper() for v in ('select','cast')]
    for row in old:
        path = row['v402_source']
        features = groups.pop(path, [])
        prior = int(row['evaluated68'])
        ui=tcp=0
        status = row['scope68']
        if features:
            for seat in ('0','1'):
                for lang in ('ko','en'):
                    assert evidence[features[-1].removeprefix("cast-"),'Desktop',seat,lang]==1, (path, seat, lang)
                    ui+=1
                for f in features:
                    assert evidence[f,'TCP',seat,'']==1, (f, seat)
                    tcp+=1
            status='CONDITIONAL_NORMAL'
        scope, why = (triage(path,status) if not prior and not features else
                      (status, 'See individual transactions' if features else 'Historical scope retained'))
        row.update(triage69=scope, basis69=why)
        row.update(evaluated69=int(prior or bool(features)),scope69=status,
                   addedUse69=int(not prior and bool(features)),
                   implementation69='prior behavior' if features and features[0] in ('mail','berry') else 'expanded' if features else '',
                   operation69=uses[features[0]][1] if len(features)==1 else 'Trinity Mind' if features else '',
                   desktop69_new=ui,tcp69_new=tcp,android69='NOT_RUN')
    assert not groups
    print('Unique use',sum(r['evaluated69'] for r in old),Counter(r['scope69'] for r in old))
    save(out/'content69.tsv',old)
    missing = [r for r in old if not int(r['evaluated68'])]
    save(out/'backlog69.tsv', [{k:r[k] for k in ('v402_source','evaluated69','triage69','basis69')} for r in missing])
    for name, header, rows in [('trinity69','form original catalog registered',catalog['trinity']()),
                               ('melee69','weapon skill restriction',catalog['weapons']())]:
        catalog['save'](out/(name+'.tsv'),header,rows)
    edges=table(previous/'random-edges68.tsv')
    logs=random_log.read_text()
    assert 'OK (21 tests)' in logs
    assert len(edges)==43
    for row,src in zip(edges,catalog['random_effects']()):
        assert list(row.values())[:5]==list(map(str,src[:5]))
        key=row['draw']
        tested=re.findall(rf'^TEST {key} ([01])$',logs,re.M)
        hits=set(re.findall(rf'^NATIVE_PART {key} seat=([01]) seed=\d+ cost=1 time=1 ',logs,re.M))
        row['attempt69']=','.join(sorted(set(tested)))
        row['partial69']=''
        if key in extra:
            required={'0'} if key=='Petrify' else {'0','1'}
            assert hits==required,(key,hits)
            row['partial69']=extra[key]
            row['seats']=','.join(sorted(hits))
            if not key.startswith('Scroll'):
                row.update(sample='ISOLATED_EFFECT',effect=extra[key])
        elif tested and row['sample']=='NOT_VERIFIED':
            row['partial69']='condition, deferred callback or headless renderer blocked'
    print('Isolated',Counter(r['spell'] for r in edges if r['sample']=='ISOLATED_EFFECT'))
    save(out/'random-edges69.tsv',edges)


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    for arg in ('previous','reviewed','random_log','out'):
        p.add_argument(arg,type=Path)
    export(**vars(p.parse_args()))
