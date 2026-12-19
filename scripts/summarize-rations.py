#!/usr/bin/env python3
"""Post-game evidence only. The guides never open this output or the save files."""
import argparse
from collections import Counter, defaultdict
import csv
import gzip
import hashlib
import json
from pathlib import Path
import re
import runpy

HERE = Path(__file__).resolve().parent
GAME = '071e6e02d679fa95b0315829678854cdcdab7183'
EMBER = '619ac46e715e84653ee7f0c18bec820b119be2df'
attempts = runpy.run_path(str(HERE/'summarize-tengu-damage.py'))['attempts']


# Released sources are identified by content. Uncommitted policy experiments
# retain their own bytes and must not be attributed to a later commit.
SOURCES = {
    'a6ec52f85d40d1369a5179e36eec82c9880b51872ec39203d2dd957e14ac7304':
        '3d557ce9b19d0bc9e60237560d14cc1ae19e5aaa',
    'bb3cf52ffbb616e4b466b9dde4d9d1bfb37e18d91eaf6b8cadab3f82d86b7db9':
        '3d557ce9b19d0bc9e60237560d14cc1ae19e5aaa',
    '90425fdb903f8348de900a1f008e47ba01f6013faeb91b69ee3659516370b903':
        '74965891ecce58d9c4c03a1582235c21c1875083',
    '2224c3af60055c7a6619efafd81a66a7dd0569ffc3e26948de5f59aa4c838a2c':
        '74965891ecce58d9c4c03a1582235c21c1875083',
    '211f73519e5fc638e56c45f7d8406dfc2d9423449295c3ba2355912e52a8c317':
        '0b78e641236c67d66fc5f8069403a05de9917c73',
    '889108c0b49dd780ed28c84a27f1b1050ae3442759ac951fb9c86444280182b2':
        '9ec1d60b427770125e5b5f4b03ea73c19063f380',
    '1776546dae140e97c2fc24587aad046c2e1917e8a30217ee690a9727bf1accce':
        '9ec1d60b427770125e5b5f4b03ea73c19063f380',
    '649aa22ed49e4103eab4b7ce59da6a64508243f616e775fd5ff85c22803b1f53':
        '4f90bdc85ae2f2e08070282ab3e70909f8f5d84d',
    '31e2d0bda59e93a8ca958ca763dadd2890468080aa35fcd75c71fe709b6cb64d':
        '4f90bdc85ae2f2e08070282ab3e70909f8f5d84d',
}


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def state(path):
    return json.loads(gzip.decompress(path.read_bytes()))


def canonical(path):
    raw = json.dumps(state(path), ensure_ascii=False, sort_keys=True, separators=(',', ':'))
    return hashlib.sha256(raw.encode()).hexdigest()


def save(path, header, rows):
    with path.open('x', newline='', encoding='utf-8') as stream:
        writer = csv.writer(stream, delimiter='\t')
        writer.writerow(header.split())
        for row in rows:
            if len(row) != len(header.split()):
                raise ValueError((header, row))
            writer.writerow(row)


def heroes(data):
    return data['world']['hero'], data['guest']


def hunger(hero):
    return next((b['level'] for b in hero['buffs'] if b['__className'].endswith('.Hunger')), '-')


def growth(path, name):
    data = state(path)
    world = data['world']
    for seat, h in enumerate(heroes(data)):
        gear = h.get('artifact', {})
        def item(slot):
            obj = h.get(slot, {})
            return obj.get('__className', '-').split('.')[-1]+'+'+str(obj.get('level', 0))
        yield [name, world['seed'], world['depth'], data['turn'], seat, h['class'], h['lvl'],
               h['exp'], 5+5*h['lvl'], h['HP'], h['HT'], h['STR'], hunger(h),
               item('weapon'), item('armor'), item('artifact'), gear.get('charge','-'),
               gear.get('partialcharge','-'), world.get('gold','-'), sha(path), canonical(path)]


