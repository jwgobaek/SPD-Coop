#!/usr/bin/env python3
"""Offline audit of ownership, shop stock and progression in completed harvest chains.

This script reads closed checkpoints only. The live guide must not receive its output.
"""
import argparse
from collections import Counter
import csv
import gzip
import hashlib
import json
from pathlib import Path


def load(path, digest):
    data = path.read_bytes()
    if hashlib.sha256(data).hexdigest() != digest:
        raise ValueError(path)
    return data


def state(root, filename, digest):
    bundle = json.loads(gzip.decompress(load(root / filename, digest)))
    world = bundle['world']
    return bundle, world['gold'], [world['hero'], bundle['guest']]


def identity(item):
    return item['__className'].split('.')[-1]


def audit(root, market, out):
    with market.open() as f:
        quotes = list(csv.DictReader(f, delimiter='\t'))
    legs = []
    for tag in ('strength', 'weapon', 'armor', 'supply', 'dagger', 'cloth'):
        with (root / (tag + '.tsv')).open() as f:
            chain = list(csv.DictReader(f, delimiter='\t'))
        prev = chain[0]['parent_raw']
        for link in chain:
            assert prev == link['parent_raw']
            prev = link['raw']
            a, gold, old = state(root, link['parent'], link['parent_raw'])
            b, balance, new = state(root, link['save'], prev)
            data = load(root / link['inputs'], link['inputs_hash'])
            rows = list(csv.reader(data.decode().splitlines(), delimiter='\t'))
            assert len(rows) == int(link['requests'])
            actions = [(int(r[0]), r[4], int(r[5]), r[6]) for r in rows if r[7]=='APPLIED']
            assert len(actions) == int(link['confirmed'])
            if tag in ('dagger','cloth') and link == chain[-1]:
                slot, index = ('weapon', 0) if tag=='dagger' else ('armor', 1)
                assert [(s,v) for s,v,_,_ in actions if v!='WAIT'] == [(0,'READ_SCROLL'), (0,'SCROLL_TARGET')]
                assert new[0]['STR']==old[0]['STR']==11 and gold==balance
                assert new[0][slot]['level']==old[0][slot]['level']+1
                key=f's0_{index}'
                assert a['items'][key]==b['items'][key] and a['items'][key]['owner']==1
                def pages(bundle):
                    return sum(i['quantity'] for i in bundle['items'].values()
                               if i['owner']==1 and i['type'].endswith('.ScrollOfUpgrade'))
                assert pages(a)==pages(b)+1
            purchases = []
            for seat, action, cell, selection in actions:
                if action != 'BUY':
                    continue
                obj = a['items'][f'f{cell}_0']
                item = obj['type'].split('.')[-1]
                entry = next(h for h in a['floor']['heaps'] if h['pos']==cell)
                assert entry['type']=='FOR_SALE' and identity(entry['items'][0]) == item
                assert not any(h['pos']==cell and h['type']=='FOR_SALE' for h in b['floor']['heaps'])
                transfers = [r for r in b['items'].values() if r['id']==obj['id']]
                assert len(transfers)<=1 and all(r['owner']==seat+1 for r in transfers)
                if item == 'ScrollOfIdentify':
                    buy = actions.index((seat, action, cell, selection))
                    own = [(act, arg) for who,act,_,arg in actions[buy+1:] if who==seat]
                    assert ('IDENTIFY',selection) in own and own[-1][0]=='DRINK'
                    assert not transfers and new[seat]['STR']==old[seat]['STR']+1
                    assert old[1-seat]['STR']==new[1-seat]['STR']
                    stock = [r for r in a['items'].values() if r['owner']==seat+1 and r['type'].endswith('.PotionOfStrength')]
                    assert len(stock)==1 and not any(r['id']==stock[0]['id'] for r in b['items'].values())
                if item in ('LeatherArmor','HandAxe'):
                    assert len(transfers)==1
                    slot='armor' if item=='LeatherArmor' else 'weapon'
                    assert identity(new[seat][slot])==item and new[seat][slot]['level']==1
                    assert all((seat,act,0,selection) in actions for act in ('EQUIP','SCROLL_TARGET'))
                    assert any(r['id']==a['items']['s%d_%d'%(seat,int(slot=='armor'))]['id']
                               and r['owner']==seat+1 for r in b['items'].values())
                purchases.append(f"{seat}/{cell}/{selection}/{item}/{obj['id']}")
            legs.append([tag,link['parent'],link['save'],len(rows),len(actions),
                         ' '.join(purchases),gold,balance,old[0]['STR'],new[0]['STR'],
                         old[1]['STR'],new[1]['STR'],dict(Counter(f'{s}:{v}' for s,v,_,_ in actions)),prev])
    with (out/'identification68.tsv').open('x') as f:
        w=csv.writer(f,delimiter='\t')
        w.writerow('chain parent checkpoint requests confirmed seat_cell_display_type_physical goldBefore goldAfter str0Before str0After str1Before str1After actions sha256'.split())
        w.writerows(legs)
    with (out/'market-stock68.tsv').open('x') as f:
        w=csv.writer(f,delimiter='\t')
        w.writerow('file cell physical posthoc quantity seat observedLabel observedPrices eligible'.split())
        for parent in ['prison-nearest','pair64-both-replay']:
            obj=json.loads(gzip.decompress((root/(parent+'.bundle')).read_bytes()))
            for h in sorted(obj['floor']['heaps'],key=lambda h:h['pos']):
                if h['type']!='FOR_SALE':
                    continue
                cell=h['pos']
                item=obj['items'][f'f{cell}_0']
                for role in ('ROGUE','CLERIC'):
                    # Only match quotes from the exact parent. A missing quote is not a refusal.
                    offers=[r for r in quotes if r['hero']==role and int(r['offerCell'])==cell
                            and r['run'].startswith('market68_'+parent+'-')]
                    summary=['|'.join(sorted({r[key] for r in offers})) or 'UNOBSERVED'
                             for key in ('publicLabel','price','eligible')]
                    w.writerow([parent,cell,item['id'],identity(h['items'][0]),item['quantity'],role,*summary])


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    for arg in ('root','market','out'):
        parser.add_argument(arg,type=Path)
    audit(**vars(parser.parse_args()))
