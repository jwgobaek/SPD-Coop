#!/usr/bin/env python3
"""Match each recovery proof and each Desktop input to its runner configuration."""
import argparse
import csv
import hashlib
import json
import re
import runpy
import struct
import subprocess
import sys
import zlib
from collections import Counter
from pathlib import Path

HERE = Path(__file__).resolve().parent
FIELD = runpy.run_path(str(HERE / 'check-watch-extras.py'))
INSIGHT = runpy.run_path(str(HERE / 'prepare-insight-ui.py'))
RINGS = ('FORCE', 'SHARPSHOOTING', 'WEALTH')
GLYPHS = ('FLOW', 'BRIMSTONE', 'OBFUSCATION', 'ANTIMAGIC', 'CAMOUFLAGE', 'VISCOSITY', 'ENTANGLEMENT', 'THORNS', 'POTENTIAL', 'AFFECTION', 'STONE', 'VAMPIRIC', 'PROJECTING', 'VENOMOUS', 'KINETIC', 'VORPAL','LUCKY','ELDRITCH')
TCP = ('key', 'fuse', 'more-darts', 'stances', 'upper', 'armband', 'darts',
       'passage', 'transmutation', 'reading', 'recycle', 'shared-keys', 'rations', 'rally', 'market')
COLUMNS = ('test', 'suite', 'form', 'seat', 'language', 'feature', 'game')


def features(ui, flag, *names):
    driver = ['verify-rose-guest-ui.py', '-', '-', '-'] if ui else ['verify-prison-content-recovery.py', '-']
    return subprocess.check_output([sys.executable, str(HERE / driver[0]), *driver[1:],
                                    '--list-cases', '--' + flag, *names], text=True).splitlines()


# Freeze feature sets by game tree. Never apply the newest runner to an earlier result.
VERSIONS = {
    '619ac46e715e84653ee7f0c18bec820b119be2df': (70, 556, 428),
    '071e6e02d679fa95b0315829678854cdcdab7183': (71, 612, 466),
    '4cb1bf46a8b55103de5bfbbe18d5116ef47fc14d': (69, 500, 390),
    '7c0b6a775d43b4a324a056f5cebb2ab14e7c6d38': (68, 444, 352),
    '57dcac53b1712bbdde49f0ba8b4d28c79c902c34': (67, 408, 326),
    '06ec61be409ba128c29eb1be55c43709720677a4': (66, 372, 300),
    '7c2087f36eddc6f9beac883fd433bb1bd60d2dc5': (65, 344, 280),
    'bf39b5a6f23ede773daddee487f07b4515fee046': (60, 180, 180),
    'dcf0111dc55ca073ab5bcd35cc9a2a07377f56f2': (61, 224, 206),
    'b0a89abd07ce76f239cc1b490775cf32a3bb3430': (62, 256, 226),
    'ebc177b2475bf8d66df9802a7a7cc0e65cef4066': (63, 308, 256),
    'fc62901e70c9f91c9c93e222afebf5965c9487c9': (64, 332, 270),
    '1075a44466e5dae76d7d7323cfc370989f28dabe': (64, 332, 270),
    '14370111721ef35d8ba965fdc345fb80d0587cd9': (64, 332, 270),
}


def specification(mode, revision):
    with (HERE / 'content-cases.tsv').open() as stream:
        rows = {}
        for item in csv.DictReader(stream, delimiter='\t'):
            if int(item['since']) <= revision and item['mode'] == mode:
                key = item['suite'], item['form'], item['feature']
                if key in rows:
                    raise ValueError(f'Duplicate matrix feature {key}')
                rows[key] = item['verb']
        return rows


