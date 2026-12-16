#!/usr/bin/env python3
"""Run independent actual normal starts with one test-only Mob class per JVM."""
import argparse
import hashlib
import json
import re
import os
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory

parser=argparse.ArgumentParser()
parser.add_argument('core_test_classpath', help='Absolute core test runtime classpath')
parser.add_argument('--budget', type=int, default=750)
parser.add_argument('--seeds', type=int, nargs='+', default=[581,1105])
parser.add_argument('--front', choices=('WARRIOR','MAGE','HUNTRESS','ROGUE','DUELIST','CLERIC'), default='WARRIOR')
parser.add_argument('--partner', choices=('WARRIOR','MAGE','HUNTRESS','ROGUE','DUELIST','CLERIC'), default='HUNTRESS')
parser.add_argument('--policies', nargs='+', choices=('last','split','each'), default=['last','split','each'])
meal = parser.add_mutually_exclusive_group()
meal.add_argument('--save-last-meal', action='store_true', help='Historical control: mask hunger for a single EAT entry.')
meal.add_argument('--split-meal', action='store_true', help='Defer EAT only, still count the old EAT entries.')
meal.add_argument('--count-meals', action='store_true', help='Reserve a single edible FOOD unit independently of horn charge.')
parser.add_argument('--meal-trace', action='store_true')
parser.add_argument('--prison-survey',choices=('east','west','north','south','nearest'))
parser.add_argument('--survey',choices=('east','west','north','south','nearest'))
parser.add_argument('--footwork',type=int,choices=range(128),metavar='0..127',
                    help='Compare a fixed Goo policy using the active player’s observations.')
parser.add_argument('--third-rally', choices=('off','trail','recall','pair'),default='off')
parser.add_argument('--delay-rally', action='store_true', help='Start the fourth-floor rally after eight local decisions.')
parser.add_argument('--campaign-guide', action='store_true', help='Preserve food and close on visible partners near known exits')
parser.add_argument('--stair-strategy', choices=('scout', 'wait', 'meet'),
                    help='Use known stairs and public frontiers. Wait extends safe pauses. Meet commits to the known stair.')
parser.add_argument('--avoid-outnumbered', action='store_true',
                    help='Withdraw from multiple visible nearby enemies when hurt and separated.')
parser.add_argument('--defensive-pair', action='store_true', help='Conserve the last cloak charge and keep the follower near its last directly observed partner.')
parser.add_argument('--screen-prison', action='store_true', help='Let a healthy cleric engage a visible opponent adjacent to the other hero in prison.')
safety = parser.add_mutually_exclusive_group()
for mode,percent in (('low',35),('half',50),('high',65)):
    safety.add_argument('--shelter-' + mode, dest='shelter', action='store_const', const=percent)
kit = parser.add_mutually_exclusive_group()
for hero in ('cleric','rogue'):
    for supply in ('leather','shuriken'):
        kit.add_argument('--' + hero + '-' + supply, dest='kit', action='store_const', const=hero.upper()+'-'+supply)
parser.add_argument('--keep-contact',action='store_true',help='Focus adjacent threats and wait up to three decisions for an approach.')
march = parser.add_mutually_exclusive_group()
for leader in ('cleric', 'rogue'):
    march.add_argument('--lead-' + leader, dest='march', action='store_const', const=leader.upper())
parser.add_argument('--escort-market', action='store_true', help='Follow the last visible partner to the first shop with a bounded detour.')
shop = parser.add_mutually_exclusive_group()
for plan in ('original', 'rogue', 'both'):
    shop.add_argument('--shop-' + plan, dest='shop_plan', action='store_const', const=plan)
