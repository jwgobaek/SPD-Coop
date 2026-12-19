#!/usr/bin/env python3
"""Summarize each single-room run independently. Timer spans exclude lobby setup."""
import argparse
import csv
import math
import re
from collections import Counter,defaultdict
from pathlib import Path

CONFIG = [('medic60', 3600, 16, 0), ('mixed2', 1800, 16, 0),
          ('load16', 3600, 16, 220), ('load128', 3600, 128, 0), ('mix72', 1800, 72, 85)]


def stats(values):
    values = sorted(values)
    return [values[math.ceil(len(values)*q)-1]//1000 for q in (.50,.95,.99,1)]


def emit(out, header, rows):
    with out.open('x',newline='') as f:
        writer=csv.writer(f,delimiter='\t')
        writer.writerow(header.split())
        for row in rows:
            assert len(row)==len(header.split()),row
            writer.writerow(row)


def read(log, name, goal, rations, gap, totals, windows, failures):
    rows=log.read_text().splitlines()
    actions=[]
    pages=[]
    samples={}
    gc=[]
    clock=None
    ranges=defaultdict(list)
    for line in rows:
        parts=line.split()
        if not parts:
            continue
        fields=dict(re.findall(r'(\w+)=([^\s,}]+)',line))
        if parts[0]=='OBS_ACTION':
            _, end, verb, ns=parts
            if clock is None:
                clock=int(end)-int(ns)
            ranges[(int(end)-clock)//300000000000].append((verb,int(ns)))
            actions.append((verb,int(ns)))
        elif parts[0]=='REFUSED':
            failures.append([name, line])
        elif parts[0]=='PAGES':
            assert int(fields['new'])-int(fields['old']) in (0,1)
            pages.append(int(fields['chars']))
        elif parts[0]=='SAMPLE_HP':
            samples[fields['turn']]=fields['hp']
        elif parts[0]=='GC_SAMPLE':
            gc.append(fields)
        elif parts[0]=='TERMINAL':
            last=fields['hp']
        elif parts[0]=='DORMANT':
            dormant=fields
        elif parts[0]=='ACTIVE':
            active=fields
        elif parts[0]=='SAVES':
            payload=fields['largestRetainedGenerationPayloadBytes']
        elif parts[0]=='ROOM':
            room=fields
            counts=Counter({k:int(v) for k,v in re.findall(r'([A-Z_0-9]+)=(\d+)',line.split('{')[1].split('}')[0])})
    applied=int(room['applied'])
    assert int(active['applied'])==applied==len(actions)==sum(counts.values()), (name,active['applied'],applied,len(actions),counts)
    assert Counter(op for op,t in actions)==counts
    times=stats([t for op,t in actions])
    assert times[:3]==list(map(int,room['actionUs'].split('/')))
    settled=[r.split() for r in rows if r.startswith('SOCKET ') and ' cleanup ' in r]
    assert settled
    duration=float(active['seconds'])
    totals.append([name,goal,rations,gap,duration,int(duration>=goal),last,
                   applied+int(room['rejected']),applied,room['rejected'],room['rejoins'],room['duplicates'],
                   counts['ATTACK'],counts['REVIVE'],counts['EAT'],counts['TRAVEL'],counts['WAIT'],
                   round(counts['WAIT']*100/applied,3),*times,room['postGC'],room['actors'],
                   room['threads'],room['lanWorkers'],room['fd'],room['sockets'],room['retainedRooms'],
                   ','.join(s[9] for s in settled),payload,active['dormantAtEnd'],len(pages),max(pages,default=0),
                   ','.join('%s=%s'%a for a in sorted(counts.items()))])
    for bucket, group in sorted(ranges.items()):
        near=[r for r in gc if int(float(r['seconds'])//300)==bucket]
        entry=near[-1] if near else {}
        windows.append([name,bucket*300,len(group),sum(v=='WAIT' for v,t in group),
                        *stats([t for v,t in group]),entry.get('turn'),entry.get('seconds'),
                        entry.get('after'),samples.get(entry.get('turn'))])


def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('qa',type=Path)
    p.add_argument('out',type=Path)
    p.add_argument('--completed-only',action='store_true')
    args=p.parse_args()
    args.out.mkdir(parents=True,exist_ok=True)
    totals,windows,rejections=[],[],[]
    for cfg in CONFIG:
        log=args.qa/'checks'/(cfg[0]+'.log')
        if args.completed_only and not re.search(r'^ROOM ',log.read_text(),re.M):
            continue
        read(log,*cfg,totals,windows,rejections)
    emit(args.out/'stability71.tsv','run goal_s supply gap_ms duration_s reached endHP requests applied rejected '
         'rejoins duplicates attack revive eat travel wait waitPct p50_us p95_us p99_us max_us heapGC actors threads '
         'lanWorkers fd sockets retainedRooms cleanupProtocols maxPayload dormant pages maxChars verbs',totals)
    emit(args.out/'intervals71.tsv','run relative_s applied wait p50_us p95_us p99_us max_us lastSampleTurn '
         'sample_s afterGC sampleHP',windows)
    emit(args.out/'rejections71.tsv','run observed',rejections)


if __name__=='__main__':
    main()