def cases(ui, commit):
    revision = VERSIONS[commit][0]
    frozen = specification('desktop' if ui else 'tcp', revision)
    if revision >= 63:
        # Retain the v63 comparison on this checkout without counting later additions.
        later = set(specification('desktop' if ui else 'tcp', max(v[0] for v in VERSIONS.values()))) - set(frozen)
        discovered = []
        for suite in (('armband',) if ui else TCP) + RINGS + GLYPHS:
            form = suite if suite in RINGS + GLYPHS else ''
            flag = ('memory' if ui else 'spirit-ring') if suite in RINGS else 'glyph' if form else suite
            for feature in features(ui, flag, *([form] if form else [])):
                if (flag, form, feature) not in later:
                    discovered.append((flag, form, feature))
        if revision >= 66:
            for name, verb in FIELD['SCENARIOS'].items():
                key = ('field', '', name)
                discovered.append(key)
                if not ui and frozen.get(key) != verb:
                    raise ValueError('Field spell request drift: ' + name)
        if revision >= 67:
            for name, verb in INSIGHT['scenarios'](ui):
                key = ('insight', '', name)
                if key in later:
                    continue
                discovered.append(key)
                if not ui and frozen.get(key) != verb:
                    raise ValueError('Insight request drift: ' + name)
        if Counter(discovered) != Counter(frozen.keys()):
            raise ValueError('Runner drift: ' + str(set(discovered) ^ set(frozen)))
    for flag, form, feature in frozen:
        for seat in range(2):
            for lang in (('ko', 'en') if ui else ('',)):
                yield ('Desktop' if ui else 'TCP', flag, form, seat, lang, feature, commit)


def binding(root, commit, mode, proofs):
    # Only relative paths, never tickets. Supply a separately retained digest of this
    # index when checking a restored copy. The manifest alone cannot authenticate itself.
    def digest(path):
        return hashlib.sha256(path.read_bytes()).hexdigest()

    info = root / 'fixed-apk-info.txt'
    lines = info.read_text().splitlines()
    assert lines[0].split()[0] == commit
    apk_hash, apk_name = lines[2].split(maxsplit=1)
    apk = root / Path(apk_name).name
    if apk.exists():
        assert digest(apk) == apk_hash
    runners = ['verify-prison-content-recovery.py', 'verify-rose-guest-ui.py', 'content-cases.tsv']
    if VERSIONS[commit][0] >= 66:
        runners.append('check-watch-extras.py')
    if VERSIONS[commit][0] >= 67:
        runners.extend(['prepare-insight-ui.py', 'verification/InsightFixture.java'])
    return dict(game=commit, mode=mode, apk=apk_hash, runners={name: digest(HERE / name) for name in runners},
                evidence={str(path.relative_to(root)): sha for path, sha in proofs.items()})


def png(path):
    data = path.read_bytes()
    assert data[:8] == bytes.fromhex('89504e470d0a1a0a'), path
    offset = 8
    compressed = bytearray()
    while offset < len(data):
        size, kind = struct.unpack_from('>I4s', data, offset)
        end = offset + 8 + size
        assert zlib.crc32(data[offset+4:end]) == struct.unpack_from('>I', data, end)[0], path
        if kind == b'IDAT':
            compressed.extend(data[offset+8:end])
        offset = end + 4
    assert kind == b'IEND' and offset == len(data) and zlib.decompress(compressed), path
    return hashlib.sha256(data).hexdigest()