def save_growth(path, rows):
    save(path, 'checkpoint seed floor turn seat hero level xp threshold HP HT STR hunger weapon armor artifact charges partial gold raw normalized', rows)


def audit_intro(q, out):
    entries = []
    ledger = q/'campaign/hunger70/close-veteran/inputs.tsv'
    parent = q/'campaign/duo-rise.bundle'
    start = [hunger(h) for h in heroes(state(parent))]
    for rev in (70, 71):
        for option in ('false','true'):
            stem = q/'intro-1'/f'{rev}-{option}'
            log = stem.with_suffix('.log').read_text().splitlines()
            setting = next(t.split('=')[1] for t in log if t.startswith('PROFILE intro='))
            assert (setting == 'false') == (option == 'true')
            snap = stem.with_name(stem.name+'-1.bundle')
            end = [hunger(h) for h in heroes(state(snap))]
            assert len([l for l in log if l.startswith('RECEIPT ')]) == len(ledger.read_bytes().splitlines()) == 152
            entries.append([EMBER if rev==70 else GAME, sha(parent), sha(ledger), 152, option, setting,
                            *start, *end, sha(snap), canonical(snap)])
    assert len({r[-1] for r in entries[1:]}) == 1 and entries[0][-1] != entries[1][-1]
    save(out/'intro71.tsv', 'game parent inputs requests completedIntro actualIntro start0 start1 end0 end1 raw normalized', entries)


def migrations(q, out):
    heaps, summary = [], []
    for version in ('before', 'final'):
        changes = defaultdict(dict)
        for line in (q/'checks'/f'stages-{version}.log').read_text().splitlines():
            if not line.startswith('HEAP\t'):
                continue
            _, path, stage, seat, pos, *props = line.split('\t')
            heaps.append([version,path,stage,seat,pos,*props])
            if seat == '0':
                changes[path,pos][stage] = props[2]
        diff = [(path, pos) for (path, pos), v in changes.items() if v.get('S6') != v.get('S8')]
        print(version, 'heap delta', diff)
        assert len(diff) == (4 if version == 'before' else 0)
    save(out/'heap-seen71.tsv','build path stage seat cell type count seen visible visited mapped actual remembered items', heaps)
    for subdir, label, expected in (('','legacy',321), ('writer-m1','SYNC69',35), ('writer-r2','SYNC70',32)):
        folder = q/subdir
        matrix = folder/('results' if subdir else 'review')/'first-roundtrip70.tsv'
        records = {r['path']:r for r in csv.DictReader(matrix.open(), delimiter='\t')
                   if subdir or r['mode']=='passes-C'}
        actions = list(csv.DictReader((folder/('action.tsv' if subdir else 'action71.tsv')).open(), delimiter='\t'))
        assert len(records) == len(actions) == expected
        for a in actions:
            r = records[a['path']]
            summary.append([label,r['path'],r['schema'],r['firstEqual'],r['secondEqual'],r['thirdEqual'],
                            r['waitApplied'],a['verb'],a['receipt'],a['s8same'],a['s7'],a['s8'],r['categories']])
    save(out/'migration71.tsv', 'writer path schema first second third waited action receipt nextEqual immediate next firstDeltas',summary)
    print('Migration', Counter((r[0], *r[3:6], r[9]) for r in summary))


