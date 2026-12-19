#!/usr/bin/env python3
"""Branch at real public Tengu windows. Verify the original prefix and keep both input logs."""
import argparse,csv,hashlib,runpy,subprocess
from pathlib import Path

HERE=Path(__file__).resolve().parent
TRACE=runpy.run_path(str(HERE/'trace-prison-combat.py'))
PKG=TRACE['PKG']
HOOK='''
                if (Boolean.getBoolean("probe.light")) {
                    int seat=Integer.getInteger("probe.seat");
                    var screen=view(clients[seat],room,seat);
                    var target=screen.monsters.entrySet().stream()
                            .filter(e->e.getValue().equals("Tengu") && screen.visible(e.getKey()))
                            .mapToInt(e->e.getKey()).findFirst().orElseThrow();
                    boolean adjacent=Boolean.getBoolean("probe.adjacent");
                    var tome=adjacent ? null : screen.belongings.stream().filter(i->i.kind.equals("TOME")
                            && i.charges>0 && screen.actions(i).contains("CAST")).findFirst().orElseThrow();
                    if(!screen.offered || target!=Integer.getInteger("probe.target")) throw new AssertionError();
                    var shot=adjacent ? new VaultPublicRoute.Input("ATTACK",target,0)
                            : new VaultPublicRoute.Input("GUIDING_LIGHT",target,tome.id);
                    System.out.println("PROBE_FORK");
                    String status=send(room,screen,seat,game.player(seat),++seq[seat],shot);
                    System.out.printf("PROBE target=%d charges=%d status=%s%n",target,adjacent ? -1 : tome.charges,status);
                }
'''

def table(file):
    with file.open() as f: return list(csv.DictReader(f,delimiter='\t'))

