#!/usr/bin/env python3
"""Run owner, equipped ghost, travel and sandal checks in isolated JVMs."""
import argparse
import os
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('classpath', help='Absolute core test runtime classpath for the game under test')
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    names = ('RoseOwnerComparison', 'RoseLifecycle', 'RoseStasisTravel', 'RestrictedSandalEffects')
    with TemporaryDirectory(prefix='spd-rose-verification-') as folder:
        scratch = Path(folder)
        classes = scratch / 'classes'
        classes.mkdir()
        home = scratch / 'home'
        home.mkdir()
        subprocess.run(['javac', '-encoding', 'UTF-8', '-cp', args.classpath, '-d', str(classes),
                        *(str(root / 'scripts' / 'verification' / (name + '.java')) for name in names)],
                       check=True)
        command = ['java', '-Xmx384m', '-Duser.home=' + str(home), '-cp',
                   str(classes) + os.pathsep + args.classpath]
        assets = root / 'core' / 'src' / 'main' / 'assets'
        package = 'com.shatteredpixel.shatteredpixeldungeon.'
        for name, flags in (('RoseOwnerComparison', ['--require-owners']), ('RestrictedSandalEffects', [])):
            subprocess.run([*command, package + name, *flags], cwd=assets, check=True)
        for name, events in (('RoseLifecycle', ('travel', 'revive', 'dead', 'ghostdeath', 'unequip',
                                                'return', 'armor', 'petal')),
                             ('RoseStasisTravel', ('stairs', 'mine'))):
            for event in events:
                for seat in range(2):
                    save = scratch / f'{event}-{seat}.bundle'
                    for mode in ('write', 'read'):
                        subprocess.run([*command, package + name, mode, str(save), str(seat), event],
                                       cwd=assets, check=True)


if __name__ == '__main__':
    main()