def trace_data(label, folder, dm, windows, fights, pulls):
    events = (folder/'trace.log').read_text().splitlines()
    packet = None
    hp = duo = 200
    dealt = Counter()
    before = True
    n = boss = guard = 0
    loss = Counter()
    for line in events:
        if not line.startswith('TRACE '):
            continue
        op, *args = line.split()[1:]
        if op == 'INPUT':
            n, seat, turn, verb, cell = args[:5]
            packet = None
        elif op == 'CHAIN':
            pulls.append([label,n,seat,turn,verb,*args])
        elif op == 'DM_RAY':
            packet = [label,n,seat,turn,verb,cell,*args,0,0,0,0]
            dm.append(packet)
        elif op == 'DM_CONNECT':
            assert packet and args[:2] == [packet[6],packet[8]]
            packet[12:14] = [1,int(args[2])]
        elif op == 'DM_FINAL':
            assert packet and args[:2] == [packet[6],packet[8]]
            packet[15] = int(packet[10])-max(0,int(args[2]))
            packet = None
        elif op == 'LOSS':
            kind = args[4]
            if kind == 'LightningBolt' and packet and packet[12]:
                packet[14] = int(args[3])
            if before:
                loss[kind] += int(args[1])-max(0,int(args[2]))
                if int(args[2])<=0:
                    first = (n, args[0], kind)
                    before = False
        elif op == 'BOSS':
            boss += 1
            if before:
                dealt[args[4]] += hp-int(args[2])
                duo = min(duo, int(args[2]))
            hp = int(args[2])
        elif op == 'MITIGATION' and before and args[1]==args[5]:
            guard += max(0,int(args[2])-int(args[3]))
    if boss or any('TRACE AIM ' in line for line in events):
        shots = list(attempts(folder))
        windows.extend([[label,*a[1:]] for a in shots])
        part = [a for a in shots if before or int(a[1])<=int(first[0])]
        fights.append([label,duo,hp,*((None,None,None) if before else first),len(part),
                       sum(a[14] for a in part),loss['Tengu'],sum(loss.values()),guard,
                       dealt['Hero'],dealt['GuidingLight'],json.dumps(dealt,sort_keys=True)])