def probe(cp,private,out,revision=68,melee=False):
    cls=out/'classes'
    TRACE['compile_trace'](cp,cls)
    # Record the actual collision already computed for the authority check.
    session=cls/'CoopSession.java'
    raw=(HERE.parent/'core/src/main/java'/PKG.replace('.','/')/'CoopSession.java').read_text()
    marker='Char target=Actor.findChar(ray.collisionPos);'
    idx=raw.index(marker,raw.index('if (spell==HolyLance.INSTANCE || spell==GuidingLight.INSTANCE'))+len(marker)
    session.write_text(raw[:idx]+"""
                        if (Boolean.getBoolean("probe.light") && action==Action.GUIDING_LIGHT)
                            System.out.println("PROBE_RAY "+cell+" "+ray.collisionPos+" "+
                                (target==null?"terrain":target.getClass().getSimpleName()));
    """+raw[idx:])
    java=cls/'ExperienceProgress.java'
    start='                try (var stream=Files.newOutputStream(Path.of(System.getProperty("trial.saveGame")),StandardOpenOption.CREATE_NEW)) {'
    src=java.read_text()
    if start not in src: raise ValueError('missing replay boundary')
    java.write_text(src.replace(start,HOOK+start,1))
    subprocess.run(['javac','--release','11','-cp',f'{cls}:{cp}','-d',cls,java,session],check=True)
    if revision==71:
        runs={r['run'].replace('/','_'):{'parent':Path(r['parent']).stem,'inputSHA':r['ledger']}
              for r in table(private/'hunger71.tsv') if r['run']==r['unique']}
    else:
        runs={r['run']:r for r in table(private/f'tengu{revision}.tsv')}
    seen=set()
    prefixes=set()
    with (out/'branches.tsv').open('x') as stream:
        w=csv.writer(stream,delimiter='\t',lineterminator='\n')
        w.writerow('run index seat target branch verb status HP0 HP1 cumulativeBossDamage prefixSHA ledgerSHA collision collider charge'.split())
        for event in table(private/f'opportunities{revision}.tsv'):
            run=event['run']
            if run not in runs or event['movedOrWaited']!='1': continue
            record=runs[run]
            n=int(event['index'])
            identity=(record['parent'],record['inputSHA'],n)
            if identity in seen: continue
            seen.add(identity)
            if melee:
                if event['light']=='true' or event['adjacent']!='1': continue
            elif revision>=69 and event['light']!='true':
                print('NO_LIGHT',run,n,event['before'],event['result'])
                continue
            else:
                assert event['light']=='true' and event['hero']=='CLERIC'
            group,trial=run.split('_',1)
            ledger=private/'campaign'/group/trial/'inputs.tsv'
            assert hashlib.sha256(ledger.read_bytes()).hexdigest()==record['inputSHA']
            lines=ledger.read_text().splitlines()
            if revision >= 70:
                # A changed later policy is not an independent opportunity here.
                prefix = (record['parent'], tuple(lines[:n]), event['seat'], event['target'])
                if prefix in prefixes:
                    continue
                prefixes.add(prefix)
            parent=private/'campaign'/(record['parent']+'.bundle')
            dest=out/(run+'-'+str(n))
            dest.mkdir()
            for mode in ['original','melee' if melee else 'light']:
                path=dest/mode
                path.mkdir()
                args=['java','-Xmx380m','-cp',f'{cls}:{cp}','-Dtrial.front=ROGUE','-Dtrial.partner=CLERIC',
                      '-Dtrial.resumeGame='+str(parent),'-Dtrial.replayInputs='+str(ledger),
                      '-Dtrial.recordInputs='+str(path/'inputs.tsv'),'-Dtrial.saveGame='+str(path/'end.bundle')]
                if revision==71:
                    args.append('-Dtrial.completedIntro=true')
                if mode!='original':
                    if melee: args+=['-Dprobe.adjacent=true']
                    args+=['-Dprobe.light=true','-Dprobe.seat='+event['seat'],'-Dprobe.target='+event['target']]
                log=path/'trace.log'
                with log.open('w') as f:
                    subprocess.run([*args,PKG+'.lan.ExperienceProgress','last','1105',str(n+int(mode=='original'))],
                            check=True,cwd=HERE.parent/'core/src/main/assets',stdout=f,stderr=subprocess.STDOUT)
                actual=(path/'inputs.tsv').read_text().splitlines()
                assert len(actual)==n+1 and actual[:n]==lines[:n]
                if mode=='original': assert actual==lines[:n+1]
                end=actual[-1].split('\t')
                assert end[:4]==lines[n].split('\t')[:4]
                trace=log.read_text().splitlines()
                hp=next(line.rsplit('=',1)[1] for line in trace if line.startswith('REPLAY requests='))
                boss=[int(line.split()[4]) for line in trace if line.startswith('TRACE BOSS ')]
                # A previously cast spell must not supply the collision for a later melee fork.
                branch=trace[trace.index('PROBE_FORK')+1:] if mode!='original' else []
                reason=next((l.split()[2:] for l in reversed(branch) if l.startswith("PROBE_RAY ")),['-','-'])
                charge=next((l.split()[2].split("=")[1] for l in trace if l.startswith("PROBE target=")),'-')
                w.writerow([run,n,event['seat'],event['target'],mode,end[4],end[7],*hp.split('/'),
                            200-(boss[-1] if boss else 200),hashlib.sha256(('\n'.join(lines[:n])+'\n').encode()).hexdigest(),
                            hashlib.sha256((path/'inputs.tsv').read_bytes()).hexdigest(),*reason,charge])
                stream.flush()
    if revision >= 70:
        print('Windows',len(seen),'paired prefixes',len(prefixes))
    else:
        print('Paired probes',len(seen))

if __name__=='__main__':
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument('cp')
    ap.add_argument('private',type=Path)
    ap.add_argument('out',type=Path)
    ap.add_argument('--revision',type=int,choices=(68,69,70,71),default=68)
    ap.add_argument('--melee',action='store_true')
    a=ap.parse_args()
    probe(a.cp,a.private.resolve(),a.out.resolve(),a.revision,a.melee)
