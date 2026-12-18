#!/usr/bin/env python3
"""Assemble only verified normal saves, public guide snapshots and eight-column receipts."""
import argparse
import csv
from pathlib import Path
import re
import runpy
import shutil
import tempfile
import zipfile

here=Path(__file__).resolve().parent
common=runpy.run_path(str(here/'pack-prison-resume.py'))
sha,normal,archive=(common[key] for key in ('sha','normal','archive'))
GAME='7c0b6a775d43b4a324a056f5cebb2ab14e7c6d38'
PREVIOUS='7d119628b4ab1884d840456dde0d95a64e310fc57d0baab14c855ba15229688a'
FIELDS='engine parent parent_raw parent_normal inputs inputs_hash requests confirmed save raw normal depth turn hp0 hp1'.split()


def link(root, origin, target, inputs):
    a,b=normal(root/origin),normal(root/target)
    ledger=(root/inputs).read_bytes().splitlines()
    if not ledger or any(not re.fullmatch(rb'[01](?:\t[0-9]+){3}\t[A-Z_]+\t-?[0-9]+\t[0-9]+\t[A-Z_]+',r) for r in ledger):
        raise ValueError(inputs)
    if b['depth'] not in [a['depth'],a['depth']+1] or b['turn']<=a['turn']:
        raise ValueError(target)
    return [GAME,origin,a['sha256'],a['canonical'],inputs,sha(root/inputs),len(ledger),
            sum(r.endswith(b'\tAPPLIED') for r in ledger),target,b['sha256'],b['canonical'],
            b['depth'],b['turn'],*b['hp']]


