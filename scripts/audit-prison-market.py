#!/usr/bin/env python3
"""Join public shop decisions to the post-run receipts and independently replayed saves."""
import argparse
import csv
import hashlib
import itertools
import json
from pathlib import Path
import re
import runpy
import sys

describe = runpy.run_path(str(Path(__file__).with_name('campaign-checkpoint.py')))['describe']


def longest(bits):
    return max([sum(1 for _ in group) for value, group in itertools.groupby(bits) if value] or [0])


def match(receipt, row):
    seat, _, _, _, verb, cell, item, status = receipt
    return (seat == row['seat'] and status == row['status']
            and '/'.join((verb, cell, item)) == row['final'])


def read_route(folder, parent, game):
    meta = json.loads((folder/'manifest.json').read_text())
    raw = (folder/'inputs.tsv').read_bytes()
    log = (folder/'public.log').read_bytes()
    for data, field in [(raw, 'inputs_sha256'), (log, 'public_log_sha256')]:
        if hashlib.sha256(data).hexdigest() != meta[field]:
            raise ValueError((folder, field))
    replay = describe(folder.with_name(folder.name+'-replay.bundle'))
    if (meta['parent'] != parent or meta['engine_commit'] != game
            or describe(folder/'checkpoint.bundle') != meta['checkpoint']
            or meta['checkpoint']['canonical'] != replay['canonical']):
        raise ValueError((folder, 'parent, build or checkpoint mismatch'))
    receipts = list(csv.reader(raw.decode().splitlines(), delimiter='\t'))
    if (len(receipts) != meta['submitted']
            or meta['confirmed'] != sum(x[-1] in ('APPLIED', 'PARTY_DEFEATED') for x in receipts)):
        raise ValueError((folder, 'receipt count'))
    decisions = {}
    falls = set()
    for line in log.decode().splitlines():
        if line.startswith('FALL '):
            falls.add(int(line.split()[1].split('=')[1]))
        if not line.startswith(('MEAL ', 'BUDGET ')):
            continue
        row = dict(re.findall(r'(\w+)=(\S+)', line))
        n = int(row['n'])
        tag = line.split()[0]
        pair = decisions.setdefault(n, {})
        if tag in pair:
            raise ValueError((folder, 'duplicate observation', n))
        pair[tag] = row
    if set(decisions) != set(range(len(receipts))):
        raise ValueError((folder, 'missing observation'))
    buys, meals = [], []
    for n, receipt in enumerate(receipts):
        decision = decisions[n]
        start, result = decision['MEAL'], decision.get('BUDGET')
        if start['action'] != '/'.join(receipt[4:7]) or start['seat'] != receipt[0]:
            raise ValueError((folder, 'input', n))
        # A fallen acting seat receives no post-action offer. A purchase or
        # meal still needs that seat's own inventory proof to count.
        if result is None:
            if receipt[-1] == 'APPLIED' and (n not in falls or receipt[4] in ('BUY', 'EAT')):
                raise ValueError((folder, 'missing post-action proof', n))
            continue
        if (not match(receipt, result) or start['seat'] != receipt[0]
                or result['final'] != start['action'] or result['pos'] != start['pos']):
            raise ValueError((folder, 'offer or receipt', n))
        if receipt[-1] != 'APPLIED':
            continue
        delta = int(result['afterFood']) - int(result['beforeFood'])
        if receipt[4] == 'BUY':
            buys.append(f"{n}/{receipt[0]}/{delta:+}/{result['afterGold']}")
        elif receipt[4] == 'EAT':
            if delta != -1 or start['seat'] != result['seat']:
                raise ValueError((folder, 'missing personal food consumption', n))
            meals.append((n, receipt[0], start['starving'], result['starving']))
    stats = dict(route=folder.name, sha256=meta['inputs_sha256'], requests=len(receipts),
                 confirmed=meta['confirmed'], first_fall=min(falls, default=None), hp='/'.join(map(str,replay['hp'])),
                 buys=';'.join(buys), last_observed_gold=next(d['BUDGET']['afterGold'] for d in reversed(decisions.values()) if 'BUDGET' in d),
                 max_wait=longest(x[4]=='WAIT' for x in receipts),
                 post_changes=sum(d['BUDGET']['before']!=d['BUDGET']['final'] for d in decisions.values() if 'BUDGET' in d),
                 exit_seen=any(int(d['MEAL']['exit'])>=0 for d in decisions.values()),
                 travels=sum(x[4]=='TRAVEL' and x[-1]=='APPLIED' for x in receipts))
    for seat in ('0','1'):
        mine = [x['MEAL'] for x in decisions.values() if x['MEAL']['seat']==seat]
        seen = [int(x['ally']) >= 0 for x in mine]
        stats['missing_'+seat] = longest(not x for x in seen)
        stats['found_'+seat] = sum(not x and y for x,y in zip(seen,seen[1:]))
        stats['eat_'+seat] = next((f'{n}/{before}/{after}' for n,s,before,after in meals if s==seat), '')
    return meta, receipts, stats


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('campaign', type=Path)
    parser.add_argument('game', help='full engine commit')
    args = parser.parse_args()
    parent = describe(args.campaign/'prison-nearest.bundle')
    reference = None
    unique = set()
    for group in ('plain64', 'pair64'):
        for policy in ('original','rogue','both'):
            meta, receipts, stats = read_route(args.campaign/(group+'-'+policy), parent, args.game)
            opts = list(meta['guide_arguments'])
            opts.remove('--shop-'+policy)
            if group=='pair64':
                opts.remove('--escort-market')
            conditions = (opts, meta['guide_sources'], meta['budget'], meta['experience'])
            if reference is None:
                reference = conditions
                writer = csv.DictWriter(sys.stdout, list(stats)+['first_delta_A','repeat'], delimiter='\t')
                writer.writeheader()
            if conditions != reference:
                raise ValueError('Other settings changed during comparison')
            if policy=='original':
                control = receipts
            stats['first_delta_A'] = next((n for n, (x,y) in enumerate(
                itertools.zip_longest(control, receipts)) if x!=y), '')
            stats['repeat'] = stats['sha256'] in unique
            unique.add(stats['sha256'])
            writer.writerow(stats)


if __name__ == '__main__':
    main()