parser.add_argument('--shop-supplies', action='store_true', help='Buy affordable visible food or an ankh through a real shop quote when safe.')
parser.add_argument('--retreat-cloaked', action='store_true', help='Let a wounded cloaked rogue retreat before breaking invisibility in prison.')
parser.add_argument('--avoid-bones', action='store_true', help='Step out of a dying skeleton’s blast and give a visible partner one turn to leave.')
parser.add_argument('--prison-pair', action='store_true', help='Save the cloak on ranged attacks and bless the cleric weapon when skeletons are visible in prison.')
parser.add_argument('--fight-from-water', action='store_true', help='Fight visible Goo from shallow water and bless the cleric’s weapon when possible.')
parser.add_argument('--wash-ooze', action='store_true', help='Use visible adjacent water to clear the original ooze status during the sewer boss fight.')
parser.add_argument('--ambush-goo', action='store_true', help='Cloak for adjacent strikes and reposition a wounded cleric behind the visible front line.')
parser.add_argument('--cover-goo', action='store_true', help='Keep a wounded cleric behind a visible partner and preserve direct ranged casts against Goo.')
parser.add_argument('--camp-goo', action='store_true', help='Spend up to 60 safe turns per seat recovering together before the sewer boss.')
parser.add_argument('--lure-goo', action='store_true', help='Draw visible Goo off healing water before returning to melee.')
parser.add_argument('--pincer',action='store_true',help='Keep contact with visible Goo and keep both routes out of the charge open.')
parser.add_argument('--turn-wide',action='store_true',help='When retreating from a charge prefer a wide flank over the shortest line.')
parser.add_argument('--counter',action='store_true',help='Use a last melee opportunity instead of walking into a charged blast.')
parser.add_argument('--face-goo', action='store_true', help='Close on visible Goo for a melee attack and withdraw from its public charge warning.')
parser.add_argument('--screen-wounded', action='store_true', help='Withdraw a wounded hero behind a directly visible living partner during the Goo fight.')
parser.add_argument('--approach-goo-together', action='store_true', help='Stay close to a directly visible partner while approaching the sewer boss.')
parser.add_argument('--focus-swarm', action='store_true', help='Finish adjacent threats before splitting another visible swarm with a melee attack.')
parser.add_argument('--hold-known-exit', action='store_true', help='Keep a personally observed exit as the destination while hungry, after handling food and enemies.')
parser.add_argument('--yield-skeleton', action='store_true', help='If critically hurt beside a visible ally, give ground to an approaching prison skeleton.')
parser.add_argument('--reserve-ration', action='store_true', help='Each seat buys at most one ration per floor, leaving the second for the other hero.')
parser.add_argument('--rest-at-shop', action='store_true', help='Pause to regenerate in the visible prison shop while fed and free of visible threats.')
parser.add_argument('--rest-together', action='store_true', help='Rest in sight of a living partner while fed and hurt, leaving as soon as an enemy appears.')
parser.add_argument('--save-floors', type=Path, help='Keep the first surviving arrival checkpoint on each new floor in this trial.')
parser.add_argument('--trace-stairs', action='store_true',
                    help='Record each active seat’s public stair observations after the first floor or at low health.')
