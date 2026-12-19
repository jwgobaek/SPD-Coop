#!/usr/bin/env python3
"""Exercise a guest's rose on a real Cloud Desktop, using disposable loopback rooms."""
import argparse
import os
from pathlib import Path
import runpy
import subprocess
from tempfile import TemporaryDirectory


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('core_classpath', help='Fresh core test runtime classpath')
    parser.add_argument('desktop_classpath', help='Desktop smoke driver, Desktop release jar and QA profile exporter')
    parser.add_argument('output', type=Path, help='New evidence directory for screenshots and process logs')
    parser.add_argument('--glyph', choices=('BRIMSTONE','FLOW','OBFUSCATION','ANTIMAGIC','CAMOUFLAGE','VISCOSITY','THORNS','ENTANGLEMENT','POTENTIAL','AFFECTION','STONE','VAMPIRIC','VENOMOUS','PROJECTING','KINETIC','VORPAL','LUCKY','ELDRITCH'))
    parser.add_argument('--memory', choices=('FORCE','SHARPSHOOTING','WEALTH'), help='Personal ring history without the item.')
    parser.add_argument('--armband', action='store_true', help='Enemy theft and native weapon abilities.')
    parser.add_argument('--reading', action='store_true', help='Exercise the equipment selector and the isolated book draw.')
    parser.add_argument('--spellbook', action='store_true', help='Exercise the index, cancel, selection and restored book.')
    parser.add_argument('--spellbook-effects', action='store_true', help='Exercise the two physical scrolls, hourglass and three weapon abilities.')
    parser.add_argument('--features', nargs='+', help='Run only the named features of the selected suite.')
    parser.add_argument('--list-cases', action='store_true', help='Print the selected features without starting a game.')
    parser.add_argument("--languages", nargs="+", choices=("ko", "en"), default=("en", "ko"), help="Run a subset when retrying a failed desktop language.")
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    output = args.output.resolve()
    assets = root / 'core/src/main/assets'
    java = Path(os.environ['JAVA_HOME']) / 'bin/java'
    run_host = runpy.run_path(str(root / 'scripts/verify-alpha-migration.py'))['run']
    features = ('bookadd',) if args.spellbook else ('rosesummon', 'rosedirect', 'roseoutfit')
    if args.spellbook_effects:
        features = ('hourstasis','physicalrage','physicaldread','prisonitemdagger','prisonitemassassin','prisonitemscythe')
    if args.armband:
        features = ('prisonitemsteal', 'prisonitemblowcudgel', 'prisonitemblowaxe', 'prisonitemblowmace', 'prisonitemblowbattle', 'prisonitemblowhammer', 'prisonitemreachspear', 'prisonitemreachglaive', 'readingmorphtier',
                    'prisonitemstancedance', 'prisonitemstanceguard', 'prisonitemdartrot', 'prisonitemdartheal', 'prisonitemdarthaste', 'prisonitemdartclean', 'prisonitemdartholy',
                    'prisonitemdartcraftcold', 'prisonitemdartcold', 'prisonitemdartstun', 'prisonitemdartshock',
                    'prisoniteminsert','prisonitemshotstar','prisonitemshotback','prisonitemshotcube',
                    'prisonitemmakebomb','prisonitemkitbomb','prisonitemfusion','prisonitemfusioncast')
    if args.reading:
        features = ('readingbegin', 'readingbookdraw', 'readingmirror', 'readingsiren',
                    'readingmorphstart', 'readingpassoffer', 'readingblocked')
    if args.glyph:
        features = ('trinitybodyhistory',)
        os.environ['JAVA_TOOL_OPTIONS'] = (os.environ.get('JAVA_TOOL_OPTIONS','') +
            f' -Dspd.selector.history=true -Dspd.selector.glyph={args.glyph}').strip()
    if args.memory:
        os.environ['JAVA_TOOL_OPTIONS'] = (os.environ.get('JAVA_TOOL_OPTIONS','') +
            f' -Dspd.selector.history=true -Dspd.selector.spirit={args.memory}').strip()
        features = ('trinityspirithistory',)
    if args.armband:
        features += ('readingmorphart','readingmorphspent','prisonitemrecycle','prisonitemrecyclekit','prisonitemrecyclecast',
                    'prisonitemcombogloves','prisonitemcombosai','prisonitemcombogauntlet',
                    'prisonitemgrab','prisonitemgrabkit','prisonitemgrabcast','prisonitemgrabpins')
        features += ('prisonitemlockpickgold','prisonitemlockpickcrystal','prisonitemlockgold','prisonitemlockcrystal',
                    'prisonitemlockdoor','prisonitemphase','prisonitemphasekit','prisonitemphasecast','prisonitemfuryaxe')
        features += ('prisonitemcurse','prisonitemcursekit','prisonitemcursecast','prisonitemrunic','prisonitemlocklinkgold','prisonitemlocklinkcrystal')
        features += ('prisonitememberbindfire', 'prisonitememberbindice', 'prisonitememberbindshock', 'prisonitememberbindchaos', 'prisonitemstancewhip','prisonitemstanceflail')
        features += ('prisonitemmint', 'prisonitemmintkit', 'prisonitemmintone', 'prisonitemmintall', 'prisonitemmintenergy', 'prisonitemmintbatch', 'prisonitemember', 'prisonitememberkit', 'prisonitemembercall', 'prisonitememberrecall', 'prisonitemkatana')
    if args.features:
        if not set(args.features).issubset(features) or len(args.features)!=len(set(args.features)):
            parser.error('Expected unique feature names from the selected suite')
        features = args.features
    if args.list_cases:
        print(*features, sep='\n')
        return
    output.mkdir(parents=True, exist_ok=False)
    for language in args.languages:
        for feature in features:
            screenshots = output / language / feature
            screenshots.mkdir(parents=True)
            with TemporaryDirectory(prefix='spd-rose-guest-') as folder:
                temp = Path(folder)
                trial = temp / 'trial'
                trial.mkdir()
                run_host(root, args.core_classpath, trial, f'tengu-setup-growth-{feature}1')
                profile = temp / 'profile'
                env = dict(os.environ, XDG_DATA_HOME=str(temp / 'data'), XDG_CACHE_HOME=str(temp / 'cache'))
                vm = [str(java), '-Xmx512m', f'-Duser.home={temp}', f'-Duser.language={language}',
                      '-cp', args.desktop_classpath]
                with screenshots.with_suffix('.log').open('w') as log:
                    for command in (
                        ['com.shatteredpixel.shatteredpixeldungeon.AndroidStagedGrowth', '--export-prepared',
                         str(trial), str(profile)],
                        [f'-Dspd.selector.guestProfile={profile}',
                         'com.shatteredpixel.shatteredpixeldungeon.desktop.CoopRenderSmoke',
                         str(screenshots), 'selector-body' if args.glyph else 'selector-spirit' if args.memory else f'{feature}-input'],
                    ):
                        subprocess.run(vm + command, cwd=assets, env=env, stdout=log,
                                       stderr=subprocess.STDOUT, check=True, timeout=155)
                print(f'PASS guest {language} {feature}', flush=True)


if __name__ == '__main__':
    main()
