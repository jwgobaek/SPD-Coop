#!/usr/bin/env python3
"""Linux-only, read-only samples for one cooperating MixedRoomStability JVM."""
import argparse,os,time,csv,re,sys
from pathlib import Path

STATES = {1:'ESTABLISHED',2:'SYN_SENT',3:'SYN_RECV',4:'FIN_WAIT1',5:'FIN_WAIT2',
          6:'TIME_WAIT',7:'CLOSE',8:'CLOSE_WAIT',9:'LAST_ACK',10:'LISTEN',11:'CLOSING'}

def collect(pid):
    proc=Path('/proc')/str(pid)
    if not proc.exists(): return None
    try:
        if not any(arg.endswith(b'.MixedRoomStability') or arg.endswith(b'.MarketEndurance')
                   for arg in (proc/'cmdline').read_bytes().split(b'\0')):
            raise ValueError('not a stability JVM')
        own={}
        entries=list((proc/'fd').iterdir())
        for fd in entries:
            try: link=os.readlink(fd)
            except FileNotFoundError: continue
            m=re.fullmatch(r'socket:\[(\d+)\]',link)
            if m: own[m[1]]=fd.name
        results=[]
        for family in ['tcp','tcp6','udp','udp6','unix']:
            path=proc/'net'/family
            if not path.exists(): continue
            for line in path.read_text().splitlines()[1:]:
                f=line.split()
                inode=f[6] if family=='unix' else f[9]
                if inode not in own: continue
                if family=='unix':
                    local=0
                    state='unix-type-'+f[4]+'-state-'+f[5]
                else:
                    local=int(f[1].split(':')[1],16)
                    state=STATES.get(int(f[3],16),f[3]) if family.startswith('tcp') else f[3]
                results.append((own.pop(inode),inode,family,local,state))
        results.extend((fd,key,'unresolved',0,'changed_or_unclassified') for key,fd in own.items())
        return len(entries),results
    except (FileNotFoundError,ProcessLookupError):
        if not proc.exists(): return None
        raise

def main():
    a=argparse.ArgumentParser()
    a.add_argument('pid',type=int)
    a.add_argument('--interval',type=float,default=300)
    args=a.parse_args()
    if args.interval<=0: a.error('expected positive interval')
    out=csv.writer(sys.stdout,delimiter='\t',lineterminator='\n')
    out.writerow('elapsed_s pid fd_count fd inode protocol local_port state'.split())
    start=time.monotonic()
    while True:
        info=collect(args.pid)
        if not info:
            out.writerow([round(time.monotonic()-start,2),args.pid,0,'-','-','-',0,'process_gone'])
            break
        count,rows=info
        for row in rows or [('-','-','-',0,'none')]:
            out.writerow([round(time.monotonic()-start,2),args.pid,count,*row])
        sys.stdout.flush()
        time.sleep(args.interval)

if __name__=='__main__': main()
