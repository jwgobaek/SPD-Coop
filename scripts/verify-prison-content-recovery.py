#!/usr/bin/env python3
"""Check persisted receipts and continued play across a real host exit for both roles."""
import argparse
import json
import os
from pathlib import Path
import runpy
from tempfile import TemporaryDirectory


def persisted_action(base, generation):
    # Select public command arguments and their receipt. The enclosing save holds seat credentials.
    seat, action_id, command = (base / 'boss-command').read_text().strip().split(' ', 2)
    _, _, request_seat, actor, request_id, version, turn, verb, cell, handles = command.split()
    assert (seat, action_id) == (request_seat, request_id)
    sync = generation(base)['state']['sync']
    ledger = sync['seat' + seat]
    record, = (ledger['r' + str(i)] for i in range(int(ledger['count']))
               if str(ledger['r' + str(i)]['id']) == action_id)
    assert record['body'] == ' '.join((version, turn, verb, cell, handles))
    result = record['result'].split()
    assert result[:6] == ['RESULT', action_id, seat, actor, turn, version] and result[-1] == 'APPLIED'
    room, = (base / 'coop-saves-v1').iterdir()
    head = int.from_bytes((room / 'HEAD').read_bytes()[:8], 'big')
    return {'head': head, 'version': sync['version'], 'body': record['body'], 'receipt': record['result']}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('classpath', help='Complete, freshly compiled core test runtime classpath')
    parser.add_argument('--horn-foresight', action='store_true', help='Exercise both roles of the SYNC51 actions.')
    parser.add_argument('--extra-swords', action='store_true', help='Exercise the three additional native Cleave weapons.')
    parser.add_argument('--fuse', action='store_true', help='Armed heap items, chain, pickup and dormant floor recovery.')
    parser.add_argument('--darts', action='store_true')
    parser.add_argument('--glyph', choices=('BRIMSTONE','FLOW','OBFUSCATION','ANTIMAGIC','CAMOUFLAGE','VISCOSITY','THORNS','ENTANGLEMENT','POTENTIAL','AFFECTION','STONE','VAMPIRIC','VENOMOUS','PROJECTING','KINETIC','VORPAL','LUCKY','ELDRITCH'))
    parser.add_argument('--market', action='store_true')
    parser.add_argument('--rally', action='store_true')
    parser.add_argument('--rations', action='store_true')
    parser.add_argument('--shared-keys', action='store_true')
    parser.add_argument('--recycle', action='store_true')
    parser.add_argument('--key', action='store_true', help='Key, upper missiles and alchemy transactions.')
    parser.add_argument('--armband', action='store_true', help='Enemy theft and two native Duelist weapon families.')
    parser.add_argument('--passage', action='store_true', help='Trial Passage proposals, votes and failed readings.')
    parser.add_argument('--transmutation', action='store_true', help='Recover both physical transmutation stages on both seats.')
    parser.add_argument('--reading', action='store_true', help='Native scrolls and isolated book choices on each seat.')
    parser.add_argument('--spellbook', action='store_true', help='Exercise a book page and hourglass stasis with both owners.')
    parser.add_argument('--rose', action='store_true', help='Exercise rose summon, direct, and outfit on both seats.')
    parser.add_argument('--prison-equipment', action='store_true',
                        help='Exercise chains, targeted sandals, Dirk, Sickle and the stamina drink on both seats.')
    parser.add_argument('--spirit-ring', choices=('ARCANA', 'ELEMENTS', 'FORCE', 'SHARPSHOOTING', 'WEALTH'),
                        help='Select a personal ring memory and cast its Spirit Form after removing the ring.')
    parser.add_argument('--evidence-dir', type=Path, help='Write verified per-action HEAD and receipt records to a new directory.')
    parser.add_argument('--more-darts', action='store_true')
    parser.add_argument('--stances', action='store_true')
    parser.add_argument('--upper', action='store_true')
    parser.add_argument('--list-cases', action='store_true', help='Print the selected features without starting a game.')
    args = parser.parse_args()
    if args.evidence_dir and not args.list_cases:
        args.evidence_dir.mkdir(parents=True, exist_ok=False)
    root = Path(__file__).resolve().parents[1]
    migration = runpy.run_path(str(root / 'scripts/verify-alpha-migration.py'))
    features = ('sandalsfeed', 'sandalsroot', 'hornstore', 'scry', 'shielddrink', 'trinitymindwardhistory', 'trinitymindwardcast',
                'trinitymindgrowhistory', 'trinitymindgrowcast') if args.horn_foresight else (
                'prick', 'hornsnack', 'swordcleave', 'trinitymindearthhistory', 'trinitymindearthcast')
    if args.extra_swords:
        features = ('swordcleaveregular', 'swordcleavelong', 'swordcleavegreat')
    if args.spellbook:
        features = ('bookadd','hourstasis','physicalrage','physicaldread','prisonitemdagger','prisonitemassassin','prisonitemscythe')
    if args.reading:
        features = tuple('reading'+name for name in ('begin','target','cancel','spirit','mirror','anti',
                                                    'energy','foresight','divination','bookdraw','bookplain','bookalt',
                                                    'challenge','prism','retribution','blast','tele','siren','sirenhit','song','songhit'))
    if args.upper:
        features = ('readingmorphupperthree','readingmorphupperfour','readingmorphupperfive')
    if args.stances:
        features = ('prisonitemstancedance','prisonitemstanceguard')
    if args.more_darts:
        features = tuple('prisonitemdart'+name for name in ('rot','heal','haste','clean','holy'))
    if args.fuse:
        features = tuple('prisonitemfuse'+name for name in ('ignite','wait','pickup','blast','away','return'))
    if args.darts:
        features = tuple('prisonitemdart'+name for name in ('craftcold','cold','stun','shock','blind','poison'))
    if args.key:
        features = tuple('prisonitem'+name for name in ('insert','shotstar','shotback','shotcube',
                                                       'makebomb','kitbomb','kitbombfull','fusion','fusioncast'))
    if args.armband:
        features = ('prisonitemsteal', 'prisonitemblowcudgel', 'prisonitemblowaxe', 'prisonitemblowmace', 'prisonitemblowbattle', 'prisonitemblowhammer', 'prisonitemreachspear', 'prisonitemreachglaive', 'prisonitemstealfull', 'readingmorphtwo')
    if args.passage:
        features = ('readingpassoffer', 'readingpassaccept', 'readingpassdecline', 'readingblocked')
    if args.transmutation:
        features = ('readingmorphstart', 'readingmorphapply')
    if args.rose:
        features = ('rosesummon', 'rosedirect', 'roseoutfit')
    if args.prison_equipment:
        features = ('prisonitemchain', 'prisonitemblind', 'prisonitemdirk', 'prisonitemsickle', 'prisonitemstamina')
    if args.spirit_ring:
        features = ('trinityspirithistory', 'trinityspirit')
        options = os.environ.get('JAVA_TOOL_OPTIONS', '')
        os.environ['JAVA_TOOL_OPTIONS'] = f'{options} -Dspd.selector.history=true -Dspd.selector.spirit={args.spirit_ring}'.strip()
    if args.recycle:
        features = ('readingmorpharttarget','readingmorphspenttarget','prisonitemrecycle',
                    'prisonitemrecyclekit','prisonitemrecyclecast',
                    'prisonitemcombogloves','prisonitemcombosai','prisonitemcombogauntlet',
                    'prisonitemgrab','prisonitemgrabkit','prisonitemgrabcast','prisonitemgrabpins')
    if args.market:
        features = ('prisonitememberbindfire', 'prisonitememberbindice', 'prisonitememberbindshock', 'prisonitememberbindchaos', 'prisonitemstancewhip','prisonitemstanceflail')
    if args.rally:
        features = ('prisonitemmint', 'prisonitemmintkit', 'prisonitemmintone', 'prisonitemmintall', 'prisonitemmintenergy', 'prisonitemmintbatch', 'prisonitemember', 'prisonitememberkit', 'prisonitemembercall', 'prisonitememberrecall', 'prisonitemkatana')
    if args.rations:
        features = ('prisonitemcurse','prisonitemcursekit','prisonitemcursecast','prisonitemrunic','prisonitemlocklinkgold','prisonitemlocklinkcrystal')
    if args.shared_keys:
        features = ('prisonitemlockpickgold','prisonitemlockpickcrystal','prisonitemlockgold','prisonitemlockcrystal',
                    'prisonitemlockdoor','prisonitemphase','prisonitemphasekit','prisonitemphasecast','prisonitemfuryaxe')
    if args.glyph:
        features = ('trinitybodyhistory','trinity')
        options = os.environ.get('JAVA_TOOL_OPTIONS', '')
        os.environ['JAVA_TOOL_OPTIONS'] = f'{options} -Dspd.selector.glyph={args.glyph}'.strip()
    if args.list_cases:
        print(*features, sep='\n')
        return
    for feature in features:
        for seat in range(2):
            stage = f'{feature}{seat}'
            with TemporaryDirectory(prefix='spd-qa-restart-') as tmp:
                evidence = {}
                for phase, exit_code in (('setup', 0), ('commit', 78), ('read', 0)):
                    migration['run'](root, args.classpath, Path(tmp), f'tengu-{phase}-growth-{stage}', expected_exit=exit_code)
                    if args.evidence_dir and phase != 'setup':
                        evidence[phase] = persisted_action(Path(tmp), migration['generation'])
                if args.evidence_dir:
                    published, resumed = evidence['commit'], evidence['read']
                    assert published['receipt'] == resumed['receipt']
                    assert resumed['head'] > published['head'] and resumed['version'] > published['version']
                    (args.evidence_dir / (stage + '.json')).write_text(json.dumps(evidence, indent=2) + '\n')
            print(f'VERIFIED {stage} published HEAD, lost reply, both seats, same receipt, next WAIT', flush=True)


if __name__ == '__main__':
    main()
