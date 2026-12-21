package com.shatteredpixel.shatteredpixeldungeon.lan;

import com.shatteredpixel.shatteredpixeldungeon.*;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.food.Food;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfHealing;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfUpgrade;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.watabou.utils.Random;
import java.util.UUID;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import com.watabou.utils.Bundle;

/** Test classpath only. The input chooser sees the same seat projection as an ordinary client. */
public final class ExperienceProgress {
    private final static int[] granted = new int[2];
    private static int remainderSeat;
    private static String policy;

    /** Called instead of the single earnExp line in the isolated JVM's compiled Mob copy. */
    public static void award(Mob mob, Hero killer, int nativeAmount) {
        CoopSession game=Dungeon.coop;
        if (game==null || policy.equals("last")) {
            killer.earnExp(nativeAmount,mob.getClass());
            if (game!=null) granted[killer==game.hero(0)?0:1]+=nativeAmount;
            return;
        }
        boolean[] eligible=new boolean[2];
        for (int s=0;s<2;s++) eligible[s]=game.life(s)==CoopSession.Life.ALIVE && game.hero(s).lvl<=mob.maxLvl;
        int count=(eligible[0]?1:0)+(eligible[1]?1:0);
        if (count==0) return;
        int pool=mob.EXP;
        for (int s=0;s<2;s++) {
            if (!eligible[s]) continue;
            int amount=policy.equals("each") ? pool : pool/count;
            if (policy.equals("split") && count==2 && pool%2==1 && s==remainderSeat) amount++;
            game.hero(s).earnExp(amount,mob.getClass());
            granted[s]+=amount;
        }
        if (policy.equals("split") && count==2 && pool%2==1) remainderSeat=1-remainderSeat;
    }

    private static PublicDungeon view(DisplayReplica replica,RoomSync room,int seat) throws Exception {
        replica.refresh(command -> {
            String[] f=command.split(" ");
            return f[0].equals("SYNC") ? room.sync(seat,Long.parseLong(f[1]),f[2])
                    : room.part(seat,Long.parseLong(f[1]),Integer.parseInt(f[2]));
        });
        return new PublicDungeon(replica.image());
    }

    private static java.io.BufferedWriter inputLog;

    private static String send(RoomSync room,PublicDungeon v,int seat,long player,long seq,VaultPublicRoute.Input input) throws java.io.IOException {
        String[] action={"","","","",Long.toString(player),Integer.toString(seat),
                v.source.rows.get("self").split(",")[0],Long.toString(seq),Long.toString(v.source.version),
                v.source.rows.get("turn"),input.action,Integer.toString(input.cell),Long.toString(input.item)};
        if (Boolean.getBoolean("trial.telemetry")) {
            // Recorded after the choice. Never returned to a guide or to a client.
            System.out.printf("SAMPLE\t%s\t%s\t%d\t%s\t%s\t%d\t%s\t%s",v.source.version,action[9],seat,
                    input.action,com.shatteredpixel.shatteredpixeldungeon.actors.Actor.now(),v.depth,v.pos,v.monsters);
            for(int s=0;s<2;s++) {
                Hero actor=Dungeon.coop.hero(s);
                var clock=actor.buff(com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Hunger.class);
                var item=actor.belongings.artifact;
                System.out.printf("\t%d\t%d\t%d\t%d\t%d\t%d\t%s",actor.HP,actor.HT,actor.lvl,actor.exp,actor.STR,
                        clock==null?-1:clock.hunger(),item==null?"-":item.status());
            }
            System.out.println();
        }
        String response=room.action(seat,action);
        if (Boolean.getBoolean("trial.telemetry")) System.out.println("RECEIPT "+response);
        String status=response.substring(response.lastIndexOf(' ')+1);
        if (inputLog!=null) {
            inputLog.write(String.join("\t",action[5],action[7],action[8],action[9],
                    action[10],action[11],action[12],status));
            inputLog.newLine();
        }
        return status;
    }