def campaign(q,out):
    root = q/'campaign'
    seen, reference, runs, encounters, rests, ledger = {}, {}, [], [], [], []
    dm, windows, fights, pulls, offers = [], [], [], [], []
    traced = {}
    for trace in sorted(root.glob('evidence-*/*/replayed.bundle')):
        group, trial = trace.parent.name.split('_',1)
        route = root/group/trial
        if not (route/'end.bundle').is_file() or canonical(route/'end.bundle') != canonical(trace):
            continue
        traced[route] = trace.parent
    routes = sorted(root.glob('*/*/inputs.tsv'))
    for source in routes:
        route = source.parent
        log = (route/'public.log').read_text().splitlines()
        meta = next((s for s in log if s.startswith('PROFILE seed=')), None)
        if not meta or 'PROFILE intro=false' not in log or not (route/'end.bundle').exists():
            continue
        config = dict(p.split('=',1) for p in meta.split()[1:])
        args = (route/'args.log').read_text()
        old = re.search(r'-Dtrial.resumeGame=(\S+)', args)
        parent = root/Path(old[1]).name if old else route/'start.bundle'
        if not parent.is_file():
            raise ValueError(parent)
        lines = list(csv.reader(source.open(),delimiter='\t'))
        samples = [s.split('\t') for s in log if s.startswith('SAMPLE\t')]
        receipts = [s.split()[-1] for s in log if s.startswith('RECEIPT ')]
        if not lines:
            continue
        assert len(lines)==len(samples) and receipts==[r[-1] for r in lines], route
        assert config['challenges']=='0' and config['game']==GAME[:12] and config['completedIntro']=='true'
        start, end = state(parent), state(route/'end.bundle')
        label = str(route.relative_to(root))
        key = canonical(parent),sha(source)
        first = seen.setdefault(key,label)
        ref, baseline = reference.setdefault(key[0],(label,lines))
        diff = next((n+1 for n,(x,y) in enumerate(zip(lines,baseline)) if x!=y),
                    min(len(lines),len(baseline))+1 if len(lines)!=len(baseline) else '')
        food = [hunger(h) for h in heroes(start)]+[hunger(h) for h in heroes(end)]
        verbs = Counter(r[4] for r in lines if r[7]=='APPLIED')
        fall = next((s.split(' publicMobs=')[0] for s in log if s.startswith('FALL ')),'')
        runs.append([label,first,ref,diff,config['seed'],parent.name,*key,GAME,
                     sha(route.parent/'Guide.txt'),sha(route.parent/'Runner.txt'),config['holiday'],config['zone'],
                     'false','true',0,'new JVM','normal',len(lines),sum(verbs.values()),start['world']['depth'],
                     end['world']['depth'],*food,verbs['WAIT'],verbs['EAT'],verbs['CONSENT'],verbs['TRAVEL'],
                     *[h['HP'] for h in heroes(end)],fall,canonical(route/'end.bundle')])
        if first!=label:
            continue
        if route in traced:
            trace_data(label,traced[route],dm,windows,fights,pulls)
        window = None
        n = 0
        for message in log:
            if message.startswith('WINDOW kind=Tengu '):
                window = dict(re.findall(r'(\w+)=(\S+)',message))
            if not message.startswith('SAMPLE\t'):
                continue
            if window:
                event = lines[n]
                assert window['hero'] == ('CLERIC' if event[0]=='1' else 'ROGUE')
                offers.append([label.replace('/','_'),n,event[0],window['hero'],window['target'],
                               int(window['dist']=='1'),window['light'],window['before'],event[4],
                               int(event[4] in ('MOVE','WAIT')),event[7],window['pos'],window['peer']])
            window = None
            n += 1
        for n,(sample,action) in enumerate(zip(samples,lines)):
            visible = re.findall(r'=(\w+)',sample[8])
            if any(t in visible for t in ('DM100','Guard','Necromancer','NecroSkeleton','Goo','Tengu')):
                encounters.append([label,n,sample[2],sample[3],sample[6],sample[7],sample[8],sample[4],action[5],action[7]])
            if sample[6] == '7' and n+1<len(samples) and samples[n+1][6]=='7':
                nxt = samples[n+1]
                rests.append([label,n,sample[3],sample[4],action[7],float(nxt[5])-float(sample[5]),sample[8],
                              *[row[i] for i in (9,14,15,16,21,22) for row in [sample,nxt]]])
    save(out/'profiles71.tsv','run game guideCommit guideSHA runnerCommit runnerSHA', [
        [r[0], GAME, SOURCES.get(r[9], 'SNAPSHOT'), r[9], SOURCES.get(r[10], 'SNAPSHOT'), r[10]]
        for r in runs])
    save(out/'hunger71.tsv','run unique reference firstDifferentRequest seed parent parentNormalized ledger game guide runner holiday zone intro completedIntro challenges process mode requests applied from to start0 start1 end0 end1 wait eat consent travel hp0 hp1 fall normalized',runs)
    save(out/'recharge71.tsv','run input seat action status dt visible hp0 after0 hunger0 next0 charge0 new0 hp1 after1 hunger1 next1 charge1 new1',rests)
    save(out/'encounters71.tsv','run input turn seat depth pos visible verb target status',encounters)
    save(out/'opportunities71.tsv','run index seat hero target adjacent light before result movedOrWaited status pos peer',offers)
    save(out/'chains71.tsv','run input seat turn verb actor from victim start landing',pulls)
    save(out/'dm100-71.tsv','run input seat turn verb target actor from victim to HP range connected rolled shield hpLost',dm)
    save(out/'boss-windows71.tsv','run input turn acting verb cell victim tick from to range skill defense before hit roll dr effective shield hpLost after sinceLastDecision effects',windows)
    save(out/'tengu71.tsv','run bestBoth last fallInput seat cause attempts hits lostToTengu lostTotal preventedByShieldOfLight hero light sources', fights)
    print('Completed',len(runs),'unique',len(seen),'validated traces',len(traced),'DM',len(dm),'Tengu',len(fights))
    for fight in sorted(fights,key=lambda f:f[1])[:5]:
        print(fight[:13])


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('qa',type=Path)
    parser.add_argument('output',type=Path)
    args = parser.parse_args()
    args.output.mkdir(parents=True,exist_ok=True)
    audit_intro(args.qa,args.output)
    migrations(args.qa,args.output)
    campaign(args.qa,args.output)
