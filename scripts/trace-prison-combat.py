#!/usr/bin/env python3
"""Instrument a replay classpath, never a live player or a guide. Check canonical end state."""
import argparse, csv, gzip, hashlib, json, re, subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = 'com.shatteredpixel.shatteredpixeldungeon'


def compile_trace(cp, out, source=None, exposure=False):
    out.mkdir(parents=True)
    sources = {}
    for path in ('actors/Actor', 'actors/Char', 'actors/mobs/Skeleton', 'actors/mobs/Swarm', 'actors/mobs/Mob', 'actors/mobs/Tengu', 'actors/mobs/DM100', 'actors/mobs/Guard'):
        src = ROOT / 'core/src/main/java' / PKG.replace('.', '/') / (path + '.java')
        sources[src.name] = src.read_text() if source is None else subprocess.check_output(
            ['git', 'show', source + ':' + src.relative_to(ROOT).as_posix()], cwd=ROOT, text=True)
    guide = ROOT / 'scripts/verification'
    sources['ExperienceProgress.java'] = (guide / 'ExperienceProgress.java').read_text()

    def hook(cls, line, before='', after=''):
        name = cls + '.java'
        src = sources[name]
        if src.count(line) != 1:
            raise ValueError(line)
        sources[name] = src.replace(line, before + '\n' + line + '\n' + after)
    hook('Actor', 'private static float now = 0;', after="""
    public static int traceId(Object o){ return o instanceof Actor ? ((Actor)o).id : -1; }
    public static void trace(Object... row) {
        StringBuilder b=new StringBuilder("TRACE");
        for(Object a:row)b.append(' ').append(a);
        System.out.println(b);
    }
    """)
    if source is None:
        hook('DM100', 'if (hit( this, enemy, true )) {',
             'trace("DM_RAY", traceId(this), pos, traceId(enemy), enemy.pos, enemy.HP, Dungeon.level.distance(pos,enemy.pos));')
        hook('DM100', 'enemy.damage( dmg, new LightningBolt() );',
             'trace("DM_CONNECT", traceId(this), traceId(enemy), dmg, enemy.HP);',
             'trace("DM_FINAL", traceId(this), traceId(enemy), enemy.HP);')
        hook('Guard', 'enemy.pos = pullPos;',
             'trace("CHAIN", traceId(this), pos, traceId(enemy), enemy.pos, pullPos);')
    if exposure:
        # After the previous action, before advancing the clock. The native line
        # check only projects a ray. No second attack, detection or damage roll.
        hook('Tengu', 'public class Tengu extends Mob {', after="""
            public static void sampleWindow(float dt) {
                if (Dungeon.coop == null || Dungeon.depth != 10 || dt <= 0) return;
                for (Mob mob : Dungeon.level.mobs) if (mob instanceof Tengu && mob.HP > 0) {
                    Tengu boss = (Tengu)mob;
                    for (int i=0; i<2; ++i) {
                        Char hero = Dungeon.coop.hero(i);
                        if (hero.HP>0) trace("LANE", dt, i, Dungeon.level.distance(boss.pos,hero.pos),
                            boss.canAttack(hero), hero.invisible>0);
                    }
                }
            }
        """)
        hook('Actor', 'now = current.time;', before="""
            com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Tengu.sampleWindow(current.time-now);
        """)
    hook('Actor', 'doNext = acting.act();', 'trace("RUN",now,acting.id,acting.getClass().getSimpleName());')
    # Sample variables at their original evaluation sites. Never roll a second attack.
    hook('Char', 'float defStat = defender.defenseSkill( attacker );', after="""
        if (attacker instanceof com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Tengu && defender instanceof Hero)
            trace("AIM", Dungeon.coop.hero(0)==defender?0:1, attacker.pos, defender.pos,
                Dungeon.level.distance(attacker.pos, defender.pos), acuStat, defStat, defender.HP, Actor.now());
    """)
    hook('Char', 'dmg = damageRoll();', after="""
        if (this instanceof com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Tengu && enemy instanceof Hero)
            trace("DIRECT", Dungeon.coop.hero(0)==enemy?0:1, dmg, dr);
    """)
    hook('Char', 'enemy.damage( effectiveDamage, this );', after="""
        if (this instanceof com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Tengu && enemy instanceof Hero)
            trace("AFTER", Dungeon.coop.hero(0)==enemy?0:1, effectiveDamage, enemy.HP);
    """)
    hook('Char', 'int effectiveDamage = enemy.defenseProc( this, Math.round(dmg) );',
         'trace("HIT",traceId(this),traceId(enemy),Math.round(dmg),dr);')
    hook('Char', 'HP -= dmg;', after="""
        if (this instanceof Hero) {
            StringBuilder effects = new StringBuilder();
            for(Buff b:buffs()) effects.append(b.getClass().getSimpleName()).append(',');
            trace("AT_IMPACT", Dungeon.coop.hero(0).invisible, Dungeon.coop.hero(1).invisible,
                    Actor.now(), Dungeon.coop.hero(0).pos, Dungeon.coop.hero(1).pos);
            trace("LOSS", Dungeon.coop.hero(0)==this ? 0 : 1, beforeHit, HP, shielded,
                src==null ? "unknown" : src.getClass().getSimpleName(),traceId(src),pos,effects);
        }
    """)
    hook('Mob', 'recipient.earnExp(exp, getClass());',
         'trace("KILL",getClass().getSimpleName(),traceId(this),maxLvl,Dungeon.coop.hero(0)==recipient?0:1,recipient.lvl,recipient.exp,exp);',
         'trace("EARNED",recipient.lvl,recipient.exp,recipient.HT);')
    hook('Tengu', 'int newBracket =  HP / hpBracket;',
         'trace("BOSS",traceId(this),pos,HP,HT,src==null?"unknown":src.getClass().getSimpleName());')
    hook('Skeleton', 'ch.damage( damage, this );',
         'trace("BLAST",traceId(this),pos,traceId(ch),ch.pos,damage);')
    hook('Skeleton', 'int damage = Math.round(Random.NormalIntRange(6, 12));',
         after='trace("ROLL",traceId(this),traceId(ch),damage);')
    hook('Swarm', 'HP -= clone.HP;', after='trace("SPLIT",traceId(this),traceId(clone),pos,clone.pos,HP,clone.HP,SPLIT_DELAY);')
    hook('ExperienceProgress', 'if (++seq[seat]!=Long.parseLong(f[1]) || current.source.version!=Long.parseLong(f[2])',
         """com.shatteredpixel.shatteredpixeldungeon.actors.Actor.trace("INPUT",count,seat,f[3],f[4],f[5],current.pos,current.hp,current.ally,current.monsters,"width="+current.width);""")
    # Test JVM only. Capture the original calculation before armor and barrier,
    # including tracker identity. Neither accessor rolls damage or creates IDs.
    hook('Char', 'damage -= Random.NormalIntRange(min, 2*min);',
         'int beforeLight=damage;', """
        trace("LIGHT",Dungeon.coop.hero(0)==this?0:1,traceId(enemy),shield.object,
                shield.cooldown(),min-1,beforeLight,Math.max(damage,0));""")
    hook('Char', 'int effectiveDamage = enemy.defenseProc( this, Math.round(dmg) );', after="""
        if (this instanceof com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Tengu && enemy instanceof Hero) {
            var guard=enemy.buff(ShieldOfLight.ShieldOfLightTracker.class);
            trace("MITIGATION", Dungeon.coop.hero(0)==enemy?0:1,traceId(this),Math.round(dmg),
                    effectiveDamage,dr,guard==null?-1:guard.object,guard==null?0:guard.cooldown());
        }""")
    hook('Char','Hero priest = light.caster();',after="""
        trace("MARK",traceId(enemy),traceId(this),traceId(priest),
                this instanceof Hero ? ((Hero)this).pointsInTalent(Talent.SEARING_LIGHT):0);""")
    hook('Mob','boolean enemyInFOV = enemy != null && enemy.isAlive() && fieldOfView[enemy.pos] && enemy.invisible <= 0;',
         """if (Dungeon.coop!=null && Dungeon.depth>=6 && Dungeon.depth<=10)
            trace("FOCUS",traceId(this),getClass().getSimpleName(),pos,
                enemy==null?-1:enemy==Dungeon.coop.hero(0)?0:enemy==Dungeon.coop.hero(1)?1:2,
                Dungeon.coop.hero(0).invisible,Dungeon.coop.hero(1).invisible,Actor.now());""")
    files = []
    for name, text in sources.items():
        target = out / name
        target.write_text(text)
        files.append(target)
    subprocess.run(['javac','--release','11','-cp',cp,'-d',out,*files,
                    guide/'VaultPublicRoute.java',guide/'ComboSlots.java'],check=True)


