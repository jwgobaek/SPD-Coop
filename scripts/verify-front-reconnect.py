#!/usr/bin/env python3
"""One private SYNC79 recording, one disconnect boundary. No discovery or device access."""
import argparse
import csv
import gzip
import hashlib
import json
import os
import re
from pathlib import Path
import runpy
import shutil
import subprocess
import sys
import tempfile
import time

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
ASSETS = ROOT / 'core/src/main/assets'
FIXTURE = runpy.run_path(str(HERE / 'verify-alpha-migration.py'))
PKG = FIXTURE['PACKAGE']
JAVA = FIXTURE['JAVA']
TRIAL = PKG + 'FrontReconnect'


def digest(raw):
    return hashlib.sha256(raw).hexdigest()


def canonical(value):
    return digest(json.dumps(value, ensure_ascii=False, separators=(',', ':'), sort_keys=True).encode())


def read_engine(path):
    return json.loads(gzip.decompress(path.read_bytes()))


def read_generation(path):
    b = path.read_bytes()
    assert int.from_bytes(b[:4], 'big') == len(b)-36 and b[4:36] == hashlib.sha256(b[36:]).digest()
    return json.loads(b[36:])


def java(cp, home):
    return [JAVA, '-Xmx384m', '-Duser.home='+str(home), '-Duser.timezone=Etc/UTC', '-cp', cp]


def await_file(path, *processes):
    deadline = time.monotonic()+20
    while not path.exists():
        if any(p.poll() is not None for p in processes) or time.monotonic()>deadline:
            raise RuntimeError('Process ended or timed out before '+path.name)
        time.sleep(.02)


def stop_host(d, host):
    (d/'stop').touch(exist_ok=False)
    if host.wait(15):
        raise RuntimeError('Host failed to close normally')


def close_after_hit(d, dest, host, client):
    # The client is still connected. Check the durable generation and the actual
    # reply before requesting an ordinary save-and-close on the owner thread.
    await_file(d/'first-ack', host, client)
    first = FIXTURE['generation'](d)
    assert first['generation'] == 4 and first == read_generation(d/'published/g4')
    state = first['state']
    assert state['engine']['turn'] == 2267 and state['engine']['guest']['HP'] == 5
    sync = state['sync']
    assert sync['version'] == 4 and sync['seat0']['count'] == 0 and sync['seat1']['count'] == 1
    receipt = (d/'first-receipt').read_text()
    assert sync['seat1']['r0']['result'] == receipt and receipt.endswith(' APPLIED')
    print('Verified published hit before shutdown:', receipt, flush=True)
    stop_host(d, host)
    saved = FIXTURE['generation'](d)
    assert saved['generation'] == 5 and saved == read_generation(d/'published/g5')
    assert first['session'] == saved['session'] and canonical(state) == canonical(saved['state'])
    (dest/'shutdown.txt').write_text(
        f'pid={host.pid} exit={host.returncode} ack_generation=4 saved_generation=5 '
        f'engine={canonical(state["engine"])} receipt={receipt}\n')
    for name in ('ready', 'endpoint', 'stop'):
        (d/name).unlink()
    return saved


def verify_reopened(d, saved):
    # Called while the replacement is still waiting for both seats. A new
    # connection boundary can change the handle cursors, but never a receipt.
    reopened = FIXTURE['generation'](d)
    assert reopened['generation'] == 6 and reopened == read_generation(d/'published/g6')
    assert reopened['session'] == saved['session']
    a, b = saved['state'], reopened['state']
    assert canonical(a['engine']) == canonical(b['engine'])
    for key in ('locked', 'epoch', 'key0', 'key1'):
        assert a[key] == b[key]
    assert b['sync']['version'] == a['sync']['version']+1
    for seat in ('seat0', 'seat1'):
        before, after = a['sync'][seat], b['sync'][seat]
        assert before['cursor'] <= after['cursor']
        assert dict(before, cursor=after['cursor']) == after


