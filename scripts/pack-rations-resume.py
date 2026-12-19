#!/usr/bin/env python3
"""Keep the checked Ember parents, actual receipts and the exact per-leg Rations guides."""
import argparse
import csv
from pathlib import Path
import re
import runpy
import shutil
import tempfile
import zipfile

HERE = Path(__file__).resolve().parent
base = runpy.run_path(str(HERE/'pack-harvest-resume.py'))
audit = runpy.run_path(str(HERE/'summarize-rations.py'))
normal, sha, archive = (base[k] for k in ('normal','sha','archive'))
GAME = audit['GAME']
PREVIOUS = '31b72aa5e73566e76232079c0926f0dda1d19c94d373f235eb27734a676eea98'


def snapshot(trial, dest, name, prefix):
    inputs = (trial/'inputs.tsv').read_bytes().splitlines()
    if inputs[:len(prefix)] != prefix:
        raise ValueError('A requested prefix was not recorded in '+str(trial))
    args = (trial/'args.log').read_text().split()
    flags = []
    for arg in args:
        if not arg.startswith('-D'):
            continue
        if re.match(r'-Dtrial\.(initialSave|saveGame|saveFloors|recordInputs|resumeGame)=',arg):
            continue
        if not re.fullmatch(r'-Dtrial\.[A-Za-z0-9]+=[A-Za-z_0-9.,-]*',arg):
            raise ValueError('Unexpected launch option')
        flags.append(arg)
    if '-Dtrial.completedIntro=true' not in flags:
        raise ValueError(name)
    refs = []
    for kind, line in zip(('Runner','Guide'), (trial.parent/'guide.txt').read_text().splitlines()):
        src = trial.parent/(kind+'.txt')
        assert line.split()[0] == sha(src)
        output = dest/(kind+'-'+sha(src)[:12]+'.txt')
        if not output.exists():
            shutil.copyfile(src,output)
        refs.append(kind+'='+output.name)
    assert len(refs)==2
    (dest/(name+'.txt')).write_text(' '.join(flags+refs+['last','1105',str(len(prefix))])+'\n')
    rows = (trial/'public.log').read_text().splitlines()
    profile = [s for s in rows if s.startswith(('PROFILE ', 'ENGINE_BUILD '))]
    assert 'PROFILE intro=false' in profile and 'ENGINE_BUILD '+GAME[:12] in profile
    receipts = [s for s in rows if s.startswith('RECEIPT ')][:len(prefix)]
    assert len(receipts)==len(prefix)
    for record, result in zip(prefix, receipts):
        seat, seq, version, turn, _, _, _, status = record.decode().split('\t')
        fields = result.split()
        assert [seq,seat,turn,version,status]==[fields[i] for i in (2,3,5,6,8)]
    (dest/(name+'-receipts.txt')).write_text('\n'.join(profile+receipts)+'\n')


