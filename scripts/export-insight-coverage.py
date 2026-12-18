#!/usr/bin/env python3
"""Preserve the historic use denominator and separately describe audited paths.

Consumes the previous private content ledger and this release's fully reviewed
input CSV. A tested signature is not an assertion of full class coverage.
"""
import argparse
import csv
from pathlib import Path
from collections import Counter

# The categories describe the listed operation only. In particular, conjured
# weapons don't prove additional physical-ammunition paths.
paths = {
    'bottle': ('scrolls/ScrollOfIdentify','owned consumable or scroll',True),
    'strength': ('potions/PotionOfStrength','identified drink',False),
    'forge': ('scrolls/ScrollOfUpgrade','physical upgrade with deferred choice',True),
    'blade': ('weapon/melee/Shortsword','eligible gear from pack',False),
    'leather': ('armor/LeatherArmor','eligible unsealed slot',False),
    'THROWING_STONE': ('weapon/missiles/ThrowingStone','Trinity Mind',True),
    'THROWING_KNIFE': ('weapon/missiles/ThrowingKnife','Trinity Mind',True),
    'CHALICE': ('artifacts/ChaliceOfBlood','Trinity Spirit regeneration',True),
    'HORN': ('artifacts/HornOfPlenty','Trinity Spirit meal',True),
}


def read(file, separator):
    with file.open(encoding='utf-8-sig',newline='') as stream:
        return list(csv.DictReader(stream,delimiter=separator))


def export(old, reviewed, dest):
    rows=read(old,'\t')
    assert len({r['v402_source'] for r in rows})==len(rows)==399
    assert sum(int(r['evaluated66']) for r in rows)==227
    counts=Counter()
    for r in read(reviewed,','):
        if r['suite']!='insight':
            continue
        if r['review_status']!='PASS':
            raise ValueError('Unreviewed case '+r['feature'])
        key=r['feature'].split('-')[-1]
        counts[key,r['test']]+=1
    by_path={'items/'+src:(name,kind,added) for name,(src,kind,added) in paths.items()}
    for r in rows:
        src=r['v402_source']
        evidence=r['evaluated66']
        detail=''
        status='PRIOR_SCOPE_ONLY' if evidence=='1' else 'NOT_EVALUATED'
        implemented=ui=tcp=0
        if src in by_path:
            key,detail,implemented=by_path.pop(src)
            ui,tcp=counts[key,'Desktop'],counts[key,'TCP']
            assert ui==4 and tcp==(4 if key.isupper() else 2)
            status='CONDITIONAL_NORMAL'
            evidence='1'
        elif src in ('items/spells/UnstableSpell','items/spells/WildEnergy'):
            detail='isolated outcomes only, excluded from historic usage count'
            status='ISOLATED'
        elif src in ('items/spells/SummonElemental','items/spells/BeaconOfReturning','items/spells/ReclaimTrap'):
            status='TEST_ROOM'
            detail='elemental' if src.endswith('Elemental') else 'same floor' if src.endswith('Returning') else 'alarm only'
        elif src.startswith('items/spells/') and evidence=='1':
            status='CONDITIONAL_NORMAL'
            detail='prior limited recipe and use'
        elif src=='items/weapon/melee/MagesStaff':
            status='CONDITIONAL_NORMAL'
            detail='wand actions only, no dedicated Duelist skill'
        elif src in ('items/food/Pasty','items/food/MysteryMeat','items/Waterskin'):
            status='UNSUPPORTED_ACTION'
            detail='no basic food / waterskin drink verb'
        elif src=='items/scrolls/ScrollOfRetribution':
            status='CONDITIONAL_NORMAL'
            detail='visible enemies only, ordered after snapshot'
            implemented=1
        r.update(evaluated67=evidence,scope67=status,operation67=detail,implementation67=int(implemented),
                 expandedInputEvidence67=int(ui>0),normalPromotion67=0,desktop67_new=ui,tcp67_new=tcp,android67='NOT_RUN')
    assert not by_path
    print('unique uses',sum(int(r['evaluated67']) for r in rows),Counter(r['scope67'] for r in rows))
    with dest.open('x',encoding='utf-8',newline='') as out:
        writer=csv.DictWriter(out,fieldnames=list(rows[0]),delimiter='\t')
        writer.writeheader()
        writer.writerows(rows)


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    for key in ('previous','reviewed','output'):
        parser.add_argument(key,type=Path)
    args=parser.parse_args()
    if not __debug__:
        parser.error('Run with assertions enabled')
    export(args.previous,args.reviewed,args.output)