def stages(feature, form):
    if feature in INSIGHT['GEAR']:
        return ['ready', 'target', 'applied'] if feature in ('bottle', 'forge') else ['ready', 'applied']
    if feature in INSIGHT['FORMS']:
        return ['discovered-selection', 'discovered-committed', 'armor-choice', 'armor-applied']
    if feature in FIELD['SCENARIOS']:
        return ['ready', 'aim', 'applied'] if feature.startswith('alarm') else ['ready', 'applied']
    if form:
        return ['discovered-selection', 'discovered-committed'] + (
            ['armor-choice', 'armor-applied'] if form in GLYPHS else [])
    if feature.startswith('prisonitememberbind'):
        return ['cancel', 'target', 'applied']
    if feature in ('prisonitemmintone', 'prisonitemmintall', 'prisonitemmintenergy', 'prisonitemmintbatch'):
        return ['cancel', 'confirm', 'applied']
    if feature in ('prisonitemembercall', 'prisonitememberrecall') or feature.startswith('prisonitemstance'):
        return ['applied']
    if feature in ('prisonitemmint', 'prisonitemmintkit', 'prisonitemember', 'prisonitememberkit',
                   'prisonitemcurse', 'prisonitemcursekit', 'prisonitemmakebomb', 'prisonitemkitbomb', 'prisonitemfusion',
                   'prisonitemphase', 'prisonitemphasekit', 'prisonitemrecycle', 'prisonitemrecyclekit', 'prisonitemgrab', 'prisonitemgrabkit'):
        return ['preview', 'confirm', 'applied']
    if feature.startswith('readingmorph') or feature in ('prisonitemcursecast', 'prisonitemfusioncast', 'prisonitemrecyclecast'):
        return ['target', 'applied']
    return ['tip' if 'craft' in feature else 'aim', 'applied']


def verify_tcp(root, suite, seat, feature, expected_verb):
    if suite == 'insight':
        return INSIGHT['check_transaction'](root, feature, seat, expected_verb)
    if suite == 'field':
        path = root / 'field/tcp' / f'{feature}-{seat}.json'
        FIELD['check_receipt'](path, feature, expected_verb, seat)
        record = json.loads(path.read_text())
        receipt = record['receipt']
        prefix = f'PASS {feature} seat={seat} {expected_verb} {receipt} '
        lines = (root / 'checks/field-tcp-4.log').read_text().splitlines()
        assert sum(line.startswith(prefix) for line in lines) == 1, path
        return path, int(receipt.split()[2])
    name = feature + str(seat)
    path = root / 'cloud' / suite / (name + '.json')
    record = json.loads(path.read_text())
    pre, post = record['commit'], record['read']
    assert pre['body'] == post['body'] and pre['receipt'] == post['receipt'], path
    assert post['version'] > pre['version'] and post['head'] > pre['head'] > 0, path
    version, turn, verb, cell, handles = pre['body'].split()
    assert verb == expected_verb, (path, verb, expected_verb)
    tag, seq, origin, actor, tick, expected, published, result = pre['receipt'].split()
    # A case is named after the item's owner, not necessarily the actor sending the request.
    assert (tag, tick, expected, result) == ('RESULT', turn, version, 'APPLIED'), path
    if feature in ('readingpassaccept', 'readingpassdecline'):
        assert int(origin) == 1 - seat and verb == ('PASSAGE_ACCEPT' if feature.endswith('accept') else 'PASSAGE_DECLINE'), path
    elif feature == 'prisonitemfuseblast':
        # The scheduler can give the WAIT which triggers the fuse to the other hero.
        assert verb == 'WAIT' and origin in ('0', '1'), path
    else:
        assert int(origin) == seat, path
    assert int(published) == pre['version'] == int(version) + 1, path
    log = (root / 'checks' / (suite + '.log')).read_text().splitlines()
    setup = int(feature in ('readingpassaccept', 'readingpassdecline'))
    # These cases also finish a pending selection before the follow-up WAIT.
    more = int(feature in ('readingpassdecline', 'readingmorphstart', 'readingbegin',
                           'readingbookdraw', 'readingbookplain', 'readingsiren', 'readingsong'))
    for phase, acknowledged in [('commit', setup), ('read', 1 + more)]:
        assert log.count(f'mode=tengu-{phase}-growth-{name} acknowledged={acknowledged} authenticated=2') == 1, path
    assert log.count('VERIFIED ' + name + ' published HEAD, lost reply, both seats, same receipt, next WAIT') == 1, path
    return path, int(origin)