parser.add_argument('--save-game', type=Path, help='Write one new isolated native game checkpoint after the trial.')
parser.add_argument('--resume-game', type=Path, help='Read a matching isolated native game checkpoint in a fresh JVM.')
trace=parser.add_mutually_exclusive_group()
trace.add_argument('--record-inputs',type=Path, help='Write every submitted public action and receipt, including stair consent, in a new TSV.')
trace.add_argument('--replay-inputs',type=Path, help='Submit the recorded actions in order, stopping at the request budget.')
parser.add_argument('--cleric-ankh',action='store_true',help='Leave the first visible shop ankh for the cleric while both seats remain alive.')
parser.add_argument('--guard-cleric',action='store_true',help='Prioritize a visible shop for the cleric and reserve tome charges for adjacent wounded encounters.')
parser.add_argument('--ward-approach', action='store_true', help='Cast Holy Ward on the cleric before approaching visible prison enemies.')
parser.add_argument('--recover-shop-pair',action='store_true',help='Pause in a quiet prison shop while wounded and in sight of the partner, and eat an owned ration if hungry.')
parser.add_argument('--withdraw-invisible', action='store_true', help='Keep concealment and move away from visible enemies when isolated in prison.')
parser.add_argument('--screen-swarm', action='store_true', help='Turn back toward last observed support when a separated scout first sees a prison swarm.')
parser.add_argument('--swarm-cover', action='store_true', help='Use visible narrower approaches against prison swarms.')
parser.add_argument('--corridor-after', type=int, help='Warm the public guide with the original inputs until this step, then avoid approaching a visible skeleton in the open.')
parser.add_argument('--follow-past-shop', action='store_true', help='Keep the rogue within sight of the cleric when leaving the visible prison shop.')
parser.add_argument('--guard-partner', action='store_true', help='Intercept an enemy visibly engaging the partner in prison.')
parser.add_argument('--entrance-rally', action='store_true', help='Rally at the known prison entrance before first contact with a missing partner.')
parser.add_argument('--withdraw-swarm', action='store_true', help='Use an owned cloak to disengage before the swarm surrounds a scout.')
parser.add_argument('--avoid-isolated-swarm', action='store_true', help='Withdraw the isolated cleric on first adjacent swarm contact using only observed tiles.')
parser.add_argument('--pair-exit', action='store_true', help='Hold a personally observed stair while a visible partner approaches.')
parser.add_argument('--flank-exit', action='store_true', help='Use another free stair neighbour if safer for the approaching ally.')
parser.add_argument('--escort-exit', action='store_true', help='Prefer visible safe steps toward a personally observed exit or a separated teammate.')
parser.add_argument('--adjacent-exit', action='store_true', help='Route to a visible stair neighbour, never onto a transition tile.')
parser.add_argument('--sewer-rally', choices=['meet','cover','recall'], help='Meet at the known fourth-floor entrance, cover a visible ally, or recall the most recent direct sighting from the parent run.')
parser.add_argument('--stand-crab', action='store_true', help='Fight a single adjacent visible crab when moving away would leave the lone cleric within its reach.')
parser.add_argument('--yield-swarm', action='store_true', help='Step out of reach at low health beside a visible partner.')
args=parser.parse_args()
if (args.record_inputs or args.replay_inputs) and (len(args.seeds)!=1 or args.policies!=['last'] or not args.save_game):
    parser.error('An action ledger requires one normal last-hit run and a new --save-game.')
if (args.save_game or args.resume_game or args.save_floors) and (len(args.seeds)!=1 or args.policies!=['last']):
    parser.error('A campaign checkpoint requires a single seed and the last-hit policy.')
