#!/usr/bin/env python3
"""Check persisted receipts and continued play across a real host exit for both roles."""
import argparse
import os
from pathlib import Path
import runpy
from tempfile import TemporaryDirectory


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('classpath', help='Complete, freshly compiled core test runtime classpath')
    parser.add_argument('--horn-foresight', action='store_true', help='Exercise both roles of the SYNC51 actions.')
    parser.add_argument('--extra-swords', action='store_true', help='Exercise the three additional native Cleave weapons.')
    parser.add_argument('--spellbook', action='store_true', help='Exercise a book page and hourglass stasis with both owners.')
    parser.add_argument('--rose', action='store_true', help='Exercise rose summon, direct, and outfit on both seats.')
    parser.add_argument('--prison-equipment', action='store_true',
                        help='Exercise chains, targeted sandals, Dirk, Sickle and the stamina drink on both seats.')
    parser.add_argument('--spirit-ring', choices=('ARCANA', 'ELEMENTS'),
                        help='Select a personal ring memory and cast its Spirit Form after removing the ring.')
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    launch = runpy.run_path(str(root / 'scripts/verify-alpha-migration.py'))['run']
    features = ('sandalsfeed', 'sandalsroot', 'hornstore', 'scry', 'shielddrink', 'trinitymindwardhistory', 'trinitymindwardcast',
                'trinitymindgrowhistory', 'trinitymindgrowcast') if args.horn_foresight else (
                'prick', 'hornsnack', 'swordcleave', 'trinitymindearthhistory', 'trinitymindearthcast')
    if args.extra_swords:
        features = ('swordcleaveregular', 'swordcleavelong', 'swordcleavegreat')
    if args.spellbook:
        features = ('bookadd','hourstasis','physicalrage','physicaldread','prisonitemdagger','prisonitemassassin','prisonitemscythe')
    if args.rose:
        features = ('rosesummon', 'rosedirect', 'roseoutfit')
    if args.prison_equipment:
        features = ('prisonitemchain', 'prisonitemblind', 'prisonitemdirk', 'prisonitemsickle', 'prisonitemstamina')
    if args.spirit_ring:
        features = ('trinityspirithistory', 'trinityspirit')
        options = os.environ.get('JAVA_TOOL_OPTIONS', '')
        os.environ['JAVA_TOOL_OPTIONS'] = f'{options} -Dspd.selector.history=true -Dspd.selector.spirit={args.spirit_ring}'.strip()
    for feature in features:
        for seat in range(2):
            stage = f'{feature}{seat}'
            with TemporaryDirectory(prefix='spd-qa-restart-') as tmp:
                for phase, exit_code in (('setup', 0), ('commit', 78), ('read', 0)):
                    launch(root, args.classpath, Path(tmp), f'tengu-{phase}-growth-{stage}', expected_exit=exit_code)
            print(f'VERIFIED {stage} published HEAD, lost reply, both seats, same receipt, next WAIT', flush=True)


if __name__ == '__main__':
    main()
