#!/usr/bin/env python3
"""Join verified Rogue/Cleric trials with fresh seat handles, then run the ordinary strict reader.
Run from a tree with the original guide logic. No raw trial data belongs in this tree.
"""
import argparse
import csv
import os
from pathlib import Path
import subprocess
import sys
import tempfile

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('classpath')
parser.add_argument('parent', type=Path)
parser.add_argument('inputs', type=Path, help='Continuous seat sequence and versions, with original per-run item handles')
parser.add_argument('out', type=Path)
args = parser.parse_args()
root = Path(__file__).resolve().parents[1]
java = Path(os.environ['JAVA_HOME']) / 'bin'
sources = root / 'scripts' / 'verification'
entry = 'com.shatteredpixel.shatteredpixeldungeon.lan.ExperienceProgress'
out = args.out.resolve()
out.mkdir(parents=True, exist_ok=False)

def rows(path):
    with path.open() as f:
        return list(csv.reader(f, delimiter='\t'))

original = rows(args.inputs)
# Only the public handle of a unique equipment kind or the top visible item on
# the requested cell is eligible. No fallback on rejection or receipt mismatch.
lookup = """
                        if (input.item!=0 && (input.action.equals("PICK_UP")
                                || input.action.equals("CLOAK") || input.action.equals("GUIDING_LIGHT"))) {
                            PublicDungeon.Loot offer;
                            if (input.action.equals("PICK_UP")) {
                                offer=current.floor.get(input.cell);
                                if (offer==null || current.pos!=input.cell || !current.visible(input.cell))
                                    throw new IllegalStateException("Missing public pickup at "+count);
                            } else {
                                String kind=input.action.equals("CLOAK") ? "CLOAK" : "TOME";
                                offer=null;
                                for (var x:current.belongings) if (kind.equals(x.kind)) {
                                    if (offer!=null) throw new IllegalStateException("Ambiguous "+kind);
                                    offer=x;
                                }
                                if (offer==null) throw new IllegalStateException("Missing "+kind);
                            }
                            if (input.item!=offer.id) System.out.printf("PUBLIC_HANDLE n=%d seat=%d verb=%s cell=%d old=%d current=%d kind=%s sprite=%d%n",
                                    count,seat,input.action,input.cell,input.item,offer.id,offer.kind,offer.sprite);
                            input=new VaultPublicRoute.Input(input.action,input.cell,offer.id);
                        }
"""
anchor='var input=new VaultPublicRoute.Input(f[4],Integer.parseInt(f[5]),Long.parseLong(f[6]));'
with tempfile.TemporaryDirectory() as tmp:
    source = (sources / 'ExperienceProgress.java').read_text()
    if source.count(anchor) != 1:
        raise RuntimeError('Review the ledger reader before inserting the public handle diagnostic')
    instrumented = Path(tmp) / 'ExperienceProgress.java'
    instrumented.write_text(source.replace(anchor,anchor+lookup))
    subprocess.run([java/'javac','--release','11','-cp',args.classpath,'-d',tmp,
                    sources/'VaultPublicRoute.java',instrumented],check=True)
    subprocess.run([java/'java','-Xmx384m','-Dtrial.front=ROGUE','-Dtrial.partner=CLERIC',
                    '-Dtrial.resumeGame='+str(args.parent.resolve()),'-Dtrial.replayInputs='+str(args.inputs.resolve()),
                    '-Dtrial.recordInputs='+str(out/'requests.tsv'),'-Dtrial.saveGame='+str(out/'mapped.bundle'),
                    '-cp',tmp+os.pathsep+args.classpath,entry,'last','1105',str(len(original))],
                    cwd=root/'core/src/main/assets',check=True)
current = rows(out/'requests.tsv')
if len(current) != len(original) or any(a[:6]!=b[:6] or a[7:]!=b[7:] for a,b in zip(original,current)):
    raise RuntimeError('The action, state, seat, target or receipt changed')
print('Mapped',sum(a[6]!=b[6] for a,b in zip(original,current)),'of',len(current),flush=True)
subprocess.run([sys.executable,root/'scripts/compare-play-experience.py',args.classpath,
                '--seeds','1105','--policies','last','--front','ROGUE','--partner','CLERIC',
                '--resume-game',args.parent.resolve(),'--replay-inputs',out/'requests.tsv',
                '--budget',str(len(current)),'--save-game',out/'strict.bundle'],check=True)
