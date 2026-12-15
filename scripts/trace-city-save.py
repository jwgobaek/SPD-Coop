#!/usr/bin/env python3
"""Build a temporary trace overlay. Never record packets, credentials or room paths."""
from pathlib import Path
import argparse
import runpy
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
run = runpy.run_path(str(ROOT/'scripts/verify-alpha-migration.py'))['run']
PROBE = """
                for(int attempt=0;attempt<21;attempt++) {
                    final int owner=active(), peer=1-owner;
                    long traceVersion=state(owner).version;
                    SeatActions.Pending pending=actions[owner].prepare(state(owner),"WAIT",0,0);
                    var task=new java.util.concurrent.FutureTask<String>(() -> pending.submit(clients[owner]));
                    new Thread(task).start();
                    Thread.sleep(8+attempt%5*4);
                    long begin=System.nanoTime();
                    models[peer].refresh(clients[peer]);
                    long elapsed=(System.nanoTime()-begin)/1000;
                    String traceReceipt=task.get();
                    assertTrue(traceReceipt,traceReceipt.endsWith(" APPLIED"));
                    System.out.println("PEER request="+attempt+" elapsed_us="+elapsed+" version="+state(peer).version+" receipt="+traceReceipt);
                    refresh();
                    assertEquals(traceVersion+1,state(peer).version);
                    assertEquals(traceVersion+1,state(owner).version);
                }
                return;
"""
def patch(source, before, after):
    if source.count(before) != 1:
        raise RuntimeError('Trace location changed '+before)
    return source.replace(before,after)

def overlay(out, cp, pulse=False):
    files=[]
    for name in ('LanTransport','LanRoom','CoopSaves','RoomSync','RestartHost','RestartClient'):
        code=next((ROOT/'core/src').rglob(name+'.java')).read_text()
        def mark(label):
            return 'System.out.println("TRACE "+System.nanoTime()+" '+label+'");'
        if name=='RestartHost':
            start='long[] samples=new long[21];'
            code=patch(code,start,'long batchStart=System.nanoTime();'+start)
            end='long disk=0,size=0;'
            code=patch(code,end,'System.out.println("BENCH explicit_saves_us="+(System.nanoTime()-batchStart)/1000);'+end)
            if pulse:
                needle='samples[i]=System.nanoTime()-start;'
                code=patch(code,needle,needle+'room.pump();')
        if name=='LanTransport':
            close='if (now - peer.lastFrame > 10000000000L) {'
            code=patch(code,close,close+'System.out.println("BENCH frame_idle_us="+(now-peer.lastFrame)/1000);')
            before='String[] fields = line.split(" ", -1);'
            code=patch(code,before,before+'''
            if (fields.length>=4) {
                if (fields[3].startsWith("DO_")) peer.kind="ACTION";
                else if (fields[3].equals("SYNC")) peer.kind="SNAP";
                else peer.kind="";
                if (!peer.kind.isEmpty()) System.out.println("TRACE "+System.nanoTime()+" RX_"+peer.kind);
            }''')
            code=patch(code,'int count;','int count; String kind="";')
            code=patch(code,'if (!outgoing.hasRemaining()) peer.output.remove();','''if (!outgoing.hasRemaining()) {
                peer.output.remove();
                if (!peer.kind.isEmpty()) System.out.println("TRACE "+System.nanoTime()+" TX_"+peer.kind);
            }''')
        if name=='LanRoom':
            code=patch(code,'String result=sync.action(seat,f);',mark('DISPATCH')+'String result=sync.action(seat,f);')
            code=patch(code,'b.put("engine",game.checkpoint());',mark('SERIALIZE')+'b.put("engine",game.checkpoint());')
            code=patch(code,'return slot.publish(b,recover);',mark('BUNDLED')+'return slot.publish(b,recover);')
        if name=='RoomSync':
            code=patch(code,'long next=version+1;',mark('APPLIED')+'long next=version+1;')
            code=patch(code,'version=next;','version=next;'+mark('PROJECTED'))
            code=patch(code,'StateImage current=seat.view.current, previous=seat.view.previous;',mark('ENCODE')+'StateImage current=seat.view.current, previous=seat.view.previous;')
            code=patch(code,'return seat.part(seat.transfer,0);',mark('ENCODED')+'return seat.part(seat.transfer,0);')
        if name=='CoopSaves':
            for needle,label in [('File stage = child(dir,"generation.tmp");','IMAGE'),
                                 ('out.write(image,midpoint,image.length-midpoint); out.flush();','FLUSHED'),
                                 ('barrier.reached("VERIFYING");','FSYNC'),
                                 ('barrier.reached("BEFORE_HEAD");','POINTERS'),
                                 ('barrier.reached("AFTER_HEAD");','HEAD')]:
                code=patch(code,needle,needle+mark(label))
        if name=='RestartClient':
            if pulse:
                before='while (!Files.exists(done) && System.nanoTime()<until) Thread.sleep(10);'
                code=patch(code, before, """
                long pingAt=System.nanoTime();
                while (!Files.exists(done) && System.nanoTime()<until) {
                    if (System.nanoTime() >= pingAt) {
                        for (int s=0;s<2;s++) assertEquals("PONG",clients[s].request("PING"));
                        System.out.println("BENCH live_peers=2");
                        pingAt=System.nanoTime()+1000000000L;
                    }
                    Thread.sleep(10);
                }""")
            marker='if (RestartHost.measureBoundary(mode) || mode.equals("tengu-read-dm-devices")) {'
            code=patch(code,marker,'if (mode.equals("tengu-read-city-19")) {'+PROBE+'}\n'+marker)
        f=out/(name+'.java')
        f.write_text(code)
        files.append(str(f))
    subprocess.run(['javac','--release','11','-d',str(out),'-cp',cp]+files,check=True)

def summarize(lines):
    rows=[]
    for line in lines:
        if not line.startswith('TRACE '):
            continue
        _,time,label=line.split()
        if label=='RX_ACTION':
            rows.append({})
        if rows:
            rows[-1].setdefault(label,int(time))
    rows=rows[-21:]
    assert len(rows)==21
    columns='RX_ACTION DISPATCH APPLIED PROJECTED SERIALIZE BUNDLED IMAGE FLUSHED FSYNC POINTERS HEAD TX_ACTION RX_SNAP ENCODE ENCODED TX_SNAP'.split()
    print('microseconds from action receipt')
    print('\t'.join(columns))
    overlap=0
    for row in rows:
        print('\t'.join(str((row[key]-row['RX_ACTION'])//1000) for key in columns))
        assert row['TX_ACTION']>row['HEAD']
        if row['SERIALIZE']<=row['RX_SNAP']<row['HEAD']:
            overlap+=1
            assert row['ENCODE']>=row['HEAD']
    print('overlap',overlap,'of',len(rows))
    assert overlap

if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('classpath')
    parser.add_argument('--pulse',action='store_true',
        help='Compare serving normal PING frames between explicit saves. No change to measured waits or transport limits.')
    args=parser.parse_args()
    with tempfile.TemporaryDirectory() as d:
        temp=Path(d)
        room=temp/'room'
        room.mkdir()
        overlay(temp,args.classpath,args.pulse)
        try:
            for mode,status in [('setup',0),('commit',78),('read',0)]:
                run(ROOT,str(temp)+':'+args.classpath,room,'tengu-'+mode+'-city-19',expected_exit=status)
        finally:
            if (room/'host.log').exists():
                for line in (room/'host.log').read_text().splitlines():
                    if line.startswith('BENCH '):
                        print(line)
        summarize((room/'host.log').read_text().splitlines())
