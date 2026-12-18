#!/usr/bin/env python3
"""Bind the immutable SYNC69 archive and verified SYNC70 request prefixes."""
import argparse
import csv
from pathlib import Path
import re
import runpy
import shutil
import tempfile
import zipfile

relay = runpy.run_path(str(Path(__file__).with_name('pack-relay-resume.py')))
base = relay['base']
archive = relay['archive']
GAME = '619ac46e715e84653ee7f0c18bec820b119be2df'
PREVIOUS = '3c1b9c121accd79fbdaa7d32f4d6c2313a7fdb4511bc759d79c009dd42973400'


def pack(campaign, previous, target, extra):
    if relay['sha'](previous) != PREVIOUS:
        raise ValueError('Unexpected SYNC69 resume archive')
    archive['verify'](previous)
    with tempfile.TemporaryDirectory(dir=target.parent) as tmp:
        root = Path(tmp)/'resume'
        with zipfile.ZipFile(previous) as bundle:
            for name in bundle.namelist():
                if name != 'SHA256SUMS.txt':
                    bundle.extract(name, root)
        (root/'ember').mkdir()
        # The two ascents use independent records from the same visible junction.
        steps = {
            'duo-rise': ('learn-weapon', 'recover70/lure-adaptive'),
            'contact-front': ('duo-rise', 'reserve70/close-1'),
            'brook-eight': ('contact-front', 'escort70/open-6'),
            'ferry-eight': ('contact-front', 'follow70/veil-2'),
            'before-mob': ('brook-eight', 'brook70/rest-west'),
            'relief': ('ferry-eight', 'ferry70/screen-south'),
            'veteran-rise': ('learn-weapon', 'hunger70/learn-veteran'),
            'veteran-front': ('veteran-rise', 'hunger70/close-veteran'),
            'high-eight': ('veteran-front', 'sleet70/feint-4'),
            'mist-eight': ('veteran-front', 'sleet70/feint-9'),
            'ember-live': ('blade-gate', 'sun70/blade-A'),
        }
        leaves = ['before-mob', 'relief', 'ember-live', 'high-eight', 'mist-eight']
        if extra:
            for child, parent, trial in csv.reader(extra.open(), delimiter='\t'):
                if (not re.fullmatch(r'[A-Za-z0-9_-]+/[A-Za-z0-9_-]+', trial)
                        or not re.fullmatch(r'[A-Za-z0-9_-]+', child) or child in steps
                        or parent not in steps and not re.fullmatch(r'[A-Za-z0-9_-]+', parent)):
                    raise ValueError(child)
                steps[child] = (parent, trial)
                leaves.append(child)
        paths, profiles = {}, {}
        for child, (parent, trial) in steps.items():
            save = child+'.bundle'
            src = parent+'.bundle'
            if (root/save).exists() or not (root/src).is_file():
                raise ValueError(child)
            shutil.copyfile(campaign/save, root/save)
            ledger = 'ember/'+child+'.tsv'
            shutil.copyfile(campaign/(child+'.tsv'), root/ledger)
            relay['guide'](root/'ember', campaign/trial, child, (root/ledger).read_bytes().splitlines())
            flag = '-Dtrial.completedIntro=true' in (root/'ember'/(child+'.txt')).read_text().split()
            if parent in profiles and profiles[parent] != flag:
                raise ValueError('Changed host profile during '+child)
            profiles[child] = flag
            row = base['link'](root, src, save, ledger)
            row[0] = GAME
            paths[child] = paths.get(parent, []) + [row]
        notes = ['SYNC70 '+GAME, 'Use a separate output directory per complete replay.',
                 'The first two routes share the same prefix. Historical tables retain their original readers.']
        for end in leaves:
            name = 'ember-'+end+'.tsv'
            with (root/name).open('x', newline='') as out:
                csv.writer(out, delimiter='\t').writerows([base['FIELDS'], *paths[end]])
            flag = ' --completed-intro' if profiles[end] else ''
            notes.append('python3 scripts/replay-prison-chain.py "$RUN" "$CP" "$OUT/'+end+
                         '" --reader '+GAME+flag+' --lineage '+name)
        (root/'EMBER.txt').write_text('\n'.join(notes)+'\n')
        selection = Path(tmp)/'selection'
        selection.write_text(''.join(str(p.relative_to(root))+'\n' for p in sorted(root.rglob('*')) if p.is_file()))
        archive['create'](root, selection, target)
        archive['verify'](target)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    for field in ('campaign','previous','target'):
        parser.add_argument(field,type=Path)
    parser.add_argument('--extra',type=Path,help='TSV of child, parent and group/trial')
    pack(**vars(parser.parse_args()))