def exchange(seed, root, out, cp, traced, mode):
    tag = ('trace-' if traced else '') + mode
    d = root / tag
    dest = out / tag
    dest.mkdir()
    shutil.copytree(seed, d)
    for name in ('host', 'client'):
        (d / name).mkdir()
    host_cp = str(out / 'trace') + os.pathsep + cp if traced else cp
    with (dest/'host.log').open('x') as h, (dest/'client.log').open('x') as c:
        def launch(operation):
            return subprocess.Popen([*java(host_cp, d/'host'), TRIAL, operation, d],
                                    cwd=ASSETS, stdout=h, stderr=subprocess.STDOUT)

        host = launch('host-save' if mode == 'restart' else 'host')
        try:
            await_file(d/'ready', host)
            client = subprocess.Popen([*java(cp, d/'client'), TRIAL, 'client', d, mode],
                                      cwd=ASSETS, stdout=c, stderr=subprocess.STDOUT)
            try:
                assert host.pid != client.pid
                if mode == 'restart':
                    saved = close_after_hit(d, dest, host, client)
                    previous = host.pid
                    host = launch('host')
                    assert host.pid not in (previous, client.pid)
                    await_file(d/'ready', host, client)
                    verify_reopened(d, saved)
                    print('Normal JVM restart', previous, '->', host.pid, flush=True)
                    (d/'restarted').touch(exist_ok=False)
                if client.wait(45):
                    raise RuntimeError('Client failed, see '+str(dest/'client.log'))
            finally:
                if client.poll() is None:
                    client.kill()
                    client.wait()
            stop_host(d, host)
        finally:
            if host.poll() is None:
                host.kill()
                host.wait()
    for p in d.glob('*.rows'):
        shutil.copyfile(p, dest / p.name)
    # Keep private engine checkpoints and ledger records, never the host envelope or seat credentials.
    last = FIXTURE['generation'](d)
    generations = sorted((d/'published').iterdir(), key=lambda p: int(p.name[1:]))
    assert read_generation(generations[-1]) == last
    for f in generations:
        record = read_generation(f)
        assert record['generation'] == int(f.name[1:]) and record['session'] == last['session']
        state = record['state']
        sync = state['sync']
        sanitized = {k: sync[k] for k in ('version', 'seat0', 'seat1')}
        (dest/(f.name+'.json')).write_text(json.dumps(dict(engine=state['engine'], sync=sanitized)))
    print(tag, 'host',host.pid,'client',client.pid,'published',len(generations),flush=True)
    return dest


def compile_tools(cp, out, trace):
    classes = out / 'classes'
    classes.mkdir()
    subprocess.run([JAVA.with_name('javac'), '--release', '11', '-cp', cp, '-d', classes,
                    HERE / 'verification/FrontReconnect.java'], check=True)
    if trace:
        runpy.run_path(str(HERE/'trace-prison-combat.py'))['compile_trace'](cp, out/'trace', exposure=True)
    return str(classes)+os.pathsep+cp


def run_tcp(cp, run, parent, out, restart=False):
    cp = compile_tools(cp, out, trace=not restart)
    ledger = (run/'one/inputs.tsv').read_bytes().splitlines(keepends=True)
    assert len(ledger) == 122
    with tempfile.TemporaryDirectory(dir=out) as directory:
        root = Path(directory)
        seed = root/'seed'
        seed.mkdir()
        (seed/'moves.tsv').write_bytes(b''.join(ledger[119:]))
        with (out/'prepare.log').open('x') as log:
            subprocess.run([*java(cp, seed), TRIAL, 'prepare', seed, parent], cwd=ASSETS, check=True,
                           stdout=log, stderr=subprocess.STDOUT, timeout=30)
        assert canonical(FIXTURE['generation'](seed)['state']['engine']) == canonical(read_engine(parent))
        # A single restart at one boundary. No fault injection or modified server classes.
        traces = (False,) if restart else (False, True)
        modes = ('steady', 'restart') if restart else ('steady', 'resume')
        for traced in traces:
            for mode in modes:
                exchange(seed, root, out, cp, traced, mode)


def snapshot(d, name, seat):
    return dict(line.split('=', 1) for line in (d/f'{name}-{seat}.rows').read_text().splitlines())