    private static void play(int seed,int budget) throws Exception {
        HeroClass front=HeroClass.valueOf(System.getProperty("trial.front","WARRIOR"));
        HeroClass partner=HeroClass.valueOf(System.getProperty("trial.partner","HUNTRESS"));
        String prior=System.getProperty("trial.resumeGame");
        CoopSession initial;
        if (prior==null) {
            initial=CoopSession.open(seed,1,front);
        } else {
            try (var stream=Files.newInputStream(Path.of(prior))) {
                initial=CoopSession.restore(Bundle.read(stream));
            }
        }
        try (CoopSession game=initial) {
            if (prior==null) {
                game.join(2,partner);
                Random.pushGenerator(seed);
            } else if (Dungeon.seed!=seed || Dungeon.branch!=0 || game.hero(0).heroClass!=front
                    || game.hero(1).heroClass!=partner || !"last".equals(policy)) {
                throw new IllegalArgumentException("Expected the same normal seed, classes, and last-hit XP policy");
            }
            if (Boolean.getBoolean("trial.normal")) {
                if (!"last".equals(policy) || !Boolean.getBoolean("trial.completedIntro") || SPDSettings.intro()
                        || Dungeon.challenges!=0) throw new IllegalArgumentException("Normal profile mismatch");
                System.out.printf("PROFILE seed=%d game=%s challenges=%d holiday=%s zone=%s completedIntro=true new=%s%n",
                    seed,BuildRevision.ID,Dungeon.challenges,com.shatteredpixel.shatteredpixeldungeon.utils.Holiday.getCurrentHoliday(),
                    java.util.TimeZone.getDefault().getID(),prior==null);
                // A copy of the unmodified room at creation, before the first client input.
                String start=System.getProperty("trial.initialSave");
                if (prior==null && start!=null) try (var stream=Files.newOutputStream(Path.of(start),StandardOpenOption.CREATE_NEW)) {
                    if (!Bundle.write(game.checkpoint(),stream)) throw new java.io.IOException("Initial campaign save failed");
                }
            }
            UUID uuid=UUID.randomUUID();
            RoomSync room=new RoomSync(uuid,game);
            DisplayReplica[] clients={new DisplayReplica(uuid,0),new DisplayReplica(uuid,1)};
            VaultPublicRoute.Guide[] guides={new VaultPublicRoute.Guide(),new VaultPublicRoute.Guide()};
            System.out.println("ENGINE_BUILD "+BuildRevision.ID);
            long[] seq={0,0};
            String replay=System.getProperty("trial.replayInputs");
            if (replay!=null) {
                int count=0, confirmed=0;
                int lastBothAlive = game.life(0)==CoopSession.Life.ALIVE && game.life(1)==CoopSession.Life.ALIVE ? 0 : -1;
                try (var reader=Files.newBufferedReader(Path.of(replay))) {
                    for (String line; count<budget && (line=reader.readLine())!=null; count++) {
                        String[] f=line.split("\t",-1);
                        if (f.length!=8) throw new IllegalArgumentException("Invalid recorded input "+count);
                        int seat=Integer.parseInt(f[0]);
                        PublicDungeon current=view(clients[seat],room,seat);
                        if (++seq[seat]!=Long.parseLong(f[1]) || current.source.version!=Long.parseLong(f[2])
                                || !current.source.rows.get("turn").equals(f[3]))
                            throw new IllegalStateException("Replay offer diverged at request "+count);
                        var input=new VaultPublicRoute.Input(f[4],Integer.parseInt(f[5]),Long.parseLong(f[6]));
                        if (Boolean.getBoolean("trial.traceLedger")) {
                            // Log only the public state returned to the seat submitting this action.
                            System.out.printf("PUBLIC %d %d %d %d %d %d %d %b %b %b %s %s%n",
                                    count,seat,current.depth,current.pos,current.hp,current.ally,current.stair,
                                    current.buffs.contains(com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator.STARVATION),
                                    current.belongings.stream().anyMatch(i->current.actions(i).contains("EAT")),
                                    current.belongings.stream().anyMatch(i->i.kind.equals("HEALING") && current.actions(i).contains("DRINK")),
                                    input.action,current.monsters);
                        }
                        String result=send(room,current,seat,game.player(seat),seq[seat],input);
                        if (!result.equals(f[7])) throw new IllegalStateException("Replay receipt diverged at request "+count+" "+input+" expected="+f[7]+" got="+result);
                        if (game.life(0)==CoopSession.Life.ALIVE && game.life(1)==CoopSession.Life.ALIVE)
                            lastBothAlive=count+1;
                        if (result.equals("APPLIED") || result.equals("PARTY_DEFEATED")) confirmed++;
                    }
                }
                try (var stream=Files.newOutputStream(Path.of(System.getProperty("trial.saveGame")),StandardOpenOption.CREATE_NEW)) {
                    if (!Bundle.write(game.checkpoint(),stream)) throw new java.io.IOException("Could not save replay");
                }
                System.out.println("LAST_BOTH_ALIVE_PREFIX "+lastBothAlive);
                System.out.printf("REPLAY requests=%d confirmed=%d depth=%d hp=%d/%d%n",
                        count,confirmed,Dungeon.depth,game.hero(0).HP,game.hero(1).HP);
                return;
            }
            int acted=0,depth=1,down=0;
            java.util.Set<String> declined=new java.util.HashSet<>();
            java.util.Map<String,Integer> abilityUse=new java.util.TreeMap<>();
            int[] investments={0,0}, afterExitMoves={0,0}, nearExit={0,0};
            int consents=0, declinedStairs=0, traveled=0;
            int[] moveTotals=new int[2], repeats=new int[2], firstExit={-1,-1}, gateSignals=new int[2], firstPoints={-1,-1}, frontiers=new int[2], exitSeen={-1,-1};
            java.util.List<java.util.Set<String>> walked=java.util.Arrays.asList(new java.util.HashSet<>(),new java.util.HashSet<>());
            boolean[] wasDown={false,false};
            PublicDungeon[] lastObservation=new PublicDungeon[2];
            String result="budget";
            boolean defensivePair=Boolean.getBoolean("trial.defensivePair");
            String third=System.getProperty("trial.thirdRally","off");
            boolean tracePolicy=Boolean.getBoolean("trial.mealTrace");
            if(tracePolicy) System.out.printf("POLICY third=%s face=%b cover=%b screen=%b ambush=%b%n",
                    third,Boolean.getBoolean("trial.faceGoo"),Boolean.getBoolean("trial.coverGoo"),
                    Boolean.getBoolean("trial.screenWounded"),Boolean.getBoolean("trial.ambushGoo"));
            int highestArrival=Dungeon.depth;
            for (int n=0;n<budget;++n) {
                if (game.activeSeat()<0) {result=game.defeated()?"defeat":"stopped"; break;}
                int seat=game.activeSeat();
                PublicDungeon v=view(clients[seat],room,seat);
                lastObservation[seat]=v;
                if (depth!=v.depth) {
                    depth=v.depth;
                    if (depth>highestArrival && game.life(0)==CoopSession.Life.ALIVE && game.life(1)==CoopSession.Life.ALIVE) {
                        highestArrival=depth;
                        String directory=System.getProperty("trial.saveFloors");
                        if (directory!=null) {
                            Path out=Path.of(directory,"normal-"+seed+"-depth"+depth+".bundle");
                            try (var stream=Files.newOutputStream(out,StandardOpenOption.CREATE_NEW)) {
                                if (!Bundle.write(game.checkpoint(),stream)) throw new java.io.IOException("Could not save arrival");
                            }
                            System.out.printf("SURVIVING_ARRIVAL depth=%d input=%d confirmed=%d hp=%d/%d%n",
                                    depth,n,acted,game.hero(0).HP,game.hero(1).HP);
                        }
                    }
                    guides[0]=new VaultPublicRoute.Guide();
                    guides[1]=new VaultPublicRoute.Guide();
                }
                VaultPublicRoute.Input input=guides[seat].choose(v);
                var baseChoice=input;
                if (defensivePair && seat==1) input=guides[seat].followVisiblePartner(v,input);
                boolean keepRecovery = input.action.equals("REVIVE") || input.action.equals("DRINK") || input.action.equals("EAT")
                        || input.action.equals("MOVE") && guides[seat].isolatedAndOutnumbered(v);
                if (v.offered && !keepRecovery && (v.heroClass.equals("CLERIC") || v.heroClass.equals("DUELIST"))) {
                    var targets = visibleAttackTargets(v);
                    for (PublicDungeon.Loot tool : v.belongings) {
                        String verb=v.actions(tool).contains("CAST") ? "GUIDING_LIGHT" :
                                tool.weaponSkill && tool.sprite==com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet.RAPIER ? "WEAPON_ABILITY" : null;
                        if (verb==null || tool.charges<=0) continue;
                        for (int target : targets) {
                            int distance=Math.max(Math.abs(v.pos%v.width-target%v.width),Math.abs(v.pos/v.width-target/v.width));
                            if (verb.equals("WEAPON_ABILITY") && distance!=2) continue;
                            if (Boolean.getBoolean("trial.guardCleric") && v.depth>=6 && verb.equals("GUIDING_LIGHT")
                                    && (distance>3 || tool.charges<=1 && distance>1)) continue;
                            if (declined.contains(seat+"/"+v.depth+"/"+v.pos+"/"+target+"/"+verb)) continue;
                            input=new VaultPublicRoute.Input(verb,target,tool.id);
                            break;
                        }
                    }
                }
                if (v.offered && Boolean.getBoolean("trial.campaignGuide") && v.heroClass.equals("ROGUE")
                        && (input.action.equals("ATTACK") || input.action.equals("THROW"))
                        && !(Boolean.getBoolean("trial.fightFromWater") && v.depth==5
                        && input.action.equals("THROW") && v.monsters.containsValue("Goo"))) {
                    for (PublicDungeon.Loot cloak : v.belongings) {
                        if (v.actions(cloak).contains("CLOAK") && cloak.charges>0
                                && !(Boolean.getBoolean("trial.prisonPair") && v.depth>=6 && input.action.equals("THROW"))
                                && (!defensivePair || cloak.charges>1 || v.hp*3<=v.maxHp*2)
                                && !v.source.rows.containsKey("cloaked"+cloak.id)) {
                            input=new VaultPublicRoute.Input("CLOAK",0,cloak.id);
                            break;
                        }
                    }
                }
                if (v.offered) {
                    var choices=new java.util.ArrayList<>(java.util.Arrays.asList(
                            com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent.values()));
                    String preferred=System.getProperty("trial.clericTalent","");
                    if(v.heroClass.equals("CLERIC") && !preferred.isEmpty())
                        choices.sort(java.util.Comparator.comparing(t -> !t.name().equals(preferred)));
                    for (var t:choices) {
                        String offered=v.source.rows.get("learn"+t.ordinal());
                        String tier=v.source.rows.get("tier"+t.ordinal());
                        if (offered!=null && Integer.parseInt(v.source.rows.getOrDefault("freepoints"+tier,"0"))>0 && Integer.parseInt(offered)<t.maxPoints()) {
                            input=new VaultPublicRoute.Input("INVEST_TALENT",t.ordinal(),0);
                            break;
                        }
                    }
                }
                if (Boolean.getBoolean("trial.prisonPair") && v.depth>=6 && input.action.equals("GUIDING_LIGHT")
                        && v.monsters.containsValue("Skeleton")) {
                    boolean blessed=v.source.rows.entrySet().stream().anyMatch(e -> e.getKey().matches("b[0-9]+")
                            && e.getValue().startsWith(com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator.HOLY_WEAPON+","));
                    if (!blessed) for (PublicDungeon.Loot tome : v.belongings) {
                        if (tome.id==input.item && tome.charges>=2) {
                            input=new VaultPublicRoute.Input("HOLY_WEAPON",v.pos,tome.id);
                            break;
                        }
                    }
                }
                VaultPublicRoute.Input combat=input;
                input=guides[seat].selectSwarmOpponent(v,input);
                input=guides[seat].approachBossTogether(v,seat,input);
                input=guides[seat].respondToVisibleGoo(v,input);
                var faceChoice=input;
                input=guides[seat].supportPrisonPartner(v,input);
                input=guides[seat].avoidSkeletonExplosion(v,input);
                input=guides[seat].retreatUnderCloak(v,input);
                input=guides[seat].seekClericSupplies(v,input);
                input=guides[seat].yieldToVisibleSkeleton(v,input);
                if (Boolean.getBoolean("trial.recoverShopPair")) input=guides[seat].recoverInShop(v,input);
                if (Boolean.getBoolean("trial.wardApproach")) input=guides[seat].wardBeforeApproach(v,input);
                if (Boolean.getBoolean("trial.screenSwarm")) input=guides[seat].meetBeforeSwarm(v,input);
                if (Boolean.getBoolean("trial.swarmCover")) input=guides[seat].takeSwarmCover(v,input);
                if (Boolean.getBoolean("trial.standCrab")) input=guides[seat].standAgainstCrab(v,input);
                if (Boolean.getBoolean("trial.yieldSwarm")) input=guides[seat].yieldToSwarm(v,input);
                if (Boolean.getBoolean("trial.avoidIsolatedSwarm")) input=guides[seat].avoidIsolatedSwarm(v,input);
                if (Boolean.getBoolean("trial.withdrawSwarm")) input=guides[seat].withdrawFromSwarm(v,input);
                if (Boolean.getBoolean("trial.withdrawInvisible")) input=guides[seat].withdrawWhileInvisible(v,input);
                var beforeChoice=input;
                if (tracePolicy || !third.equals("off")) input=guides[seat].thirdRally(v,input,third);
                String rally=System.getProperty("trial.sewerRally");
                if (rally!=null) {
                    VaultPublicRoute.Input beforeRally=input;
                    int priorContact=rally.equals("recall") ? Integer.getInteger("trial.observedAlly"+seat,-1) : -1;
                    input=guides[seat].sewerRally(v,input,rally.equals("cover"),priorContact);
                    if (beforeRally!=input) System.out.printf("RALLY n=%d seat=%d pos=%d ally=%d original=%s/%d chosen=%s/%d%n",
                            n,seat,v.pos,v.ally,beforeRally.action,beforeRally.cell,input.action,input.cell);
                }
                var proposed=input;
                if (Boolean.getBoolean("trial.entranceRally")) input=guides[seat].rallyAtEntrance(v,input);
                if (Boolean.getBoolean("trial.guardPartner")) input=guides[seat].guardVisiblePartner(v,input);
                if (Boolean.getBoolean("trial.followPastShop")) input=guides[seat].followPastShop(v,input);
                if (n>=Integer.getInteger("trial.corridorAfter",Integer.MAX_VALUE)) input=guides[seat].holdPrisonCorridor(v,input);
                if (Boolean.getBoolean("trial.pairExit")) {
                    var original=input;
                    input=guides[seat].stairPair(v,input,Boolean.getBoolean("trial.flankExit"));
                    if (input!=original) System.out.printf("PAIR n=%d seat=%d pos=%d ally=%d exit=%d from=%s/%d to=%s/%d%n",
                            n,seat,v.pos,v.ally,guides[seat].knownExit,original.action,original.cell,input.action,input.cell);
                }
                if (Boolean.getBoolean("trial.escortExit")) {
                    var original=input;
                    input=guides[seat].escortExit(v,input);
                    if (input!=original) System.out.printf("ESCORT n=%d seat=%d pos=%d ally=%d exit=%d from=%s/%d to=%s/%d%n",
                            n,seat,v.pos,v.ally,guides[seat].knownExit,original.action,original.cell,input.action,input.cell);
                }
                var covered=input;
                if (Boolean.getBoolean("trial.coverGoo") && v.depth==5 && v.offered) {
                    input=coverGoo(v,combat,input,seat,declined);
                    covered=input;
                    if (Boolean.getBoolean("trial.ambushGoo")) input=guides[seat].ambushGoo(v,input);
                    if (Boolean.getBoolean("trial.traceRecovery")) {
                        PublicDungeon self=v;
                        System.out.printf("SUPPORT n=%d seat=%d wet=%s food=%b healing=%b starving=%b shield=%d%n",
                                n,seat,v.terrain(v.pos)==Terrain.WATER,
                                v.belongings.stream().anyMatch(x->self.actions(x).contains("EAT")),
                                v.belongings.stream().anyMatch(x->x.kind.equals("HEALING")&&self.actions(x).contains("DRINK")),
                                v.buffs.contains(com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator.STARVATION),v.shield);
                    }
                }
                if (Boolean.getBoolean("trial.pincer")) input=guides[seat].pincer(v,input);
                String sweep=System.getProperty("trial.survey");
                if(v.depth==6 || v.depth>6 && v.depth<=9 && System.getProperty("trial.march")!=null) sweep=System.getProperty("trial.prisonSurvey");
                if(sweep!=null) input=guides[seat].survey(v,input,sweep);
                input=guides[seat].march(v,input);
                if (Boolean.getBoolean("trial.keepContact")) input=guides[seat].keepContact(v,input);
                input=guides[seat].rearGuard(v,input,Integer.getInteger("trial.shelter",0));
                var beforeShop=input;
                if (Boolean.getBoolean("trial.escortMarket")) input=guides[seat].escortMarket(v,input);
                input=guides[seat].finishShopping(v,input);
                input=guides[seat].afterRations(v,input);
                int footwork=Integer.getInteger("trial.footwork",-1);
                if (footwork>=0) input=guides[seat].formation(v,input,footwork);
                input=guides[seat].decideCombat(v,input,n);
                input=guides[seat].growth(v,input,n);
                input=guides[seat].insight(v,input,n);
                input=guides[seat].market(v,input);
                input=guides[seat].screen(v,input);
                var preContact=input;
                input=guides[seat].tether(v,input);
                input=guides[seat].regroup(v,input,n);
                input=guides[seat].guardColumn(v,input);
                input=guides[seat].stageSewers(v,input);
                input=guides[seat].dryGround(v,input);
                input=guides[seat].crossfire(v,input);
                input=guides[seat].shareFront(v,input);
                input=guides[seat].offerLane(v,input);
                input=guides[seat].rationStop(v,input);
                input=guides[seat].screenAdvance(v,input);
                input=guides[seat].yieldPassage(v,input);
                input=guides[seat].camp(v,input);
                input=guides[seat].shelter(v,input);
                if(input!=preContact) System.out.printf("CONTACT n=%d seat=%d hp=%d ally=%d old=%s new=%s%n",
                        n,seat,v.hp,v.ally,preContact,input);
                if (Boolean.getBoolean("trial.adjacentExit") && input.action.equals("MOVE")
                        && (VaultPublicRoute.Guide.downstairs(v.terrain(input.cell)) || v.terrain(input.cell)==com.shatteredpixel.shatteredpixeldungeon.levels.Terrain.ENTRANCE))
                    input = new VaultPublicRoute.Input("WAIT",0,0);
                if (v.stair>=0 && VaultPublicRoute.Guide.downstairs(v.terrain(v.stair))) {
                    PublicDungeon other=view(clients[1-seat],room,1-seat);
                    if (!v.consent && other.stair==v.stair) {
                        String consent=send(room,other,1-seat,game.player(1-seat),++seq[1-seat],new VaultPublicRoute.Input("CONSENT",other.stair,0));
                        if (consent.equals("APPLIED")) consents++; else declinedStairs++;
                        v=view(clients[seat],room,seat);
                    }
                    if (v.consent) input=new VaultPublicRoute.Input("TRAVEL",v.stair,0);
                }
                if (Boolean.getBoolean("trial.mealTrace")) {
                    VaultPublicRoute.Meals m=new VaultPublicRoute.Meals(v);
                    System.out.printf("MEAL n=%d d=%d seat=%d pos=%d hp=%d/%d ally=%d missing=%d hungry=%b starving=%b units=%d sprites=%s horn=%d eatHorn=%b snack=%b defer=%b restHungry=%b danger=%b stair=%d exit=%d action=%s/%d/%d%n",
                            n,v.depth,seat,v.pos,v.hp,v.maxHp,v.ally,guides[seat].missingTurns,m.hungry,m.starving,m.units,m.food,
                            m.horn,m.hornMeal,m.snack,m.defer("FOOD"),m.hungryForRest(),!VaultPublicRoute.Guide.calm(v),v.stair,guides[seat].knownExit,input.action,input.cell,input.item);
                }
                if (Boolean.getBoolean("trial.traceRecovery") && (v.hp<=v.maxHp/2 || v.depth>=2)) {
                    PublicDungeon observed=v;
                    String supplies=observed.belongings.stream().filter(it -> !observed.actions(it).isEmpty())
                            .map(it -> it.kind+"="+it.quantity+(it.showsCharges()?"/"+it.charges:"")).collect(java.util.stream.Collectors.joining(","));
                    System.out.printf("RECOVERY %d depth=%d seat=%d pos=%d hp=%d ally=%d life=%s mobs=%s supplies=%s action=%s target=%d%n",
                            n,v.depth,seat,v.pos,v.hp,v.ally,v.source.rows.get("life"),v.monsters,supplies,input.action,input.cell);
                    for (var entry:observed.source.rows.entrySet()) {
                        if (!entry.getKey().matches("m[0-9]+") || !entry.getValue().contains(",Goo,")) continue;
                        int cell=Integer.parseInt(entry.getValue().split(",")[0]);
                        System.out.printf("GOO_VIEW n=%d seat=%d mob=%s wet=%b charge=%s%n",n,seat,entry.getValue(),
                                observed.terrain(cell)==Terrain.WATER,observed.source.rows.getOrDefault("charge"+cell,"0"));
                    }
                    if (Boolean.getBoolean("trial.traceStairs")) {
                        int known=guides[seat].knownExit;
                        System.out.printf("EXIT_VIEW n=%d depth=%d seat=%d pos=%d known=%d visible=%b near=%b ally=%d stair=%d%n",
                                n,v.depth,seat,v.pos,known,known>=0 && v.visible(known),
                                known>=0 && Math.max(Math.abs(v.pos%v.width-known%v.width),
                                        Math.abs(v.pos/v.width-known/v.width))<=1,v.ally,v.stair);
                    }
                }
                String status=send(room,v,seat,game.player(seat),++seq[seat],input);
                if (!status.equals("APPLIED")) guides[seat].failedActions.add(v.pos+"/"+input);
                if (v.depth>=6 && System.getProperty("trial.purchase")!=null && status.equals("APPLIED") && game.life(seat)==CoopSession.Life.ALIVE) {
                    var after=view(clients[seat],room,seat);
                    if (input.action.equals("EAT") && status.equals("APPLIED")) guides[seat].ateSupply(v,after,input.item);
                    var meal=new VaultPublicRoute.Meals(after);
                    var quotes=new java.util.TreeMap<String,String>();
                    for(var r:v.source.rows.entrySet()) if(r.getKey().startsWith("quote")) {
                        String cell=r.getKey().substring(5);
                        quotes.put(cell, v.source.rows.get("sale"+cell)+":"+r.getValue());
                    }
                    System.out.printf("BUDGET n=%d seat=%d pos=%d gold=%s base=%s before=%s final=%s status=%s afterGold=%s afterHp=%d beforeFood=%d afterFood=%d starving=%b quotes=%s%n",
                            n,seat,v.pos,v.source.rows.get("gold"),baseChoice,beforeShop,input,status,after.source.rows.get("gold"),after.hp,VaultPublicRoute.Guide.carriedFood(v),VaultPublicRoute.Guide.carriedFood(after),meal.starving,quotes);
                }
                // Collect public post-commit observations for the report only. Neither
                // replica's result is passed to the other seat's action selector.
                if (tracePolicy && v.depth==5 && (v.monsters.containsValue("Goo")
                        || game.life(0)!=CoopSession.Life.ALIVE || game.life(1)!=CoopSession.Life.ALIVE)) {
                    for(int viewer=0;viewer<2;viewer++) {
                        if (game.life(viewer)!=CoopSession.Life.ALIVE) continue;
                        PublicDungeon after=view(clients[viewer],room,viewer);
                        for (var row:after.source.rows.entrySet()) if (row.getKey().matches("m[0-9]+") && row.getValue().contains(",Goo,"))
                            System.out.printf("GOO_POST n=%d seat=%d mob=%s pair=%b%n",n,viewer,row.getValue(),
                                    game.life(0)==CoopSession.Life.ALIVE && game.life(1)==CoopSession.Life.ALIVE);
                    }
                }
                if(tracePolicy) System.out.printf("DECISION n=%d d=%d seat=%d goal=%d dist=%d missing=%d direct=%b exit=%b offered=%b danger=%b base=%s face=%s before=%s rally=%s cover=%s final=%s result=%s fourth=%d delay=%d%n",
                        n,v.depth,seat,guides[seat].lastAlly,guides[seat].rallyDistance,guides[seat].missingTurns,
                        v.ally>=0,guides[seat].knownExit>=0 || v.stair>=0 && VaultPublicRoute.Guide.downstairs(v.terrain(v.stair)),v.offered,!VaultPublicRoute.Guide.calm(v),
                        baseChoice,faceChoice,beforeChoice,proposed,covered,input,status,guides[seat].fourthEligible,guides[seat].rallyDecisions);
                if (input.action.equals("BUY")) {
                    if (status.equals("APPLIED")) guides[seat].boughtSupply(v, input.cell);
                    var after = view(clients[seat],room,seat);
                    System.out.printf("SHOP n=%d seat=%d cell=%d sprite=%s quote=%s gold=%s->%s receipt=%s%n",
                            n,seat,input.cell,v.source.rows.get("sale"+input.cell),v.source.rows.get("quote"+input.cell),
                            v.source.rows.get("gold"),after.source.rows.get("gold"),status);
                }
                if (input.action.equals("WEAPON_ABILITY") || input.action.equals("GUIDING_LIGHT") || input.action.equals("CLOAK")) {
                    if (status.equals("APPLIED")) abilityUse.merge(input.action,1,Integer::sum);
                    else declined.add(seat+"/"+v.depth+"/"+v.pos+"/"+input.cell+"/"+input.action);
                }
                if (input.action.equals("INVEST_TALENT") && status.equals("APPLIED")) investments[seat]++;
                if ("MOVE".equals(input.action) && status.equals("APPLIED")) {
                    moveTotals[seat]++;
                    if (!walked.get(seat).add(v.depth+"/"+v.branch+"/"+input.cell)) repeats[seat]++;
                }
                if (firstExit[seat]<0 && guides[seat].knownExit>=0) { firstExit[seat]=n; exitSeen[seat]=guides[seat].knownExit; }
                if (v.stair>=0) gateSignals[seat]++;
                if (firstExit[seat]>=0 && input.action.equals("MOVE") && status.equals("APPLIED")) afterExitMoves[seat]++;
                if (guides[seat].knownExit>=0 && VaultPublicRoute.adjacent(v.pos,guides[seat].knownExit,v.width)) nearExit[seat]++;
                if (input.action.equals("TRAVEL") && status.equals("APPLIED")) traveled++;
                if (firstPoints[seat]<0 && Integer.parseInt(v.source.rows.getOrDefault("freepoints1","0"))>0) firstPoints[seat]=n;
                frontiers[seat]=Math.max(frontiers[seat],guides[seat].reachableFrontier);
                if (Boolean.getBoolean("trial.trace")) System.out.printf("STEP %d %d %d %s %d %s stair=%d mobs=%s loot=%s%n",n,seat,v.pos,input.action,input.cell,status,v.stair,v.monsters,v.floor.keySet());
                if (status.equals("APPLIED") || status.equals("PARTY_DEFEATED")) acted++;
                else if (input.item!=0) guides[seat].rejectedItems.add(input.item);
                else if (input.action.equals("OPEN")) guides[seat].rejectedChests.add(input.cell);
                else if (input.action.equals("REVIVE")) guides[seat].reviveDenied=true;
                else if (input.action.equals("MOVE")) guides[seat].failedMove(v,input.cell);
                else {result=input.action+"/"+status;break;}
                for (int s=0;s<2;s++) {
                    boolean fallen=game.life(s)!=CoopSession.Life.ALIVE;
                    if (fallen && !wasDown[s]) {
                        down++;
                        if (Boolean.getBoolean("trial.traceStairs") && lastObservation[s]!=null) {
                            PublicDungeon observed=lastObservation[s];
                            String supplies=observed.belongings.stream()
                                    .map(i -> i.kind+"="+i.quantity+(i.showsCharges()?"/"+i.charges:""))
                                    .collect(java.util.stream.Collectors.joining(","));
                            System.out.printf("FALL n=%d seat=%d depth=%d lastPos=%d hpBefore=%d allyVisibleAt=%d publicMobs=%s ownItems=%s actingSeat=%d action=%s target=%d result=%s%n",
                                    n,s,observed.depth,observed.pos,observed.hp,observed.ally,observed.monsters,
                                    supplies,seat,input.action,input.cell,status);
                        }
                    }
                    wasDown[s]=fallen;
                }
            }
            String destination=System.getProperty("trial.saveGame");
            if (destination!=null) {
                try (var stream=Files.newOutputStream(Path.of(destination),StandardOpenOption.CREATE_NEW)) {
                    if (!Bundle.write(game.checkpoint(),stream)) throw new java.io.IOException("Could not write campaign checkpoint");
                }
            }
            if (!abilityUse.isEmpty()) System.out.println("NATIVE_ABILITIES "+seed+" "+policy+" "+abilityUse);
            for (int s=0;s<2;s++) {
                System.out.printf("INVESTED\t%d\t%s\t%d\t%d%n",seed,policy,s,investments[s]);
                System.out.printf("STAIRS\t%d\t%d\tmovesAfterDiscovery=%d\tnearTurns=%d\tpartyConsents=%d\tdeclined=%d\ttraveled=%d%n",seed,s,afterExitMoves[s],nearExit[s],consents,declinedStairs,traveled);
                System.out.printf("NAVIGATION\t%d\t%d\tmoves=%d\trevisits=%d\tunique=%d\tfrontierPeak=%d\tfirstExitAction=%d\texitCell=%d\tgateSignals=%d\tfirstPointAction=%d%n",
                        seed,s,moveTotals[s],repeats[s],walked.get(s).size(),frontiers[s],firstExit[s],exitSeen[s],gateSignals[s],firstPoints[s]);
                Hero h=game.hero(s);
                int food=0,heal=0,up=0;
                for (Item i:h.belongings) {
                    if(i instanceof Food) food+=i.quantity();
                    if(i instanceof PotionOfHealing) heal+=i.quantity();
                    if(i instanceof ScrollOfUpgrade) up+=i.quantity();
                }
                String weapon=h.belongings.weapon==null?"none":h.belongings.weapon.getClass().getSimpleName()+"/"+h.belongings.weapon.trueLevel();
                String armor=h.belongings.armor==null?"none":h.belongings.armor.getClass().getSimpleName()+"/"+h.belongings.armor.trueLevel();
                System.out.printf("XP_RUN\t%d\t%s\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%s\t%s\t%s%n",
                    seed,policy,s,depth,acted,Statistics.enemiesSlain,down,granted[s],h.lvl,h.HT,h.HP,h.STR(),food,heal,up,Dungeon.gold,h.pos,weapon,armor,result);
            }
        }
    }

