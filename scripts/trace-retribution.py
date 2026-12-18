#!/usr/bin/env python3
"""Instrument an isolated copy of ScrollOfRetribution. Check against uninstrumented saves."""
from pathlib import Path
import argparse
import subprocess
import os
import runpy

PACKAGE = 'com.shatteredpixel.shatteredpixeldungeon'
HERE = Path(__file__).resolve().parent
SOURCE = Path('core/src/main/java')/PACKAGE.replace('.', '/')/'items/scrolls/ScrollOfRetribution.java'
OBSERVE = r"""
    // Read allocated IDs. Actor.id() would allocate an ID on an unregistered actor.
    private static int readId(Object obj, String field) {
        try {
            var f = com.shatteredpixel.shatteredpixeldungeon.actors.Actor.class.getDeclaredField(field);
            f.setAccessible(true);
            return f.getInt(obj);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }
    private static void audit(String phase, com.shatteredpixel.shatteredpixeldungeon.actors.Char ch) {
        var blind = ch.buff(Blindness.class);
        System.out.printf("ORDER %s %s %d cell=%d hp=%d max=%d immune=%b blind=%d next=%d world=%s%n",
                phase,ch.getClass().getSimpleName(),readId(ch,"id"),ch.pos,ch.HP,ch.HT,
                ch.isImmune(Blindness.class),blind==null?0:readId(blind,"id"),readId(null,"nextID"),
                java.util.Arrays.toString(com.watabou.utils.Random.worldState()));
    }
"""


def main(a):
    d = a.out.resolve()
    d.mkdir(parents=True)
    source = (a.checkout/SOURCE).read_text()
    anchors = [
        ('public class ScrollOfRetribution extends Scroll {', OBSERVE),
        ('for (Mob mob : targets){', '\n            audit("before",mob);'),
        ('Buff.prolong(mob, Blindness.class, Blindness.DURATION);\n\t\t\t}', '\n            audit("after",mob);'),
        ('Buff.prolong(reader, Blindness.class, Blindness.DURATION);','\n        audit("caster",reader);')]
    for anchor, insertion in anchors:
        if source.count(anchor) != 1:
            raise ValueError(anchor)
        source = source.replace(anchor, anchor+insertion)
    path = d/SOURCE.name
    path.write_text(source)
    cp = os.pathsep.join(str(Path(p).resolve()) for p in a.cp.split(os.pathsep))
    subprocess.run(['javac','--release','11','-cp',cp,'-d',d,path,
                    *(HERE/'verification'/(name+'.java') for name in
                      ('RepeatCampaign','VaultPublicRoute','ExperienceProgress','ComboSlots'))],check=True)
    with (d/'events.log').open('x') as stream:
        subprocess.run(['java','-Xmx400m','-cp',str(d)+os.pathsep+cp,PACKAGE+'.lan.RepeatCampaign',
                        a.build,a.parent.resolve(),a.inputs.resolve(),d/'result',str(a.repeats)],
                       cwd=a.checkout/'core/src/main/assets',stdout=stream,stderr=subprocess.STDOUT,check=True)
    describe = runpy.run_path(str(HERE/'campaign-checkpoint.py'))['describe']
    expected = {describe(ref)['canonical'] for ref in a.reference}
    for f in sorted(d.glob('result-*.bundle')):
        sha = describe(f)['canonical']
        print(f.name,sha)
        if sha not in expected:
            raise ValueError('Unexpected trace state')


if __name__=='__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('checkout', type=Path)
    p.add_argument('build')
    p.add_argument('cp')
    p.add_argument('parent', type=Path)
    p.add_argument('inputs', type=Path)
    p.add_argument('out', type=Path)
    p.add_argument('reference', type=Path, nargs='+')
    p.add_argument('--repeats', type=int, default=4)
    main(p.parse_args())