def pack(qa, previous, target):
    if sha(previous)!=PREVIOUS:
        raise ValueError('Unexpected SYNC70 parent')
    archive['verify'](previous)
    cp = qa/'campaign'
    with tempfile.TemporaryDirectory(dir=target.parent) as tmp:
        root = Path(tmp)/'resume'
        # Keep only checkpoints referenced by the five Ember records, plus
        # the second boss parent. Avoid recursively copying obsolete releases.
        with zipfile.ZipFile(previous) as z:
            members = {'stride-gate.bundle', 'EMBER.txt'}
            for name in z.namelist():
                if name.startswith('ember/'):
                    members.add(name)
                if name.startswith('ember-') and name.endswith('.tsv'):
                    members.add(name)
                    for row in csv.DictReader(z.read(name).decode().splitlines(), delimiter='\t'):
                        members.update([row['parent'], row['save'], row['inputs']])
            for filename in sorted(members):
                z.extract(filename,root)
        stage = root/'rations'
        stage.mkdir()
        startup = cp/'front/rush-south/start.bundle'
        shutil.copyfile(startup,root/'start71.bundle')
        # Floors 2 and 3 are independent prefixes. Splitting the long ledger
        # at a reconnect would otherwise change its sequence and version columns.
        steps = []
        for depth in (2,3,4,5):
            group, start = ('front/rush-south','start71') if depth<5 else ('four/east-none','sewer4')
            steps.append((start,'sewer'+str(depth), group,qa/f'newroute-1/{depth}.tsv',qa/f'newroute-1/{depth}-1.bundle'))
        steps.append(('sewer5','armed-goo','lesson/press-152',cp/'armed-goo.tsv',cp/'armed-goo.bundle'))
        steps.append(('armed-goo','first-goo','finish/draw-strike-safe-16-5',cp/'first-goo.tsv',cp/'first-goo.bundle'))
        steps.append(('first-goo','sewer6','spill/north',cp/'six-north.tsv',cp/'six-north.bundle'))
        # Independent prefixes of the same market ledger. Do not split the request sequence.
        for name in ('paired', 'fed'):
            steps.append(('sewer6',name,'ration/north-nearest-CLERIC',cp/(name+'.tsv'),cp/(name+'.bundle')))
        branch='passage/food-ROGUE-fork-veil'
        steps.append(('paired','survey-seven',branch,cp/'survey-seven.tsv',cp/'survey-seven.bundle'))
        steps.append(('paired','rested-seven',branch,cp/branch/'inputs.tsv',cp/'rested-seven.bundle'))
        steps.append(('survey-seven','survey-eight','onward/survey-east-contact',
                      cp/'survey-eight.tsv',cp/'survey-eight.bundle'))
        steps.append(('veteran-rise','rise-112',None,cp/'rise-112.tsv',cp/'rise-112.bundle'))
        steps.append(('rise-112','relay-eight','cache/feint-112-4',qa/'newroute-1/8.tsv',qa/'newroute-1/8-1.bundle'))
        steps.append(('blade-gate','cell-live','cell/blade-A',root/'ember/ember-live.tsv',cp/'cell/legacy-1.bundle'))
        paths = {}
        notes = ['SYNC71 '+GAME,'The reader must have the pinned game build ID. Use a fresh output path per chain.',
                 'C starts at start71, B resumes veteran-rise, A resumes the historical blade-gate.',
                 'The earlier Ember traces retain their original launch profiles.']
        growth = []
        for before, after, trial, ledger, checkpoint in steps:
            parent, child = before+'.bundle',after+'.bundle'
            assert not (root/child).exists()
            shutil.copyfile(checkpoint,root/child)
            file = 'rations/'+after+'.tsv'
            shutil.copyfile(ledger,root/file)
            prefix = ledger.read_bytes().splitlines()
            if trial:
                snapshot(cp/trial, stage, after, prefix)
            else:
                assert (root/'ember/veteran-front.tsv').read_bytes().splitlines()[:len(prefix)]==prefix
                (stage/(after+'.txt')).write_text('First 112 immutable Ember requests. See ember/veteran-front.txt. Replay with completedIntro=true.\n')
                trace = (cp/'cache/rise-112.log').read_text().splitlines()
                proofs = [s for s in trace if s.startswith(('RECEIPT ','PROFILE ', 'ENGINE_BUILD '))]
                assert len([s for s in proofs if s.startswith('RECEIPT ')]) == len(prefix)
                (stage/(after+'-receipts.txt')).write_text('\n'.join(proofs)+'\n')
            a,b = normal(root/parent),normal(root/child)
            if b['depth']>a['depth']+1:
                assert before=='start71' and sum(b'\tTRAVEL\t' in line and line.endswith(b'APPLIED') for line in prefix)==b['depth']-1
                row = [GAME,parent,a['sha256'],a['canonical'],file,sha(ledger),len(prefix),
                       sum(line.endswith(b'\tAPPLIED') for line in prefix),child,b['sha256'],b['canonical'],
                       b['depth'],b['turn'],*b['hp']]
            else:
                row = base['link'](root,parent,child,file)
                row[0] = GAME
            paths[after] = paths.get(before,[])+[row]
        for name in dict.fromkeys(['start71','learn-weapon','veteran-rise','veteran-front','high-eight','mist-eight',
                                   'blade-gate','stride-gate',*paths]):
            growth.extend(audit['growth'](root/(name+'.bundle'),name))
        audit['save_growth'](stage/'growth71.tsv',growth)
        for end in ('sewer2','sewer3','paired','fed','survey-seven','rested-seven','survey-eight','relay-eight','cell-live'):
            file = 'rations-'+end+'.tsv'
            with (root/file).open('x', newline='') as f:
                csv.writer(f,delimiter='\t').writerows([base['FIELDS'],*paths[end]])
            notes.append('python3 scripts/replay-prison-chain.py "$RUN" "$CP" "$OUT/'+end+
                         '" --reader '+GAME+' --completed-intro --lineage '+file)
        (root/'RATIONS.txt').write_text('\n'.join(notes)+'\n')
        selection = Path(tmp)/'files'
        selection.write_text(''.join(str(p.relative_to(root))+'\n' for p in sorted(root.rglob('*')) if p.is_file()))
        archive['create'](root,selection,target)


if __name__=='__main__':
    arg = argparse.ArgumentParser(description=__doc__)
    for name in ('qa','previous','target'):
        arg.add_argument(name,type=Path)
    pack(**vars(arg.parse_args()))
