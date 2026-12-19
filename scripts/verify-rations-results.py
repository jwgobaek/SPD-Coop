#!/usr/bin/env python3
"""Independent verification of an extracted SYNC71 QA or minimal resume archive."""
import argparse
import csv
import hashlib
import runpy
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
audit = runpy.run_path(str(HERE/'summarize-rations.py'))
GAME = audit['GAME']
AUDIT = '4d8db02e9fe8f44f61f807f852e1f3a199615c1a'
LEGS = ['sewer2','sewer3','survey-eight','survey-seven','rested-seven','paired','fed','relay-eight','cell-live']


def match(a, b):
    if audit['sha'](a)!=audit['sha'](b):
        raise ValueError('different files '+str(a)+' and '+str(b))
    print('MATCH', a.name, audit['sha'](b),flush=True)


def check_files(root):
    entries=set()
    for line in (root/'SHA256SUMS.txt').read_text().splitlines():
        checksum,name=line.split('  ',1)
        file=root/name
        if file.resolve()!=file or not file.is_relative_to(root) or name in entries or audit['sha'](file)!=checksum:
            raise ValueError('invalid member '+name)
        entries.add(name)
    files={str(p.relative_to(root)) for p in root.rglob('*') if p.is_file()}
    if files!=entries|{'SHA256SUMS.txt'}:
        raise ValueError('archive member list mismatch')
    print('RECHECKED',len(entries),root.name,flush=True)


def call(script,*args,stdout=None):
    subprocess.run([sys.executable,HERE/script,*args],cwd=HERE.parent,check=True,stdout=stdout)


def full(root,out,audit_root):
    # The exporter records its own HEAD in every row. Rebuild both CSVs in
    # that exact checkout, even if the campaign verifier has advanced.
    revision=subprocess.check_output(['git','-C',audit_root,'rev-parse','HEAD'],text=True).strip()
    if revision!=AUDIT:
        raise ValueError('Supply --audit-root at '+AUDIT)
    subprocess.run(['git','-C',audit_root,'diff','--exit-code',AUDIT,'--','scripts'],check=True)
    for mode in ('tcp','desktop'):
        index=root/'checks'/f'{mode}-index.json'
        result=out/(mode+'.txt')
        with result.open('xb') as f:
            call('audit-content-evidence.py',root,GAME,mode,'--verify-index',index,stdout=f)
        match(result,index.with_name(mode+'-manifest.txt'))
    call('check-watch-extras.py',root)
    for kind in ('expected','reviewed'):
        file=out/('SYNC71-'+kind+'-cases.csv')
        extra=['--review-root',root] if kind=='reviewed' else []
        subprocess.run([sys.executable,audit_root/'scripts/export-expected-cases.py',
                        file,'--game',GAME,*extra],cwd=audit_root,check=True)
        match(file,root/file.name)
    with (out/'junit.tsv').open('xb') as f:
        call('compare-junit.py',root/'baseline/regression-xml',root/'complete2/second-xml',
             '--expect-baseline','680',stdout=f)
    match(out/'junit.tsv',root/'junit.tsv')
    for program in ('summarize-rations.py','summarize-rations-lan.py','export-rations-coverage.py'):
        call(program,root,out/'results')
    for report in sorted((out/'results').glob('*.tsv')):
        match(report,root/report.name)
    match(root/'resume/rations/growth71.tsv',root/'growth71.tsv')


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('root',type=Path)
    parser.add_argument('out',type=Path)
    parser.add_argument('--classpath',help='Absolute classpath from the pinned game')
    parser.add_argument('--audit-root',type=Path,help='Pinned audit checkout for full evidence only')
    parser.add_argument('--resume-only',action='store_true')
    args=parser.parse_args()
    root,out=args.root.resolve(strict=True),args.out.resolve()
    if out.is_relative_to(root) or out.exists():
        parser.error('Supply a new output directory outside the extraction')
    if args.resume_only and not args.classpath:
        parser.error('--resume-only requires --classpath')
    check_files(root)
    out.mkdir(parents=True)
    if not args.resume_only:
        if not args.audit_root:
            parser.error('--audit-root required for full archive')
        full(root,out,args.audit_root.resolve(strict=True))
        root=root/'resume'
        check_files(root)
    with (root/'rations/growth71.tsv').open() as f:
        names=list(dict.fromkeys(row['checkpoint'] for row in csv.DictReader(f,delimiter='\t')))
    audit['save_growth'](out/'growth71.tsv',[row for n in names for row in audit['growth'](root/(n+'.bundle'),n)])
    match(out/'growth71.tsv',root/'rations/growth71.tsv')
    if args.classpath:
        for leg in LEGS:
            call('replay-prison-chain.py',root,args.classpath,out/leg,'--reader',GAME,
                 '--completed-intro','--lineage','rations-'+leg+'.tsv')
    print('Verified', 'with all requested replay chains' if args.classpath else 'without JVM replay')


if __name__=='__main__':
    main()