def pack(campaign, previous, target, fight, work):
    if sha(previous)!=PREVIOUS:
        raise ValueError('Expected SYNC67 resume archive')
    archive['verify'](previous)
    root=work/'base'
    root.mkdir()
    with zipfile.ZipFile(previous) as z:
        for name in z.namelist():
            if name!='SHA256SUMS.txt':
                z.extract(name, root)
    shutil.copyfile(campaign/'prison-nearest.bundle',root/'prison-nearest.bundle')
    for chain, checkpoints in {
            'strength':['mealpair','strong'],
            'dagger':['mealpair','strong','study-weapon'],
            'cloth':['mealpair','strong','study-armor'],
            'armor':['meal1','lightPack','leather'],
            'weapon':['mealR','strongR','axe-strongR'],
            'supply':['mealpair','strong','volley']}.items():
        rows=[]
        parent='prison-nearest.bundle'
        for step in checkpoints:
            dest='pair64-both-replay.bundle' if step=='mealpair' else step+'.bundle'
            if not (root/dest).exists():
                shutil.copyfile(campaign/dest,root/dest)
            src=campaign/'first68/food-original.tsv' if step=='mealpair' else campaign/(step+'.tsv')
            receipt='harvest/'+step+'.tsv'
            (root/'harvest').mkdir(exist_ok=True)
            if (root/receipt).exists() and sha(src)!=sha(root/receipt):
                raise ValueError('Conflicting branch prefix '+receipt)
            shutil.copyfile(src,root/receipt)
            rows.append(link(root,parent,dest,receipt))
            parent=dest
        with (root/(chain+'.tsv')).open('x') as stream:
            csv.writer(stream,delimiter='\t').writerows([FIELDS,*rows])

    if not re.fullmatch(r'[a-z]+68/[A-Za-z0-9-]+',fight):
        raise ValueError(fight)
    with (root/'blade.tsv').open() as f:
        head,*blade=csv.reader(f,delimiter='\t')
    if head!=FIELDS or blade[-1][1]!='blade-gate.bundle':
        raise ValueError('Missing gate parent')
    ledger=campaign/'duo.tsv'
    raw=ledger.read_bytes().splitlines()
    if raw!=(campaign/fight/'inputs.tsv').read_bytes().splitlines()[:len(raw)]:
        raise ValueError('Not a prefix of the declared battle')
    shutil.copyfile(ledger,root/'harvest/duo.tsv')
    shutil.copyfile(campaign/'duo.bundle',root/'duo.bundle')
    with (root/'duel.tsv').open('x') as f:
        csv.writer(f,delimiter='\t').writerows([head,*blade[:-1],
                link(root,'blade-gate.bundle','duo.bundle','harvest/duo.tsv')])

    shutil.copyfile(campaign/'market-guide.txt',root/'harvest/market-guide.txt')
    for label,trial in [('strong','market68/pair64-both-replay-B'),('lightPack','spend68/id'),
                        ('study-weapon','study68/weapon'),('study-armor','study68/armor'),
                        ('strongR','scout68/scroll'),('leather','spend68/armor1'),
                        ('axe-strongR','gear68/strongR-1'),('volley','gear68/strong-1'),('duo',fight)]:
        path=campaign/trial
        rows=(root/'harvest'/(label+'.tsv')).read_bytes().splitlines()
        if rows!=(path/'inputs.tsv').read_bytes().splitlines()[:len(rows)]:
            raise ValueError('Not an exact receipt prefix '+trial)
        args=(path/'args.log').read_text().split()
        flags=[]
        for v in args:
            if re.fullmatch(r'-Dtrial\.[a-zA-Z0-9]+=[A-Za-z0-9.,_-]+',v):
                flags.append(v)
            elif v.startswith('-Dtrial.') and not re.match(r'-Dtrial\.(saveGame|saveFloors|resumeGame|recordInputs)=',v):
                raise ValueError('Unexpected JVM option')
        hashes=(path.parent/'guide.txt').read_text().splitlines()
        for source,expected in zip(['Runner','Guide'],hashes):
            snapshot=path.parent/(source+'.txt')
            if not snapshot.exists():
                snapshot=campaign/'spend68'/(source+'.txt')
            if sha(snapshot)!=expected.split()[0]:
                raise ValueError(snapshot)
            ref=root/'harvest'/(source+'-'+sha(snapshot)[:12]+'.txt')
            if not ref.exists():
                shutil.copyfile(snapshot,ref)
            flags.append(source+'='+sha(snapshot))
        (root/'harvest'/(label+'.txt')).write_text(' '.join(flags)+'\n')
    (root/'REPLAY.md').write_text(
        '# Harvest, seed 1105\n\nUse the current tools checkout and the test classpath of game '+GAME+
        '. Set RUN to the absolute extraction path. Use a new OUT for each pass.\n\n'
        '```bash\n(cd "$RUN" && sha256sum -c SHA256SUMS.txt)\n'
        'for leg in strength dagger cloth armor weapon supply duel blade growth; do\n'
        '  python3 scripts/replay-prison-chain.py "$RUN" "$CP" "$OUT/$leg" --reader '+GAME+
        ' --lineage "$leg.tsv" || exit 1\ndone\n```\n\n'
        'The legacy lineage.tsv requires the SYNC66 reader. The duel branch overlaps blade and growth. '
        'Use blade-gate.bundle before the fight. Use strong.bundle after both meals or axe-strongR.bundle after one. '
        'The study-weapon and study-armor branches spend the same page separately after two meals. '
        'Snapshots record historic public policies. Use the ledgers for exact playback.\n')
    selection=work/'files'
    selection.write_text(''.join(str(p.relative_to(root))+'\n' for p in sorted(root.rglob('*')) if p.is_file()))
    archive['create'](root,selection,target)
    archive['verify'](target)


if __name__=='__main__':
    ap=argparse.ArgumentParser(description=__doc__)
    for path in ('campaign','previous','target'):
        ap.add_argument(path,type=Path)
    ap.add_argument('--fight',default='rotate68/blade-gate-0-0')
    options=ap.parse_args()
    with tempfile.TemporaryDirectory(dir=options.campaign.parent) as tmp:
        pack(**vars(options),work=Path(tmp))
