#!/usr/bin/env python3
"""Post-game evidence only. Never read traces or collapsed routes from a live guide."""
import argparse
from collections import Counter
import csv
from pathlib import Path
import runpy

tools=runpy.run_path(str(Path(__file__).with_name('summarize-harvest.py')))
write=tools['write']


def summarize(root, out, groups, revision=69):
    tools['scan'](root,out,groups,revision)
    stealth, isolation, defense, marks, casts, encounters=[],[],[],[],[],[]
    for group in groups:
        for trial in sorted((root/group).glob('*/args.log')):
            name=group+'_'+trial.parent.name
            log=root/('evidence-'+group)/name/'trace.log'
            events=log.read_text().splitlines()
            build=next(e.split()[1] for e in events if e.startswith('ENGINE_BUILD '))
            ledger=list(csv.reader((trial.parent/'inputs.tsv').open(),delimiter='\t'))
            last={}
            command=damage_at=None
            previous=hidden=None
            pending=Counter()
            blast=None
            attacks=Counter()
            cloaks=Counter()
            alone=unseen=maxgap=0
            cause='-'
            dead=False
            active=False
            loss_at=-1
            absence_start=None
            last_peer='-'
            floor_end=False
            for line in events:
                if not line.startswith('TRACE '): continue
                r=line.split()
                if r[1]=='INPUT':
                    command=int(r[2])
                    if command and ledger[command-1][4]=='TRAVEL' and ledger[command-1][7]=='APPLIED':
                        floor_end=True
                    active=not dead and not floor_end
                    blast=None
                    seat=r[3]
                    last_move=r[5]
                    if not active: continue
                    if seat=='1':
                        if int(r[9])<0:
                            if not unseen: absence_start=command
                            unseen+=1
                            maxgap=max(maxgap,unseen)
                            alone+=1
                        else:
                            if unseen: isolation.append([name,build,absence_start,command,last_peer,r[9],unseen,'seen'])
                            unseen=0
                            last_peer=r[9]
                    if ledger[command][7]=='APPLIED':
                        if last_move=='CLOAK':
                            cloaks[seat]+=1
                            stealth.append([name,build,command,'CLOAK',seat,'-',r[7],r[9],'-','-','-','-'])
                        if last_move in ('SHIELD_OF_LIGHT','GUIDING_LIGHT'):
                            casts.append([name,command,seat,r[4],last_move,r[6],r[8],r[9]])
                    continue
                if not active: continue
                if r[1]=='FOCUS':
                    actor,kind,pos,now,cloak,_,tick=r[2:9]
                    was=last.get(actor,'-')
                    hidden=cloak
                    if (was!=now or previous!=cloak) and (now in ('0','1') or was in ('0','1')):
                        stealth.append([name,build,command,'TARGET',actor,kind,pos,was,now,cloak,tick,last_move])
                    if was=='0' and now=='1' and int(cloak)>0: attacks['switch']+=1
                    last[actor]=now
                    previous=cloak
                elif r[1]=='BLAST':
                    blast=(r[2],r[5])
                elif r[1]=='LIGHT':
                    who,enemy,designated,ticks,points,before,after=r[2:]
                    assert enemy==designated and int(after)<=int(before)
                    pending[who,enemy]=int(before)-int(after)
                elif r[1]=='AIM':
                    victim=r[2]
                    damage_at=[name,command,seat,last_move,victim,r[3],r[4],r[5],r[9],r[8],
                               0,'','','','',0,0,0,0,0]
                    defense.append(damage_at)
                elif r[1]=='MITIGATION':
                    victim,enemy,roll,post,dr,guard,ticks=r[2:]
                    assert damage_at[4]==victim
                    damage_at[10:18]=[1,enemy,guard,ticks,roll,pending.pop((victim,enemy),0),
                                      post,min(max(0,int(post)),max(0,int(dr)))]
                elif r[1]=='MARK':
                    marks.append([name,command,seat,*r[2:]])
                elif r[1]=='LOSS':
                    victim,prior,final,shield,source,actor,pos=r[2:9]
                    loss=int(prior)-max(0,int(final))
                    if source=='Tengu':
                        assert damage_at[4]==victim
                        damage_at[18:]=[int(shield),loss]
                    category='blast' if blast==(actor,pos) else source
                    blast=None
                    attacks['loss'+victim]+=loss
                    if category=='blast': attacks['blast'+victim]+=loss
                    if victim=='1' and hidden is not None and int(hidden)>0: attacks['hiddenLoss']+=loss
                    if int(final)<=0:
                        cause=category
                        loss_at=command
                        dead=True
            if unseen: isolation.append([name,build,absence_start,'-',last_peer,'-',unseen,'death' if dead else 'segment end'])
            encounters.append([name,build,cloaks['0'],alone,maxgap,attacks['switch'],attacks['hiddenLoss'],
                               attacks['blast0'],attacks['blast1'],attacks['loss0'],attacks['loss1'],loss_at,cause])
    write(out/f'stealth{revision}.tsv','run build index event actor kind cell lastTargetOrAlly currentTarget inv0 time verb',stealth)
    write(out/f'isolation{revision}.tsv','run build firstMissing rediscovery lastSeen newSeen clericDecisions end',isolation)
    write(out/f'encounters{revision}.tsv','run build cloak0 lostTurns maxMissing switch0to1WhileHidden loss1AfterHiddenFocus blast0 blast1 damage0 damage1 zeroIndex cause',encounters)
    write(out/f'tengu-defense{revision}.tsv','run index seat action victim from to range tick priorHP hit attacker designated remaining roll lightReduction afterProc armorAbsorbed barrier hpLost',defense)
    write(out/f'light-casts{revision}.tsv','run index seat turn action target HP peer',casts)
    write(out/f'marks{revision}.tsv','run index seat target attacker caster searingPoints',marks)


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('root',type=Path)
    parser.add_argument('out',type=Path)
    parser.add_argument('groups',nargs='+')
    parser.add_argument('--revision', type=int, choices=(69,70), default=69)
    summarize(**vars(parser.parse_args()))