def public_rows(rows):
    # Only the reconnecting room reissues ephemeral handles. Resolve every item-scoped
    # key to its public stable reference (or its unique floor slot), not inventory order.
    handles = {}
    for name, value in rows.items():
        if re.fullmatch(r'i\d+', name):
            slot = value.split(',')[0]
            handles[name[1:]] = slot if re.fullmatch(r'F\d+', slot) else rows['ref'+name[1:]]
    assert len(set(handles.values())) == len(handles)
    result = {}
    for key, value in rows.items():
        if key in ('_version', '_checksum'):
            continue
        m = re.fullmatch(r'(appraisal|augmentgear|bottle|convert|curseknown|i|infusegear|label|'
                         r'pocket|recycletarget|ref|sealarmor|seedtype|select|spells|stealth)(\d+)', key)
        if m:
            key = m[1]+'#'+handles[m[2]]
        assert key not in result
        result[key] = value
    return result


def check_views(out, steady, resume):
    with (out/'public.tsv').open('x') as stream:
        report = csv.writer(stream, delimiter='\t')
        report.writerow('path checkpoint seat room version turn status active hp life visible_enemies checksum'.split())
        for d in (steady, resume):
            rejoin = d == resume
            steps = {'119':3, '120':4, '121':5, '122':6}
            if rejoin:
                steps = {'119':3, '120':4, 'rejoined-paused':5, 'rejoined':6, '121':7, '122':8}
            for label, version in steps.items():
                n = int(label) if label.isdigit() else 120
                for seat in range(2):
                    s = snapshot(d, label, seat)
                    expected = snapshot(steady, n, seat)
                    paused = label == 'rejoined-paused'
                    assert int(s['_version']) == version and int(s['turn']) == 2266+n-119
                    assert int(s['active']) == (-1 if paused else n % 2)
                    hp = int(s['self'].split(',')[2])
                    assert hp == ((20, 21, 21, 21), (11, 5, 5, 0))[seat][n-119]
                    assert s['life'] == ('ALIVE' if hp else 'DEAD')
                    assert s['floor']=='0,8'
                    mobs = sorted(v.split(',')[1] for k,v in s.items() if re.fullmatch(r'm\d+', k))
                    visible = ['Skeleton', 'DM100', 'Necromancer']
                    if n >= 120:
                        visible.append('NecroSkeleton')
                    if seat == 0 and n <= 120:
                        visible.append('Skeleton')
                    if seat == 1 and n in (119, 122):
                        visible.clear()
                    assert mobs == sorted(visible), (label, seat, mobs)
                    report.writerow([d.name, label, seat, s['_room'], version, s['turn'], s['status'],
                                     s['active'], hp, s['life'], ','.join(mobs), s['_checksum']])
                    if label.startswith('rejoined'):
                        if seat == 1:
                            assert expected.pop('receipt') == '1,MOVE,APPLIED'
                        if paused:
                            expected.update(status='PAUSED', reason='RECONNECTING', active='-1')
                    if label in ('119', '120'):
                        assert expected == s
                    assert public_rows(s) == public_rows(expected), (label, seat)
            for seat in range(2):
                for n in ('120', '122'):
                    before = 'rejoined' if n == '120' and rejoin else n
                    assert snapshot(d, before, seat) == snapshot(d, n+'-repeat', seat)
        if resume.name == 'resume':
            assert snapshot(resume, 'disconnect', 0) == snapshot(resume, 'rejoined-paused', 0)


def verify_trace(out):
    def lines(tag):
        return (out / ('trace-'+tag) / 'host.log').read_text().splitlines()

    def events(tag):
        return [s for s in lines(tag) if s.startswith('TRACE ')]

    assert events('steady') == events('resume')
    assert all(s.split()[5]=='0' for s in events('steady')
               if s.startswith('TRACE FOCUS ') and s.split()[3] in ('Skeleton', 'DM100', 'Necromancer'))
    for tag, end in [('steady', 6), ('resume', 7)]:
        published = 0
        losses, pursuit, hits = [], [], []
        for row in lines(tag):
            f = row.split()
            if row.startswith('PUBLISHED '):
                published = int(f[1])
            elif row.startswith('TRACE FOCUS ') and f[3] == 'NecroSkeleton':
                assert f[5] == '1'
                pursuit.append((f[2], f[4], float(f[8])))
            elif row.startswith('TRACE HIT '):
                hits.append((published, f[2], f[3]))
            elif row.startswith('TRACE LOSS '):
                losses.append((published, int(f[2]), int(f[3]), int(f[4]), f[6], f[7]))
        actor = pursuit[0][0]
        assert actor != '-1' and all(p[0] == actor for p in pursuit)
        assert pursuit[-1][2] - pursuit[-2][2] == .5 and pursuit[-1][1] != pursuit[-2][1]
        cleric = snapshot(out/tag, 119, 1)['self'].split(',')[0]
        assert hits == [(3, actor, cleric), (end-1, actor, cleric)]
        assert losses == [(3, 1, 11, 5, 'NecroSkeleton', actor),
                          (end-1, 1, 5, -1, 'NecroSkeleton', actor)]
    return len(events('steady'))