    static java.util.List<Integer> visibleAttackTargets(PublicDungeon view) {
        var targets = new java.util.ArrayList<>(view.monsters.keySet());
        targets.removeIf(cell -> !view.visible(cell) || !VaultPublicRoute.Guide.enemy(view,cell));
        targets.sort(java.util.Comparator.comparingInt((Integer cell) -> Math.max(
                Math.abs(view.pos % view.width - cell % view.width), Math.abs(view.pos / view.width - cell / view.width)))
                .thenComparingInt(Integer::intValue));
        return targets;
    }

    // Use only this seat's current display. Leave charged attacks to the ordinary escape guide.
    static VaultPublicRoute.Input coverGoo(PublicDungeon v,VaultPublicRoute.Input combat,VaultPublicRoute.Input planned,
                                         int seat,java.util.Set<String> declined) {
        if (combat.action.matches("DRINK|EAT|REVIVE")) return combat;
        for (var mob:v.monsters.entrySet()) {
            int cell=mob.getKey();
            if (!"Goo".equals(mob.getValue()) || !v.visible(cell)) continue;
            int gap=Math.max(Math.abs(cell%v.width-v.pos%v.width),Math.abs(cell/v.width-v.pos/v.width));
            if (gap<=2 && v.source.rows.containsKey("charge"+cell)) return planned;
            if (v.heroClass.equals("CLERIC") && !declined.contains(seat+"/"+v.depth+"/"+v.pos+"/"+cell+"/GUIDING_LIGHT")) {
                for (PublicDungeon.Loot tome:v.belongings) {
                    if (tome.charges>0 && v.actions(tome).contains("CAST"))
                        return new VaultPublicRoute.Input("GUIDING_LIGHT",cell,tome.id);
                }
            }
            if (v.heroClass.equals("CLERIC") && v.hp*2<v.maxHp && gap>1 && v.ally>=0 && v.visible(v.ally)) {
                int cover=Math.max(Math.abs(cell%v.width-v.ally%v.width),Math.abs(cell/v.width-v.ally/v.width));
                if (cover<gap && planned.action.equals("MOVE"))
                    return new VaultPublicRoute.Input("WAIT",v.pos,0);
            }
        }
        return planned;
    }

    public static void main(String[] args) throws Exception {
        policy=args[0];
        if (!policy.equals("last") && !policy.equals("split") && !policy.equals("each")) throw new IllegalArgumentException(policy);
        ImpVaultTest fixture=new ImpVaultTest();
        fixture.temporary.create();fixture.startBackend();
        String record=System.getProperty("trial.recordInputs");
        try (var writer=record==null ? null : Files.newBufferedWriter(Path.of(record),StandardOpenOption.CREATE_NEW)) {
            // A fresh headless preferences directory can differ from a returning
            // player's host. Keep the historical default for immutable replays.
            if (Boolean.getBoolean("trial.completedIntro")) SPDSettings.intro(false);
            System.out.println("PROFILE intro="+SPDSettings.intro());
            inputLog=writer;
            play(Integer.parseInt(args[1]),Integer.parseInt(args[2]));
        }
        finally {fixture.stopBackend();fixture.temporary.delete();}
    }
}
