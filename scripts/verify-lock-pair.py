#!/usr/bin/env python3
"""Two Cloud desktop clients, one live TCP room and a guest reconnect between pickup and opening."""
import argparse
import os
from pathlib import Path
import re
import runpy
import socket
import subprocess
from contextlib import ExitStack
from tempfile import TemporaryDirectory

root = Path(__file__).resolve().parents[1]
setup = runpy.run_path(str(root / 'scripts/verify-alpha-migration.py'))['run']
assets = root / 'core/src/main/assets'
game = 'com.shatteredpixel.shatteredpixeldungeon.'
java = str(Path(os.environ['JAVA_HOME']) / 'bin/java')


def run(args, language, kind, picker):
    output = args.output.resolve() / f'{language}-{kind}-{picker}'
    output.mkdir(parents=True)
    with TemporaryDirectory() as folder, ExitStack() as logs:
        base = Path(folder)
        trial, profile = base/'trial', base/'profile'
        trial.mkdir()
        setup(root, args.core, trial, f'tengu-setup-growth-prisonitemlockpick{kind}{picker}')
        vm = [java, '-Xmx512m', '-cp', args.desktop]
        subprocess.run(vm + [f'-Duser.home={base}', game+'AndroidStagedGrowth', '--export-prepared',
                              str(trial), str(profile)], check=True, cwd=assets)
        with socket.socket() as sock:
            sock.bind(('127.0.0.1', 0))
            port = sock.getsockname()[1]
        clients = []
        try:
            for seat in range(2):
                home = base / f'gui{seat}'
                home.mkdir()
                feature = 'prisonitemlock' + ('pick' if seat == picker else '') + kind
                path = output / str(seat)
                path.mkdir()
                stream = logs.enter_context((output/f'{seat}.log').open('x'))
                options = [f'-Duser.home={home}', f'-Duser.language={language}', f'-Dspd.pair.port={port}',
                           f'-Dspd.selector.guestProfile={profile}', f'-Dspd.pair.seat={seat}']
                env = dict(os.environ, XDG_DATA_HOME=str(home/'data'), XDG_CACHE_HOME=str(home/'cache'))
                clients.append(subprocess.Popen(['xvfb-run','-a','-s','-screen 0 1280x900x24'] + vm + options +
                                [game+'desktop.CoopRenderSmoke', str(path), feature+'-input'], env=env,
                                cwd=assets, stdout=stream, stderr=subprocess.STDOUT))
            statuses = [p.wait(timeout=155) for p in clients]
            if statuses != [0,0]:
                raise RuntimeError((output.name,statuses))
        finally:
            for p in clients:
                if p.poll() is None:
                    p.terminate()
                    p.wait()
        traces = []
        for seat in range(2):
            text = (output/f'{seat}.log').read_text()
            tag = 'PICK_UP' if seat == picker else 'OPEN'
            m = re.search(rf'PAIR seat={seat} action={tag} lock=(\w+) cell=(\d+) initial=(\d+) credited=(\d+) spent=(\d+)', text)
            if not m:
                raise RuntimeError('Missing seat evidence')
            traces.append(m.groups())
        if traces[0] != traces[1]:
            raise RuntimeError(traces)
        print('PASS', output.name, *traces[0], flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('core')
    parser.add_argument('desktop')
    parser.add_argument('output',type=Path)
    args = parser.parse_args()
    for lang in ('en','ko'):
        for key in ('gold','crystal'):
            for player in (0,1):
                run(args,lang,key,player)