def digest(path):
    data = json.loads(gzip.decompress(path.read_bytes()))
    return hashlib.sha256(json.dumps(data, ensure_ascii=False, sort_keys=True, separators=(',', ':')).encode()).hexdigest()


def run(cp, classes, parent, ledger, folder, reference):
    folder.mkdir(parents=True)
    target = folder / 'replayed.bundle'
    with (folder/'trace.log').open('x') as f:
        subprocess.run(['java','-Xmx384m','-cp',str(classes)+':'+cp,'-Dtrial.front=ROGUE','-Dtrial.partner=CLERIC',
            '-Dtrial.resumeGame='+str(parent),'-Dtrial.replayInputs='+str(ledger),'-Dtrial.saveGame='+str(target),
            PKG+'.lan.ExperienceProgress','last','1105',str(len(ledger.read_text().splitlines()))],
            check=True,cwd=ROOT/'core/src/main/assets',stdout=f,stderr=subprocess.STDOUT)
    if digest(target)!=reference:
        raise ValueError('Divergence '+str(folder))
    print('MATCH',folder.name,reference,flush=True)


if __name__=='__main__':
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument('cp')
    ap.add_argument('archive',type=Path)
    ap.add_argument('out',type=Path)
    ap.add_argument('--current',nargs='+',metavar='COHORT',
                    help='Replay named campaign subdirectories with the current engine, using local parent basenames')
    args=ap.parse_args()
    base=args.archive.resolve()
    out=args.out.resolve()
    if args.current:
        compile_trace(args.cp,out/'classes')
        for name in args.current:
            batch=base/name
            inputs=sorted(batch.glob('*/inputs.tsv'))
            if not inputs:
                raise ValueError(batch)
            for ledger in inputs:
                trial=ledger.parent
                resume=re.search(r'-Dtrial.resumeGame=(\S+)',(trial/'args.log').read_text())
                parent=base/Path(resume[1]).name
                reference=digest(trial/'end.bundle')
                run(args.cp,out/'classes',parent,ledger,out/(batch.name+'_'+trial.name),reference)
        raise SystemExit()
    compile_trace(args.cp,out/'classes','14370111721ef35d8ba965fdc345fb80d0587cd9')
    seen=set()
    with (base/'checks/extra-ledgers.tsv').open() as f:
        for r in csv.DictReader(f, delimiter='\t'):
            key=r['parentCanonical'],r['ledger']
            if key in seen:
                continue
            seen.add(key)
            parent=base/'campaign'/r['parent']
            ledger=base/r['batch']/r['run']/'inputs.tsv'
            if digest(parent)!=key[0] or hashlib.sha256(ledger.read_bytes()).hexdigest()!=key[1]:
                raise ValueError(r['run'])
            run(args.cp,out/'classes',parent,ledger,out/r['run'],r['final_canonical'])