def check_persistence(run, out, parent, next_engine, restart=False):
    # Compare every field of the engine, independently of the room's protocol ledger.
    initial = read_engine(parent)
    expected = [initial, read_engine(next_engine), read_engine(run/'live-1.bundle'),
                read_engine(run/'one/end.bundle')]
    moves = list(csv.reader((run/'one/inputs.tsv').read_text().splitlines(), delimiter='\t'))[119:]
    with (out/'saves.tsv').open('x') as stream:
        report = csv.writer(stream, delimiter='\t')
        report.writerow('path generation version turn normal_engine_hash'.split())
        # (last campaign request, sync version) for each successive published generation.
        initial_steps = [(119, 2), (119, 3), (120, 4)]
        # A normal host shutdown publishes version 4 again. Loading it publishes
        # version 5 before clients can vote. A client-only disconnect saves neither.
        boundary = [(120, 4), (120, 5)] if restart else []
        variant = 'restart' if restart else 'resume'
        scenarios = {'steady': [(121, 5), (122, 6)],
                     variant: boundary + [(120, 6), (121, 7), (122, 8)]}
        for tag, tail in scenarios.items():
            steps = initial_steps + tail
            d = out/tag
            records = sorted(d.glob('g*.json'), key=lambda p: int(p.stem[1:]))
            assert len(records) == len(steps)
            replies = (d/'client.log').read_text().splitlines()
            receipts = {}
            for generation, (p, (n, version)) in enumerate(zip(records, steps), 2):
                data = json.loads(p.read_text())
                engine, sync = data['engine'], data['sync']
                assert p.stem == 'g'+str(generation)
                assert sync['version'] == version
                if n == 119 and generation == 2:
                    # Identify the exact first-load difference; do not strip it from either hash.
                    changed = []
                    for old, new in zip(initial['floor']['heaps'], engine['floor']['heaps']):
                        if old != new:
                            assert old['seen'] is False and new == dict(old, seen=True)
                            changed.append(old['pos'])
                    assert len(changed)==2
                    only_seen = json.loads(json.dumps(initial))
                    for heap in only_seen['floor']['heaps']:
                        if heap['pos'] in changed:
                            heap['seen'] = True
                    assert canonical(only_seen) == canonical(engine)
                    for seat in range(2):
                        public = snapshot(d, 119, seat)
                        for cell in changed:
                            assert any(v.startswith(f'F{cell},') for v in public.values()) == (seat == 0)
                    if tag=='steady':
                        print('First room load only: two newly seen host heaps. Input', canonical(initial))
                        expected[0] = engine
                assert canonical(engine) == canonical(expected[n-119]), (tag, generation)
                report.writerow([tag, generation, sync['version'], engine['turn'], canonical(engine)])
                for seat in range(2):
                    ledger = sync['seat'+str(seat)]
                    own = [(i, m) for i,m in enumerate(moves[:n-119],120) if int(m[0])==seat]
                    assert ledger['count'] == ledger['highest'] == len(own)
                    for j,(index,m) in enumerate(own):
                        entry = ledger['r'+str(j)]
                        assert entry['id']==j+1
                        before = snapshot(d, 'rejoined' if tag!='steady' and index==121 else index-1, seat)
                        ver = int(before['_version'])
                        actor = before['self'].split(',')[0]
                        assert entry['body'] == ' '.join([str(ver), m[3], *m[4:7]])
                        receipt = f'RESULT {j+1} {seat} {actor} {m[3]} {ver} {ver+1} APPLIED'
                        assert entry['result']==receipt
                        receipts[index] = receipt
            for n,receipt in receipts.items():
                assert replies.count(f'APPLY {n} {receipt}')==1
                if n in (120,122):
                    assert replies.count(f'REPEAT {n} {receipt}')==1
                    if restart:  # SYNC80 asserted LOOKUP but did not log it.
                        assert replies.count(f'LOOKUP {n} {receipt}')==1
            if tag == 'restart':
                auth = [line for line in replies if line.startswith('AUTH ')]
                assert auth == ['AUTH seat=0 high=0', 'AUTH seat=1 high=0',
                                'AUTH seat=0 high=0', 'AUTH seat=1 high=1']


