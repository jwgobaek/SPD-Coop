#!/usr/bin/env python3
"""Join SYNC70 evidence to the original 399 paths without counting forms twice."""
import argparse
import re
import runpy
from collections import Counter
from pathlib import Path

prior = runpy.run_path(str(Path(__file__).with_name('export-relay-coverage.py')))
table, save, catalog = (prior[k] for k in ('table','save','catalog'))
uses = {
    'sunfruit': ('items/food/Blandfruit', 'EAT', 'sungrass only'),
    'swift': ('items/armor/glyphs/Swiftness', 'EQUIP', 'worn speed when no adjacent foe'),
    'bulk': ('items/armor/curses/Bulk', 'EQUIP', 'doorway penalty'),
    'metabolism': ('items/armor/curses/Metabolism', 'EQUIP', 'food and health exchange'),
    'icy': ('items/potions/elixirs/ElixirOfIcyTouch', 'DRINK', 'known self use'),
    'feather': ('items/potions/elixirs/ElixirOfFeatherFall', 'DRINK', 'known self use'),
    'cleanse': ('items/potions/exotic/PotionOfCleansing', 'DRINK', 'self only, shatter still blocked'),
    'gas': ('items/potions/elixirs/ElixirOfToxicEssence', 'DRINK', 'elemental trial only'),
    'dragon': ('items/potions/elixirs/ElixirOfDragonsBlood', 'DRINK', 'elemental trial only'),
}
boundaries = {
    'SheepPolymorph': 'target replaced by sheep, not a 100 HP damage event',
    'FireBall': 'direct user/peer/rat HP loss 6/8/9 plus Burning, no blast movement',
    'ConeOfColors': 'single target no-FX fallback only, not the rendered cone',
    'ScrollOfIdentify': 'eligible selector and IDItem, UI omitted',
    'ScrollOfRemoveCurse': 'eligible selector and uncurse, UI omitted',
    'ScrollOfTransmutation': 'eligible selector and changeItem only, replacement not applied',
    'RandomWand': 'requires origin instanceof Wand',
    'AbortRetryFail': 'draw only, termination dialog not invoked',
    'RandomTransmogrify': 'primary only, headless sprite.drop on transformed item failed',
}


def export(previous, reviewed, random_log, out):
    out.mkdir(parents=True,exist_ok=True)
    old=table(previous/'content69.tsv')
    assert len(old)==len({r['v402_source'] for r in old})==399
    assert sum(int(r['evaluated69']) for r in old)==241
    cases=table(reviewed,',')
    checks=Counter((r['feature'],r['test'],r['seat'],r['language']) for r in cases
                   if r['suite']=='insight' and r['review_status']=='PASS')
    new={v[0]:k for k,v in uses.items()}
    for row in old:
        path=row['v402_source']
        op=new.pop(path,None)
        scope=row['scope69']
        added=0
        change=''
        basis=row['basis69']
        ui=tcp=0
        if op:
            assert row['evaluated69']=='0'
            for seat in ('0','1'):
                for lang in ('ko','en'):
                    ui+=int(checks[op,'Desktop',seat,lang]==1)
                tcp+=int(checks[op,'TCP',seat,'']==1)
            added=int((ui,tcp)==(4,2))
            scope=('TEST_ROOM' if op in ('gas','dragon') else 'CONDITIONAL_NORMAL') if added else 'NOT_VERIFIED'
            change='existing proc, expanded public menu' if op=='swift' else 'expanded'
            basis=uses[op][2]
        row.update(evaluated70=int(row['evaluated69'])+added, scope70=scope,
                   triage70=scope if op else row['triage69'],basis70=basis,addedUse70=added,
                   implementation70=change,operation70=uses[op][1] if op else '',
                   desktop70_new=ui,tcp70_new=tcp,promoted70=0,android70='NOT_RUN')
    assert not new
    print('Union',sum(r['evaluated70'] for r in old),Counter(r['scope70'] for r in old))
    save(out/'content70.tsv',old)
    save(out/'backlog70.tsv',[{k:r[k] for k in ('v402_source','evaluated70','triage70','basis70')}
                              for r in old if r['evaluated69']=='0'])
    for name, header, rows in [('trinity70','form original catalog registered',catalog['trinity']()),
                               ('melee70','weapon skill restriction',catalog['weapons']())]:
        catalog['save'](out/(name+'.tsv'),header,rows)
    edges=table(previous/'random-edges69.tsv')
    assert len(edges)==43
    assert set(boundaries)=={r['draw'] for r in edges if r['sample']=='NOT_VERIFIED'}
    logs=random_log.read_text()
    for row,src in zip(edges,catalog['random_effects']()):
        assert list(row.values())[:5]==list(map(str,src[:5]))
        name=row['draw']
        tested=re.findall(rf'^TEST {name} ([01])$',logs,re.M)
        hits=re.findall(rf'^RESTORED {name} seat=([01]) .*owner=1 peer=0 ',logs,re.M)
        row.update(attempt70=','.join(tested),restored70=','.join(hits),boundary70=boundaries.get(name,''))
        if name not in boundaries:
            continue
        assert sorted(tested)==['0','1']
        if sorted(hits)==['0','1'] and not name.startswith('Scroll'):
            assert len(re.findall(rf'^NATIVE_PART {name} seat=[01] seed=\d+ cost=1 time=1 ',logs,re.M))==2
            row.update(sample='ISOLATED_EFFECT',effect=boundaries[name],seats='0,1')
    print('Isolated',Counter(r['spell'] for r in edges if r['sample']=='ISOLATED_EFFECT'))
    save(out/'random-edges70.tsv',edges)


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    for arg in ('previous','reviewed','random_log','out'):
        p.add_argument(arg,type=Path)
    export(**vars(p.parse_args()))