root=Path(__file__).resolve().parents[1]
java_bin=Path(os.environ['JAVA_HOME'])/'bin'
trial='com.shatteredpixel.shatteredpixeldungeon.lan.ExperienceProgress'
with TemporaryDirectory() as tmp:
    work=Path(tmp)
    mob=(root/'core/src/main/java/com/shatteredpixel/shatteredpixeldungeon/actors/mobs/Mob.java').read_text()
    change='recipient.earnExp(exp, getClass());'
    if mob.count(change)!=1:
        raise ValueError('Review the current native XP award site')
    source=work/'Mob.java'
    source.write_text(mob.replace(change,trial+'.award(this, recipient, exp);'))
    verify=root/'scripts/verification'
    subprocess.run([java_bin/'javac','-cp',args.core_test_classpath,'-d',tmp,source,
                    verify/'VaultPublicRoute.java',verify/'ExperienceProgress.java'],check=True)
    guide_options = ['-Dtrial.thirdRally='+args.third_rally]
    if args.prison_survey:
        guide_options.append('-Dtrial.prisonSurvey='+args.prison_survey)
    if args.survey:
        guide_options.append('-Dtrial.survey='+args.survey)
    if args.footwork is not None:
        guide_options.append('-Dtrial.footwork='+str(args.footwork))
    if args.record_inputs:
        guide_options.append('-Dtrial.recordInputs='+str(args.record_inputs.resolve()))
    if args.replay_inputs:
        guide_options.append('-Dtrial.replayInputs='+str(args.replay_inputs.resolve()))
    if args.cleric_ankh:
        guide_options.append('-Dtrial.clericAnkh=true')
    if args.corridor_after is not None:
        guide_options.append(f'-Dtrial.corridorAfter={args.corridor_after}')
    if args.follow_past_shop:
        guide_options.append('-Dtrial.followPastShop=true')
    if args.guard_partner:
        guide_options.append('-Dtrial.guardPartner=true')
    if args.ambush_goo:
        guide_options.extend(['-Dtrial.ambushGoo=true', '-Dtrial.coverGoo=true'])
    if args.meal_trace:
        guide_options.append('-Dtrial.mealTrace=true')
    if args.delay_rally:
        guide_options.append('-Dtrial.delayRally=true')
    if args.count_meals or args.split_meal:
        guide_options.append('-Dtrial.meals='+('units' if args.count_meals else 'split'))
    if args.save_last_meal:
        guide_options.append('-Dtrial.saveLastMeal=true')
    if args.escort_exit:
        guide_options.append('-Dtrial.escortExit=true')
    if args.pair_exit or args.flank_exit:
        guide_options.append('-Dtrial.pairExit=true')
        if args.flank_exit:
            guide_options.append('-Dtrial.flankExit=true')
    if args.adjacent_exit or args.escort_exit or args.pair_exit or args.flank_exit:
        guide_options.append('-Dtrial.adjacentExit=true')
    if args.entrance_rally:
        guide_options.append('-Dtrial.entranceRally=true')
    if args.avoid_isolated_swarm:
        guide_options.append('-Dtrial.avoidIsolatedSwarm=true')
    if args.sewer_rally:
        guide_options.append('-Dtrial.sewerRally='+args.sewer_rally)
        if args.sewer_rally=='recall':
            # Accept only public sightings BEFORE the exact saved prefix, never the end of the old run.
            if not args.resume_game:
                parser.error('recall requires a checkpoint with public history')
            parent=args.resume_game
            prefix=json.loads(parent.with_suffix('.manifest.json').read_text())
            history=parent.with_suffix('.history')
            def checked(path,digest):
                data=path.read_bytes()
                if hashlib.sha256(data).hexdigest()!=digest:
                    raise ValueError('History digest mismatch: '+path.name)
                return data
            checked(parent,prefix['checkpoint']['sha256'])
            recorded=json.loads(checked(history/'manifest.json',prefix['source_manifest_sha256']))
            ledger=checked(history/'inputs.tsv',recorded['inputs_sha256'])
            if prefix['inputs_sha256']!=recorded['inputs_sha256'] or prefix['submitted']>len(ledger.splitlines()):
                raise ValueError('Checkpoint refers to a different input stream')
            history_text=checked(history/'public.log',recorded['public_log_sha256']).decode()
            latest={}
            for match in re.finditer(r'^EXIT_VIEW n=(\d+) depth=4 seat=([01]) pos=\d+ known=-?\d+ visible=\w+ near=\w+ ally=(\d+) ',history_text,re.M):
                step,seat,ally=map(int,match.groups())
                if step>=prefix['submitted']: break
                latest[seat]=(step,ally)
            for seat,(step,cell) in sorted(latest.items()):
                guide_options.append(f'-Dtrial.observedAlly{seat}={cell}')
                print(f'PUBLIC_MEMORY seat={seat} observed={step} ally={cell}',flush=True)
    if args.stand_crab:
        guide_options.append('-Dtrial.standCrab=true')
    if args.yield_swarm:
        guide_options.append('-Dtrial.yieldSwarm=true')
    if args.withdraw_swarm:
        guide_options.append('-Dtrial.withdrawSwarm=true')
    if args.swarm_cover:
        guide_options.append('-Dtrial.swarmCover=true')
    if args.screen_swarm:
        guide_options.append('-Dtrial.screenSwarm=true')
    if args.withdraw_invisible:
        guide_options.append('-Dtrial.withdrawInvisible=true')
    if args.recover_shop_pair:
        guide_options.append('-Dtrial.recoverShopPair=true')
    if args.ward_approach:
        guide_options.append('-Dtrial.wardApproach=true')
    if args.guard_cleric:
        guide_options.append('-Dtrial.guardCleric=true')
    if args.stair_strategy is not None:
        guide_options.extend(('-Dtrial.stairRendezvous=true', '-Dtrial.frontierGuide=true'))
        if args.stair_strategy in ('wait', 'meet'):
            guide_options.append('-Dtrial.waitAtVisibleExit=true')
        if args.stair_strategy == 'meet':
            guide_options.append('-Dtrial.meetOnStair=true')
    if args.avoid_outnumbered:
        guide_options.append('-Dtrial.avoidOutnumbered=true')
    if args.defensive_pair:
        guide_options.append('-Dtrial.defensivePair=true')
    if args.screen_prison:
        guide_options.append('-Dtrial.screenPrison=true')
    if args.shop_supplies:
        guide_options.append('-Dtrial.shopSupplies=true')
    if args.retreat_cloaked:
        guide_options.append('-Dtrial.retreatCloaked=true')
    if args.avoid_bones:
        guide_options.append('-Dtrial.avoidBones=true')
    if args.prison_pair:
        guide_options.append('-Dtrial.prisonPair=true')
    if args.fight_from_water:
        guide_options.extend(('-Dtrial.fightFromWater=true', '-Dtrial.faceGoo=true'))
    if args.wash_ooze:
        guide_options.append('-Dtrial.washOoze=true')
    if args.cover_goo:
        guide_options.extend(('-Dtrial.coverGoo=true','-Dtrial.faceGoo=true'))
    if args.camp_goo:
        guide_options.append('-Dtrial.campGoo=true')
    if args.lure_goo:
        guide_options.append('-Dtrial.lureGoo=true')
    if args.screen_wounded:
        guide_options.append('-Dtrial.screenWounded=true')
    if args.approach_goo_together:
        guide_options.append('-Dtrial.approachTogether=true')
    if args.focus_swarm:
        guide_options.append('-Dtrial.focusSwarm=true')
    for arg, prop in ((args.pincer,'pincer'), (args.turn_wide,'wide'), (args.counter,'counter')):
        if arg: guide_options.append('-Dtrial.'+prop+'=true')
    if args.face_goo or args.lure_goo or args.camp_goo or args.wash_ooze or args.screen_wounded:
        guide_options.append('-Dtrial.faceGoo=true')
    if args.hold_known_exit:
        guide_options.append('-Dtrial.holdKnownExit=true')
    if args.yield_skeleton:
        guide_options.append('-Dtrial.yieldSkeleton=true')
    if args.shelter:
        guide_options.append('-Dtrial.shelter=' + str(args.shelter))
    if args.kit:
        guide_options.append('-Dtrial.kit=' + args.kit)
    if args.keep_contact:
        guide_options.append('-Dtrial.keepContact=true')
    if args.march:
        guide_options.append('-Dtrial.march=' + args.march)
    if args.escort_market:
        guide_options.append('-Dtrial.escortMarket=true')
    if args.shop_plan:
        guide_options.append('-Dtrial.purchase=' + args.shop_plan)
    if args.reserve_ration:
        guide_options.append('-Dtrial.reserveRation=true')
    if args.rest_at_shop:
        guide_options.append('-Dtrial.restAtShop=true')
    if args.rest_together:
        guide_options.append('-Dtrial.restTogether=true')
    if args.save_floors:
        args.save_floors.mkdir(parents=True, exist_ok=True)
        guide_options.append('-Dtrial.saveFloors='+str(args.save_floors.resolve()))
    if args.trace_stairs:
        guide_options.extend(('-Dtrial.traceRecovery=true', '-Dtrial.traceStairs=true'))
    if args.resume_game:
        guide_options.append('-Dtrial.resumeGame='+str(args.resume_game.resolve()))
    if args.save_game:
        guide_options.append('-Dtrial.saveGame='+str(args.save_game.resolve()))
    for seed in args.seeds:
        for policy in args.policies:
            subprocess.run([java_bin/'java','-Xmx384m',*guide_options,'-Dtrial.campaignGuide='+str(args.campaign_guide or args.stair_strategy is not None).lower(),'-Dtrial.front='+args.front,'-Dtrial.partner='+args.partner,'-cp',tmp+os.pathsep+args.core_test_classpath,
                            trial,policy,str(seed),str(args.budget)],cwd=root/'core/src/main/assets',check=True)