def audit(run, out, parent, next_engine):
    for tag in ('steady', 'resume'):
        # The instrumented hosts must produce identical snapshots and saved state.
        for ext in ('*.rows', 'g*.json'):
            baseline, traced = (out/tag), (out/('trace-'+tag))
            assert {p.name for p in baseline.glob(ext)} == {p.name for p in traced.glob(ext)}
            for path in baseline.glob(ext):
                assert path.read_bytes() == (traced/path.name).read_bytes(), path.name
    check_views(out, out/'steady', out/'resume')
    check_persistence(run, out, parent, next_engine)
    print('PASS: steady/reconnected, normal/traced, matching server events:', verify_trace(out))


def reproduce(run, cp, out, revision, restart):
    # Start with the actual preceding JVM output, not the arrival follow-up check.
    ledger = run/'one/inputs.tsv'
    if (digest(ledger.read_bytes()) != 'ffaa4cd7db4079c4ff9d073f5b893557bcf32b57a1c31baf9b8336bd65683f1c'
            or digest((run/'extra77/at-eight.tsv').read_bytes()) !=
            '3bffe29103a4f96ebcb78b418a14d23d28c425e589638205a29b9b2ef093386e'):
        raise ValueError('Expected the private SYNC79 lineage and original three moves')
    with (out/'arrival.log').open('x') as log:
        subprocess.run([sys.executable, HERE/'replay-prison-chain.py', run, cp, out/'arrival',
                        '--reader', revision, '--completed-intro', '--lineage', 'extra77/at-eight.tsv'],
                       cwd=ROOT, stdout=log, stderr=subprocess.STDOUT, check=True)
    cp = str(out/'arrival/classes')+os.pathsep+cp
    for n in (119, 120):
        prefix = out/f'{n}.tsv'
        prefix.write_bytes(b''.join(ledger.read_bytes().splitlines(keepends=True)[:n]))
        with (out/f'{n}.log').open('x') as log:
            subprocess.run([*java(cp, out/'home'), '-Dtrial.completedIntro=true', '-Dtrial.normal=true',
                            '-Dtrial.telemetry=true', PKG+'RepeatCampaign', revision,
                            out/'arrival/run-07-1.bundle', prefix, out/f'after{n}', '1'],
                           cwd=ASSETS, stdout=log, stderr=subprocess.STDOUT, check=True)
    parent, next_engine = out/'after119-1.bundle', out/'after120-1.bundle'
    run_tcp(cp, run, parent, out, restart)
    if restart:
        check_views(out, out/'steady', out/'restart')
        check_persistence(run, out, parent, next_engine, restart=True)
        print('PASS: normal host restart after 120, two seats resumed, both receipts recovered once')
    else:
        audit(run, out, parent, next_engine)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('run', type=Path, help='Private SYNC79 extraction, never a live save directory')
    parser.add_argument('classpath', help='Absolute core test runtime classpath, including test classes')
    parser.add_argument('out', type=Path, help='New private evidence directory')
    parser.add_argument('--reader', help='Full game revision used to build the classpath')
    parser.add_argument('--restart-host', action='store_true',
                        help='Save and restart the host after the first hit instead of replacing one client')
    args = parser.parse_args()
    if args.reader is None:
        args.reader = ('9cb2517c1b424bc964392a7ededb8d6a74060b38' if args.restart_host
                       else '673ba25e20d8dbf56ece8e60c012e9ed213def1f')
    if not __debug__ or not re.fullmatch('[0-9a-f]{40}', args.reader):
        parser.error('Run with assertions enabled and the full reader revision')
    os.umask(0o077)
    output = args.out.resolve()
    output.mkdir(mode=0o700)
    (output/'home').mkdir()
    os.environ['JAVA_TOOL_OPTIONS'] = ('-Duser.home='+str(output/'home')+
                                       ' -Duser.timezone=Etc/UTC -XX:ActiveProcessorCount=2')
    reproduce(args.run.resolve(), args.classpath, output, args.reader, args.restart_host)
