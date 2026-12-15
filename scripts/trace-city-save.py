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
                // Only after preparation. A closed pair must authenticate again before the first action.
                try {
                    for (LanClient c:clients) assertEquals("PONG",c.request("PING"));
                    System.out.println("BENCH post_prepare=live");
                } catch (java.io.IOException disconnected) {
                    System.out.println("BENCH post_prepare=closed error="+disconnected.getClass().getSimpleName());
                    reconnectPair();
                    System.out.println("BENCH post_prepare=reconnected");
                }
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
                    if(attempt==20) {
                        reconnectPair();
                        // Both connection boundaries publish their own HEADs. Only the replay must be a no-op.
                        long joined=state(owner).version;
                        assertEquals(traceVersion+3,joined);
                        assertEquals(joined,state(peer).version);
                        assertEquals(traceReceipt,pending.submit(clients[owner]));
                        refresh();
                        assertEquals(joined,state(owner).version);
                        assertEquals(joined,state(peer).version);
                        System.out.println("BENCH replay=identical version="+joined);
                    }
                }
                return;
"""
def patch(source, before, after):
    if source.count(before) != 1:
        raise RuntimeError('Trace location changed '+before)
    return source.replace(before,after)

def overlay(out, cp, pulse=False, pump=False, controller=False, pace=0):
    files=[]
    for name in ('LanTransport','LanRoom','CoopSaves','RoomSync','RestartHost','RestartClient','CoopController'):
        code=next((ROOT/'core/src').rglob(name+'.java')).read_text()
        def mark(label):
            return 'System.out.println("TRACE "+System.nanoTime()+" '+label+'");'
        if name=='RestartHost':
            start='long[] samples=new long[21];'
            code=patch(code,start,'long batchStart=System.nanoTime();'+start)
            end='long disk=0,size=0;'
            code=patch(code,end,'System.out.println("BENCH explicit_saves_us="+(System.nanoTime()-batchStart)/1000);'+end)
            needle='samples[i]=System.nanoTime()-start;'
            service='room.pump();' if pulse or controller or pump else ''
            code=patch(code,needle,needle+service+"""
            System.out.println("BENCH explicit="+i+" at_ns="+System.nanoTime()+" save_us="+samples[i]/1000);
            while (System.nanoTime()-start<"""+str(pace*1000000)+"""L) {
                """+service+"""
                java.util.concurrent.locks.LockSupport.parkNanos(5000000L);
            }""")
        if name=='CoopController' and controller:
            # Adopt the restored client's live connection on its serial worker.
            # No socket, scheduler, poll or timeout is mocked.
            needle='private void tick() {'
            code=patch(code,needle,"""
    private int updates;
    void measure(LanClient live, DisplayReplica model, SeatTickets.Ticket saved) throws Exception {
        worker.submit(() -> {
            ticket=saved;
            replica=model;
            client=live;
            page=Page.GAME;
            image=replica.image();
            dungeon=new PublicDungeon(image);
            ticket.quickslots=SeatQuickslots.defaults(dungeon);
            confirmedVersion=image.version;
            publish();
        }).get();
    }
    void releaseMeasurement() throws Exception {
        worker.shutdown();
        if (!worker.awaitTermination(5,TimeUnit.SECONDS) || updates==0 || frame.page!=Page.GAME)
            throw new AssertionError("Controller stopped refreshing");
        System.out.println("BENCH controller_seat="+ticket.seat+" updates="+updates);
    }
    """+needle)
            needle='            replica.refresh(client);'
            code=patch(code,needle,needle+'updates++;')
        if name=='LanTransport':
            close='if (now - peer.lastFrame > 10000000000L) {'
            code=patch(code,close,close+'System.out.println("BENCH close_ns="+now+" last_ns="+peer.lastFrame+" frame_idle_us="+(now-peer.lastFrame)/1000);')
            before='String[] fields = line.split(" ", -1);'
            code=patch(code,before,before+'''
            System.out.println("FRAME ns="+System.nanoTime());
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
            if controller:
                before='while (!Files.exists(done) && System.nanoTime()<until) Thread.sleep(10);'
                code=patch(code,before,"""
                CoopController[] screens=new CoopController[2];
                for(int i=0;i<2;i++){
                    screens[i]=new CoopController(path.toFile(),null,address.getAddress(),0,0);
                    screens[i].measure(clients[i],models[i],
                            new SeatTickets.Ticket(session,i,i+1,"localhost",address.getPort(),epoch,keys[i]));
                }
                try { """+before+""" }
                finally { for (CoopController screen:screens) screen.releaseMeasurement(); }
                """)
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
    # Ignore the final replay, which must not publish another HEAD.
    # Closing the sockets may publish RECONNECTING after the duplicate's reply.
    duplicate=rows[-1]
    assert duplicate['RX_ACTION'] < duplicate['TX_ACTION']
    assert all(key not in duplicate or duplicate[key]>duplicate['TX_ACTION']
               for key in ('APPLIED','SERIALIZE','HEAD'))
    rows=rows[:-1][-21:]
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
    mode=parser.add_mutually_exclusive_group()
    mode.add_argument('--pump-only',action='store_true',help='Drain server work without sending keepalives.')
    mode.add_argument('--controller',action='store_true',help='Run the two real game page poll loops over the restored connections.')
    parser.add_argument('--interval-ms',type=int,default=0,help='Minimum duration of each preparation slot, including its explicit save.')
    mode.add_argument('--pulse',action='store_true',
        help='Compare serving normal PING frames between explicit saves. No change to measured waits or transport limits.')
    args=parser.parse_args()
    with tempfile.TemporaryDirectory() as d:
        temp=Path(d)
        room=temp/'room'
        room.mkdir()
        if not 0<=args.interval_ms<=1000:
            parser.error("interval must be 0..1000ms")
        overlay(temp,args.classpath,args.pulse,args.pump_only,args.controller,args.interval_ms)
        try:
            for mode,status in [('setup',0),('commit',78),('read',0)]:
                run(ROOT,str(temp)+':'+args.classpath,room,'tengu-'+mode+'-city-19',expected_exit=status)
        finally:
            if (room/'host.log').exists():
                for line in (room/'host.log').read_text().splitlines():
                    if line.startswith(('BENCH ','TRACE ','FRAME ')):
                        print(line)
            if (room/'client.log').exists():
                for line in (room/'client.log').read_text().splitlines():
                    if line.startswith(('BENCH ','PEER ')):
                        print(line)
        summarize((room/'host.log').read_text().splitlines())
