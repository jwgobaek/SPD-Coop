#!/usr/bin/env python3
"""Export one frozen game matrix. With --review-root, check every primary proof including the issuer."""
import argparse
import csv
import hashlib
import runpy
import subprocess
from collections import Counter
from pathlib import Path

HERE = Path(__file__).resolve().parent
LEGACY_GAME = 'ebc177b2475bf8d66df9802a7a7cc0e65cef4066'
GAME64 = '14370111721ef35d8ba965fdc345fb80d0587cd9'
TOOLS64 = 'bcdaa218701113279c21ea262058aeefd349659b'
LEGACY_TOOLS = '0934301c6d784958e5975e71851ebb57adcc8329'
COLUMNS = ('test,suite,form,seat,language,feature,game,coverage,staged_role,expected_request_seat,'
           'expected_files,expected_relative_paths,review_status,actual_request_seat,notes,since,'
           'expected_verb,expected_log,verification_ref').split(',')


def export(args):
    checkout = args.legacy_root or args.sync64_root or args.sync65_root or args.sync66_root or args.sync67_root or args.sync68_root or args.sync69_root
    here = (checkout.resolve() / 'scripts') if checkout else HERE
    audit = runpy.run_path(str(here / 'audit-content-evidence.py'))
    game = LEGACY_GAME if args.legacy_root else GAME64 if args.sync64_root else args.game
    if args.sync65_root:
        game = '7c2087f36eddc6f9beac883fd433bb1bd60d2dc5'
    if args.sync66_root:
        game = '06ec61be409ba128c29eb1be55c43709720677a4'
    if args.sync67_root:
        game = '57dcac53b1712bbdde49f0ba8b4d28c79c902c34'
    if args.sync68_root:
        game = '7c0b6a775d43b4a324a056f5cebb2ab14e7c6d38'
    if args.sync69_root:
        game = '4cb1bf46a8b55103de5bfbbe18d5116ef47fc14d'
    revision, ui_count, tcp_count = audit['VERSIONS'][game]
    git = ['git', '-C', str(here), 'rev-parse']
    current = subprocess.check_output(git + ['HEAD'], text=True).strip()
    ref = LEGACY_TOOLS if args.legacy_root else TOOLS64 if args.sync64_root else current
    if args.sync65_root:
        ref = 'c1caf240666e86973f9a3f0e8f6d740161a35ee8'
    if args.sync66_root:
        ref = 'f901534dcd9acc09e0a0a23c94122b8ba3166e32'
    if args.sync67_root:
        ref = '021afcd575a7e28535c1f2182e84819c6e692f52'
    if args.sync68_root:
        ref = '04d4f9e44e736c329e36ff6e643fc53b0ae77979'
    if args.sync69_root:
        ref = '4c8207dea1e93eb75d1416bd7a280703221a0792'
    if checkout and current != ref:
        raise ValueError('Use a detached worktree at ' + ref)
    with (here / 'content-cases.tsv').open(encoding='utf-8') as f:
        rows = list(csv.DictReader(f, delimiter='\t'))
    paths_seen, identities = set(), set()
    table = []
    for mode in ('desktop', 'tcp'):
        ui = mode == 'desktop'
        cases = list(audit['cases'](ui, game))
        assert len(cases) == (ui_count if ui else tcp_count)
        source = {(r['suite'], r['form'], r['feature']): r for r in rows
                  if r['mode'] == mode and int(r['since']) <= revision}
        for test, suite, form, seat, lang, feature, build in cases:
            identity = (test, suite, form, seat, lang, feature, build)
            if identity in identities:
                raise ValueError(identity)
            identities.add(identity)
            row = source[suite, form, feature]
            since = int(row['since'])
            role = ('host', 'guest')[seat]
            actual = ''
            if ui:
                prefix = f"{role}-{form or 'release'}/{lang}/{feature}"
                if suite == 'field':
                    prefix = f'field/desktop/{feature}/{role}/{lang}'
                stages = audit['stages'](feature, form) + (['guest-restored-next-action'] if seat else [])
                paths = [prefix + '/' + stage + '.png' for stage in stages]
                issuer = verb = ''
                log = prefix + ('/verified.txt' if suite == 'field' else '.log or .txt')
            else:
                paths = [f'cloud/{form or suite}/{feature}{seat}.json']
                issuer = 'either' if feature == 'prisonitemfuseblast' else (
                    1-seat if feature in ('readingpassaccept', 'readingpassdecline') else seat)
                verb = row['verb']
                log = f'checks/{form or suite}.log'
                if suite == 'field':
                    paths = [f'field/tcp/{feature}-{seat}.json']
                    log = 'checks/field-tcp-4.log'
            if paths_seen.intersection(paths) or len(set(paths)) != len(paths):
                raise ValueError(paths)
            paths_seen.update(paths)
            status = 'UNVERIFIED'
            if args.review_root:
                root = args.review_root
                if ui:
                    audit['verify_ui'](root, form, seat, lang, feature)
                else:
                    _, actual = audit['verify_tcp'](root, form or suite, seat, feature, verb)
                    assert issuer in ('either', actual)
                assert all((root / path).is_file() for path in paths)
                status = 'PASS'
            coverage = f'SYNC{revision}-new' if since == revision else f'SYNC{revision-1}'
            if suite == 'field':
                coverage = 'SYNC65-extra'
            table.append([*identity, coverage, role, issuer, len(paths), '|'.join(paths), status,
                          actual, '', 'SYNC' + str(since), verb, log, ref])
    with args.out.open('x', encoding='utf-8-sig', newline='') as f:
        writer = csv.writer(f)
        writer.writerow(COLUMNS)
        writer.writerows(table)
    data = args.out.read_bytes()
    digest = hashlib.sha256(data).hexdigest()
    print('cases', len(identities), 'paths', len(paths_seen), 'bytes', len(data), 'sha256', digest)
    print(Counter((r[0], r[7]) for r in table), Counter(r[13] for r in table if r[0] == 'TCP'))
    if args.legacy_root and not args.review_root:
        assert len(data) == 169145 and digest == '7204d3129ba9eab625d6c7658331e5bedfe02780faf8b77c8f8b55a271cbe44d'


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('out', type=Path)
    group = parser.add_mutually_exclusive_group(required=True)
    group.add_argument('--legacy-root', type=Path, help='Pinned SYNC63 verification checkout')
    group.add_argument('--sync64-root', type=Path, help='Pinned SYNC64 verification checkout')
    group.add_argument('--sync65-root', type=Path, help='Pinned SYNC65 verification checkout')
    group.add_argument('--sync66-root', type=Path, help='Pinned SYNC66 verification checkout')
    group.add_argument('--sync67-root', type=Path, help='Pinned SYNC67 verification checkout')
    group.add_argument('--sync69-root', type=Path, help='Pinned SYNC69 verification checkout')
    group.add_argument('--sync68-root', type=Path, help='Pinned SYNC68 verification checkout')
    group.add_argument('--game', help='Registered full game commit SHA')
    parser.add_argument('--review-root', type=Path, help='Run the evidence checks on the supplied private root')
    if not __debug__:
        parser.error('Assertions must be enabled')
    export(parser.parse_args())
