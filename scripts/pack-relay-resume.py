#!/usr/bin/env python3
"""Bind intact private prefixes and new replayable paths. Exclude LAN profiles and screenshots."""
import argparse
import csv
from pathlib import Path
import re
import runpy
import shutil
import tempfile
import zipfile

base=runpy.run_path(str(Path(__file__).with_name('pack-harvest-resume.py')))
GAME='4cb1bf46a8b55103de5bfbbe18d5116ef47fc14d'
PRIOR='1ce2e66a3cca44f9d46b1113186f7ce8206f16b6718a68c89ef922365a53e20f'
archive,sha,normal=map(base.get,['archive','sha','normal'])


def guide(root,trial,stem,ledger):
    if (trial/'inputs.tsv').read_bytes().splitlines()[:len(ledger)]!=ledger:
        raise ValueError(f'Non-prefix {trial}')
    flags=[]
    for token in (trial/'args.log').read_text().split():
        if re.fullmatch(r'-Dtrial\.[A-Za-z0-9]+=[A-Za-z_0-9.,-]+',token):
            flags.append(token)
        elif token.startswith('-D') and not re.match(r'-Dtrial\.(saveGame|saveFloors|recordInputs|resumeGame)=',token):
            raise ValueError('Unexpected local option')
    for name,expected in zip(['Runner','Guide'],(trial.parent/'guide.txt').read_text().splitlines()):
        source=trial.parent/(name+'.txt')
        if sha(source)!=expected.split()[0]:
            raise ValueError(source)
        dest=name+'-'+sha(source)[:12]+'.txt'
        if not (root/dest).exists():
            shutil.copyfile(source,root/dest)
        flags.append(name+'='+dest)
    (root/(stem+'.txt')).write_text(' '.join(flags)+' last 1105 '+str(len(ledger))+'\n')


def pack(campaign,previous,target,extra):
    if sha(previous)!=PRIOR:
        raise ValueError('Expected immutable Harvest archive')
    archive['verify'](previous)
    with tempfile.TemporaryDirectory(dir=target.parent) as tmp:
        root=Path(tmp)/'resume'
        with zipfile.ZipFile(previous) as z:
            for name in z.namelist():
                if name!='SHA256SUMS.txt':
                    z.extract(name,root)
        (root/'relay').mkdir()
        legs={
            'relay-strong':('strong','relay69/strong-contact'),
            'first-contact':('study-weapon','relay69/study-weapon-contact'),
            'stride-ten':('ridge-weapon-retreat','cross69/east-rush'),
            'stride-gate':('stride-ten','ascent69/ten-124'),
        }
        paths={'contact':('dagger',['first-contact']), 'unspent':('strength',['relay-strong'])}
        for kit,prior in [('weapon','dagger'),('armor','cloth')]:
            first='relay-study-'+kit
            second='trail-'+kit
            legs[first]=('study-'+kit,'relay69/study-'+kit+'-contact')
            legs[second]=(first,'corner69/'+first+'-north-flush')
            for mode in ('retreat','shield'):
                tag=kit+'-'+mode
                third='ridge-'+tag
                legs[third]=(second,'forward69/'+second+'-west-'+mode)
                if tag=='weapon-retreat':
                    fourth,gate='stride-ten','stride-gate'
                else:
                    fourth,gate='stride-'+tag,tag+'-gate'
                    legs[fourth]=(third,'ascent69/'+third+'-east')
                    legs[gate]=(fourth,'link69/ten-'+tag)
                paths[tag]=(prior,[first,second,third,fourth,gate])
        # Extra chains start at a verified save. Never infer or rewrite rejected receipts.
        if extra:
            for tag,parent,name,trial in csv.reader(extra.open(),delimiter='\t'):
                if not all(re.fullmatch('[A-Za-z0-9_-]+',x) for x in (tag,parent,name,*trial.split('/'))):
                    raise ValueError(tag)
                if name in legs or tag in paths:
                    raise ValueError('Duplicate branch')
                legs[name]=(parent,trial)
                paths[tag]=(None,[name])
        rows={}
        for stem in legs:
            shutil.copyfile(campaign/(stem+'.bundle'),root/(stem+'.bundle'))
        for name,(parent,trial) in legs.items():
            dest=name+'.bundle'
            ledger='relay/'+name+'.tsv'
            shutil.copyfile(campaign/(name+'.tsv'),root/ledger)
            normal(root/dest)
            record=base['link'](root,parent+'.bundle',dest,ledger)
            record[0]=GAME
            rows[name]=record
            guide(root/'relay',campaign/trial,name,(root/ledger).read_bytes().splitlines())
        for tag,(prior,steps) in paths.items():
            records=[base['FIELDS']]
            if prior:
                records=list(csv.reader((root/(prior+'.tsv')).open(),delimiter='\t'))
            for step in steps:
                if len(records)>1 and records[-1][8]!=rows[step][1]:
                    raise ValueError('Broken chain at '+step)
                records.append(rows[step])
            with (root/(tag+'.tsv')).open('x') as out:
                csv.writer(out,delimiter='\t').writerows(records)
        (root/'RELAY.txt').write_text(
            'SYNC69 '+GAME+'\nReplay each selected chain with a fresh OUT directory.\n'
            'python3 scripts/replay-prison-chain.py "$RUN" "$CP" "$OUT" --reader '+GAME+
            ' --lineage weapon-retreat.tsv\nAvailable paths '+', '.join(paths)+
            '\nUse the matching writer for the historic chains. Their prefixes overlap.\n')
        selection=Path(tmp)/'selection'
        selection.write_text(''.join(str(p.relative_to(root))+'\n' for p in sorted(root.rglob('*')) if p.is_file()))
        archive['create'](root,selection,target)
        archive['verify'](target)


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    for name in ('campaign','previous','target'):
        parser.add_argument(name,type=Path)
    parser.add_argument('--extra',type=Path)
    pack(**vars(parser.parse_args()))