def verify_ui(root, form, seat, lang, feature):
    role = ('host', 'guest')[seat]
    directory = root / (role + '-' + (form or 'release')) / lang / feature
    if feature in FIELD['SCENARIOS']:
        directory = root / 'field/desktop' / feature / role / lang
        log = directory / 'verified.txt'
    else:
        log = directory.with_suffix('.log')
    if not log.is_file():
        log = directory.with_suffix('.txt')
    proof = log.read_text().splitlines()
    assert proof.count('PASS desktop seat UI') == 1, log
    if feature in FIELD['SCENARIOS']:
        prefix = f"PASS trial {feature} {FIELD['SCENARIOS'][feature]} "
        assert sum(line.startswith(prefix) for line in proof) == 1, log
    elif feature in INSIGHT['GEAR']:
        prefix = f"PASS insight {feature} {INSIGHT['GEAR'][feature]} "
        assert sum(line.startswith(prefix) for line in proof) == 1, log
    elif feature in INSIGHT['FORMS']:
        assert proof.count('PASS discovery picker, cancel and native charge ' + feature) == 1, log
        assert proof.count('PASS nested inventory opened and cancelled from ' + feature + ' memory') == 1, log
    elif form:
        assert any(('PASS discovery picker, cancel and native charge ' + form) in line for line in proof), log
    else:
        summary = (root / 'checks' / (role + '-desktop.log')).read_text().splitlines()
        assert summary.count(f'PASS {role} {lang} {feature}') == 1, directory
    wanted = stages(feature, form) + (['guest-restored-next-action'] if seat else [])
    return [directory / (s + '.png') for s in wanted]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('root', type=Path)
    parser.add_argument('commit')
    parser.add_argument('mode', choices=['tcp', 'desktop'])
    parser.add_argument('--list-only', action='store_true')
    lock = parser.add_mutually_exclusive_group()
    lock.add_argument('--record-index', type=Path, help='Create a new build and case hash index after a complete audit')
    lock.add_argument('--verify-index', type=Path, help='Compare every file with the original build and case hash index')
    args = parser.parse_args()
    if not __debug__ or args.commit not in VERSIONS or args.list_only and (args.record_index or args.verify_index):
        parser.error('Use a pinned game revision, assertions enabled, and a full run for index operations')
    assert re.fullmatch('[0-9a-f]{40}', args.commit)
    ui = args.mode == 'desktop'
    expected = list(cases(ui, args.commit))
    assert len(set(expected)) == len(expected) and expected
    revision, desktop_count, tcp_count = VERSIONS[args.commit]
    spec = specification(args.mode, revision)
    target = desktop_count if ui else tcp_count
    assert len(expected) == target, (len(expected), target)
    if args.list_only:
        writer = csv.writer(sys.stdout)
        writer.writerow(COLUMNS)
        writer.writerows(expected)
        return
    counts = Counter()
    issuers = Counter()
    proofs = {}
    for key in expected:
        kind, suite, form, seat, lang, feature, commit = key
        if ui:
            paths = verify_ui(args.root, form, seat, lang, feature)
        else:
            path, issuer = verify_tcp(args.root, form or suite, seat, feature, spec[suite, form, feature])
            paths = [path]
            issuers[issuer] += 1
        for path in paths:
            assert path not in proofs, path
            proofs[path] = png(path) if ui else hashlib.sha256(path.read_bytes()).hexdigest()
        counts[seat, lang] += 1
    if not ui:
        actual = set((args.root / 'cloud').glob('*/*.json'))
        if revision >= 66:
            actual.update((args.root / 'field/tcp').glob('*.json'))
        assert set(proofs) == actual
    if args.record_index or args.verify_index:
        index = binding(args.root, args.commit, args.mode, proofs)
        if args.record_index:
            with args.record_index.open('x') as stream:
                json.dump(index, stream, sort_keys=True, indent=2)
        elif json.loads(args.verify_index.read_text()) != index:
            raise ValueError('Build, runner or per-case evidence hash mismatch')
    print('PASS', args.mode, len(expected), counts, 'files', len(proofs), 'request seats', issuers)
    for p, digest in sorted(proofs.items()):
        print(digest, p.relative_to(args.root), sep='  ')


if __name__ == '__main__':
    main()
