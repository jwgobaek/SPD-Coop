package com.shatteredpixel.shatteredpixeldungeon.lan;

import com.shatteredpixel.shatteredpixeldungeon.CoopSession;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.ImpVaultTest;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import java.util.*;

/** Bounded vault entrance trial. The decision function receives only one player's public image and memory. */
public final class VaultPublicRoute {
    static final class Input {
        final String action;
        final int cell;
        final long item;
        public String toString() { return action+"/"+cell+"/"+item; }
        Input(String action, int cell, long item) { this.action=action; this.cell=cell; this.item=item; }
    }

    static boolean adjacent(int from, int to, int width) {
        return Math.abs(from%width-to%width)<=1 && Math.abs(from/width-to/width)<=1;
    }

    /** Counts inventory units, never satiety equivalents. Horn EAT and SNACK draw on the same charges. */
    static final class Meals {
        final boolean starving, hungry, healthy;
        final String policy;
        int entries, horn;
        boolean snack, hornMeal;
        long units;
        final Map<Integer,Long> food = new TreeMap<>();

        Meals(PublicDungeon v) {
            this(v.buffs.contains(BuffIndicator.HUNGER), v.buffs.contains(BuffIndicator.STARVATION),
                    v.hp, v.maxHp, Boolean.getBoolean("trial.saveLastMeal") ? "legacy" : System.getProperty("trial.meals","now"));
            for (PublicDungeon.Loot item : v.belongings) {
                if (!item.kind.equals("FOOD") && !item.kind.equals("HORN")) continue;
                add(item.kind,item.sprite,item.quantity,item.charges,v.actions(item).contains("EAT"),v.actions(item).contains("SNACK"));
            }
        }

        Meals(boolean hunger, boolean starvation, int hp, int max, String policy) {
            starving=starvation;
            hungry=hunger || starving;
            healthy=hp*2>max;
            this.policy=policy;
        }

        void add(String kind, int sprite, int quantity, int charges, boolean eat, boolean canSnack) {
            if (eat) entries++;
            if (kind.equals("HORN")) {
                horn=charges;
                snack=canSnack;
                hornMeal=eat;
            } else if (eat && kind.equals("FOOD")) {
                units+=quantity;
                food.merge(sprite,(long)quantity,Long::sum);
            }
        }

        boolean defer(String kind) {
            if (!hungry || starving || !healthy || policy.equals("now")) return false;
            return policy.equals("units") ? kind.equals("FOOD") && units==1 : entries==1;
        }

        boolean hungryForRest() {
            return hungry && !(policy.equals("legacy") && defer("FOOD"));
        }

        boolean eat(String kind, boolean safe) {
            return hungry && safe && !defer(kind);
        }
    }

    static final class Guide {
        final Map<Integer,Integer> visits = new HashMap<>();
        final Set<Long> rejectedItems = new HashSet<>();
        final Set<Integer> blocked = new HashSet<>();
        final Set<Integer> rejectedChests = new HashSet<>();
        boolean reviveDenied;
        final boolean team=Boolean.getBoolean("vault.guide.team");
        final String regroup = System.getProperty("vault.guide.regroup","off");
        int rendezvous = -1;
        int allyDoor = -1;
        int previousPos = -1, recentlyExited = -1, regroupSteps;
        int walkedDoor=-1, crossingDoor=-1, crossingTurns;
        int lastDoorSide = -1, doorEntry = -1, holdDirection;
        int recoveryWaits, coveredWaits;
        final boolean avoidUnarmedGolem=Boolean.getBoolean("vault.guide.avoidUnarmedGolem");
        final boolean golemRetreat=Boolean.getBoolean("vault.guide.golemRetreat");
        int golemCell=-1, golemAge;
        int reachableFrontier, knownExit=-1;
        final boolean campaignGuide=Boolean.getBoolean("trial.campaignGuide");
        int exitWaits, waitingAtExit, scoutingTurns;
        int bossCampTurns;
        int bossPairWaits;
        final boolean rendezvousAtStairs=Boolean.getBoolean("trial.stairRendezvous");
        final boolean waitAtVisibleExit=Boolean.getBoolean("trial.waitAtVisibleExit");
        final boolean meetOnStair=Boolean.getBoolean("trial.meetOnStair");
        private boolean escortCover() { return regroup.equals("escortfire"); }
        private boolean doorCover() { return escortCover() || regroup.equals("doorcover"); }
        private boolean coveredByAlly(PublicDungeon v,int to) {
            if (v.ally < 0 || behindCover(v,v.ally,to)) return false;
            for (int shooter:recentShooters.keySet()) {
                if (v.monsters.containsKey(shooter) && !behindCover(v,v.ally,shooter) && behindCover(v,shooter,to)) return true;
            }
            return false;
        }
        private boolean useSideCover() { return regroup.equals("sidecover") || regroup.equals("holdcover") || regroup.equals("nextcover") || regroup.equals("shelterexit") || doorCover(); }
        boolean doorwayStrategy() { return useSideCover() || regroup.equals("recoverexit") || regroup.equals("coverexit") || regroup.equals("crossonce") || regroup.equals("doorway") || regroup.equals("followdoor") || regroup.equals("exitcover") || regroup.equals("trail") || regroup.equals("safeexit") || regroup.equals("handoff"); }
        private boolean visibleDoor(PublicDungeon v, int cell) {
            if (cell<0 || !v.visible(cell)) return false;
            int tile=v.terrain(cell);
            return tile==Terrain.DOOR || tile==Terrain.OPEN_DOOR;
        }
        // Only this seat's earlier public sightings are retained, for at most six of its decisions.
        final Map<Integer,Integer> recentShooters = new HashMap<>();
        private void rememberShooters(PublicDungeon view) {
            recentShooters.replaceAll((cell, left) -> left-1);
            recentShooters.entrySet().removeIf(entry -> entry.getValue() <= 0 || view.visible(entry.getKey()));
            for (Map.Entry<Integer,String> seen : view.monsters.entrySet()) {
                if (seen.getValue().equals("VaultDM100") || seen.getValue().equals("VaultShaman"))
                    recentShooters.put(seen.getKey(),6);
            }
        }

        private int rememberedExposure(PublicDungeon view, int cell) {
            int count = 0;
            for (int shooter : recentShooters.keySet()) if (!behindCover(view,shooter,cell)) count++;
            return count;
        }

        int missingTurns;
        boolean escortFollower;
        int reunions;
        int lastAlly=-1;
        boolean lastAllyAlive;
        final Set<Long> healingGuesses = new HashSet<>();
        int destination=-1;
        final Set<String> blockedShots=new HashSet<>();

        private int distance(int a,int b,int width) {
            return Math.max(Math.abs(a%width-b%width),Math.abs(a/width-b/width));
        }
        String shotKey(long item,int from,int to) {
            return item+"/"+from+"/"+to;
        }
        static boolean hostile(String kind) {
            // Original player summons appear in the public mob map alongside enemies.
            return !(kind.equals("Ward") || kind.equals("EarthGuardian") || kind.equals("Lotus") ||
                    kind.equals("LightAlly") || kind.equals("ShadowAlly") || kind.equals("HawkAlly") ||
                    kind.equals("AfterImage") || kind.equals("NinjaLog") ||
                    kind.equals("GhostHero") || kind.equals("MirrorImage") || kind.equals("PrismaticImage") ||
                    kind.equals("VaultLaser") || kind.equals("VaultSentry") || kind.equals("VaultMirror") ||
                    kind.equals("Wandmaker") || kind.equals("Blacksmith") || kind.equals("Imp") || kind.equals("ImpShopkeeper") ||
                    kind.equals("VaultTokenDoor") || kind.equals("RatKing") || kind.equals("Ghost") || kind.equals("Shopkeeper") || kind.equals("Sheep"));
        }
        static boolean enemy(PublicDungeon view,int cell) {
            return hostile(view.monsters.get(cell)) && !view.source.rows.containsKey("friendly"+cell);
        }

        static boolean calm(PublicDungeon view) {
            return view.monsters.keySet().stream().noneMatch(cell -> enemy(view,cell));
        }

        int dangerDistance(PublicDungeon v,int cell) {
            int closest=v.width+v.height;
            for (Map.Entry<Integer,String> m:v.monsters.entrySet()) {
                if (enemy(v,m.getKey())) closest=Math.min(closest,distance(m.getKey(),cell,v.width));
            }
            return closest;
        }
        // Only retained public tiles can establish cover. An unknown tile never counts as a wall.
        private boolean behindCover(PublicDungeon v,int shooter,int cell) {
            int x=shooter%v.width,y=shooter/v.width,tx=cell%v.width,ty=cell/v.width;
            int dx=Math.abs(tx-x),dy=Math.abs(ty-y),error=dx-dy;
            while (x!=tx || y!=ty) {
                int twice=2*error;
                if (twice > -dy) { error-=dy; x+=Integer.signum(tx-x); }
                if (twice < dx) { error+=dx; y+=Integer.signum(ty-y); }
                if (x==tx && y==ty) return false;
                int tile=v.terrain(y*v.width+x);
                if (tile>=0 && (Terrain.flags[tile]&Terrain.SOLID)!=0) return true;
            }
            return false;
        }
        private int exposedTo(PublicDungeon v,int cell) {
            int count=0;
            for (Map.Entry<Integer,String> enemy:v.monsters.entrySet())
                if ((enemy.getValue().equals("VaultDM100") || enemy.getValue().equals("VaultShaman"))
                        && !behindCover(v,enemy.getKey(),cell)) count++;
            return count;
        }
        private boolean coverOnSecondMove(PublicDungeon view, int first) {
            for (int dy=-1;dy<=1;dy++) for (int dx=-1;dx<=1;dx++) {
                int x=first%view.width+dx, y=first/view.width+dy;
                if (x<0 || y<0 || x>=view.width || y>=view.height) continue;
                int cell=y*view.width+x;
                if (cell==first || cell==view.pos || cell==view.ally || !view.visible(cell)) continue;
                int tile=view.terrain(cell);
                if (tile<0 || (Terrain.flags[tile]&Terrain.PASSABLE)==0 || blocked.contains(cell)
                        || view.monsters.containsKey(cell) || view.source.rows.containsKey("aim"+cell)
                        || view.source.rows.containsKey("trap"+cell)) continue;
                if (rememberedExposure(view,cell)==0 && dangerDistance(view,cell)>1) return true;
            }
            return false;
        }
        static boolean downstairs(int tile) {
            return tile==Terrain.EXIT || tile==Terrain.UNLOCKED_EXIT;
        }

        boolean isolatedAndOutnumbered(PublicDungeon v) {
            if (Boolean.getBoolean("trial.defensivePair") && v.hp*2<=v.maxHp && dangerDistance(v,v.pos)<=2
                    && (v.ally<0 || !lastAllyAlive || distance(v.pos,v.ally,v.width)>2)) return true;
            if (!Boolean.getBoolean("trial.avoidOutnumbered") || v.ally>=0 || v.hp*3>v.maxHp*2) return false;
            return v.monsters.entrySet().stream().filter(m -> enemy(v,m.getKey()) && v.visible(m.getKey())
                    && distance(v.pos,m.getKey(),v.width)<=4).limit(2).count()==2;
        }

        Input supportPrisonPartner(PublicDungeon view, Input choice) {
            if (!Boolean.getBoolean("trial.screenPrison") || view.depth<6 || view.depth>10 || view.ally<0
                    || !lastAllyAlive || !view.heroClass.equals("CLERIC") || view.hp<=12
                    || !Arrays.asList("WAIT","MOVE","SEARCH","ATTACK").contains(choice.action)) return choice;
            for (int target : new TreeSet<>(view.monsters.keySet())) {
                if (!enemy(view,target) || !adjacent(view.ally,target,view.width)) continue;
                int gap=distance(view.pos,target,view.width);
                if (gap==1) return new Input("ATTACK",target,0);
                int best=-1, score=Integer.MIN_VALUE;
                for (int dy=-1;dy<=1;dy++) for (int dx=-1;dx<=1;dx++) {
                    int x=view.pos%view.width+dx, y=view.pos/view.width+dy;
                    if (x<0 || y<0 || x>=view.width || y>=view.height) continue;
                    int cell=y*view.width+x, tile=view.terrain(cell);
                    if (!view.visible(cell) || tile<0 || (Terrain.flags[tile]&Terrain.PASSABLE)==0
                            || view.monsters.containsKey(cell) || cell==view.ally || blocked.contains(cell)
                            || view.source.rows.containsKey("trap"+cell) || distance(cell,target,view.width)>=gap) continue;
                    int value=-5*distance(cell,target,view.width)-visits.getOrDefault(cell,0);
                    if (value>score) {best=cell;score=value;}
                }
                if (best>=0) return new Input("MOVE",best,0);
            }
            return choice;
        }

        Input avoidSkeletonExplosion(PublicDungeon view, Input choice) {
            if (view.depth<6 || view.depth>10 || !Boolean.getBoolean("trial.avoidBones")
                    || !Arrays.asList("ATTACK","GUIDING_LIGHT","THROW").contains(choice.action)
                    || !"Skeleton".equals(view.monsters.get(choice.cell))) return choice;
            for (var entry : view.source.rows.entrySet()) {
                if (!entry.getKey().matches("m[0-9]+")) continue;
                String[] fields=entry.getValue().split(",");
                if (fields.length<4 || !fields[1].equals("Skeleton") || Integer.parseInt(fields[0])!=choice.cell
                        || Integer.parseInt(fields[2])>10) continue;
                if (adjacent(view.pos,choice.cell,view.width) && view.hp<=12) {
                    int escape=-1, best=Integer.MIN_VALUE;
                    for (int dy=-1;dy<=1;dy++) for (int dx=-1;dx<=1;dx++) {
                        int x=view.pos%view.width+dx,y=view.pos/view.width+dy;
                        if (x<0 || y<0 || x>=view.width || y>=view.height) continue;
                        int cell=y*view.width+x, tile=view.terrain(cell);
                        if (tile<0 || !view.visible(cell) || cell==view.ally || blocked.contains(cell)
                                || (Terrain.flags[tile]&Terrain.PASSABLE)==0 || view.source.rows.containsKey("trap"+cell)
                                || dangerDistance(view,cell)<2) continue;
                        int score=20*dangerDistance(view,cell)-visits.getOrDefault(cell,0);
                        if (view.ally>=0) score-=3*distance(view.ally,cell,view.width);
                        if (score>best) {best=score;escape=cell;}
                    }
                    if (escape>=0) return new Input("MOVE",escape,0);
                } else if (view.ally>=0 && lastAllyAlive && adjacent(view.ally,choice.cell,view.width)
                        && dangerDistance(view,view.pos)>1 && delayedBoneCell!=choice.cell) {
                    delayedBoneCell=choice.cell;
                    return new Input("WAIT",view.pos,0);
                }
            }
            delayedBoneCell=-1;
            return choice;
        }

        private int delayedBoneCell=-1;

        // Ballistica's major-axis tie rule. Treat unknown cells as possible incoming
        // fire, never as proof that an outgoing shot is clear.
        static boolean publicShot(PublicDungeon v,int from,int to,boolean incoming,int movingAlly) {
            int dx=to%v.width-from%v.width,dy=to/v.width-from/v.width;
            int x=Math.abs(dx),y=Math.abs(dy),n=Math.max(x,y);
            int a=Integer.signum(dx), b=Integer.signum(dy)*v.width;
            int p=from,err=n/2;
            for(int step=1;step<n;step++) {
                p+=x>y?a:b;
                err+=Math.min(x,y);
                if(err>=n) {err-=n;p+=x>y?b:a;}
                if(p==movingAlly || v.visible(p) && v.monsters.containsKey(p)) return false;
                int tile=v.terrain(p);
                if(tile<0) { if(!incoming) return false; continue; }
                int flags=Terrain.flags[tile];
                if((flags&Terrain.SOLID)!=0 || (flags&(Terrain.PASSABLE|Terrain.AVOID))==0) return false;
            }
            return true;
        }

        private int fieldRisk(PublicDungeon v,int at,boolean group) {
            int cost=0, attackers=0;
            for(var e:v.monsters.entrySet()) {
                int pos=e.getKey();
                if(!v.visible(pos) || !enemy(v,pos)) continue;
                int d=distance(pos,at,v.width);
                String type=e.getValue();
                if(d==1) {
                    attackers++;
                    cost+=type.equals("DM100")?4:type.contains("Skeleton")?8:6;
                } else if(type.equals("DM100") && publicShot(v,pos,at,true,v.ally)) {
                    cost+=11;
                    attackers++;
                } else if (group && type.equals("Guard") && d<5 && publicShot(v,pos,at,true,v.ally)) {
                    cost+=9;
                    attackers++;
                } else if(group && type.equals("Necromancer") && d<=6 && !behindCover(v,pos,at)) {
                    cost+=5;
                } else if (group && d==2) cost+=3;
            }
            return cost+Math.max(0,attackers-1)*8;
        }

        private int skirmishSteps, backtrack=-1, leaderWait, lastLeader=-1, lostSight;
        // Evaluate an exposed destination before committing to the first step.
        // A visible partner needs a safe exit if the scout vanishes. A guard's
        // chain is treated as a possible threat, never as known AI state.
        private int preemptions, cornerMoves, lastAvoided=-1;
        Input screenAdvance(PublicDungeon v, Input action) {
            String mode=System.getProperty("trial.screenAdvance","");
            if(mode.isEmpty() || v.depth<6 || v.depth>8 || v.branch!=0 || !v.offered
                    || !action.action.matches("MOVE|SEARCH|WAIT|CLOAK|ATTACK")
                    || v.buffs.contains(BuffIndicator.BLINDNESS) || !lastAllyAlive) return action;
            boolean rogue=v.heroClass.equals("ROGUE");
            boolean paired=v.ally>=0 && v.visible(v.ally);
            int target=-1,dist=1000,enemyCount=0;
            for(int cell:new TreeSet<>(v.monsters.keySet())) {
                if(!v.visible(cell) || !enemy(v,cell)) continue;
                enemyCount++;
                int gap=distance(v.pos,cell,v.width);
                if(gap<dist) { target=cell;dist=gap; }
            }
            if(target<0) return action;
            int future=action.action.equals("MOVE")?action.cell:v.pos;
            int current=fieldRisk(v,v.pos,true);
            int danger=fieldRisk(v,future,true);
            int exits=0;
            if(paired) for(int p:around(v,v.ally)) {
                if(p!=v.pos && safeTile(v,p) && openStep(v,p) && fieldRisk(v,p,true)==0) exits++;
            }
            boolean line=false;
            for(int cell:v.monsters.keySet()) if(v.visible(cell) && enemy(v,cell)
                    && v.monsters.get(cell).matches("Guard|DM100")
                    && (v.monsters.get(cell).equals("DM100") || distance(cell,future,v.width)<5)
                    && publicShot(v,cell,future,true,v.ally)) line=true;
            if(rogue && preemptions==0 && dist>1 && mode.contains("cover") && paired && exits>0
                    && (line || enemyCount>1 && dist<=3) && fieldRisk(v,v.ally,true)<=current) {
                Input cloak=resource(v,"CLOAK",0);
                if(cloak!=null) { preemptions++; return cloak; }
            }
            if(mode.contains("counter") && dist==1 && contacts(v,v.pos)==1
                    && (!v.monsters.get(target).endsWith("Skeleton") || v.hp>10))
                return new Input("ATTACK",target,0);
            if(!mode.contains("corner") || cornerMoves>=4 || !paired || dist<2
                    || danger==0 && !line || action.action.equals("CLOAK")) return action;
            int best=-1, score=danger*5;
            for(int p:around(v,v.pos)) {
                if(!safeTile(v,p) || !openStep(v,p) || v.source.rows.containsKey("cloud"+p)
                        || p==lastAvoided || failedActions.contains(v.pos+"/MOVE/"+p+"/0")
                        || distance(v.ally,p,v.width)>2) continue;
                int rank=5*fieldRisk(v,p,true)+distance(v.ally,p,v.width);
                if(rank<score){score=rank;best=p;}
            }
            if(best<0) return action;
            cornerMoves++;
            lastAvoided=v.pos;
            return new Input("MOVE",best,0);
        }

        Input crossfire(PublicDungeon v,Input original) {
            String policy=System.getProperty("trial.crossfire","");
            if(policy.isEmpty() || v.branch!=0 || !v.offered || v.depth<7 || v.depth>9
                    || skirmishSteps>=Integer.getInteger("trial.evadeBudget",12)
                    || !original.action.matches("WAIT|ATTACK|THROW|SEARCH|CLOAK|MOVE|GUIDING_LIGHT|SHIELD_OF_LIGHT")
                    || v.buffs.contains(BuffIndicator.BLINDNESS)) return original;
            boolean squad=policy.matches("team|avoid|combine");
            int target=-1, range=1000;
            for(int p:new TreeSet<>(v.monsters.keySet())) {
                if(!enemy(v,p) || !v.visible(p) || !v.monsters.get(p).equals("DM100")) continue;
                int d=distance(v.pos,p,v.width);
                if(d<range) { target=p;range=d; }
            }
            if(target<0 && (!squad || v.monsters.size()<2)) return original;
            int risk=fieldRisk(v,v.pos,squad);
            boolean rogue=v.heroClass.equals("ROGUE");
            boolean clearShot=target>=0 && publicShot(v,v.pos,target,false,v.ally);
            Input answer=null;
            int proposed=original.action.equals("MOVE")?fieldRisk(v,original.cell,squad):risk;
            if(range==1 && !policy.equals("avoid") && contacts(v,v.pos)<=1)
                answer=new Input("ATTACK",target,0);
            if(answer==null && clearShot && range>1 && policy.matches("beam|combine")) {
                answer=resource(v,rogue?"THROW":"GUIDING_LIGHT",target);
            }
            if(answer==null && rogue && risk>=8 && policy.matches("veil|combine")
                    && (v.ally<0 || v.hp<=9 || fieldRisk(v,v.ally,true)<risk && distance(v.pos,v.ally,v.width)<=2))
                answer=resource(v,"CLOAK",0);
            int score=proposed*4, best=-1;
            if(answer==null && !policy.equals("beam") && !policy.equals("veil")
                    && (proposed>0 || target>=0 && range<=3)) {
                for(int p:around(v,v.pos)) {
                    if(!openStep(v,p) || !safeTile(v,p) || v.source.rows.containsKey("cloud"+p)
                            || dartHints.contains(p) || failedActions.contains(v.pos+"/MOVE/"+p+"/0")) continue;
                    int d=target<0?0:distance(p,target,v.width);
                    int value=4*fieldRisk(v,p,squad)+(p==backtrack?18:0)+Math.min(5,visits.getOrDefault(p,0));
                    if(policy.equals("close") || policy.equals("combine") && rogue) value+=11*(d-range);
                    else if(policy.equals("turn")) value+=3*(d-range);
                    else if(policy.equals("avoid")) value-=2*d;
                    if(squad && v.ally>=0) value+=4*Math.max(0,distance(p,v.ally,v.width)-2);
                    if(value<score) {best=p;score=value;}
                }
                if(best>=0) answer=new Input("MOVE",best,0);
            }
            if(answer==null || answer.toString().equals(original.toString())
                    || failedActions.contains(v.pos+"/"+answer)) return original;
            backtrack=v.pos;
            skirmishSteps++;
            System.out.printf("CROSSFIRE depth=%d pos=%d visible=%s risk=%d initial=%s proposed=%d issued=%s%n",
                    v.depth,v.pos,v.monsters,risk,original,proposed,answer);
            return answer;
        }

        Input guardColumn(PublicDungeon v, Input out) {
            int leash=Integer.getInteger("trial.columnRadius",0);
            if(leash==0 || v.depth!=5 || !v.offered || knownExit>=0 || v.stair>=0
                    || !out.action.matches("ATTACK|THROW|GUIDING_LIGHT|MOVE|WAIT|SEARCH|CLOAK")) return out;
            boolean rogue=v.heroClass.equals("ROGUE");
            boolean paired=v.ally>=0 && v.visible(v.ally);
            if(paired) { lastLeader=v.ally;lostSight=0; }
            else lostSight++;
            for(var mob:v.monsters.entrySet()) if("Goo".equals(mob.getValue()) && v.visible(mob.getKey())) {
                int p=mob.getKey(), gap=distance(v.pos,p,v.width);
                if(v.source.rows.containsKey("charge"+p)) return out;
                if(!rogue && publicShot(v,v.pos,p,false,v.ally)) {
                    Input ray=resource(v,"GUIDING_LIGHT",p);
                    if(ray!=null) return ray;
                }
                if(gap==1 && !out.action.equals("CLOAK")) return new Input("ATTACK",p,0);
                if(gap<=5 && rogue && paired && gap>1 && publicShot(v,v.pos,p,false,v.ally)) {
                    Input blade=resource(v,"THROW",p);
                    if(blade!=null) return blade;
                }
                return out;
            }
            if(!calm(v) || lastLeader<0 || lostSight>6 || !lastAllyAlive) return out;
            if(rogue && paired && distance(v.pos,v.ally,v.width)>leash && ++leaderWait<=3) return new Input("WAIT",0,0);
            if(!rogue && v.pos!=lastLeader && (!paired || distance(v.pos,lastLeader,v.width)>1)) {
                int p=tetherStep(v,lastLeader,backtrack,false,false);
                backtrack=v.pos;
                if(p>=0) return new Input("MOVE",p,0);
            }
            if(!rogue && paired && distance(v.pos,lastLeader,v.width)==1 && ++leaderWait<=2) return new Input("WAIT",0,0);
            leaderWait=0;
            return out;
        }

        // Never infer Goo's next charge. Use the visible wind-up and floor only.
        private int drawBack, retreatGoo, rearSteps, volleyCount;
        Input dryGround(PublicDungeon v,Input prior) {
            String plan=System.getProperty("trial.bank","");
            if(plan.isEmpty() || v.depth!=5 || !v.offered
                    || !prior.action.matches("ATTACK|WAIT|MOVE|CLOAK|THROW|GUIDING_LIGHT|HOLY_WEAPON")) return prior;
            for(var m:v.monsters.entrySet()) {
                int goo=m.getKey();
                if(!v.visible(goo) || !m.getValue().equals("Goo")) continue;
                boolean rogue=v.heroClass.equals("ROGUE");
                int range=distance(v.pos,goo,v.width);
                boolean wet=v.terrain(goo)==Terrain.WATER;
                String charge=v.source.rows.getOrDefault("charge"+goo,"0");
                boolean danger=!charge.equals("0") && range<=2;
                // Break contact before running out of HP, using the last visible
                // partner as cover. Do not chase back into range on the next step.
                int cover=Integer.getInteger("trial.rearAt",0);
                if(cover>0 && rogue && v.hp<=cover && !danger && v.ally>=0 && v.visible(v.ally)
                        && distance(v.ally,goo,v.width)<=2 && rearSteps<Integer.getInteger("trial.rearMoves",5)) {
                    int best=-1,rank=-999;
                    for(int p:around(v,v.pos)) {
                        if(!openStep(v,p) || !safeTile(v,p) || !v.visible(p) || v.ally==p || v.monsters.containsKey(p)
                                || failedActions.contains(v.pos+"/MOVE/"+p+"/0")) continue;
                        int d=distance(p,goo,v.width),near=distance(p,v.ally,v.width);
                        if(d<=range || near>2) continue;
                        int score=(v.terrain(p)==Terrain.WATER?3:0)-near;
                        if(score>rank){best=p;rank=score;}
                    }
                    if(range<=2 && best>=0) {rearSteps++;return new Input("MOVE",best,0);}
                    if(range>1){rearSteps++;return new Input("WAIT",0,0);}
                }
                // Attack from the back before trying to occupy a square
                // where the cloaked ally was last seen. Ballistics remain authoritative.
                if(!rogue && !danger && range>1 && volleyCount<Integer.getInteger("trial.openBolts",0)
                        && publicShot(v,v.pos,goo,false,v.ally)) {
                    Input light=resource(v,"GUIDING_LIGHT",goo);
                    if(light!=null) { volleyCount++; return light; }
                }
                boolean fallBack=wet && drawBack<Integer.getInteger("trial.bankSteps",3) && range<=2 && plan.contains("draw");
                if(danger && (range==2 || plan.contains("safe") || plan.contains("dodge") && charge.equals("1")) || fallBack) {
                    int pick=-1,score=-10000;
                    for(int p:around(v,v.pos)) {
                        if(!openStep(v,p) || !safeTile(v,p) || !v.visible(p) || v.ally==p || v.monsters.containsKey(p)
                                || failedActions.contains(v.pos+"/MOVE/"+p+"/0")) continue;
                        int d=distance(p,goo,v.width);
                        if(d<=range) continue;
                        int rank=15*d+(v.terrain(p)==Terrain.WATER?2:0)-(v.ally<0?0:distance(p,v.ally,v.width));
                        if(rank>score){pick=p;score=rank;}
                    }
                    if(pick>=0) {
                        if(fallBack) drawBack++;
                        return new Input("MOVE",pick,0);
                    }
                }
                int lead=Integer.getInteger("trial.gooSupport",0);
                // Bring the second melee weapon into range. A wounded scout can
                // give up the front only if the partner is actually in sight.
                if(lead>0 && !danger && !fallBack) {
                    if(!rogue && v.ally<0 && Boolean.getBoolean("trial.waterGuard") && range==2
                            && v.terrain(v.pos)==Terrain.WATER && drawBack++<4)
                        return new Input("WAIT",0,0);
                    if(!rogue && range>1 && (v.ally>=0 && distance(v.ally,goo,v.width)<=lead || range==2)) {
                        int best=-1,cost=10000;
                        for(int p:around(v,v.pos)) {
                            if(!openStep(v,p) || !safeTile(v,p) || !v.visible(p) || v.monsters.containsKey(p) || p==v.ally
                                    || failedActions.contains(v.pos+"/MOVE/"+p+"/0")) continue;
                            int gap=distance(p,goo,v.width);
                            if(gap>=range) continue;
                            int score=gap*10+(v.terrain(p)==Terrain.WATER?-2:0)
                                    + (v.ally>=0 && distance(p,v.ally,v.width)<=1 ? 1 : 0);
                            if(score<cost){cost=score; best=p;}
                        }
                        if(best>=0) return new Input("MOVE",best,0);
                    }
                    if(rogue && range==1 && v.ally>=0 && distance(v.ally,goo,v.width)<=2
                            && v.hp<=Integer.getInteger("trial.yieldHP",8) && retreatGoo<Integer.getInteger("trial.yieldLimit",2)) {
                        int pick=-1;
                        for(int p:around(v,v.pos)) if(openStep(v,p) && safeTile(v,p) && v.visible(p)
                                && v.ally!=p && !v.monsters.containsKey(p) && distance(p,goo,v.width)==2
                                && distance(p,v.ally,v.width)<=2) pick=p;
                        if(pick>=0) {retreatGoo++;return new Input("MOVE",pick,0);}
                    }
                }
                if(!rogue && plan.contains("strike") && !danger && !v.buffs.contains(BuffIndicator.HOLY_WEAPON)) {
                    for(var it:v.belongings) if(it.charges>0 && v.actions(it).contains("CAST")) {
                        Input buff=new Input("HOLY_WEAPON",v.pos,it.id);
                        if(!failedActions.contains(v.pos+"/"+buff)) return buff;
                    }
                }
                if(!rogue && !plan.contains("reserve") && publicShot(v,v.pos,goo,false,v.ally)) {
                    var bolt=resource(v,"GUIDING_LIGHT",goo);
                    if(bolt!=null) return bolt;
                }
                if(range==1) {
                    if(rogue && !danger && (v.hp<Integer.getInteger("trial.hideAt",12) || !plan.contains("save"))) {
                        var hide=resource(v,"CLOAK",0);
                        if(hide!=null) return hide;
                    }
                    return new Input("ATTACK",goo,0);
                }
                if(!charge.equals("0")) return new Input("WAIT",0,0);
                if(range==2 && wet && drawBack<5 && plan.contains("draw")) {
                    drawBack++;
                    return new Input("WAIT",0,0);
                }
            }
            return prior;
        }

        // Avoid committing both heroes to a newly sighted guard's lane.
        // A last sighting is a short-lived routing penalty, never a live target.
        private int cautionDepth=-1, cautionLeft, approach=-1, peelMoves;
        Input yieldPassage(PublicDungeon v, Input plan) {
            String mode=System.getProperty("trial.passage","");
            if (mode.isEmpty() || v.branch!=0 || v.depth<6 || v.depth>9 || !v.offered) return plan;
            if (cautionDepth!=v.depth) {
                cautionDepth=v.depth;
                approach=-1;
                cautionLeft=peelMoves=0;
            }
            if (!plan.action.matches("MOVE|CLOAK|WAIT|ATTACK|SEARCH|GUIDING_LIGHT|HOLY_WARD")
                    || v.buffs.contains(BuffIndicator.BLINDNESS) || !lastAllyAlive) return plan;
            boolean rogue=v.heroClass.equals("ROGUE");
            boolean pair=v.ally>=0 && v.visible(v.ally);
            int nearest=1000, threat=-1;
            for (int p:new TreeSet<>(v.monsters.keySet())) {
                if (!v.visible(p) || !enemy(v,p)) continue;
                int d=distance(v.pos,p,v.width);
                if (d==1) return plan;
                if (d<nearest && v.monsters.get(p).matches("Guard|DM100|Necromancer|Skeleton|Thief")){
                    nearest=d;
                    threat=p;
                }
            }
            if (threat>=0) {
                approach=threat;
                cautionLeft=Integer.getInteger("trial.avoidTurns",10);
            }
            if (cautionLeft<=0 || peelMoves>=18 || knownExit>=0) return plan;
            cautionLeft--;
            boolean lead=mode.contains("lead");
            if (lead && !rogue) {
                if (threat>=0 && publicShot(v,v.pos,threat,false,v.ally)) {
                    Input cast=resource(v,"GUIDING_LIGHT",threat);
                    if (cast!=null) return cast;
                }
                return plan;
            }
            if (lead && (!pair || distance(v.pos,v.ally,v.width)>2
                    || distance(v.ally,approach,v.width)<distance(v.pos,approach,v.width))) return plan;
            if (threat>=0 && rogue && nearest<=3 && mode.contains("veil")
                    && !v.buffs.contains(BuffIndicator.INVISIBLE)) {
                Input hide=resource(v,"CLOAK",0);
                if (hide!=null) return hide;
            }
            int start=distance(v.pos,approach,v.width);
            int best=-1, score=Integer.MIN_VALUE;
            for (int p:around(v,v.pos)) {
                if (!safeTile(v,p) || !openStep(v,p) || v.source.rows.containsKey("cloud"+p)
                        || dartHints.contains(p) || failedActions.contains(v.pos+"/MOVE/"+p+"/0")) continue;
                int gap=distance(p,approach,v.width);
                if (gap<start || pair && distance(v.ally,p,v.width)>3) continue;
                int grade=(gap-start)*8-4*fieldRisk(v,p,true)-(p==backtrack?7:0)
                        -Math.min(8,visits.getOrDefault(p,0));
                if (threat>=0 && behindCover(v,threat,p)) grade+=10;
                if (mode.contains("fork")) for (int a:around(v,p))
                    if (a>=0 && a<v.width*v.height && v.terrain(a)<0) grade+=3;
                if (pair) grade-=3*distance(v.ally,p,v.width);
                if (grade>score) {score=grade;best=p;}
            }
            if (best<0) return plan;
            peelMoves++;
            backtrack=v.pos;
            return new Input("MOVE",best,0);
        }

        private int swaps;
        Input shareFront(PublicDungeon v,Input previous) {
            String role=System.getProperty("trial.skirmish","");
            if(role.isEmpty() || v.depth<7 || v.depth>9 || !v.offered || swaps>=20
                    || !previous.action.matches("ATTACK|THROW|MOVE|CLOAK|WAIT|GUIDING_LIGHT|HOLY_WEAPON")) return previous;
            boolean rogue=v.heroClass.equals("ROGUE");
            boolean pair=v.ally>=0 && v.visible(v.ally);
            if(!pair && !v.monsters.containsValue("DM100") && !v.monsters.containsValue("Guard")) return previous;
            int target=-1, priority=999, count=0;
            for(int p:new TreeSet<>(v.monsters.keySet())) if(enemy(v,p) && v.visible(p)) {
                int gap=distance(v.pos,p,v.width);
                int score=gap*4-(v.monsters.get(p).matches("DM100|Guard|Necromancer")?2:0);
                if(score<priority){priority=score;target=p;}
                count++;
            }
            if(target<0) return previous;
            int gap=distance(v.pos,target,v.width);
            int allyRange=pair ? distance(v.ally,target,v.width):0;
            boolean far=gap>1, many=count>1;
            boolean low=v.hp<=Integer.getInteger("trial.coverHP",12);
            boolean hidden=v.buffs.contains(BuffIndicator.INVISIBLE);
            boolean spare=rogue && low && pair && !hidden && (role.contains("swap") || role.contains("back"));
            if(role.contains("flank") && !many && gap>1 && v.monsters.get(target).contains("Skeleton")) return previous;
            if(rogue && low && !hidden && (gap<=2 || many || role.contains("veil")) && !role.contains("back")){
                var hide=resource(v,"CLOAK",0);
                if(hide!=null) {swaps++;return hide;}
            }
            if(!rogue && publicShot(v,v.pos,target,false,v.ally) && (far || role.contains("ray"))) {
                var light=resource(v,"GUIDING_LIGHT",target);
                if(light!=null) {swaps++;return light;}
            }
            if(!far && !spare && !role.contains("avoid") && (hidden || !many || v.hp>10)) {
                swaps++;
                return new Input("ATTACK",target,0);
            }
            int best=-1,score=Integer.MAX_VALUE;
            for(int p:around(v,v.pos)) {
                if(!v.visible(p) || !openStep(v,p) || !safeTile(v,p) || v.ally==p || v.monsters.containsKey(p)
                        || failedActions.contains(v.pos+"/MOVE/"+p+"/0") || v.source.rows.containsKey("cloud"+p)) continue;
                int d=distance(p,target,v.width);
                int ad=pair ? distance(p,v.ally,v.width):0;
                int cost=(many?2:1)*fieldRisk(v,p,true)+(p==backtrack?7:0)+Math.max(0,ad-2)*6;
                if(spare || role.contains("avoid")) {
                    cost+=8*Math.max(0,(spare ? Math.max(2,allyRange+1):4)-d);
                    if(spare) cost+=ad;
                } else {
                    cost+=d*10;
                    if(rogue && pair && inRay(v,v.ally,target,p)) cost+=9;
                }
                if(cost<score) {score=cost;best=p;}
            }
            if(best>=0) { swaps++;backtrack=v.pos;return new Input("MOVE",best,0); }
            return previous;
        }

        private int sewerRest;
        private boolean leaving;

        // Do this after exploration overrides so the search policy cannot turn a rest into a move.
        Input stageSewers(PublicDungeon v,Input original) {
            if(v.depth>5 || !v.offered || !original.action.matches("MOVE|WAIT|SEARCH")) return original;
            int cap=Integer.getInteger("trial.entryRecovery",0);
            if(cap<=0 || v.depth!=5 || leaving) return original;
            if(!calm(v) || v.ally<0 || !safeTile(v,v.pos) || v.source.rows.containsKey("cloud"+v.pos)
                    || v.buffs.contains(BuffIndicator.STARVATION) || sewerRest>=cap){
                leaving=true;
                return original;
            }
            if(v.buffs.contains(BuffIndicator.HUNGER)) {
                for(var i:v.belongings) if(v.actions(i).contains("EAT")
                        && !failedActions.contains(v.pos+"/EAT/0/"+i.id)) return new Input("EAT",0,i.id);
                if (v.hp==v.maxHp) { leaving=true; return original; }
            }
            sewerRest++;
            return new Input("WAIT",0,0);
        }

        Input respondToVisibleGoo(PublicDungeon view, Input choice) {
            if (!Boolean.getBoolean("trial.faceGoo") || view.depth != 5
                    || choice.action.equals("REVIVE") || choice.action.equals("DRINK"))
                return choice;
            if (Boolean.getBoolean("trial.campGoo") && bossCampTurns<60 && Guide.calm(view)
                    && view.ally>=0 && lastAllyAlive && !view.source.rows.containsKey("trap"+view.pos)
                    && view.source.rows.entrySet().stream().noneMatch(e -> e.getKey().matches("b[0-9]+")
                    && e.getValue().startsWith(BuffIndicator.STARVATION+","))) {
                bossCampTurns++;
                return new Input("WAIT",view.pos,0);
            }
            for (Map.Entry<Integer,String> monster : view.monsters.entrySet()) {
                if (!monster.getValue().equals("Goo")) continue;
                int boss = monster.getKey();
                int current = distance(view.pos,boss,view.width);
                boolean charging = view.source.rows.containsKey("charge"+boss);
                boolean lure = Boolean.getBoolean("trial.lureGoo") && view.terrain(boss)==Terrain.WATER;
                boolean screen = Boolean.getBoolean("trial.screenWounded") && view.hp*2<view.maxHp
                        && view.ally>=0 && lastAllyAlive && view.visible(view.ally);
                boolean waterFight = Boolean.getBoolean("trial.fightFromWater");
                if (waterFight && choice.action.equals("GUIDING_LIGHT") && !charging
                        && view.belongings.stream().anyMatch(it -> it.id==choice.item && it.charges>=2)
                        && view.source.rows.entrySet().stream().noneMatch(e -> e.getKey().matches("b[0-9]+")
                        && e.getValue().startsWith(BuffIndicator.HOLY_WEAPON+","))) {
                    return new Input("HOLY_WEAPON",view.pos,choice.item);
                }
                if (waterFight && !charging && view.ally<0 && view.terrain(view.pos)==Terrain.WATER
                        && view.terrain(boss)!=Terrain.WATER && current==2 && choice.action.equals("MOVE"))
                    return new Input("WAIT",view.pos,0);
                if (waterFight && charging && current<=2 && "2".equals(view.source.rows.get("charge"+boss))) {
                    int escape=escapeGoo(view,boss);
                    if (escape>=0) return new Input("MOVE",escape,0);
                }
                boolean withdraw = charging || lure || screen;
                if (Boolean.getBoolean("trial.washOoze") && view.terrain(view.pos)!=Terrain.WATER
                        && view.source.rows.entrySet().stream().anyMatch(e -> e.getKey().matches("b[0-9]+")
                        && e.getValue().startsWith(BuffIndicator.OOZE+","))) {
                    int water=-1, best=Integer.MIN_VALUE;
                    for (int dy=-1;dy<=1;dy++) for (int dx=-1;dx<=1;dx++) {
                        int x=view.pos%view.width+dx,y=view.pos/view.width+dy;
                        if (x<0 || y<0 || x>=view.width || y>=view.height) continue;
                        int cell=y*view.width+x;
                        if (!view.visible(cell) || view.terrain(cell)!=Terrain.WATER || cell==view.ally
                                || view.monsters.containsKey(cell) || blocked.contains(cell)
                                || view.source.rows.containsKey("trap"+cell) || view.source.rows.containsKey("aim"+cell)) continue;
                        int gap=distance(cell,boss,view.width);
                        if (charging && gap<=2) continue;
                        int score=charging ? gap : -Math.abs(1-gap);
                        if (score>best) { best=score; water=cell; }
                    }
                    if (water>=0) return new Input("MOVE",water,0);
                }
                if (!charging && !(choice.action.equals("MOVE") || choice.action.equals("ATTACK")
                        || choice.action.equals("WAIT"))) return choice;
                if (charging && current>2) return new Input("WAIT",view.pos,0);
                if (screen && !charging && current>=2 && distance(view.ally,boss,view.width)<current)
                    return new Input("WAIT",view.pos,0);
                if (!withdraw && current==1) return new Input("ATTACK",boss,0);
                int best = -1, score = Integer.MIN_VALUE;
                for (int dy=-1;dy<=1;dy++) for (int dx=-1;dx<=1;dx++) {
                    int x=view.pos%view.width+dx, y=view.pos/view.width+dy;
                    if (x<0 || y<0 || x>=view.width || y>=view.height) continue;
                    int cell=y*view.width+x, tile=view.terrain(cell);
                    if (cell==view.pos || cell==view.ally || !view.visible(cell) || tile<0
                            || (Terrain.flags[tile]&Terrain.PASSABLE)==0 || blocked.contains(cell)
                            || view.monsters.containsKey(cell) || view.source.rows.containsKey("trap"+cell)
                            || view.source.rows.containsKey("aim"+cell)) continue;
                    int gap=distance(cell,boss,view.width);
                    if (withdraw ? gap<=current : gap>=current) continue;
                    int value=(withdraw ? 20 : -20)*gap;
                    if (screen) value-=12*distance(cell,view.ally,view.width);
                    if (view.ally>=0) value-=distance(cell,view.ally,view.width);
                    if (tile==Terrain.WATER) value+=waterFight ? 12 : lure ? -8 : -1;
                    if (value>score) { score=value; best=cell; }
                }
                if (best>=0) return new Input("MOVE",best,0);
                if (charging && choice.action.equals("MOVE") && distance(choice.cell,boss,view.width)<current)
                    return new Input("WAIT",view.pos,0);
            }
            return choice;
        }

        // Stay on this seat's last sighting for at most three decisions, never
        // follow through unexplored cells or occupy a companion's escape tile.
        private int sight=-1, age;
        // After a boss fight the two displays may remember different parts of
        // the level. Search the edges of this hero's own map until the stair
        // is known. Stand BESIDE it; the transition itself rejects MOVE.
        private int watch;
        // Follow the other seat's trail using only the last two sightings from this replica.
        // Lose the trail after six decisions. Never wait indefinitely for the leader.
        private int trailHead=-1, trailTail=-1, trailWait, trailSpent;

        private boolean marching() { return System.getProperty("trial.march") != null; }

        private int kitMoves;
        private boolean boughtKit;

        // Independent follow-up to the two-ration trial. No inventory is shared.
        Input afterRations(PublicDungeon v,Input choice) {
            String kit=System.getProperty("trial.kit","");
            if (v.depth!=6 || !v.offered || kit.isEmpty() || !kit.startsWith(v.heroClass)
                    || !choice.action.matches("WAIT|MOVE|PICK_UP|SEARCH") || !calm(v) || kitMoves>=14) return choice;
            int sprite=kit.endsWith("leather")? ItemSpriteSheet.ARMOR_LEATHER:ItemSpriteSheet.SHURIKEN;
            for (PublicDungeon.Loot it:v.belongings) if(it.sprite==sprite) {
                if (sprite==ItemSpriteSheet.ARMOR_LEATHER && it.slot.equals("BAG") && v.actions(it).contains("EQUIP")
                        && !rejectedItems.contains(it.id)) return new Input("EQUIP",0,it.id);
                return choice;
            }
            if (boughtKit) return choice;
            int goal=-1;
            long handle=-1;
            for (String key:v.source.rows.keySet()) if(key.startsWith("quote")) {
                int c=Integer.parseInt(key.substring(5));
                if (!v.visible(c) || !Integer.toString(sprite).equals(v.source.rows.get("sale"+c))) continue;
                String[] fields=v.source.rows.get(key).split(",");
                if (fields[3].equals("1") && Integer.parseInt(fields[1])<=Integer.parseInt(v.source.rows.getOrDefault("gold","0"))
                        && !rejectedItems.contains(Long.parseLong(fields[0])) && (goal<0 || c<goal)) {
                    goal=c;
                    handle=Long.parseLong(fields[0]);
                }
            }
            if (goal<0) return choice;
            if (goal==v.pos) return new Input("BUY",goal,handle);
            int step=-1, gap=distance(v.pos,goal,v.width);
            for (int i=-1;i<=1;i++) for(int j=-1;j<=1;j++) {
                int c=v.pos+i*v.width+j;
                if (c<=0 || c>=v.width*v.height || distance(v.pos,c,v.width)!=1 || !openStep(v,c)
                        || v.terrain(c)==Terrain.ENTRANCE || downstairs(v.terrain(c))) continue;
                int d=distance(c,goal,v.width);
                if (d<gap) { step=c;gap=d; }
            }
            kitMoves++;
            return step<0 ? choice:new Input("MOVE",step,0);
        }

        private int shelter, observedStill=-1, stillTurns, withdrawals;

        // A companion standing still is observable. Its health, hunger and intent are not.
        Input rearGuard(PublicDungeon v, Input choice, int percent) {
            if (percent==0 || v.depth<6 || v.depth>9 || !v.offered || v.branch!=0
                    || !choice.action.matches("ATTACK|GUIDING_LIGHT|MOVE|WAIT|PICK_UP|SEARCH")) return choice;
            int gap=v.ally<0 ? Integer.MAX_VALUE : distance(v.pos,v.ally,v.width);
            stillTurns=observedStill==v.ally && v.ally>=0 ? stillTurns+1:0;
            observedStill=v.ally;
            boolean hurt=v.hp*100<v.maxHp*percent;
            if (calm(v)) {
                withdrawals=0;
                if (knownExit<0 && v.ally>=0 && gap<=3 && shelter<48 && (hurt && !new Meals(v).hungry
                        || stillTurns>=2 && stillTurns<9 && choice.action.equals("MOVE") && distance(v.ally,choice.cell,v.width)>gap)) {
                    shelter++;
                    return new Input("WAIT",0,0);
                }
                return choice;
            }
            if (!hurt || v.ally<0 || !lastAllyAlive || withdrawals>=5) return choice;
            int danger=dangerDistance(v,v.pos), best=-1, score=Integer.MIN_VALUE;
            for (int i=-1;i<=1;i++) for(int j=-1;j<=1;j++) {
                int c=v.pos+i*v.width+j;
                if (c<=0 || c>=v.width*v.height || distance(v.pos,c,v.width)!=1 || !openStep(v,c)
                        || v.terrain(c)==Terrain.ENTRANCE || downstairs(v.terrain(c))) continue;
                int far=dangerDistance(v,c);
                if (distance(c,v.ally,v.width)>2 || far<=danger) continue;
                int merit=far*5-distance(c,v.ally,v.width);
                if (merit>score) { score=merit;best=c; }
            }
            if (best<0) return choice;
            withdrawals++;
            return new Input("MOVE",best,0);
        }

        private int standoff;
        // Do not march past a visible adjacent threat or charge alone into a distant pack.
        Input keepContact(PublicDungeon v,Input choice) {
            if (!v.offered || v.branch!=0 || v.depth<6 || v.depth>9 || !choice.action.matches("ATTACK|MOVE|SEARCH|WAIT|PICK_UP"))
                return choice;
            int best=-1, score=Integer.MAX_VALUE;
            for (int c:v.monsters.keySet()) {
                if (!v.visible(c) || !enemy(v,c) || distance(v.pos,c,v.width)!=1) continue;
                int rank=(v.ally>=0 && distance(v.ally,c,v.width)<=1 ? 0:1);
                if (rank<score || rank==score && c<best) { best=c; score=rank; }
            }
            if (best>=0) {
                standoff=0;
                return new Input("ATTACK",best,0);
            }
            if (calm(v)) { standoff=0; return choice; }
            if (standoff++<3 && choice.action.equals("MOVE") && dangerDistance(v,v.pos)<=4) {
                if (v.ally>=0 && distance(v.pos,v.ally,v.width)>1) {
                    int c=stepToLastPartner(v);
                    if (c>=0 && openStep(v,c) && !downstairs(v.terrain(c)) && v.terrain(c)!=Terrain.ENTRANCE
                            && dangerDistance(v,c)>1) return new Input("MOVE",c,0);
                }
                if (dangerDistance(v,choice.cell)<dangerDistance(v,v.pos)) return new Input("WAIT",0,0);
            }
            return choice;
        }

        Input march(PublicDungeon v,Input choice) {
            if (!marching() || !v.offered || v.depth<6 || v.depth>9 || v.branch!=0) return choice;
            if (v.ally>=0 && v.ally!=trailHead) {
                trailTail=trailHead;
                trailHead=v.ally;
                trailWait=0;
                trailSpent=0;
            }
            if (!calm(v) || knownExit>=0 || !lastAllyAlive || lastAlly<0 || missingTurns>6
                    || !choice.action.matches("MOVE|WAIT|SEARCH") || trailSpent>=7) return choice;
            if (v.heroClass.equals(System.getProperty("trial.march"))) {
                // Let a visible follower catch up, but give way if the passage is blocked.
                if (v.ally>=0 && distance(v.pos,v.ally,v.width)>2 && trailWait++<2)
                    return new Input("WAIT",0,0);
                return choice;
            }
            int target=v.ally>=0 && trailTail>=0 && distance(trailTail,v.ally,v.width)==1 ? trailTail:lastAlly;
            int best=-1, score=Integer.MAX_VALUE;
            for (int i=-1;i<=1;i++) for(int j=-1;j<=1;j++) {
                int c=v.pos+i*v.width+j;
                if (c<=0 || c>=v.width*v.height || c==v.pos || distance(v.pos,c,v.width)!=1 || !openStep(v,c)
                        || v.terrain(c)==Terrain.ENTRANCE || downstairs(v.terrain(c))) continue;
                int rank=4*distance(c,target,v.width)+distance(c,lastAlly,v.width);
                if (rank<score) { score=rank; best=c; }
            }
            if (best>=0 && score < 4*distance(v.pos,target,v.width)+distance(v.pos,lastAlly,v.width)) {
                trailSpent++;
                return new Input("MOVE", best,0);
            }
            if (v.ally>=0 && distance(v.pos,v.ally,v.width)<=2 && trailWait++<2)
                return new Input("WAIT",0,0);
            return choice;
        }

        Input survey(PublicDungeon v,Input normal,String sweep) {
            if (v.branch!=0 || !v.offered || !calm(v)
                    || !normal.action.matches("MOVE|WAIT|SEARCH|UNLOCK")) return normal;
            if (v.depth>=6 && v.depth<=9) {
                if (!marching() && (v.depth!=6 || v.source.rows.keySet().stream().anyMatch(k -> k.startsWith("quote")))) return normal;
            } else if (v.depth!=5 && !(v.depth<5 && Boolean.getBoolean("trial.mapSewers"))) return normal;
            int total=v.width*v.height;
            int[] steps=new int[total],first=new int[total];
            Arrays.fill(steps,-1);
            steps[v.pos]=0;
            ArrayDeque<Integer> queue=new ArrayDeque<>();
            queue.add(v.pos);
            int destination=-1, score=Integer.MIN_VALUE, gate=-1;
            int dx=sweep.equals("east")?1:sweep.equals("west")?-1:0;
            int dy=sweep.equals("south")?1:sweep.equals("north")?-1:0;
            while(!queue.isEmpty()) {
                int p=queue.remove();
                int unexplored=0, near=-1;
                for (int i=0;i<9;i++) {
                    int x=p%v.width+i%3-1, y=p/v.width+i/3-1;
                    if (x<0 || x>=v.width || y<0 || y>=v.height || i==4) continue;
                    int at=y*v.width+x, t=v.terrain(at);
                    if (t<0) { unexplored++; continue; }
                    if (downstairs(t) || t==Terrain.LOCKED_EXIT && v.source.rows.containsKey("wornkeys")) {
                        near=at; continue;
                    }
                    if (steps[at]>=0 || t==Terrain.ENTRANCE || blocked.contains(at) || v.monsters.containsKey(at)
                            || (Terrain.flags[t]&Terrain.PASSABLE)==0 || v.source.rows.containsKey("trap"+at)
                            || v.source.rows.containsKey("aim"+at) || v.ally==at || p==v.pos && !v.visible(at)) continue;
                    steps[at]=steps[p]+1;
                    first[at]=p==v.pos ? at:first[p];
                    queue.add(at);
                }
                if (near<0 && (unexplored==0 || p==v.pos || gate>=0)) continue;
                int rank=near>=0 ? 100000-steps[p]
                        : unexplored*5+4*(dx*(p%v.width)+dy*(p/v.width))-steps[p]-20*visits.getOrDefault(p,0);
                if (rank>score) {score=rank;destination=p;gate=near;}
            }
            if (destination<0) return normal;
            if (gate>=0 && downstairs(v.terrain(gate))) knownExit=gate;
            if (destination==v.pos) {
                if (!v.visible(gate)) return normal;
                if (v.terrain(gate)==Terrain.LOCKED_EXIT) return new Input("UNLOCK",gate,0);
                if (++watch<36 || v.ally>=0 && adjacent(gate,v.ally,v.width)) return new Input("WAIT",v.pos,0);
                watch=0;
                return normal.action.equals("MOVE") && normal.cell==gate ? new Input("WAIT",v.pos,0) : normal;
            }
            int next=first[destination];
            return openStep(v,next) ? new Input("MOVE",next,0) : normal;
        }

        // Bounded, reproducible footwork comparisons. Each policy reads only
        // this seat's replica. Its tie breaks never call the world's RNG.
        private int baits, sidesteps;
        Input formation(PublicDungeon v,Input normal,int policy) {
            if (v.depth!=5 || !v.offered || normal.action.matches("REVIVE|DRINK|EAT|CONSENT|TRAVEL")) return normal;
            int target=-1;
            for(var mob:v.monsters.entrySet())
                if ("Goo".equals(mob.getValue()) && v.visible(mob.getKey())) target=mob.getKey();
            if (target<0) return normal;
            boolean cleric=v.heroClass.equals("CLERIC");
            boolean pump=v.source.rows.containsKey("charge"+target);
            boolean wet=v.terrain(target)==Terrain.WATER;
            int gap=distance(v.pos,target,v.width);
            boolean holding=gap==1 && !pump;
            if (!pump && cleric && normal.action.matches("GUIDING_LIGHT|HOLY_WEAPON")) return normal;
            if (holding) {
                if (v.heroClass.equals("ROGUE") && (v.hp*2<=v.maxHp || (policy & 1)!=0)) {
                    for(var it:v.belongings) if (it.kind.equals("CLOAK") && v.actions(it).contains("CLOAK")
                            && it.charges>0 && !v.source.rows.containsKey("cloaked"+it.id))
                        return new Input("CLOAK",0,it.id);
                }
                return new Input("ATTACK",target,0);
            }
            if (pump && gap>2) return new Input("WAIT",v.pos,0);
            if (pump && gap==1 && cleric && (policy&32)!=0 && "1".equals(v.source.rows.get("charge"+target)))
                return new Input("ATTACK",target,0);
            if (!pump && gap==2 && baits<3 && (wet || ((policy&2)!=0 && cleric) || ((policy&4)!=0 && !cleric))) {
                baits++;
                return new Input("WAIT",v.pos,0);
            }
            int best=-1, score=Integer.MIN_VALUE;
            boolean spread=(policy&8)!=0;
            for(int i=0;i<9;i++) {
                int p=v.pos+(i%3-1)+(i/3-1)*v.width;
                if(p==v.pos || !openStep(v,p) || downstairs(v.terrain(p)) || v.terrain(p)==Terrain.ENTRANCE) continue;
                int d=distance(p,target,v.width);
                if (pump?d<=gap:d>=gap) continue;
                int value=0;
                if (v.terrain(p)==Terrain.WATER) value+=(policy&16)!=0 ? 30 : 5;
                if (v.ally>=0 && v.visible(v.ally))
                    value+=(spread ? 4 : -4)*distance(p,v.ally,v.width);
                for(int j=0;j<9;j++) {
                    int c=p+(j%3-1)+(j/3-1)*v.width;
                    if(c>=0 && c<v.width*v.height && distance(c,target,v.width)>d && openStep(v,c)) value+=3;
                }
                // Alternate left/right priority in ties; avoid always lining up in a narrow exit.
                if (value>score || value==score && ((policy/64+sidesteps)&1)!=0) {
                    best=p;score=value;
                }
            }
            if(best>=0) { sidesteps++; return new Input("MOVE",best,0); }
            return gap==1 ? new Input("ATTACK",target,0) : normal;
        }

        Input pincer(PublicDungeon v, Input original) {
            if (v.depth!=5 || !v.offered || original.action.matches("REVIVE|EAT|DRINK|TRAVEL|CONSENT|CLOAK|GUIDING_LIGHT|HOLY_WEAPON"))
                return original;
            int boss=-1;
            for (var e:v.monsters.entrySet())
                if ("Goo".equals(e.getValue()) && v.visible(e.getKey())) boss=e.getKey();
            if (boss>=0) { sight=boss; age=0; }
            else if (sight<0 || v.visible(sight) || ++age>3) return original;
            int gap=distance(v.pos,sight,v.width);
            boolean duck=boss>=0 && v.source.rows.containsKey("charge"+boss);
            if (!duck && gap==1 && boss>=0) return new Input("ATTACK",boss,0);
            if (duck && gap>2) return new Input("WAIT",v.pos,0);
            boolean wide=Boolean.getBoolean("trial.wide");
            int best=-1, score=Integer.MIN_VALUE;
            for (int dy=-1;dy<=1;dy++) for (int dx=-1;dx<=1;dx++) {
                int x=v.pos%v.width+dx, y=v.pos/v.width+dy;
                if (x<0 || y<0 || x>=v.width || y>=v.height) continue;
                int p=y*v.width+x;
                if (p==v.pos || !openStep(v,p) || downstairs(v.terrain(p)) || v.terrain(p)==Terrain.ENTRANCE) continue;
                int d=distance(p,sight,v.width);
                if (duck ? d<=gap : d>=gap) continue;
                int space=0;
                for (int k=-1;k<=1;k++) for (int l=-1;l<=1;l++) {
                    int next=p+k*v.width+l;
                    if (next>0 && next<v.width*v.height && v.visible(next) && openStep(v,next)
                            && distance(next,sight,v.width)>d) space++;
                }
                int value=space*3 + (v.terrain(p)==Terrain.WATER ? 8 : 0);
                if (v.ally>=0 && v.visible(v.ally))
                    value+=(wide?3:-3)*distance(p,v.ally,v.width);
                if (value>score) { best=p; score=value; }
            }
            if (duck && gap==1 && "2".equals(v.source.rows.get("charge"+boss))
                    && Boolean.getBoolean("trial.counter")) return new Input("ATTACK",boss,0);
            return best<0 ? original : new Input("MOVE",best,0);
        }

        // Each instance serves one player. Never use a hidden partner to aim, move or select cover.
        private int coveredTurns;
        Input ambushGoo(PublicDungeon v,Input choice) {
            if (choice.action.matches("EAT|DRINK|REVIVE|TRAVEL|CONSENT|INVEST_TALENT")) return choice;
            for (var seen:v.monsters.entrySet()) {
                int target=seen.getKey();
                if (!"Goo".equals(seen.getValue()) || !v.visible(target)) continue;
                int gap=distance(v.pos,target,v.width);
                if (v.source.rows.containsKey("charge"+target)) return choice;
                if (v.heroClass.equals("ROGUE") && gap==1 && v.terrain(target)!=Terrain.WATER) {
                    for (var it:v.belongings) {
                        if (!it.kind.equals("CLOAK")) continue;
                        if (v.source.rows.containsKey("cloaked"+it.id)) return new Input("ATTACK",target,0);
                        if (it.charges>0 && v.actions(it).contains("CLOAK")) return new Input("CLOAK",0,it.id);
                    }
                    return new Input("ATTACK",target,0);
                }
                if (v.heroClass.equals("CLERIC") && v.hp*2<v.maxHp && !choice.action.equals("GUIDING_LIGHT")) {
                    if (gap<3) {
                        int cell=escapeGoo(v,target);
                        if (cell>=0 && distance(cell,target,v.width)>gap) return new Input("MOVE",cell,0);
                    }
                    if (gap>1 && v.ally>=0 && v.visible(v.ally) && distance(v.ally,target,v.width)<gap && coveredTurns<6) {
                        coveredTurns++;
                        return new Input("WAIT",v.pos,0);
                    }
                }
            }
            coveredTurns=0;
            return choice;
        }

        private boolean openStep(PublicDungeon view,int cell) {
            int tile=view.terrain(cell);
            return view.visible(cell) && tile>=0 && (Terrain.flags[tile]&Terrain.PASSABLE)!=0
                    && cell!=view.ally && !view.monsters.containsKey(cell) && !blocked.contains(cell)
                    && !view.source.rows.containsKey("aim"+cell) && !view.source.rows.containsKey("trap"+cell);
        }

        private int escapeGoo(PublicDungeon view,int boss) {
            int best=-1, bestScore=Integer.MIN_VALUE;
            for (int y=Math.max(0,view.pos/view.width-1); y<=Math.min(view.height-1,view.pos/view.width+1); y++) {
                for (int x=Math.max(0,view.pos%view.width-1); x<=Math.min(view.width-1,view.pos%view.width+1); x++) {
                    int step=y*view.width+x;
                    if (step==view.pos || !openStep(view,step)) continue;
                    int gap=distance(step,boss,view.width);
                    int score=gap>2 ? 100 : 0;
                    // Two players retreating through the same passage need different escape squares.
                    // Score the number of visible second steps outside the advertised attack radius.
                    for (int yy=Math.max(0,y-1); yy<=Math.min(view.height-1,y+1); yy++) {
                        for (int xx=Math.max(0,x-1); xx<=Math.min(view.width-1,x+1); xx++) {
                            int next=yy*view.width+xx;
                            if (next!=step && distance(next,boss,view.width)>2 && openStep(view,next)) score+=5;
                        }
                    }
                    score+=gap*2;
                    if (view.terrain(step)==Terrain.WATER) score++;
                    if (score>bestScore) { bestScore=score; best=step; }
                }
            }
            return best;
        }

        private int stepToLastPartner(PublicDungeon view) {
            int best=-1, closest=distance(view.pos,lastAlly,view.width);
            for (int dy=-1;dy<=1;dy++) for (int dx=-1;dx<=1;dx++) {
                int x=view.pos%view.width+dx, y=view.pos/view.width+dy;
                if (x<0 || x>=view.width || y<0 || y>=view.height) continue;
                int cell=y*view.width+x, tile=view.terrain(cell);
                if (cell==view.ally || !view.visible(cell) || tile<0 || (Terrain.flags[tile]&Terrain.PASSABLE)==0
                        || blocked.contains(cell) || view.monsters.containsKey(cell)
                        || view.source.rows.containsKey("trap"+cell) || view.source.rows.containsKey("aim"+cell)) continue;
                int gap=distance(cell,lastAlly,view.width);
                if (gap<closest) { closest=gap; best=cell; }
            }
            return best;
        }

        Input approachBossTogether(PublicDungeon view, int seat, Input choice) {
            if (Boolean.getBoolean("trial.fightFromWater") && view.depth==5 && lastAllyAlive
                    && knownExit<0 && Guide.calm(view) && lastAlly>=0
                    && (choice.action.equals("MOVE") || choice.action.equals("SEARCH") || choice.action.equals("WAIT"))) {
                int gap=distance(view.pos,lastAlly,view.width);
                if (seat==1 && missingTurns<=6) {
                    if (view.ally>=0 && gap<=1) return new Input("WAIT",view.pos,0);
                    int step=stepToLastPartner(view);
                    if (step>=0) return new Input("MOVE",step,0);
                }
                if (seat==0 && missingTurns<=3 && (view.ally<0 || gap>1)) return new Input("WAIT",view.pos,0);
            }
            if (!Boolean.getBoolean("trial.approachTogether") || view.depth!=5
                    || !choice.action.equals("MOVE") || view.ally<0 || !lastAllyAlive
                    || !view.visible(view.ally) || !Guide.calm(view)) return choice;
            int gap=distance(view.pos,view.ally,view.width);
            if (seat==1 && gap>1) {
                int step=-1, best=gap;
                for (int dy=-1;dy<=1;dy++) for (int dx=-1;dx<=1;dx++) {
                    int x=view.pos%view.width+dx, y=view.pos/view.width+dy;
                    if (x<0 || x>=view.width || y<0 || y>=view.height) continue;
                    int cell=y*view.width+x, tile=view.terrain(cell);
                    if (tile<0 || !view.visible(cell) || cell==view.ally || blocked.contains(cell)
                            || (Terrain.flags[tile]&Terrain.PASSABLE)==0 || view.source.rows.containsKey("trap"+cell)
                            || view.source.rows.containsKey("aim"+cell)) continue;
                    int separation=distance(cell,view.ally,view.width);
                    if (separation<best || separation==best && separation<gap && cell==choice.cell) {
                        step=cell;
                        best=separation;
                    }
                }
                if (step>=0) { bossPairWaits=0; return new Input("MOVE",step,0); }
            }
            if (distance(choice.cell,view.ally,view.width)>2 && bossPairWaits<2) {
                bossPairWaits++;
                return new Input("WAIT",view.pos,0);
            }
            bossPairWaits=0;
            return choice;
        }

        Input selectSwarmOpponent(PublicDungeon view, Input choice) {
            if (!Boolean.getBoolean("trial.focusSwarm") || !choice.action.equals("ATTACK")
                    || !"Swarm".equals(view.monsters.get(choice.cell))) return choice;
            int target=choice.cell, lowestHp=Integer.MAX_VALUE;
            for (Map.Entry<String,String> row : view.source.rows.entrySet()) {
                if (!row.getKey().matches("m[0-9]+")) continue;
                String[] mob=row.getValue().split(",");
                if (!mob[1].equals("Crab")) continue;
                int cell=Integer.parseInt(mob[0]);
                if (!view.visible(cell) || !adjacent(view.pos,cell,view.width)) continue;
                int hp=Integer.parseInt(mob[2]);
                if (hp<lowestHp) {
                    target=cell;
                    lowestHp=hp;
                }
            }
            return target==choice.cell ? choice : new Input("ATTACK",target,0);
        }

        Input followVisiblePartner(PublicDungeon v, Input choice) {
            if (!choice.action.equals("MOVE") || knownExit >= 0 || v.stair >= 0) return choice;
            if (!lastAllyAlive || lastAlly < 0 || missingTurns > 4 || distance(v.pos,lastAlly,v.width) < 3) return choice;
            int currentGap = distance(v.pos, lastAlly, v.width);
            int currentDanger = dangerDistance(v, v.pos);
            int best = -1, bestScore = Integer.MIN_VALUE;
            for (int dy=-1; dy<=1; dy++) for (int dx=-1; dx<=1; dx++) {
                int x=v.pos%v.width+dx, y=v.pos/v.width+dy;
                if (x<0 || y<0 || x>=v.width || y>=v.height) continue;
                int c=y*v.width+x, terrain=v.terrain(c);
                if (c==v.ally || !v.visible(c) || terrain<0 || (Terrain.flags[terrain]&Terrain.PASSABLE)==0
                        || blocked.contains(c) || v.monsters.containsKey(c) || v.source.rows.containsKey("trap"+c)
                        || v.source.rows.containsKey("aim"+c)) continue;
                int gap=distance(c,lastAlly,v.width), danger=dangerDistance(v,c);
                if (gap>=currentGap || danger<Math.min(3,currentDanger)) continue;
                int score=10*Math.min(4,danger)-visits.getOrDefault(c,0);
                if (score>bestScore) { best=c; bestScore=score; }
            }
            return best<0 ? choice : new Input("MOVE",best,0);
        }

        Input recoverInShop(PublicDungeon view, Input choice) {
            if (view.depth != 6 || view.ally < 0 || !lastAllyAlive || !view.monsters.containsValue("Shopkeeper")
                    || !calm(view) || !recentShooters.isEmpty()
                    || view.source.rows.containsKey("trap"+view.pos) || view.source.rows.containsKey("aim"+view.pos)
                    || !(choice.action.equals("MOVE") || choice.action.equals("SEARCH") || choice.action.equals("WAIT"))) return choice;
            if (view.hp*5 >= view.maxHp*4) return choice;
            boolean hungry = view.source.rows.entrySet().stream().anyMatch(e -> e.getKey().matches("b[0-9]+")
                    && (e.getValue().startsWith(BuffIndicator.HUNGER+",") || e.getValue().startsWith(BuffIndicator.STARVATION+",")));
            if (!hungry) return new Input("WAIT", 0, 0);
            for (PublicDungeon.Loot food : view.belongings)
                if (food.kind.equals("FOOD") && view.actions(food).contains("EAT")) return new Input("EAT", 0, food.id);
            return choice;
        }

        Input wardBeforeApproach(PublicDungeon view, Input choice) {
            if (view.depth < 6 || view.depth > 9 || !view.heroClass.equals("CLERIC")
                    || !choice.action.equals("MOVE") || dangerDistance(view, view.pos) <= 1
                    || dangerDistance(view, choice.cell) > 3 || Guide.calm(view)) return choice;
            boolean warded = view.source.rows.entrySet().stream().anyMatch(e -> e.getKey().matches("b[0-9]+")
                    && e.getValue().startsWith(BuffIndicator.HOLY_ARMOR+","));
            if (!warded) for (PublicDungeon.Loot tome : view.belongings) {
                if (tome.kind.equals("TOME") && tome.charges > 0 && view.actions(tome).contains("CAST"))
                    return new Input("HOLY_WARD", view.pos, tome.id);
            }
            return choice;
        }

        Input withdrawWhileInvisible(PublicDungeon view, Input choice) {
            if (view.depth < 6 || view.depth > 9 || view.ally >= 0 || view.hp * 2 > view.maxHp
                    || !choice.action.equals("ATTACK") || !view.heroClass.equals("ROGUE")
                    || view.monsters.entrySet().stream().filter(e -> view.visible(e.getKey())
                    && enemy(view,e.getKey())).limit(2).count() < 2) return choice;
            boolean concealed = view.source.rows.entrySet().stream().anyMatch(e -> e.getKey().matches("b[0-9]+")
                    && e.getValue().startsWith(BuffIndicator.INVISIBLE + ","))
                    || view.belongings.stream().anyMatch(item -> view.source.rows.containsKey("cloaked"+item.id));
            return concealed ? saferStep(view, choice, false) : choice;
        }

        Input meetBeforeSwarm(PublicDungeon view, Input choice) {
            if (view.depth < 6 || view.depth > 9 || !view.heroClass.equals("ROGUE")
                    || view.ally >= 0 || lastAlly < 0 || !lastAllyAlive
                    || !(choice.action.equals("MOVE") || choice.action.equals("PICK_UP"))
                    || !view.monsters.containsValue("Swarm")) return choice;
            return saferStep(view, choice, true);
        }

        // Optional guide comparison only. Never inspect another seat's inventory or invisible position.
        // A crab can close a one-step gap. Do not chase, override a heal or use unseen positions.
        Input standAgainstCrab(PublicDungeon v, Input choice) {
            if (!choice.action.equals("MOVE") || v.ally>=0 || v.monsters.size()!=1
                    || v.belongings.stream().noneMatch(x -> x.kind.equals("TOME"))) return choice;
            var entry=v.monsters.entrySet().iterator().next();
            int cell=entry.getKey();
            if (!entry.getValue().equals("Crab") || !v.visible(cell) || !adjacent(v.pos,cell,v.width)
                    || distance(choice.cell,cell,v.width)!=2) return choice;
            return new Input("ATTACK",cell,0);
        }

        Input yieldToSwarm(PublicDungeon v, Input choice) {
            if (v.hp*3>v.maxHp || v.ally<0 || !v.visible(v.ally) || !"ALIVE".equals(v.source.rows.get("allylife"))
                    || !choice.action.matches("ATTACK|MOVE|THROW")
                    || !v.monsters.containsValue("Swarm") || dangerDistance(v,v.pos)>1) return choice;
            int best=-1, score=Integer.MIN_VALUE;
            for (int dy=-1;dy<=1;dy++) for (int dx=-1;dx<=1;dx++) {
                int x=v.pos%v.width+dx, y=v.pos/v.width+dy;
                if (x<0 || y<0 || x>=v.width || y>=v.height) continue;
                int p=y*v.width+x;
                if (p==v.pos || !openStep(v,p) || dangerDistance(v,p)<=1) continue;
                int rank=-4*distance(p,v.ally,v.width)-swarmApproaches(v,p)-visits.getOrDefault(p,0);
                if (rank>score) {score=rank; best=p;}
            }
            return best<0 ? choice : new Input("MOVE",best,0);
        }

        private int swarmRetreats;
        Input avoidIsolatedSwarm(PublicDungeon view, Input choice) {
            boolean contact = view.monsters.entrySet().stream().anyMatch(e -> e.getValue().equals("Swarm")
                    && view.visible(e.getKey()) && distance(view.pos,e.getKey(),view.width)<=2);
            if (!contact || view.ally>=0) swarmRetreats=0;
            if (!contact || view.ally>=0 || !view.heroClass.equals("CLERIC") || swarmRetreats>=5
                    || !choice.action.matches("GUIDING_LIGHT|ATTACK|MOVE")) return choice;
            Input step=saferStep(view, choice, lastAlly>=0 && lastAllyAlive);
            if (step==choice) step=saferStep(view,choice,false);
            if (step==choice || !step.action.equals("MOVE")) return choice;
            swarmRetreats++;
            return step;
        }

        Input withdrawFromSwarm(PublicDungeon view, Input choice) {
            if (view.depth < 6 || view.depth > 9 || !view.heroClass.equals("ROGUE")
                    || !view.monsters.containsValue("Swarm") || dangerDistance(view,view.pos) > 4
                    || choice.action.equals("REVIVE") || choice.action.equals("DRINK")) return choice;
            for (PublicDungeon.Loot cloak : view.belongings) {
                if (!cloak.kind.equals("CLOAK")) continue;
                boolean hidden = view.source.rows.containsKey("cloaked"+cloak.id);
                if (!hidden && cloak.charges > 0 && view.actions(cloak).contains("CLOAK"))
                    return new Input("CLOAK",0,cloak.id);
                if (hidden) {
                    Input retreat = saferStep(view,choice,lastAlly>=0 && view.ally<0);
                    if (!retreat.action.equals("MOVE")) retreat = saferStep(view,choice,false);
                    return retreat;
                }
            }
            return choice;
        }

        private int swarmApproaches(PublicDungeon view, int cell) {
            int approaches = 0;
            for (int y = cell/view.width-1; y <= cell/view.width+1; y++) {
                for (int x = cell%view.width-1; x <= cell%view.width+1; x++) {
                    if (x < 0 || x >= view.width || y < 0 || y >= view.height) continue;
                    int neighbor = y*view.width+x;
                    if (neighbor == cell) continue;
                    int terrain = view.terrain(neighbor);
                    if (terrain < 0 || (Terrain.flags[terrain] & Terrain.PASSABLE) != 0) approaches++;
                }
            }
            return approaches;
        }

        private boolean heldWithPartner;

        Input holdPrisonCorridor(PublicDungeon view, Input choice) {
            if (view.depth < 6 || view.depth > 9 || !view.heroClass.equals("CLERIC")
                    || !choice.action.equals("MOVE") || !view.monsters.containsValue("Skeleton")) return choice;
            int currentGap = dangerDistance(view, view.pos);
            if (!heldWithPartner && view.ally>=0 && distance(view.pos,view.ally,view.width)<=1
                    && currentGap>1 && currentGap<=6
                    && view.belongings.stream().anyMatch(i -> i.kind.equals("TOME") && i.charges==0)) {
                heldWithPartner = true;
                return new Input("WAIT",0,0);
            }
            if (currentGap > 5 || dangerDistance(view, choice.cell) >= currentGap) return choice;
            int best = -1, score = Integer.MIN_VALUE;
            for (int y=Math.max(0,view.pos/view.width-1); y<=Math.min(view.height-1,view.pos/view.width+1); y++)
                for (int x=Math.max(0,view.pos%view.width-1); x<=Math.min(view.width-1,view.pos%view.width+1); x++) {
                    int cell = y*view.width+x;
                    if (cell==view.pos || cell==view.ally || !view.visible(cell) || !openStep(view,cell)
                            || view.source.rows.containsKey("trap"+cell) || view.source.rows.containsKey("aim"+cell)) continue;
                    int gap = dangerDistance(view,cell);
                    if (gap < currentGap) continue;
                    int value = 6*Math.min(5,gap) - 4*swarmApproaches(view,cell) - visits.getOrDefault(cell,0);
                    if (view.ally>=0) value -= 5*distance(cell,view.ally,view.width);
                    if (value>score) { score=value; best=cell; }
                }
            return best<0 ? choice : new Input("MOVE",best,0);
        }

        Input followPastShop(PublicDungeon view, Input choice) {
            if (view.depth != 6 || !view.heroClass.equals("ROGUE") || knownExit>=0 || lastAlly<0
                    || !lastAllyAlive || missingTurns>3 || !view.monsters.containsValue("Shopkeeper")
                    || !calm(view) || !choice.action.equals("MOVE"))
                return choice;
            int gap = distance(view.pos,lastAlly,view.width);
            if (distance(choice.cell,lastAlly,view.width)<=Math.max(1,gap-1)) return choice;
            int step = stepToLastPartner(view);
            if (step>=0) return new Input("MOVE",step,0);
            return view.ally>=0 && gap==1 ? new Input("WAIT",0,0) : choice;
        }

        Input guardVisiblePartner(PublicDungeon view, Input choice) {
            if (view.depth != 6 || view.branch != 0 || !view.offered || view.ally < 0 || !lastAllyAlive)
                return choice;
            if (!(choice.action.equals("MOVE") || choice.action.equals("SEARCH") || choice.action.equals("WAIT")))
                return choice;
            // Keep the cleric's target and position private unless this seat can actually see both.
            int enemy = -1;
            for (var target : new TreeMap<>(view.monsters).entrySet()) {
                if (view.visible(target.getKey()) && enemy(view,target.getKey())
                        && distance(view.ally,target.getKey(),view.width) == 1
                        && (enemy < 0 || distance(target.getKey(),view.pos,view.width) < distance(enemy,view.pos,view.width)))
                    enemy = target.getKey();
            }
            if (enemy < 0 || view.hp*2 < view.maxHp) return choice;
            if (distance(view.pos,enemy,view.width)==1) return new Input("ATTACK",enemy,0);
            for (int y=Math.max(0,view.pos/view.width-1); y<=Math.min(view.height-1,view.pos/view.width+1); y++) {
                for (int x=Math.max(0,view.pos%view.width-1); x<=Math.min(view.width-1,view.pos%view.width+1); x++) {
                    int cell=y*view.width+x;
                    int tile=view.terrain(cell);
                    if (!view.visible(cell) || tile<0 || (Terrain.flags[tile]&Terrain.PASSABLE)==0
                            || cell==view.ally || cell==view.pos || blocked.contains(cell) || view.monsters.containsKey(cell)
                            || view.source.rows.containsKey("trap"+cell) || view.source.rows.containsKey("aim"+cell)
                            || distance(cell,enemy,view.width)!=1 || distance(cell,view.ally,view.width)>1) continue;
                    int adjacent = 0;
                    for (var mob : view.monsters.entrySet()) {
                        if (enemy(view,mob.getKey()) && distance(cell,mob.getKey(),view.width)==1) adjacent++;
                    }
                    if (adjacent==1) return new Input("MOVE",cell,0);
                }
            }
            return choice;
        }

        // No cross-seat stair knowledge. Retain only this guide's own exit and recent visual contact.
        // Keep this opt-in experiment separate from the recorded sewer routes. Each
        // guide chooses its own flank, based solely on its own visible cells.
        Input stairPair(PublicDungeon v, Input choice, boolean flank) {
            if (!v.offered || v.depth!=4 || v.branch!=0 || v.stair>=0
                    || !(choice.action.matches("ATTACK|MOVE|WAIT|SEARCH|GUIDING_LIGHT"))) return choice;
            int ally = v.ally>=0 && v.visible(v.ally) ? v.ally : -1;
            int exit = knownExit;
            for (int cell=0;cell<v.width*v.height;cell++) {
                if (v.visible(cell) && downstairs(v.terrain(cell))) {
                    exit=knownExit=cell;
                    break;
                }
            }
            if (ally<0 && lastAllyAlive && missingTurns<=2) ally=lastAlly;
            if (exit<0 && (ally<0 || !v.heroClass.equals("ROGUE"))) return choice;
            int goal=exit>=0 ? exit : ally;
            int gap=distance(v.pos,goal,v.width);
            if (gap<=1 && exit<0) return choice;
            int best=-1,score=Integer.MAX_VALUE;
            for (int dy=-1;dy<=1;dy++) for (int dx=-1;dx<=1;dx++) {
                int x=v.pos%v.width+dx,y=v.pos/v.width+dy;
                if (x<0 || y<0 || x>=v.width || y>=v.height) continue;
                int cell=y*v.width+x;
                if (cell==goal || cell==ally || cell!=v.pos && (!openStep(v,cell)
                        || downstairs(v.terrain(cell)) || v.terrain(cell)==Terrain.ENTRANCE)) continue;
                int next=distance(cell,goal,v.width);
                if (next>Math.max(1,gap-1)) continue;
                int risk=0;
                for (var mob:v.monsters.entrySet()) {
                    if (!enemy(v,mob.getKey())) continue;
                    int range=distance(cell,mob.getKey(),v.width);
                    if (range==1) risk+=16;
                    else if (range==2) risk+=2;
                }
                int partner=ally<0 ? 0 : distance(cell,ally,v.width);
                int value=risk+visits.getOrDefault(cell,0);
                if (gap<=1 && !flank && cell!=v.pos) value+=100;
                else if (flank && gap<=1 && partner>0) value-=partner*3;
                else value+=partner*2;
                if (value<score) { best=cell; score=value; }
            }
            if (best<0) return choice;
            if (best!=v.pos) return new Input("MOVE",best,0);
            if (choice.action.equals("ATTACK") || choice.action.equals("GUIDING_LIGHT")) return choice;
            for (var mob:v.monsters.entrySet()) {
                if (enemy(v,mob.getKey()) && distance(mob.getKey(),v.pos,v.width)==1)
                    return new Input("ATTACK",mob.getKey(),0);
            }
            return new Input("WAIT",0,0);
        }

        Input escortExit(PublicDungeon view,Input choice) {
            if (!view.offered || view.branch!=0 || view.depth!=4 || view.stair>=0
                    || !(choice.action.equals("MOVE") || choice.action.equals("SEARCH") || choice.action.equals("WAIT")))
                return choice;
            int ally=view.ally>=0 && view.visible(view.ally) ? view.ally
                    : lastAllyAlive && missingTurns<=3 ? lastAlly : -1;
            boolean seek=knownExit>=0;
            int goal=seek ? knownExit : ally;
            if (goal<0 || !seek && !view.heroClass.equals("ROGUE")) return choice;
            int gap=distance(view.pos,goal,view.width);
            if (gap<=1) return choice;
            int best=-1,score=Integer.MAX_VALUE;
            for(int dy=-1;dy<=1;dy++) for(int dx=-1;dx<=1;dx++) {
                int x=view.pos%view.width+dx, y=view.pos/view.width+dy;
                if (x<0 || y<0 || x>=view.width || y>=view.height) continue;
                int next=y*view.width+x;
                if (!view.visible(next) || next==view.pos || next==ally || next==goal || blocked.contains(next)
                        || view.monsters.containsKey(next) || view.source.rows.containsKey("trap"+next)
                        || view.source.rows.containsKey("aim"+next)) continue;
                int tile=view.terrain(next);
                if (tile<0 || tile==Terrain.ENTRANCE || downstairs(tile) || (Terrain.flags[tile]&Terrain.PASSABLE)==0
                        || distance(next,goal,view.width)>=gap || dangerDistance(view,next)<=1) continue;
                int value=(ally<0?0:distance(next,ally,view.width))*4+visits.getOrDefault(next,0);
                if (value<score) { score=value; best=next; }
            }
            return best>=0 && (!choice.action.equals("MOVE") || choice.cell!=best)
                    ? new Input("MOVE",best,0) : choice;
        }

        private int rallyActions;

        Input rallyAtEntrance(PublicDungeon view, Input choice) {
            return rallyAlongKnownPath(view, choice, 6, 24, -1);
        }

        // Own sight only. Stop following a stale observation after reaching it,
        // losing the path or spending the small local detour budget.
        int rallyDistance=-1, detourCount;
        private int rallyPrevious=-1, lastReturn=-1;
        private boolean staleContact;

        Input thirdRally(PublicDungeon v, Input original, String mode) {
            rallyDistance=-1;
            if (v.depth!=3 || v.branch!=0 || !v.offered) return original;
            boolean visible=v.ally>=0 && v.visible(v.ally);
            if (visible) {
                detourCount=0;
                staleContact=false;
                lastReturn=-1;
            }
            int previous=rallyPrevious;
            rallyPrevious=v.pos;
            if (lastAlly<0 || !lastAllyAlive || staleContact || missingTurns>12) return original;
            int goal=lastAlly;
            if (v.pos==goal) {
                rallyDistance=0;
                staleContact=true;
                return original;
            }
            int[] step=new int[v.width*v.height], length=new int[step.length];
            Arrays.fill(step,-1);
            step[v.pos]=v.pos;
            ArrayDeque<Integer> path=new ArrayDeque<>();
            path.add(v.pos);
            while(!path.isEmpty() && step[goal]<0) {
                int c=path.remove();
                for (int dy=-1;dy<=1;dy++) for(int dx=-1;dx<=1;dx++) {
                    int x=c%v.width+dx,y=c/v.width+dy;
                    if (x<0 || y<0 || x>=v.width || y>=v.height) continue;
                    int k=x+y*v.width, t=v.terrain(k);
                    if (step[k]>=0 || t<0 || (Terrain.flags[t]&Terrain.PASSABLE)==0
                            || downstairs(t) || t==Terrain.ENTRANCE || blocked.contains(k)
                            || v.monsters.containsKey(k) || v.source.rows.containsKey("trap"+k)
                            || v.source.rows.containsKey("aim"+k) || c==v.pos && !v.visible(k)) continue;
                    step[k]=c==v.pos ? k : step[c];
                    length[k]=length[c]+1;
                    path.addLast(k);
                }
            }
            if(step[goal]<0) return original;
            rallyDistance=length[goal];
            if(mode.equals("off") || !calm(v) || v.stair>=0 || knownExit>=0
                    || !(original.action.equals("MOVE") || original.action.equals("SEARCH"))
                    || v.source.rows.containsKey("aim"+v.pos)) return original;
            boolean follower=v.heroClass.equals("CLERIC");
            if(mode.equals("trail") && !follower) return original;
            if(visible && (!follower || mode.equals("recall") || rallyDistance<3)) return original;
            if(!visible && (detourCount>=6 || missingTurns<(follower?1:4))) return original;
            int next=step[goal];
            if(!openStep(v,next) || next==v.ally || next==previous && lastReturn==v.pos) {
                if (!visible) staleContact=true;
                return original;
            }
            lastReturn=next;
            detourCount++;
            return new Input("MOVE",next,0);
        }

        private boolean reunited;
        int rallyDecisions, fourthEligible;
        Input sewerRally(PublicDungeon view, Input choice, boolean cover, int observed) {
            if (view.depth != 4 || view.branch != 0 || knownExit >= 0 || view.stair >= 0) return choice;
            fourthEligible++;
            if (view.ally >= 0 && view.visible(view.ally)) reunited=true;
            if (!reunited && observed==view.pos) reunited=true;
            if (Boolean.getBoolean("trial.delayRally") && ++rallyDecisions <= 8) return choice;
            if (!reunited) return rallyAlongKnownPath(view, choice, 4, 36, observed);
            if (cover && view.ally >= 0 && view.visible(view.ally) && Guide.calm(view)) {
                return followVisiblePartner(view, choice);
            }
            return choice;
        }

        private Input rallyAlongKnownPath(PublicDungeon view, Input choice, int depth, int bound, int observed) {
            if (!view.offered || view.depth != depth || view.branch != 0 || lastAlly >= 0
                    || view.ally >= 0 || rallyActions >= bound) return choice;
            if (!choice.action.equals("MOVE") && !choice.action.equals("SEARCH") && !choice.action.equals("WAIT"))
                return choice;
            boolean cloaked = view.belongings.stream().anyMatch(item -> view.source.rows.containsKey("cloaked"+item.id));
            if (dangerDistance(view, view.pos) <= 1 && !cloaked) return choice;
            int[] first = new int[view.width*view.height];
            Arrays.fill(first, -1);
            first[view.pos] = view.pos;
            ArrayDeque<Integer> fringe = new ArrayDeque<>();
            fringe.add(view.pos);
            while (!fringe.isEmpty()) {
                int cell = fringe.remove();
                if (observed>=0 ? cell==observed : view.terrain(cell)==Terrain.ENTRANCE) {
                    rallyActions++;
                    if (cell == view.pos) return Guide.calm(view) ? new Input("WAIT",0,0) : choice;
                    return new Input("MOVE",first[cell],0);
                }
                for (int y=Math.max(0,cell/view.width-1); y<=Math.min(view.height-1,cell/view.width+1); y++) {
                    for (int x=Math.max(0,cell%view.width-1); x<=Math.min(view.width-1,cell%view.width+1); x++) {
                        int next = y*view.width+x, tile = view.terrain(next);
                        if (first[next]>=0 || tile<0 || (Terrain.flags[tile]&Terrain.PASSABLE)==0
                                || blocked.contains(next) || view.monsters.containsKey(next)
                                || view.source.rows.containsKey("trap"+next) || view.source.rows.containsKey("aim"+next)) continue;
                        if (cell==view.pos && (!view.visible(next) || (!cloaked && dangerDistance(view,next)<2))) continue;
                        first[next] = cell==view.pos ? next : first[cell];
                        fringe.add(next);
                    }
                }
            }
            return choice;
        }

        Input takeSwarmCover(PublicDungeon view, Input choice) {
            if (view.depth < 6 || view.depth > 9 || !view.monsters.containsValue("Swarm")
                    || !(choice.action.equals("MOVE") || choice.action.equals("ATTACK") || choice.action.equals("WAIT"))) return choice;
            int best = -1, bestWidth = swarmApproaches(view, view.pos);
            int gap = dangerDistance(view, view.pos);
            for (int y = Math.max(0,view.pos/view.width-1); y <= Math.min(view.height-1,view.pos/view.width+1); y++) {
                for (int x = Math.max(0,view.pos%view.width-1); x <= Math.min(view.width-1,view.pos%view.width+1); x++) {
                    int tile = y*view.width+x, terrain = view.terrain(tile);
                    if (tile == view.pos || tile == view.ally || terrain < 0 || !view.visible(tile)
                            || (Terrain.flags[terrain] & Terrain.PASSABLE) == 0 || blocked.contains(tile)
                            || view.monsters.containsKey(tile) || view.source.rows.containsKey("trap"+tile)
                            || view.source.rows.containsKey("aim"+tile) || dangerDistance(view,tile) < Math.min(2,gap)) continue;
                    if (view.ally >= 0 && distance(tile,view.ally,view.width) > distance(view.pos,view.ally,view.width)) continue;
                    int width = swarmApproaches(view,tile);
                    if (width < bestWidth) { bestWidth = width; best = tile; }
                }
            }
            return best < 0 ? choice : new Input("MOVE",best,0);
        }

        private Input saferStep(PublicDungeon view, Input choice, boolean returnToPartner) {
            int best = -1, bestScore = Integer.MIN_VALUE, currentGap = dangerDistance(view, view.pos);
            for (int y = Math.max(0, view.pos/view.width-1); y <= Math.min(view.height-1, view.pos/view.width+1); y++)
                for (int x = Math.max(0, view.pos%view.width-1); x <= Math.min(view.width-1, view.pos%view.width+1); x++) {
                    int cell = y*view.width+x, terrain = view.terrain(cell);
                    if (cell == view.pos || !view.visible(cell) || terrain < 0 || (Terrain.flags[terrain] & Terrain.PASSABLE) == 0
                            || blocked.contains(cell) || view.monsters.containsKey(cell)
                            || view.source.rows.containsKey("trap"+cell) || view.source.rows.containsKey("aim"+cell)) continue;
                    int gap = dangerDistance(view, cell);
                    if (gap < currentGap) continue;
                    if (returnToPartner && distance(cell, lastAlly, view.width) >= distance(view.pos, lastAlly, view.width)) continue;
                    int score = 30*gap - 10*exposedTo(view, cell);
                    if (lastAlly >= 0) score -= distance(cell, lastAlly, view.width);
                    if (score > bestScore) { best = cell; bestScore = score; }
                }
            return best >= 0 ? new Input("MOVE", best, 0) : choice;
        }

        Input retreatUnderCloak(PublicDungeon view, Input choice) {
            if (!Boolean.getBoolean("trial.retreatCloaked") || view.depth<6 || view.depth>10
                    || !choice.action.equals("ATTACK") || view.hp*3>view.maxHp
                    || view.belongings.stream().noneMatch(i -> view.source.rows.containsKey("cloaked"+i.id))) return choice;
            int cell=retreat(view,true);
            return cell<0 ? choice : new Input("MOVE",cell,0);
        }

        Input yieldToVisibleSkeleton(PublicDungeon view, Input choice) {
            if (!Boolean.getBoolean("trial.yieldSkeleton") || view.depth < 6 || view.depth > 9
                    || view.hp*4 > view.maxHp || view.ally < 0 || !lastAllyAlive
                    || !(choice.action.equals("ATTACK") || choice.action.equals("MOVE"))) return choice;
            int gap = dangerDistance(view, view.pos);
            boolean close = view.monsters.entrySet().stream().anyMatch(m -> m.getValue().equals("Skeleton")
                    && view.visible(m.getKey()) && distance(view.pos, m.getKey(), view.width) <= 4);
            if (!close) return choice;
            int intendedGap = choice.action.equals("ATTACK") ? gap : dangerDistance(view, choice.cell);
            if (intendedGap > gap) return choice;
            int safest = -1, bestGap = intendedGap, bestVisits = Integer.MAX_VALUE;
            for (int y=Math.max(0,view.pos/view.width-1); y<=Math.min(view.height-1,view.pos/view.width+1); y++)
                for (int x=Math.max(0,view.pos%view.width-1); x<=Math.min(view.width-1,view.pos%view.width+1); x++) {
                int cell=y*view.width+x;
                if (cell==view.pos) continue;
                int tile = view.terrain(cell);
                if (!view.visible(cell) || tile < 0 || (Terrain.flags[tile] & Terrain.PASSABLE) == 0
                        || cell == view.ally || blocked.contains(cell) || view.monsters.containsKey(cell)
                        || view.source.rows.containsKey("aim"+cell) || view.source.rows.containsKey("trap"+cell)) continue;
                int distance = dangerDistance(view, cell), count = visits.getOrDefault(cell, 0);
                if (distance > intendedGap && (distance > bestGap || distance == bestGap && count < bestVisits)) {
                    safest = cell;
                    bestGap = distance;
                    bestVisits = count;
                }
            }
            return safest >= 0 ? new Input("MOVE", safest, 0) : choice;
        }

        Input seekClericSupplies(PublicDungeon view, Input choice) {
            if (!Boolean.getBoolean("trial.guardCleric") || (shopping.equals("original") && !view.heroClass.equals("CLERIC")) || view.depth!=6
                    || !Arrays.asList("SEARCH","WAIT","MOVE","PICK_UP").contains(choice.action)
                    || dangerDistance(view,view.pos)<=1) return choice;
            int best=-1,priority=0;
            for (var row : view.source.rows.keySet()) {
                if (!row.startsWith("quote")) continue;
                int cell=Integer.parseInt(row.substring(5));
                int value=supplyPricePriority(view,cell);
                if (value==0) continue;
                value-=distance(view.pos,cell,view.width);
                if (value>priority || value==priority && cell<best) {priority=value; best=cell;}
            }
            if (best<0) return choice;
            if (best==view.pos) return new Input("BUY",best,Long.parseLong(view.source.rows.get("quote"+best).split(",")[0]));
            int next=-1, score=Integer.MIN_VALUE;
            for (int y=Math.max(0,view.pos/view.width-1);y<=Math.min(view.height-1,view.pos/view.width+1);y++)
                for (int x=Math.max(0,view.pos%view.width-1);x<=Math.min(view.width-1,view.pos%view.width+1);x++) {
                    int cell=y*view.width+x,tile=view.terrain(cell);
                    if (!view.visible(cell) || tile<0 || (Terrain.flags[tile]&Terrain.PASSABLE)==0 || cell==view.ally
                            || view.monsters.containsKey(cell) || view.source.rows.containsKey("trap"+cell)
                            || blocked.contains(cell) || dangerDistance(view,cell)<=1
                            || distance(cell,best,view.width)>=distance(view.pos,best,view.width)) continue;
                    int value=Math.min(4,dangerDistance(view,cell))*10-visits.getOrDefault(cell,0);
                    if (value>score) {score=value; next=cell;}
                }
            return next<0 ? choice : new Input("MOVE",next,0);
        }

        // Start at a post-meal checkpoint. Consider only this seat's live offers.
        private int screens;
        // Intercept an adjacent enemy before scouting past a visible ally.
        // Do not infer anything from the ally's inventory or health.
        int anchor=-1, fallback=-1, chase=0, overrides=0, brief=0, priorCell=-1;
        boolean engaged;
        private final Set<Integer> footsteps=new HashSet<>();

        // Only public sightings survive a lost contact. Do not infer where
        // an invisible partner or any off-screen hostile moved afterwards.
        private int restDepth=-1, lastCharge, staleRest, restMoves, lastContact=-1, prevRest=-1;
        private boolean leftCamp;
        private int dangerWindow, escapeSteps, retreatTicks;
        private boolean defended;
        private final Set<Integer> campsite=new HashSet<>();
        private int screenMoves, coverSteps;

        private Input regroupUnderFire(PublicDungeon v, Input plan, boolean rogue, boolean hidden) {
            String style=System.getProperty("trial.crossfire","");
            if(style.isEmpty() || coverSteps>=Integer.getInteger("trial.coverSteps",5)
                    || !plan.action.matches("MOVE|WAIT|CLOAK|ATTACK|GUIDING_LIGHT")) return null;
            // Head back towards a known opening or step into cover rather than
            // chasing a second skeleton down a visible ranged attack line.
            List<Integer> ranged=new ArrayList<>();
            int foes=0;
            for(int cell:new TreeSet<>(v.monsters.keySet())) if(v.visible(cell) && enemy(v,cell)) {
                foes++;
                if(v.monsters.get(cell).matches("DM100|Necromancer")) ranged.add(cell);
            }
            if(foes<2 || ranged.isEmpty()) return null;
            if(style.equals("strike") && !rogue && resource(v,"GUIDING_LIGHT",ranged.get(0))!=null)
                return null;
            if(rogue && style.equals("escort") && plan.action.equals("CLOAK")) return null;
            if(rogue && !hidden && v.hp<=Integer.getInteger("trial.coverFloor",8)) return null;
            int best=-1, score=Integer.MIN_VALUE;
            int peer=v.ally>=0 ? v.ally : lastContact;
            for(int p:around(v,v.pos)) {
                if(!v.visible(p) || !safeTile(v,p) || !openStep(v,p) || p==v.ally
                        || v.source.rows.containsKey("cloud"+p) || v.source.rows.containsKey("trap"+p)
                        || failedActions.contains(v.pos+"/MOVE/"+p+"/0") || dartHints.contains(p)) continue;
                int lines=0;
                for(int cell:ranged) if(!behindCover(v,cell,p)) lines++;
                if(lines==ranged.size() && !campsite.contains(p) && !style.equals("press")) continue;
                int s=-lines*12-11*contacts(v,p)+(campsite.contains(p)?6:0);
                if(peer>=0) s-=4*distance(p,peer,v.width);
                if(style.equals("press")) s-=5*distance(p,ranged.get(0),v.width);
                if(p==lastFoot && coverSteps>0) s-=9;
                if(s>score) {score=s; best=p;}
            }
            if(best>=0) {
                coverSteps++;
                return new Input("MOVE",best,0);
            }
            return null;
        }
        // Cover a short retreat when the other seat disappears in a mixed fight.
        // The guide only knows its own chart and the last directly observed ally.
        private Input fallBackTogether(PublicDungeon v, Input plan, boolean rogue, boolean hidden, int energy) {
            String drill=System.getProperty("trial.escortWing","");
            if(drill.isEmpty() || screenMoves>=Integer.getInteger("trial.escortLimit",7)
                    || !v.monsters.values().stream().anyMatch(kind->kind.matches("DM100|Necromancer|Guard|Skeleton|NecroSkeleton")))
                return null;
            if(rogue && !hidden && v.ally>=0 && v.hp>12 && plan.action.equals("CLOAK")
                    && drill.equals("front") && contacts(v,v.pos)<2) {
                for(int q:around(v,v.pos)) {
                    if(v.monsters.containsKey(q) && enemy(v,q) && !failedActions.contains(v.pos+"/ATTACK/"+q+"/0"))
                        return new Input("ATTACK",q,0);
                }
                if(screenMoves<1) return new Input("WAIT",0,0);
            }
            if(rogue && !hidden || !rogue && v.ally>=0 || lastContact<0) return null;
            if(!rogue && energy>0 && !drill.equals("pass") && !v.buffs.contains(BuffIndicator.BLINDNESS)) {
                int chosen=-1,best=Integer.MIN_VALUE;
                for(int cell:v.monsters.keySet()) {
                    if(!v.visible(cell) || !enemy(v,cell) || partnerInLine(v,v.pos,cell) || behindCover(v,v.pos,cell)) continue;
                    int value=(v.monsters.get(cell).matches("Necromancer|DM100")?50:0)-distance(v.pos,cell,v.width);
                    if(value>best || value==best && cell<chosen) {chosen=cell;best=value;}
                }
                if(chosen>=0) {
                    Input shot=resource(v,"GUIDING_LIGHT",chosen);
                    if(shot!=null && !failedActions.contains(v.pos+"/"+shot)) return shot;
                }
            }
            if(rogue && hidden && v.ally>=0 && !drill.equals("pass") && distance(v.ally,v.pos,v.width)>=2) {
                for(int cell:around(v,v.pos))
                    if(v.monsters.containsKey(cell) && enemy(v,cell) && distance(v.ally,cell,v.width)<=2 && !failedActions.contains(v.pos+"/ATTACK/"+cell+"/0"))
                        return new Input("ATTACK",cell,0);
            }
            if(!rogue && contacts(v,v.pos)>0 && !drill.equals("pass")) {
                int safest=escapeStep(v);
                if(safest>=0 && campsite.contains(safest) && contacts(v,safest)==0
                        && !v.source.rows.containsKey("cloud"+safest) && !dartHints.contains(safest)
                        && !failedActions.contains(v.pos+"/MOVE/"+safest+"/0")) return new Input("MOVE",safest,0);
            }
            if(distance(v.pos,lastContact,v.width)>1 && (!rogue || !drill.equals("pass"))) {
                int step=tetherStep(v,lastContact,lastFoot,false,true);
                if(step>=0) return new Input("MOVE",step,0);
            }
            return null;
        }

        // Each seat uses only its own visible meter. No partner-resource handshake.
        Input regroup(PublicDungeon v,Input proposal,int index) {
            String mode=System.getProperty("trial.regroup","");
            if(mode.isEmpty() || !v.offered || v.depth<6 || v.depth>9 || v.branch!=0) return proposal;
            if(restDepth!=v.depth) {
                restDepth=v.depth;
                lastContact=prevRest=-1;
                dangerWindow=escapeSteps=retreatTicks=staleRest=restMoves=lastCharge=screenMoves=coverSteps=0;
                leftCamp=defended=false;
                campsite.clear();
            }
            boolean rogue=v.heroClass.equals("ROGUE");
            int distance=v.ally<0?99:distance(v.pos,v.ally,v.width);
            if(distance<99) lastContact=v.ally;
            int previous=prevRest;
            prevRest=v.pos;
            boolean quiet=calm(v) && safeTile(v,v.pos) && !v.source.rows.containsKey("cloud"+v.pos);
            if(quiet) campsite.add(v.pos);
            if(quiet && proposal.action.matches("MOVE|WAIT|SEARCH") && Boolean.getBoolean("trial.fieldRation")) {
                Input food=fieldRation(v);
                if(food!=null) return food;
            }
            if(!proposal.action.matches("MOVE|WAIT|SEARCH|CLOAK|ATTACK|THROW|GUIDING_LIGHT|SHIELD_OF_LIGHT")
                    || knownExit>=0 || v.stair>=0 || !lastAllyAlive) return proposal;
            var tool=v.belongings.stream().filter(x->x.kind.equals(rogue?"CLOAK":"TOME")).findFirst().orElse(null);
            if(tool==null) return proposal;
            int energy=tool.charges;
            if(energy!=lastCharge) { staleRest=0; lastCharge=energy; }
            boolean hidden=v.source.rows.containsKey("cloaked"+tool.id);
            boolean starving=v.buffs.contains(BuffIndicator.STARVATION), hungry=v.buffs.contains(BuffIndicator.HUNGER);
            int goal=mode.equals("pair2")?2:mode.equals("walk") || mode.equals("one") && !rogue?0:1;
            if(mode.equals("adaptive")) goal=hungry ? (v.hp*4<v.maxHp*3?1:0) : 2;
            if(mode.equals("reserve")) {
                // Retreat into the explored wing with one extra charge if hunger permits.
                goal=rogue ? Integer.getInteger("trial.reserveCloak",2) : Integer.getInteger("trial.reserveBook",3);
            }
            String reason="advance";
            Input selected=proposal;
            int limit=hungry?Integer.getInteger("trial.hungryLimit",42):50;
            if(!quiet || starving || hidden || staleRest>=limit) leftCamp=true;
            boolean injury=mode.equals("reserve") && v.hp*3<v.maxHp*2 && staleRest<Integer.getInteger("trial.bandage",16);
            if(!leftCamp && energy>=goal && !injury) leftCamp=true;
            if(quiet && distance>2 && lastContact>=0 && restMoves<6 && (!leftCamp || mode.equals("walk"))) {
                int next=tetherStep(v,lastContact,previous,false,false);
                if(next>=0) { selected=new Input("MOVE",next,0); reason="close"; }
                restMoves++;
            } else if(!leftCamp && distance<=2) {
                selected=new Input("WAIT",0,0);
                staleRest++;
                reason="recover";
            }
            if(Boolean.getBoolean("trial.lure") && !quiet && !starving && restMoves<12 && !hidden
                    && proposal.action.matches("MOVE|WAIT") && contacts(v,v.pos)==0 && distance<=3) {
                int danger=dangerDistance(v,v.pos);
                if(danger>1 && danger<=6 && v.monsters.values().stream().noneMatch(s->s.matches("DM100|Guard|Necromancer"))) {
                    int safest=-1, value=0;
                    for(int cell:around(v,v.pos)) {
                        if(cell==previous || !openStep(v,cell) || !safeTile(v,cell) || !campsite.contains(cell)
                                || distance(cell,v.ally,v.width)>2 || dangerDistance(v,cell)<=danger
                                || v.source.rows.containsKey("cloud"+cell) || dartHints.contains(cell)) continue;
                        int quality=dangerDistance(v,cell)-distance(cell,v.ally,v.width);
                        if(quality>value) { safest=cell; value=quality; }
                    }
                    if(safest>=0 || restMoves<4) {
                        selected=safest>=0?new Input("MOVE",safest,0):new Input("WAIT",0,0);
                        reason="lure";
                        restMoves++;
                    }
                }
            }
            String strategy=System.getProperty("trial.breakLine","");
            if(!strategy.isEmpty() && !v.buffs.contains(BuffIndicator.BLINDNESS)
                    && escapeSteps<Integer.getInteger("trial.lineLimit",22)) {
                boolean ranged=v.monsters.values().stream().anyMatch(n->n.matches("Guard|DM100|Necromancer"));
                if(ranged || v.monsters.size()>=2) dangerWindow=8;
                else if(dangerWindow>0) dangerWindow--;
                if(dangerWindow>0 && !failedActions.contains(v.pos+"/"+proposal)) {
                    boolean lead=rogue && !hidden && energy>0 && v.hp*4<=v.maxHp*3;
                    boolean timely=v.hp<=Integer.getInteger("trial.coverAt",0) && v.ally>=0;
                    Input hide=lead && ranged && (timely || !strategy.equals("open")) ? resource(v,"CLOAK",0) : null;
                    String aid=System.getProperty("trial.lineGuard","");
                    if(!rogue && ranged && !aid.isEmpty() && !defended && energy>0 && v.actions(tool).contains("CAST")) {
                        int shooter=v.monsters.entrySet().stream().filter(e->e.getValue().equals("DM100")
                                && v.visible(e.getKey())).mapToInt(Map.Entry::getKey).min().orElse(-1);
                        if(shooter>=0 && aid.equals("first") && !v.buffs.contains(BuffIndicator.LIGHT_SHIELD)
                                && v.source.rows.containsKey("talent"+Talent.SHIELD_OF_LIGHT.ordinal()))
                            hide=new Input("SHIELD_OF_LIGHT",shooter,tool.id);
                        if(shooter>=0 && aid.equals("ray") && !partnerInLine(v,v.pos,shooter) && !behindCover(v,v.pos,shooter))
                            hide=resource(v,"GUIDING_LIGHT",shooter);
                        if(aid.equals("ward") && energy>=2 && !v.buffs.contains(BuffIndicator.HOLY_ARMOR))
                            hide=new Input("HOLY_WARD",v.pos,tool.id);
                        if(hide!=null && failedActions.contains(v.pos+"/"+hide)) hide=null;
                        defended=hide!=null;
                    }
                    if(hide!=null) {
                        selected=hide;
                        reason=rogue?"conceal":"guard";
                    } else if(strategy.equals("drop") && retreatTicks<4 && ranged && previous>=0
                            && openStep(v,previous) && safeTile(v,previous) && campsite.contains(previous)
                            && distance<=3 && !hidden) {
                        selected=new Input("MOVE",previous,0);
                        retreatTicks++;
                        reason="fall-back";
                    } else if(!strategy.equals("veil") && (rogue || !strategy.equals("rear")
                            || !proposal.action.matches("GUIDING_LIGHT|SHIELD_OF_LIGHT|THROW"))) {
                        charting=crossing=true;
                        Input go;
                        try { go=frontier(v,new Input("WAIT",0,0)); }
                        finally { charting=crossing=false; }
                        if(go.action.equals("MOVE") && v.visible(go.cell) && safeTile(v,go.cell)
                                && go.cell!=v.ally && go.cell!=previous && !v.source.rows.containsKey("cloud"+go.cell)
                                && !failedActions.contains(v.pos+"/"+go)
                                && contacts(v,go.cell)<=Math.max(contacts(v,v.pos),hidden?2:1)) {
                            selected=go;
                            reason="cross";
                        }
                    }
                    escapeSteps++;
                }
            }
            if(!quiet && !reason.equals("guard") && !v.buffs.contains(BuffIndicator.BLINDNESS)) {
                Input cover=fallBackTogether(v,selected,rogue,hidden,energy);
                if(cover!=null) {
                    screenMoves++;
                    selected=cover;
                    reason="wing";
                }
            }
            if(!quiet && !v.buffs.contains(BuffIndicator.BLINDNESS)) {
                Input regroup=regroupUnderFire(v,selected,rogue,hidden);
                if(regroup!=null) {
                    selected=regroup;
                    reason="cover";
                }
            }
            System.out.printf("REGROUP n=%d d=%d seat=%s hp=%d pos=%d ally=%d charge=%d goal=%d hungry=%s starving=%s quiet=%s reason=%s before=%s after=%s%n",
                    index,v.depth,v.heroClass,v.hp,v.pos,v.ally,energy,goal,hungry,starving,quiet,reason,proposal,selected);
            return selected;
        }

        Input tether(PublicDungeon v, Input proposed) {
            String mode=System.getProperty("trial.tether","");
            if(mode.isEmpty() || v.depth<6 || v.depth>9 || v.branch!=0 || !v.offered) return proposed;
            boolean lead=v.heroClass.equals("ROGUE"), pair=v.ally>=0;
            int count=0, nearby=0, nearest=-1, dist=Integer.MAX_VALUE;
            for(int p:new TreeSet<>(v.monsters.keySet())) {
                if(!v.visible(p) || !enemy(v,p)) continue;
                count++;
                int gap=distance(v.pos,p,v.width);
                if(gap==1) nearby++;
                if(gap<dist){nearest=p;dist=gap;}
            }
            int prior=priorCell;
            priorCell=v.pos;
            if(count==0 && safeTile(v,v.pos)) footsteps.add(v.pos);
            if(pair) {
                anchor=v.ally;
                if(dist>3 && distance(v.pos,v.ally,v.width)<=2) fallback=v.pos;
                chase=0;
            } else chase++;
            if(count>0) engaged=true;
            if(!engaged || anchor<0 || !lastAllyAlive || knownExit>=0 || v.stair>=0
                    || overrides>=Integer.getInteger("trial.tetherBudget",18)
                    || !proposed.action.matches("MOVE|WAIT|CLOAK|ATTACK")) return proposed;
            boolean combine=mode.equals("H");
            int hp=v.hp+v.shield;
            boolean ready=hp>=Integer.getInteger("trial.leadHealth",14) && nearby<=1;
            if(lead && ready && (combine || mode.matches("C|D|G"))
                    && (pair || chase<=4) && nearest>=0) {
                if(dist==1 && !failedActions.contains(v.pos+"/ATTACK/"+nearest+"/0")
                        && (combine || mode.equals("G") || proposed.action.equals("CLOAK"))) {
                    overrides++;
                    return new Input("ATTACK",nearest,0);
                }
                if(proposed.action.equals("CLOAK") && (mode.equals("C") || count<=2)) {
                    int next=tetherStep(v,nearest,prior,false,true);
                    if(next>=0 && distance(next,anchor,v.width)<=3) {
                        overrides++;
                        return new Input("MOVE",next,0);
                    }
                }
            }
            if(lead && (combine || mode.matches("E|G")) && ready && dist>1
                    && chase<=Integer.getInteger("trial.contactMemory",10)
                    && (chase>0 || distance(v.pos,anchor,v.width)>2)
                    && !proposed.action.equals("CLOAK")) {
                int next=tetherStep(v,anchor,prior,false,true);
                if(next>=0) {overrides++;return new Input("MOVE",next,0);}
            }
            if(!lead && (combine || mode.matches("F|G")) && !pair && chase<=16
                    && proposed.action.matches("MOVE|WAIT") && v.hp<v.maxHp && dist>1) {
                if(count>0 && !behindCover(v,v.pos,nearest) && !partnerInLine(v,v.pos,nearest)) {
                    Input bolt=resource(v,"GUIDING_LIGHT",nearest);
                    if(bolt!=null && !failedActions.contains(v.pos+"/GUIDING_LIGHT/"+nearest+"/"+bolt.item)) {
                        overrides++;
                        return bolt;
                    }
                }
                if(fallback>=0 && (dist<=3 || hp*2<v.maxHp)) {
                    int next=tetherStep(v,fallback,prior,true,false);
                    if(next>=0) {overrides++;return new Input("MOVE",next,0);}
                }
                if(count==0 && !new Meals(v).starving && brief<3 && safeTile(v,v.pos)) {
                    brief++;overrides++;
                    return new Input("WAIT",0,0);
                }
            }
            return proposed;
        }

        private int tetherStep(PublicDungeon v,int goal,int previous,boolean retrace,boolean melee) {
            int best=-1, score=Integer.MAX_VALUE;
            for(int q:around(v,v.pos)) {
                if(!openStep(v,q) || !safeTile(v,q) || q==previous || dartHints.contains(q)
                        || v.source.rows.containsKey("cloud"+q) || failedActions.contains(v.pos+"/MOVE/"+q+"/0")
                        || (retrace && !footsteps.contains(q)) || contacts(v,q)>(melee?1:0)
                        || distance(q,goal,v.width)>=distance(v.pos,goal,v.width)) continue;
                int n=contacts(v,q)*5+distance(q,goal,v.width);
                if(n<score){best=q;score=n;}
            }
            return best;
        }

        int vanguardMoves;

        // Keep the lead visible at first contact. A cloaked leader cannot
        // serve as a landmark for the other guide. Only intervene while
        // healthy, and never replace healing or step into a second melee.
        Input vanguard(PublicDungeon v, Input plan) {
            int budget=Integer.getInteger("trial.vanguard",0);
            if (vanguardMoves>=budget || !v.offered || v.depth!=6 || v.branch!=0
                    || !"ROGUE".equals(v.heroClass) || v.hp*3<v.maxHp*2
                    || v.ally<0 || distance(v.pos,v.ally,v.width)>3
                    || !plan.action.matches("CLOAK|MOVE|WAIT")) return plan;
            int target=-1, near=5;
            for (int p:new TreeSet<>(v.monsters.keySet())) {
                int gap=distance(v.pos,p,v.width);
                if (gap<near && v.visible(p) && enemy(v,p)) { target=p; near=gap; }
            }
            if (target<0 || contacts(v,v.pos)>1) return plan;
            if (near==1 && !failedActions.contains(v.pos+"/ATTACK/"+target+"/0")) {
                vanguardMoves++;
                return new Input("ATTACK",target,0);
            }
            if (near<=1 || !plan.action.equals("CLOAK")) return plan;
            int next=-1, score=Integer.MAX_VALUE;
            for (int p:around(v,v.pos)) {
                int d=distance(p,target,v.width);
                if (d>=near || p==v.ally || !v.visible(p) || !openStep(v,p) || !safeTile(v,p)
                        || contacts(v,p)>1 || dartHints.contains(p) || v.source.rows.containsKey("cloud"+p)
                        || failedActions.contains(v.pos+"/MOVE/"+p+"/0")) continue;
                int cost=distance(p,v.ally,v.width)+contacts(v,p);
                if (cost<score) { next=p; score=cost; }
            }
            if (next<0) return plan;
            vanguardMoves++;
            return new Input("MOVE",next,0);
        }

        Input screen(PublicDungeon v,Input plan) {
            Input frontline=vanguard(v,plan);
            if (frontline!=plan) return frontline;
            if(v.depth==6 && v.offered && v.ally>=0 && plan.action.matches("WAIT|MOVE|ATTACK")
                    && screens<Integer.getInteger("trial.lineBudget",0)) {
                // If a companion is engaged, converge on their flank. Avoid
                // crossing a projectile line or leading a second pack back.
                int hazard=-1;
                for(int p:new TreeSet<>(v.monsters.keySet()))
                    if(v.visible(p) && enemy(v,p) && adjacent(p,v.ally,v.width)) {
                        hazard=p;
                        break;
                    }
                if(hazard>=0 && distance(v.pos,hazard,v.width)>1 && contacts(v,v.pos)==0) {
                    if(!behindCover(v,v.pos,hazard) && !partnerInLine(v,v.pos,hazard)) {
                        for(String kind:new String[]{"GUIDING_LIGHT","THROW"}) {
                            Input shot=resource(v,kind,hazard);
                            if(shot!=null) {
                                screens++;
                                return shot;
                            }
                        }
                    }
                    int next=-1,best=Integer.MAX_VALUE;
                    for(int q:around(v,v.pos)) {
                        if(!v.visible(q) || !safeTile(v,q) || q==lastFoot || q==v.ally || dartHints.contains(q)
                                || v.source.rows.containsKey("cloud"+q) || failedActions.contains(v.pos+"/MOVE/"+q+"/0")
                                || distance(q,hazard,v.width)>=distance(v.pos,hazard,v.width)
                                || contacts(v,q)>1 || (v.hp+v.shield<=12 && contacts(v,q)>0)) continue;
                        int cost=distance(q,v.ally,v.width)+3*contacts(v,q);
                        if(cost<best) {best=cost;next=q;}
                    }
                    if(next>=0) {
                        screens++;
                        return new Input("MOVE",next,0);
                    }
                }
            }
            int limit=Integer.getInteger("trial.intercept",0);
            if(limit<=0 || screens>=limit || v.depth<6 || v.depth>9 || !v.offered || v.ally<0
                    || !v.heroClass.equals("ROGUE") || v.hp+v.shield<13 || !plan.action.matches("MOVE|WAIT|ATTACK")) return plan;
            int priority=-1;
            for(int p:new TreeSet<>(v.monsters.keySet())) {
                if(!v.visible(p) || !enemy(v,p) || !adjacent(v.ally,p,v.width)
                        || !adjacent(v.pos,p,v.width) || failedActions.contains(v.pos+"/ATTACK/"+p+"/0")) continue;
                if(priority<0 || v.monsters.get(p).contains("Skeleton")) priority=p;
            }
            if(priority<0) return plan;
            boolean hidden=v.buffs.contains(BuffIndicator.INVISIBLE) ||
                    v.belongings.stream().anyMatch(i->v.source.rows.containsKey("cloaked"+i.id));
            Input cloak=hidden?null:resource(v,"CLOAK",0);
            screens++;
            if(cloak!=null && Boolean.getBoolean("trial.interceptHide")) return cloak;
            return new Input("ATTACK",priority,0);
        }

        private int shopTurns, chosenIcon=-1;
        private long keepPage;
        private boolean supplied, offeredSale;
        private final Set<String> loggedQuotes=new HashSet<>();

        private Input kitBudget(PublicDungeon v,Input plan,int gold) {
            if(boughtKit || shopTurns>=30 || !plan.action.matches("MOVE|SEARCH|WAIT|PICK_UP|OPEN|BUY")) return plan;
            var rows=v.source.rows;
            for(int cell=0;cell<v.width*v.height;cell++) {
                String price=rows.get("quote"+cell);
                if(price==null || !v.visible(cell)) continue;
                String[] offer=price.split(",");
                String kit=System.getProperty("trial.kit","leather");
                String suffix=kit.equals("axe")?".handaxe":kit.equals("throw")?".shuriken":".leatherarmor";
                if(!rows.getOrDefault("tradelabel"+offer[0],"").endsWith(suffix)) continue;
                int cost=Integer.parseInt(offer[1]);
                shopTurns++;
                if(gold>=cost) {
                    if(!v.heroClass.equals(System.getProperty("trial.buyer","ROGUE")) || !offer[3].equals("1")) return plan;
                    if(v.pos==cell && !rejectedItems.contains(Long.parseLong(offer[0]))) return new Input("BUY",cell,Long.parseLong(offer[0]));
                    int step=approachVisible(v,cell);
                    if(step>=0) return new Input("MOVE",step,0);
                    return plan;
                }
                if(rows.containsKey("merchant")) {
                    for(var i:v.belongings) if(v.actions(i).contains("SELL") && i.slot.equals("BAG")) {
                        String detail=i.id+" "+i.kind+" "+i.sprite+" "+rows.get("sell"+i.id)+" "+rows.get("label"+i.id);
                        if(loggedQuotes.add(detail)) System.out.println("RESALE68 "+v.heroClass+" "+v.pos+" "+detail);
                    }
                    int band=Integer.getInteger("trial.sell",0);
                    if(band>=4 && keepPage==0 && v.heroClass.equals("ROGUE")) {
                        keepPage=v.belongings.stream().filter(i->i.kind.equals("READ_SCROLL"))
                                .sorted(Comparator.comparingInt(i->i.sprite))
                                .skip(Integer.getInteger("trial.keepPage",0))
                                .mapToLong(i->i.id).findFirst().orElse(-1L);
                    }
                    for(var i:v.belongings) if(v.actions(i).contains("SELL") && i.slot.equals("BAG") && !rejectedItems.contains(i.id)
                            && (band>0 && i.kind.matches("MELEE|MISSILE|DART|OTHER|STONE|SPIKE|KNIFE")
                                || band>=5 && i.kind.equals("READ_SCROLL") && !rows.containsKey("label"+i.id)
                                || band>1 && i.kind.equals("READ_SCROLL") && v.heroClass.equals("CLERIC")
                                || band>2 && i.kind.equals("READ_SCROLL") && (i.quantity>1 || band>=4 && i.id!=keepPage)))
                        return new Input("SELL",Integer.parseInt(rows.get("merchant")),i.id);
                    return plan;
                }
                for(var m:v.monsters.entrySet()) if(m.getValue().equals("Shopkeeper") && v.visible(m.getKey())) {
                    int step=approachVisible(v,m.getKey());
                    if(step>=0 && step!=m.getKey()) return new Input("MOVE",step,0);
                }
                return plan;
            }
            return plan;
        }

        Input market(PublicDungeon v,Input plan) {
            String policy=System.getProperty("trial.market");
            if(policy==null || v.depth!=6 || v.branch!=0 || !v.offered || !calm(v)
                    || v.source.rows.containsKey("scrollphase")) return plan;
            var rows=v.source.rows;
            int gold=Integer.parseInt(rows.getOrDefault("gold","0"));
            var candidates=new ArrayList<Integer>();
            for(String key:new TreeSet<>(rows.keySet())) if(key.startsWith("quote")) {
                int cell=Integer.parseInt(key.substring(5));
                if(!v.visible(cell)) continue;
                String[] quote=rows.get(key).split(",");
                int icon=Integer.parseInt(rows.get("sale"+cell));
                String label=rows.getOrDefault("tradelabel"+quote[0],"?");
                String detail=cell+" "+icon+" "+rows.get(key)+" "+label+" "+gold;
                if(loggedQuotes.add(detail))
                    System.out.println("OFFER68 "+v.heroClass+" "+v.pos+" "+detail);
                if(!quote[3].equals("1") || gold<Integer.parseInt(quote[1])
                        || rejectedItems.contains(Long.parseLong(quote[0]))) continue;
                if(policy.equals("A")) continue;
                boolean page=icon>=ItemSpriteSheet.SCROLL_KAUNAN && icon<=ItemSpriteSheet.SCROLL_TIWAZ;
                boolean bottle=icon>=ItemSpriteSheet.POTION_CRIMSON && icon<=ItemSpriteSheet.POTION_IVORY;
                if(policy.equals("unknown") ? page && label.equals("?") : policy.equals("D") ? label.endsWith(".potionofhealing") || bottle && label.equals("?")
                        : label.endsWith(".scrollofidentify") || !policy.equals("B") && page && label.equals("?"))
                    candidates.add(cell);
            }
            if(policy.equals("kit")) return kitBudget(v,plan,gold);
            if(!v.heroClass.equals(System.getProperty("trial.buyer","ROGUE")) || supplied || shopTurns>=24
                    || !plan.action.matches("MOVE|WAIT|SEARCH|PICK_UP|BUY|OPEN")) return plan;
            if(policy.equals("E") && !offeredSale && rows.containsKey("merchant")) {
                for(var i:v.belongings) if(i.slot.equals("BAG") && i.kind.matches("MELEE|ARMOR|STONE")
                        && !rejectedItems.contains(i.id) && v.actions(i).contains("SELL")) {
                    offeredSale=true;
                    return new Input("SELL",Integer.parseInt(rows.get("merchant")),i.id);
                }
            }
            if(candidates.isEmpty()) return plan;
            candidates.sort(Comparator.<Integer>comparingInt(c ->
                    rows.containsKey("tradelabel"+rows.get("quote"+c).split(",")[0])?0:1)
                    .thenComparingInt(c -> Integer.parseInt(rows.get("sale"+c))).thenComparingInt(c->c));
            if(chosenIcon<0) {
                int rank=Integer.getInteger("trial.offerIndex",0);
                if(rank<0 || rank>=candidates.size()) return plan;
                chosenIcon=Integer.parseInt(rows.get("sale"+candidates.get(rank)));
                System.out.println("ORDER68 "+v.heroClass+" "+candidates+" rank="+rank+" icon="+chosenIcon);
            }
            for(int cell:candidates) if(Integer.parseInt(rows.get("sale"+cell))==chosenIcon) {
                shopTurns++;
                if(cell==v.pos) return new Input("BUY",cell,Long.parseLong(rows.get("quote"+cell).split(",")[0]));
                int step=approachVisible(v,cell);
                if(step>=0) return new Input("MOVE",step,0);
            }
            return plan;
        }

        private int approachVisible(PublicDungeon v,int goal) {
            var queue=new ArrayDeque<Integer>();
            int[] first=new int[v.width*v.height];
            Arrays.fill(first,-1);
            queue.add(v.pos);
            first[v.pos]=v.pos;
            while(!queue.isEmpty()) {
                int here=queue.remove();
                for(int dy=-1;dy<=1;dy++) for(int dx=-1;dx<=1;dx++) {
                    int x=here%v.width+dx,y=here/v.width+dy;
                    if(x<0 || x>=v.width || y<0 || y>=v.height) continue;
                    int c=y*v.width+x;
                    if(first[c]>=0 || !v.visible(c) || v.terrain(c)<0 || (Terrain.flags[v.terrain(c)]&Terrain.PASSABLE)==0
                            || v.monsters.containsKey(c) && c!=goal || c==v.ally || blocked.contains(c) || v.source.rows.containsKey("trap"+c)
                            || v.source.rows.containsKey("aim"+c) || v.terrain(c)==Terrain.ENTRANCE || downstairs(v.terrain(c))) continue;
                    first[c]=here==v.pos?c:first[here];
                    if(c==goal) return first[c];
                    queue.add(c);
                }
            }
            return -1;
        }

        private boolean boughtPrisonFood, atePurchase;
        private final String shopping = System.getProperty("trial.purchase", "original");

        // action availability disappears when control passes to the other seat.
        static int carriedFood(PublicDungeon v) {
            return v.belongings.stream().filter(i -> i.kind.equals("FOOD")).mapToInt(i -> i.quantity).sum();
        }

        void ateSupply(PublicDungeon before, PublicDungeon after, long handle) {
            if (boughtPrisonFood && carriedFood(after)<carriedFood(before)
                    && before.belongings.stream().anyMatch(i -> i.id==handle && i.kind.equals("FOOD")
                    && (i.sprite==ItemSpriteSheet.RATION || i.sprite==ItemSpriteSheet.OVERPRICED))) atePurchase=true;
        }

        // No cross-seat signal. Only the buyer can unlock the follow-up purchase.
        boolean wantsSupply(boolean rogue, boolean food, boolean ankh) {
            if (shopping.equals("rogue"))
                return rogue && (food && !boughtPrisonFood || ankh && atePurchase);
            if (shopping.equals("both")) return food && !boughtPrisonFood;
            return true;
        }

        private int detours, yields;
        private boolean reachedMarket;

        Input escortMarket(PublicDungeon v, Input normal) {
            if (v.depth!=6 || v.branch!=0 || !v.heroClass.equals("ROGUE") || !v.offered) return normal;
            if (v.source.rows.keySet().stream().anyMatch(r -> r.startsWith("quote"))) reachedMarket=true;
            if (reachedMarket || detours>=20 || !lastAllyAlive || lastAlly<0 || missingTurns>6
                    || !calm(v) || !normal.action.matches("MOVE|WAIT|SEARCH")) return normal;
            int gap=distance(v.pos,lastAlly,v.width);
            if (gap==0 || normal.action.equals("MOVE") && distance(normal.cell,lastAlly,v.width)<gap) return normal;
            int step=stepToLastPartner(v);
            if (step>=0 && v.terrain(step)!=Terrain.ENTRANCE && !downstairs(v.terrain(step))) {
                detours++;
                return new Input("MOVE",step,0);
            }
            if (v.ally>=0 && gap==1 && yields<3) {
                yields++;
                return new Input("WAIT",0,0);
            }
            return normal;
        }

        // A visible seller can be around a corner. Commit to the nearest public
        // affordable ration after the formation rules, stopping on loss of sight.
        private int shopSteps;
        Input rationStop(PublicDungeon v,Input normal) {
            if(!Boolean.getBoolean("trial.rationStop") || v.depth!=6 || v.branch!=0 || !v.offered
                    || !calm(v) || !normal.action.matches("WAIT|SEARCH|MOVE|PICK_UP|BUY")) return normal;
            if(v.buffs.contains(BuffIndicator.STARVATION) || v.buffs.contains(BuffIndicator.HUNGER)) {
                for(var it:v.belongings) if(it.kind.equals("FOOD") && v.actions(it).contains("EAT")
                        && !failedActions.contains(v.pos+"/EAT/0/"+it.id)) return new Input("EAT",0,it.id);
            }
            if(boughtPrisonFood || shopSteps>=18) return normal;
            int[] first=new int[v.width*v.height];
            Arrays.fill(first,-1);
            first[v.pos]=v.pos;
            ArrayDeque<Integer> queue=new ArrayDeque<>();
            queue.add(v.pos);
            while(!queue.isEmpty()) {
                int at=queue.remove();
                if(supplyPricePriority(v,at)==400) {
                    long id=Long.parseLong(v.source.rows.get("quote"+at).split(",")[0]);
                    if(failedActions.contains(at+"/BUY/"+at+"/"+id)) continue;
                    shopSteps++;
                    return at==v.pos ? new Input("BUY",at,id) : new Input("MOVE",first[at],0);
                }
                for(int p:around(v,at)) {
                    if(!safeTile(v,p) || first[p]>=0 || !openStep(v,p) || v.source.rows.containsKey("cloud"+p)
                            || at==v.pos && failedActions.contains(v.pos+"/MOVE/"+p+"/0")) continue;
                    first[p]=at==v.pos?p:first[at];
                    queue.add(p);
                }
            }
            return normal;
        }

        Input finishShopping(PublicDungeon v, Input choice) {
            if (shopping.equals("original") || v.depth!=6 || !calm(v)
                    || !choice.action.matches("MOVE|WAIT|SEARCH|PICK_UP")) return choice;
            return seekClericSupplies(v,choice);
        }

        void boughtSupply(PublicDungeon view, int cell) {
            String sale = view.source.rows.get("sale"+cell);
            if (sale == null) return;
            int sprite = Integer.parseInt(sale);
            if(sprite==chosenIcon) supplied=true;
            if (sprite==ItemSpriteSheet.ARMOR_LEATHER || sprite==ItemSpriteSheet.SHURIKEN
                    || sprite==ItemSpriteSheet.HAND_AXE) boughtKit=true;
            if (sprite == ItemSpriteSheet.RATION || sprite == ItemSpriteSheet.OVERPRICED) boughtPrisonFood = true;
        }

        private int supplyPricePriority(PublicDungeon view, int cell) {
            if (!Boolean.getBoolean("trial.shopSupplies") || view.depth<6 || !view.visible(cell)) return 0;
            String quoted=view.source.rows.get("quote"+cell);
            if (quoted==null) return 0;
            String[] fields=quoted.split(",");
            int gold=Integer.parseInt(view.source.rows.getOrDefault("gold","0"));
            if (!fields[3].equals("1") || Integer.parseInt(fields[1])>gold
                    || rejectedItems.contains(Long.parseLong(fields[0]))) return 0;
            int sprite=Integer.parseInt(view.source.rows.get("sale"+cell));
            if (!wantsSupply(view.heroClass.equals("ROGUE"),
                    sprite==ItemSpriteSheet.RATION || sprite==ItemSpriteSheet.OVERPRICED,
                    sprite==ItemSpriteSheet.ANKH)) return 0;
            if (sprite==ItemSpriteSheet.ANKH && Boolean.getBoolean("trial.clericAnkh")
                    && !view.heroClass.equals("CLERIC") && !"DEAD".equals(view.source.rows.get("allylife"))) return 0;
            if (sprite==ItemSpriteSheet.ANKH && view.belongings.stream().noneMatch(i -> i.sprite==sprite)) return 500;
            if ((sprite==ItemSpriteSheet.RATION || sprite==ItemSpriteSheet.OVERPRICED)
                    && !(Boolean.getBoolean("trial.reserveRation") && boughtPrisonFood)
                    && view.belongings.stream().noneMatch(i -> view.actions(i).contains("EAT"))) return 400;
            return 0;
        }

        private int retreat(PublicDungeon v) {
            return retreat(v,false);
        }

        private int retreat(PublicDungeon v, boolean underCloak) {
            if (!underCloak && !team && !isolatedAndOutnumbered(v)) return -1;
            int exposed=exposedTo(v,v.pos);
            if (exposed==0 && (v.hp*3>v.maxHp*2 || dangerDistance(v,v.pos)>2)) return -1;
            int best=-1,score=Integer.MIN_VALUE;
            int previous=dangerDistance(v,v.pos);
            for (int dy=-1;dy<=1;dy++) for (int dx=-1;dx<=1;dx++) {
                int x=v.pos%v.width+dx,y=v.pos/v.width+dy;
                if (x<0 || x>=v.width || y<0 || y>=v.height) continue;
                int c=y*v.width+x, tile=v.terrain(c);
                if (!v.visible(c) || c==v.ally || blocked.contains(c) || v.monsters.containsKey(c)
                        || v.source.rows.containsKey("aim"+c) || v.source.rows.containsKey("trap"+c)
                        || tile<0 || (Terrain.flags[tile]&Terrain.PASSABLE)==0) continue;
                int gap=dangerDistance(v,c);
                int cover=exposed-exposedTo(v,c);
                boolean withdrawFromShooter = regroup.equals("holdcover") && exposed>0 && !escortFollower
                        && v.hp*2<v.maxHp && v.ally>=0 && distance(c,v.ally,v.width)<distance(v.pos,v.ally,v.width);
                boolean coveredNext = (regroup.equals("nextcover") || regroup.equals("shelterexit") || doorCover()) && exposed>0 && gap>1 && coverOnSecondMove(v,c);
                if (cover<0 || (cover==0 && !coveredNext && (gap<=previous || previous>2 && !withdrawFromShooter))) continue;
                int value=80*cover+(coveredNext ? 30 : 0)+10*gap-4*(lastAlly<0?0:distance(lastAlly,c,v.width))-visits.getOrDefault(c,0);
                // When equally safe, guard the injured follower's route past a known threshold.
                // Greater safety still wins immediately when the entry is the only cover.
                if (useSideCover() && escortFollower && holdDirection > 0 && v.hp*3 < v.maxHp
                        && (c == doorEntry || c == lastDoorSide)) value -= 7;
                if (doorCover() && recentShooters.size()>0 && v.ally>=0) {
                    // Step towards the ally when this can be done behind known cover.
                    value -= 18 * Math.max(0, distance(c,v.ally,v.width)-1);
                }
                if (escortCover() && coveredByAlly(v,c)) value+=90;
                if (value>score) {score=value;best=c;}
            }
            return best;
        }
        // Post-decision diagnostic uses exactly the same public snapshot as the acting seat.
        private void auditNeighbours(PublicDungeon view, int step, int seat) {
            int col = view.pos % view.width, row = view.pos / view.width;
            for (int y = Math.max(0, row-1); y <= Math.min(view.height-1, row+1); y++) {
                for (int x = Math.max(0, col-1); x <= Math.min(view.width-1, col+1); x++) {
                    int cell = x + y * view.width;
                    if (cell == view.pos || !view.visible(cell)) continue;
                    int terrain = view.terrain(cell);
                    boolean passable = terrain >= 0 && (Terrain.flags[terrain] & Terrain.PASSABLE) != 0;
                    System.out.printf("PUBLIC_NEIGHBOUR\t%d\t%d\t%d\t%d\t%d\t%d\t%b\t%b\t%d\t%d\t%b\t%b%n",
                            step, seat, view.pos, cell, view.ally, terrain, passable,
                            blocked.contains(cell), exposedTo(view, cell), dangerDistance(view, cell),
                            view.source.rows.containsKey("aim"+cell), view.source.rows.containsKey("trap"+cell));
                    if (view.ally>=0) System.out.printf("COVER_AUDIT\t%d\t%d\t%d\t%d\tally=%d\tsupport=%s\tvisibleRanged=%s%n",
                            step,seat,view.pos,cell,view.ally,coveredByAlly(view,cell),new TreeSet<>(recentShooters.keySet()));
                }
            }
        }
        final Set<Integer> investigated = new HashSet<>();
        private boolean investigateWalls(PublicDungeon v) {
            if (v.branch!=0 || !Guide.calm(v)) return false;
            List<Integer> walls=new ArrayList<>();
            for (int dy=-1;dy<=1;dy++) for (int dx=-1;dx<=1;dx++) {
                int x=v.pos%v.width+dx,y=v.pos/v.width+dy;
                if (x<0 || x>=v.width || y<0 || y>=v.height) continue;
                int c=y*v.width+x,t=v.terrain(c);
                if (v.visible(c) && (t==Terrain.WALL || t==Terrain.WALL_DECO) && !investigated.contains(c)) walls.add(c);
            }
            investigated.addAll(walls);
            return !walls.isEmpty();
        }
        private Input seekVisibleSupply(PublicDungeon v, String kind) {
            boolean supplyInSight=v.floor.entrySet().stream().anyMatch(e -> v.visible(e.getKey())
                    && kind.equals(e.getValue().kind) && !rejectedItems.contains(e.getValue().id));
            if (!supplyInSight) return null;
            int[] first=new int[v.width*v.height];
            Arrays.fill(first,-1);
            first[v.pos]=v.pos;
            ArrayDeque<Integer> queue=new ArrayDeque<>();
            queue.add(v.pos);
            while (!queue.isEmpty()) {
                int cell=queue.remove();
                var item=v.floor.get(cell);
                if (item!=null && kind.equals(item.kind) && !rejectedItems.contains(item.id) && !v.chest(cell)) {
                    return cell==v.pos ? new Input("PICK_UP",cell,item.id) : new Input("MOVE",first[cell],0);
                }
                for (int y=Math.max(0,cell/v.width-1); y<=Math.min(v.height-1,cell/v.width+1); y++) {
                    for (int x=Math.max(0,cell%v.width-1); x<=Math.min(v.width-1,cell%v.width+1); x++) {
                        int next=y*v.width+x;
                        if (first[next]>=0 || !v.visible(next) || blocked.contains(next) || next==v.ally
                                || v.monsters.containsKey(next) || v.source.rows.containsKey("trap"+next)
                                || v.source.rows.containsKey("aim"+next) || v.terrain(next)<0
                                || (Terrain.flags[v.terrain(next)] & Terrain.PASSABLE)==0
                                || dangerDistance(v,next)<2 || exposedTo(v,next)>exposedTo(v,v.pos)) continue;
                        first[next]=cell==v.pos ? next : first[cell];
                        queue.add(next);
                    }
                }
            }
            return null;
        }

        // One instance per seat. Only the requesting replica is used here.
        private int previousHealth=-1, observedHit, withdrawal, calmWaits, lastFoot=-1, stalls;
        private final Map<Integer,Integer> dangerMemory=new HashMap<>();
        private final Set<Integer> seenTerrain=new HashSet<>();
        final Set<String> failedActions=new HashSet<>();
        private int risk, nearby;
        private final Set<Long> attemptedPages=new HashSet<>();
        private int ahead;
        private final boolean slip=Boolean.getBoolean("trial.slip");
        private boolean charting;
        private int breath;
        private int peaceful;
        private int muster;
        private boolean departed;
        private int retryCell=-1, retryFrom, retriedCell=-1;
        private final boolean doorQueue=Boolean.getBoolean("trial.doorQueue");
        private final boolean crossingQueue=Boolean.getBoolean("trial.crossingQueue");

        private boolean canYield(PublicDungeon v) {
            return calm(v) || (crossingQueue && nearby==0 && v.hp*2>v.maxHp);
        }

        // A failed step into a recently seen companion's doorway is not
        // proof of a wall. Allow one yield and one retry on the next offer.
        void failedMove(PublicDungeon v,int cell) {
            if (doorQueue && v.depth>=6 && v.ally<0 && missingTurns<=3 && cell==lastAlly
                    && cell!=retriedCell && safeTile(v,cell)) {
                retryCell=cell;
                retryFrom=v.pos;
            } else blocked.add(cell);
        }
        private String tactic;
        private final String policy=System.getProperty("trial.combat","A");

        private boolean use(String component) {
            return policy.equals("F") || policy.contains(component);
        }

        private int[] around(PublicDungeon v,int p) {
            int w=v.width;
            return new int[]{p-w,p+w,p-1,p+1,p-w-1,p-w+1,p+w-1,p+w+1};
        }

        private boolean safeTile(PublicDungeon v,int cell) {
            if (cell<0 || cell>=v.width*v.height || cell==v.ally || v.monsters.containsKey(cell)
                    || blocked.contains(cell) || v.source.rows.containsKey("trap"+cell)
                    || v.source.rows.containsKey("aim"+cell)) return false;
            int tile=v.terrain(cell);
            return tile>=0 && tile!=Terrain.ENTRANCE && !downstairs(tile)
                    && (Terrain.flags[tile]&Terrain.PASSABLE)!=0 && (Terrain.flags[tile]&Terrain.AVOID)==0;
        }

        private int contacts(PublicDungeon v,int cell) {
            int total=0;
            for (int at:v.monsters.keySet()) if (enemy(v,at) && adjacent(cell,at,v.width)) total++;
            return total;
        }

        private int roomToSplit(PublicDungeon v,int at,int next) {
            int spaces=0;
            for(int p:new int[]{at-1,at+1,at-v.width,at+v.width}) {
                if(p!=next && (safeTile(v,p) || v.terrain(p)<0)) spaces++;
            }
            return spaces;
        }

        private Input pick(String why,Input option) {
            tactic=why;
            return option;
        }

        private Input resource(PublicDungeon v,String verb,int cell) {
            for(var item:v.belongings) {
                if(verb.equals("DRINK") && !item.kind.equals("HEALING")) continue;
                if(verb.equals("THROW") && !PublicDungeon.isMissileKind(item.kind)) continue;
                if(verb.equals("CLOAK") && (item.charges<=0 || v.source.rows.containsKey("cloaked"+item.id))) continue;
                boolean spell=verb.equals("GUIDING_LIGHT");
                if(spell && item.charges<1 || !v.actions(item).contains(spell?"CAST":verb)) continue;
                Input move=new Input(verb,cell,item.id);
                if(!failedActions.contains(v.pos+"/"+move)) return move;
            }
            return null;
        }

        // Per-seat, per-floor budget. Never query a live Item, Actor or the partner's screen.
        private int diversions;
        private final Set<Long> described=new HashSet<>();
        private int tier(PublicDungeon.Loot i) {
            if(i.kind.equals("ARMOR") && i.sprite>=ItemSpriteSheet.ARMOR_CLOTH && i.sprite<=ItemSpriteSheet.ARMOR_PLATE)
                return i.sprite-ItemSpriteSheet.ARMOR_CLOTH+1;
            if(i.kind.equals("MELEE") && i.sprite>=ItemSpriteSheet.WORN_SHORTSWORD && i.sprite<ItemSpriteSheet.GREATSWORD+8)
                return (i.sprite-ItemSpriteSheet.WORN_SHORTSWORD)/8+1;
            return 0;
        }

        private Input improve(PublicDungeon v) {
            int str=Integer.parseInt(v.source.rows.get("strength"));
            for (var i:v.belongings) {
                if(described.add(i.id)) System.out.printf("PACK hero=%s item=%d kind=%s slot=%s grade=%s tier=%d str=%d charge=%d options=%s%n",
                        v.heroClass,i.id,i.kind,i.slot,i.upgrade,tier(i),str,i.charges,v.actions(i));
                if(rejectedItems.contains(i.id)) continue;
                if(v.actions(i).contains("IDENTIFY")) {
                    for(var target:v.belongings) {
                        if(!target.upgrade.equals("NA") || tier(target)==0) continue;
                        int choice=v.scrollTarget(target,"IDENTIFY");
                        if(choice>0) return new Input("IDENTIFY",choice,i.id);
                    }
                }
                if(v.actions(i).contains("UPGRADE")) {
                    for(var target:v.belongings) {
                        if(!target.slot.equals("ARMOR")) continue;
                        int choice=v.scrollTarget(target,"UPGRADE");
                        if(choice>0) return new Input("UPGRADE",choice,i.id);
                    }
                }
                // Only known base grades. Decline if the public strength or curse evidence is insufficient.
                if(tier(i)==0 || !i.upgrade.matches("[+]?[0-9]+") || !v.actions(i).contains("EQUIP")
                        || !v.source.rows.containsKey("sealarmor"+i.id) || v.source.rows.containsKey("sealcursetarget"+i.id)) continue;
                int required=8+2*tier(i);
                if(str<required) continue;
                for(var current:v.belongings) if(current.slot.equals("ARMOR") && current.upgrade.equals("0") && tier(current)<tier(i))
                    return new Input("EQUIP",0,i.id);
            }
            return null;
        }

        private Input prepare(PublicDungeon v, Input plan, String mode) {
            if(plan.action.matches("REVIVE|EAT|DRINK|TRAVEL|CONSENT|INVEST_TALENT|OPEN|UNLOCK|BUY") || v.stair>=0) return plan;
            boolean supplies="DE".contains(mode), explore="CE".contains(mode), engage="BE".contains(mode);
            if(v.source.rows.containsKey("scrollphase")) {
                if(explore && "upgrade".equals(v.source.rows.get("scrollkey"))) {
                    for(var i:v.belongings) if(i.slot.equals("ARMOR") && v.source.rows.containsKey("scrollgear"+i.id))
                        return new Input("SCROLL_TARGET",0,i.id);
                }
                return plan;
            }
            int solo=-1,count=0;
            for(int p:v.monsters.keySet()) if(enemy(v,p)) {solo=p;count++;}
            if(supplies && v.hp*2<v.maxHp && count>0) {
                Input heal=resource(v,"DRINK",0);
                if(heal!=null) return heal;
            }
            if(supplies && v.hp*4>v.maxHp*3 && count==1 && plan.action.matches("GUIDING_LIGHT|THROW|CLOAK")
                    && adjacent(v.pos,solo,v.width) && !v.monsters.get(solo).equals("Skeleton"))
                return new Input("ATTACK",solo,0);
            if(engage && Boolean.getBoolean("trial.flank") && count>0 && diversions<24 && v.hp*2>=v.maxHp
                    && v.heroClass.equals("ROGUE") && plan.action.matches("MOVE|ATTACK|WAIT")
                    && v.ally>=0 && distance(v.pos,v.ally,v.width)<=4) {
                int priority=-1,nearest=5;
                for(int cell:new TreeSet<>(v.monsters.keySet())) {
                    int d=distance(v.pos,cell,v.width);
                    if(!enemy(v,cell) || !v.visible(cell) || !v.monsters.get(cell).matches("DM100|Necromancer|Thief|Bandit")) continue;
                    if(d<nearest) {priority=cell; nearest=d;}
                }
                if(priority!=-1) {
                    if(nearest==1) return new Input("ATTACK",priority,0);
                    boolean hidden=v.belongings.stream().anyMatch(i->v.source.rows.containsKey("cloaked"+i.id));
                    if(hidden && nearest<=3) {
                        int next=advance(v,priority);
                        if(next>=0 && contacts(v,next)<=Integer.getInteger("trial.maxContact",1)) return new Input("MOVE",next,0);
                    }
                }
            }
            if(engage && Boolean.getBoolean("trial.volley") && count>0 && count<=2 && diversions<24
                    && !new Meals(v).starving && v.hp*2>=v.maxHp && plan.action.matches("MOVE|ATTACK|WAIT|GUIDING_LIGHT")) {
                // Prioritize a public ranged threat instead of walking through the firing line.
                for(int target:new TreeSet<>(v.monsters.keySet())) {
                    if(!v.visible(target) || !enemy(v,target) || !v.monsters.get(target).matches("DM100|Necromancer")) continue;
                    Input ray=resource(v,"GUIDING_LIGHT",target);
                    if(ray!=null && distance(v.pos,target,v.width)<=Integer.getInteger("trial.beamRange",6)) return ray;
                    if(adjacent(v.pos,target,v.width)) return new Input("ATTACK",target,0);
                    if(v.ally>=0 && distance(v.pos,target,v.width)<=3 && v.heroClass.equals("ROGUE")) {
                        int step=advance(v,target);
                        if(step>=0 && contacts(v,step)<=1 && distance(step,v.ally,v.width)<=3) return new Input("MOVE",step,0);
                    }
                }
            }
            if(diversions>=24 || v.hp*3<v.maxHp*2 || plan.action.equals("PICK_UP")) return plan;
            if(explore && count==0) {
                Input gear=improve(v);
                if(gear!=null) return gear;
                if(plan.action.equals("MOVE") || plan.action.equals("WAIT")) {
                    for(int at:new TreeSet<>(v.floor.keySet())) {
                        var item=v.floor.get(at);
                        if(!v.visible(at) || rejectedItems.contains(item.id) || v.chest(at)
                                || v.source.rows.containsKey("quote"+at) || (!item.kind.matches("FOOD|GOLD|POTION|HEALING|READ_SCROLL|IDENTIFY|UPGRADE|WAND|UNIDENTIFIED_WAND") && tier(item)==0)) continue;
                        if(at==v.pos) return new Input("PICK_UP",at,item.id);
                        int step=advance(v,at);
                        if(step>=0) return new Input("MOVE",step,0);
                    }
                }
            }
            if(engage && Boolean.getBoolean("trial.assist") && count>0 && !new Meals(v).starving
                    && v.heroClass.equals("ROGUE") && v.ally>=0 && distance(v.pos,v.ally,v.width)<=3
                    && v.hp*4>=v.maxHp*3 && contacts(v,v.pos)<=1 && plan.action.matches("MOVE|WAIT|ATTACK")) {
                // Do not leave the cleric facing a lone ranged attacker after using the cloak.
                for(int p:new TreeSet<>(v.monsters.keySet())) {
                    if(!enemy(v,p) || !v.visible(p) || distance(v.pos,p,v.width)>3) continue;
                    boolean blast=v.monsters.get(p).equals("Skeleton");
                    if(blast && (adjacent(v.ally,p,v.width) || v.hp*5<v.maxHp*4)) continue;
                    if(adjacent(v.pos,p,v.width)) return new Input("ATTACK",p,0);
                    int step=advance(v,p);
                    if(step>=0 && contacts(v,step)<=1 && distance(step,v.ally,v.width)<=3)
                        return new Input("MOVE",step,0);
                }
            }
            if(engage && count==1 && !new Meals(v).starving && plan.action.matches("WAIT|MOVE|SEARCH")
                    && !v.monsters.get(solo).matches("Skeleton|Swarm|Mimic")) {
                if(adjacent(v.pos,solo,v.width)) return new Input("ATTACK",solo,0);
                int step=advance(v,solo);
                if(step>=0 && distance(v.pos,solo,v.width)<=4) return new Input("MOVE",step,0);
            }
            return plan;
        }

        private int advance(PublicDungeon v,int at) {
            int best=-1,remaining=distance(v.pos,at,v.width);
            for(int next:around(v,v.pos)) {
                int d=distance(next,at,v.width);
                if(d<remaining && adjacent(v.pos,next,v.width) && safeTile(v,next) && v.visible(next)
                        && !failedActions.contains(v.pos+"/MOVE/"+next+"/0")) {best=next;remaining=d;}
            }
            return best;
        }

        // Only the active seat's decoded replica and its own history enter these decisions.
        private final Set<String> evaluated = new HashSet<>();
        private int setupReads, guardedSteps, lastDanger=-1;
        private double appraisal(PublicDungeon v, PublicDungeon.Loot item) {
            String row=v.source.rows.get("appraisal"+item.id);
            if (row==null || !item.upgrade.matches("[+]?[0-9]+")) return -1;
            String[] f=row.split(",");
            if (Boolean.parseBoolean(f[3]) || Integer.parseInt(f[2])>Integer.parseInt(v.source.rows.get("strength"))) return -1;
            if ("A".equals(f[0])) return Integer.parseInt(f[4])+Integer.parseInt(f[5]);
            // Prefer a faster weapon in the same tier. Only identified stats are projected.
            return (Integer.parseInt(f[1])*2+Integer.parseInt(item.upgrade)+0.5*Integer.parseInt(f[4]))
                    /Double.parseDouble(f[5]);
        }

        private Input outfit(PublicDungeon v,Input plan,boolean safe) {
            var rows=v.source.rows;
            boolean pending=rows.containsKey("scrollphase");
            String preference=System.getProperty("trial.outfit","off");
            if(preference.equals("off")) return plan;
            var pack=v.belongings;
            if(System.getProperty("trial.market")!=null && v.depth==6 && !pending && !supplied && !boughtKit) return plan;
            for(var i:pack) {
                String info=rows.get("appraisal"+i.id);
                if(evaluated.add(i.id+"/"+i.slot+"/"+i.upgrade+"/"+i.kind+"/"+info))
                    System.out.printf("GEAR seat=%s item=%d slot=%s type=%s level=%s stats=%s str=%s options=%s%n",
                            v.heroClass,i.id,i.slot,i.kind,i.upgrade,info,rows.get("strength"),v.actions(i));
            }
            if(!pending && !safe) return plan;
            String key=rows.getOrDefault("scrollkey","");
            for(var page:pack) {
                if(!pending && rejectedItems.contains(page.id)) continue;
                if(!pending && "strength".equals(rows.get("bottle"+page.id)) && v.actions(page).contains("DRINK"))
                    return new Input("DRINK",0,page.id);
                String action=pending ? (key.endsWith(".scrollofupgrade")?"UPGRADE":key.endsWith(".scrollofidentify")?"IDENTIFY":"")
                        : v.actions(page).contains("IDENTIFY")?"IDENTIFY":v.actions(page).contains("UPGRADE")?"UPGRADE":"";
                if(action.isEmpty()) continue;
                int best=-1;
                Input picked=null;
                int skip=Integer.getInteger("trial.bottleIndex",0);
                for(var target:pack) {
                    int at=pending?0:v.scrollTarget(target,action);
                    if(pending?!rows.containsKey("scrollgear"+target.id):at<=0) continue;
                    int score=0;
                    if(action.equals("IDENTIFY")) {
                        if("unknown".equals(rows.get("bottle"+target.id))) {
                            if(skip-->0) continue;
                            score=4;
                        }
                        else if(target.kind.equals("READ_SCROLL")) score=3;
                        else if(tier(target)>0) score=2;
                    } else if(preference.equals("kit") && target.slot.equals("BAG")
                            && (target.kind.equals("ARMOR") && target.sprite==ItemSpriteSheet.ARMOR_LEATHER
                            || target.kind.equals("MELEE") && target.sprite==ItemSpriteSheet.HAND_AXE)) {
                        score=6;
                    } else if(!preference.equals("save") && appraisal(v,target)>=0) {
                        if(target.slot.equals("WEAPON")) score=preference.equals("weapon")?4:2;
                        if(target.slot.equals("ARMOR")) score=preference.equals("weapon")?2:4;
                    }
                    if(score>0 && score>best) {
                        best=score;
                        picked=pending?new Input("SCROLL_TARGET",0,target.id):new Input(action,at,page.id);
                    }
                }
                if(picked!=null) return picked;
                if(pending) break;
            }
            if(pending) return plan;
            for(var item:pack) if(item.slot.equals("BAG") && v.actions(item).contains("EQUIP") && !rejectedItems.contains(item.id)) {
                String slot=item.kind.equals("MELEE")?"WEAPON":"ARMOR";
                for(var held:pack) if(held.slot.equals(slot) && appraisal(v,item)>appraisal(v,held) && appraisal(v,held)>=0)
                    return new Input("EQUIP",0,item.id);
            }
            if(supplied) for(var page:pack) if(page.sprite==chosenIcon && v.actions(page).contains("READ_SCROLL")
                    && !rejectedItems.contains(page.id) && attemptedPages.add(page.id))
                return new Input("READ_SCROLL",0,page.id);
            // Optional division of work during provisioning. An unlabelled
            // page can move its reader away from the other seat. Leave free
            // choices and known scrolls available to both players.
            if(v.heroClass.equals(System.getProperty("trial.studyRole",v.heroClass))
                    && setupReads<Integer.getInteger("trial.inspectPages",1)
                    && !v.buffs.contains(BuffIndicator.BLINDNESS)) {
                for(var item:pack) if(item.kind.equals("READ_SCROLL") && v.actions(item).contains("READ_SCROLL")
                        && !rejectedItems.contains(item.id) && attemptedPages.add(item.id)) {
                    setupReads++;
                    return new Input("READ_SCROLL",0,item.id);
                }
            }
            return plan;
        }

        // Compare sharing the line of fire with alternating attacks. Never
        // assume Tengu is targeting the partner or that a future attack misses.
        private int priorTarget=-1, shifts, lightOpportunities, lanesTried;
        private int previousHp, screened, lastDuelAlly=-1, unseenDuelTurns;
        // Only a learned Shield of Light can reduce this caster's incoming
        // damage from the designated foe. Holy Ward is a different spell.
        private int guardsCast, retreats, heldForMeal, deferredVeil, sharedFront;
        private int lastReserveTarget=-1;
        private int coveredShifts, braced, shieldSteps;
        // An empty tome and a jump can leave the cleric backtracking in a
        // narrow gap. Let the visible partner clear the route once, or choose
        // a lateral step that keeps cover. Never wait if a legal attack exists.
        private Input releaseLane(PublicDungeon v,int target,int gap,int avoid) {
            String policy=System.getProperty("trial.releaseLane","");
            if(policy.isEmpty() || gap<=1 || v.hp+v.shield>Integer.getInteger("trial.releaseAt",8)
                    || shifts<=coveredShifts || braced>=2 || v.source.rows.containsKey("cloud"+v.pos)
                    || v.source.rows.containsKey("aim"+v.pos)) return null;
            int ally=v.ally>=0?v.ally:avoid;
            if(ally<0 || distance(ally,v.pos,v.width)>2 || distance(ally,target,v.width)>gap) return null;
            int best=-1,cost=Integer.MAX_VALUE;
            for(int step:around(v,v.pos)) {
                if(!openStep(v,step) || !safeTile(v,step) || step==avoid || dartHints.contains(step)
                        || v.source.rows.containsKey("cloud"+step)
                        || failedActions.contains(v.pos+"/MOVE/"+step+"/0")) continue;
                int d=distance(step,target,v.width);
                if(d>gap || d==gap && !behindCover(v,target,step) && !partnerInLine(v,target,step)) continue;
                int score=d*6+(partnerInLine(v,target,step)?0:3)+(step==lastFoot?2:0);
                if(score<cost){best=step;cost=score;}
            }
            if(best>=0 && !policy.equals("hold")) {
                coveredShifts=shifts;
                return new Input("MOVE",best,0);
            }
            if(v.ally>=0 && (policy.equals("hold") || policy.equals("yield"))
                    && (gap>2 || partnerInLine(v,target,v.pos))) {
                coveredShifts=shifts;
                braced++;
                return new Input("WAIT",0,0);
            }
            return null;
        }
        private Input breakLine(PublicDungeon v,int enemy) {
            int threshold=Integer.getInteger("trial.emergencyHp",0);
            if(v.hp+v.shield>threshold || retreats>=3 || resource(v,"DRINK",0)!=null) return null;
            int best=-1,score=Integer.MIN_VALUE;
            for(int p:around(v,v.pos)) {
                if(!v.visible(p) || !openStep(v,p) || !safeTile(v,p) || p==lastFoot
                        || dartHints.contains(p) || v.source.rows.containsKey("trap"+p)
                        || v.source.rows.containsKey("cloud"+p)
                        || failedActions.contains(v.pos+"/MOVE/"+p+"/0")) continue;
                boolean wall=behindCover(v,enemy,p);
                boolean protectedCell=v.ally>=0 && partnerInLine(v,enemy,p);
                if(!wall && !protectedCell) continue;
                int price=(wall?12:5)-distance(p,enemy,v.width);
                if(price>score) { score=price; best=p; }
            }
            if(best<0) return null;
            retreats++;
            return new Input("MOVE",best,0);
        }

        private Input guardLight(PublicDungeon v,int target,boolean hurt,int gap) {
            String timing=System.getProperty("trial.lightTiming","off");
            if(timing.equals("off") || !v.visible(target) || v.buffs.contains(BuffIndicator.LIGHT_SHIELD)
                    || !v.source.rows.containsKey("talent"+Talent.SHIELD_OF_LIGHT.ordinal())
                    || guardsCast>=Integer.getInteger("trial.guardLimit",2)) return null;
            boolean screenedHere=behindCover(v,target,v.pos) || partnerInLine(v,target,v.pos);
            if(timing.equals("transition") && (shifts==0 || screenedHere)
                    || timing.equals("answer") && (!hurt || screenedHere)
                    || timing.equals("late") && (lightOpportunities<2 || screenedHere)
                    || timing.equals("weigh") && (screenedHere || !hurt && gap>2 && v.hp*2>v.maxHp)
                    || timing.equals("shared") && (gap>1 || v.ally<0 || distance(v.ally,target,v.width)>1)
                    || timing.equals("risky") && (gap>2 || behindCover(v,target,v.pos)
                    || partnerInLine(v,target,v.pos))
                    || timing.equals("close") && gap>2 || timing.equals("hurt") && !hurt
                    || timing.equals("exposed") && (behindCover(v,target,v.pos) || partnerInLine(v,target,v.pos))
                    || timing.equals("low") && v.hp*2>v.maxHp) return null;
            for(var book:v.belongings) {
                if(!book.kind.equals("TOME") || book.charges<=Integer.getInteger("trial.keepRays",0)
                        || book.charges>Integer.getInteger("trial.defendAt",Integer.MAX_VALUE)
                        || !v.actions(book).contains("CAST")) continue;
                Input cast=new Input("SHIELD_OF_LIGHT",target,book.id);
                if(!failedActions.contains(v.pos+"/"+cast)) {
                    guardsCast++;
                    return cast;
                }
            }
            return null;
        }

        private int corrections, laneTarget=-1, laneOrigin=-1, lastHp, stall;
        private boolean gateSearch, gaveWay;
        Input offerLane(PublicDungeon v,Input choice) {
            // A targeted, one-shot search on the current cell is legal while
            // staging outside the cell block. Never use a hidden door position.
            if (Boolean.getBoolean("trial.stowFood") && v.depth==10 && v.offered && calm(v)
                    && choice.action.equals("EAT") && !gateSearch && v.heroClass.equals("CLERIC")) {
                gateSearch=true;
                return new Input("SEARCH",v.pos,0);
            }
            String tactic=System.getProperty("trial.lane","");
            if(tactic.isEmpty() || v.depth!=10 || !v.offered || !choice.action.matches(
                    "ATTACK|MOVE|GUIDING_LIGHT|CLOAK|THROW|WAIT|HOLY_WARD|HOLY_WEAPON")) return choice;
            for(var entry:v.monsters.entrySet()) {
                int target=entry.getKey();
                if(!entry.getValue().equals("Tengu") || !v.visible(target)) continue;
                boolean rogue=v.heroClass.equals("ROGUE"), hit=lastHp>v.hp;
                lastHp=v.hp;
                int gap=distance(v.pos,target,v.width);
                boolean changed=laneTarget>=0 && laneTarget!=target;
                if (changed) { corrections=0; laneOrigin=-1; stall=0; }
                laneTarget=target;
                boolean shot=publicShot(v,v.pos,target,false,v.ally);
                Input ray=rogue ? null : resource(v,"GUIDING_LIGHT",target);
                boolean paired=v.ally>=0 && v.visible(v.ally);
                boolean blocked=paired && inRay(v,v.pos,target,v.ally);
                System.out.printf("LANE caster=%s pos=%d ally=%d target=%d distance=%d ready=%b open=%b blocked=%b prior=%s%n",
                        v.heroClass,v.pos,v.ally,target,gap,ray!=null,shot,blocked,choice);
                // Evaluate the proposed step, not just the firing line at the
                // current origin. One handoff at most, even if the enemy moves.
                if (rogue && !gaveWay && tactic.startsWith("yield") && paired && gap>1
                        && choice.action.equals("MOVE") && inRay(v,v.ally,target,choice.cell)
                        && !inRay(v,v.ally,target,v.pos)) {
                    gaveWay=true;
                    if (tactic.equals("yieldVeil")) {
                        Input vanish=resource(v,"CLOAK",0);
                        if (vanish!=null) return vanish;
                    }
                    if (tactic.equals("yieldStep")) {
                        for (int p:around(v,v.pos)) {
                            if (v.visible(p) && safeTile(v,p) && openStep(v,p) && p!=v.ally
                                    && !v.monsters.containsKey(p) && !v.source.rows.containsKey("trap"+p)
                                    && !v.source.rows.containsKey("cloud"+p) && !dartHints.contains(p)
                                    && distance(p,target,v.width)<=gap && !inRay(v,v.ally,target,p)
                                    && !failedActions.contains(v.pos+"/MOVE/"+p+"/0"))
                                return new Input("MOVE",p,0);
                        }
                    }
                    return new Input("WAIT",0,0);
                }
                if (tactic.startsWith("yield") && rogue) return choice;
                if(tactic.equals("jump") && !changed && shifts==0) return choice;
                if(!rogue && tactic.equals("ward") && blocked && !shot) {
                    Input shield=guardLight(v,target,hit,gap);
                    if(shield!=null) return shield;
                }
                if (tactic.equals("flankLate") && shifts<Integer.getInteger("trial.afterJump",1)) return choice;
                if (!rogue && tactic.equals("flankLate") && gap>1 && corrections<2
                        && (choice.action.equals("MOVE") || choice.action.equals("WAIT"))) {
                    // Approach off-axis even while the tome recharges. Avoid the last
                    // visible partner square for two own actions only.
                    if (shot && ray!=null) return ray;
                    int avoid = paired ? v.ally : unseenDuelTurns<=2 ? lastDuelAlly : -1;
                    int sign = Integer.getInteger("trial.shoulder",0), score=999, cell=-1;
                    for (int p:around(v,v.pos)) {
                        if (p==avoid || p==laneOrigin || p==v.ally || !v.visible(p) || !openStep(v,p)
                                || !safeTile(v,p) || v.monsters.containsKey(p) || dartHints.contains(p)
                                || v.source.rows.containsKey("cloud"+p) || v.source.rows.containsKey("trap"+p)
                                || failedActions.contains(v.pos+"/MOVE/"+p+"/0")) continue;
                        int d=distance(p,target,v.width);
                        if (d>gap || !publicShot(v,p,target,false,avoid)) continue;
                        int dx=p%v.width-v.pos%v.width, dy=p/v.width-v.pos/v.width;
                        int side=dx*(target/v.width-v.pos/v.width)-dy*(target%v.width-v.pos%v.width);
                        int cost=10*d+(avoid>=0 && distance(avoid,p,v.width)==1?2:0)+sign*Integer.signum(side);
                        if(cost<score){score=cost;cell=p;}
                    }
                    if(cell>=0 && (cell!=choice.cell || !choice.action.equals("MOVE"))) {
                        laneOrigin=v.pos;corrections++;
                        return new Input("MOVE",cell,0);
                    }
                    return choice;
                }
                if(!rogue && shot && ray!=null && (gap>1 || tactic.equals("first"))) return ray;
                if(gap<=1 && (rogue || !blocked || tactic.equals("price"))) return choice;
                if(corrections>=Integer.getInteger("trial.laneSteps",2)) return choice;
                if(rogue) {
                    if(!paired || !tactic.matches("first|flank|jump|price|together") || !choice.action.equals("MOVE")) return choice;
                    if(!inRay(v,v.ally,target,choice.cell) && !inRay(v,v.ally,target,v.pos)
                            && !tactic.equals("flank")) return choice;
                } else {
                    if(ray==null || !tactic.matches("first|side|hold|jump|price|together|ward")
                            || tactic.equals("hold") && (!paired || distance(v.ally,target,v.width)!=1)) return choice;
                }
                int goal=-1, best=Integer.MAX_VALUE;
                for(int p:around(v,v.pos)) {
                    if(!v.visible(p) || !openStep(v,p) || !safeTile(v,p) || v.monsters.containsKey(p)
                            || p==laneOrigin || v.ally==p || dartHints.contains(p) || v.source.rows.containsKey("cloud"+p)
                            || v.source.rows.containsKey("trap"+p) || failedActions.contains(v.pos+"/MOVE/"+p+"/0")) continue;
                    int d=distance(p,target,v.width);
                    if(d>gap || tactic.equals("price") && d>=gap) continue;
                    if(rogue ? inRay(v,v.ally,target,p) : !publicShot(v,p,target,false,v.ally)) continue;
                    int score=d*6+Math.min(6,visits.getOrDefault(p,0))+(p==lastFoot?3:0)
                            +(rogue && d>1 && paired && distance(p,v.ally,v.width)>2?3:0);
                    if(score<best) {best=score;goal=p;}
                }
                if(goal>=0 && (goal!=choice.cell || !choice.action.equals("MOVE"))) {
                    laneOrigin=v.pos;corrections++;
                    return new Input("MOVE",goal,0);
                }
                if(rogue && tactic.equals("first") && stall++==0 && !inRay(v,v.ally,target,v.pos))
                    return new Input("WAIT",0,0);
            }
            return choice;
        }

        private Input rotate(PublicDungeon v,int target,Input plan) {
            if(plan.action.matches("DRINK|EAT|REVIVE|SCROLL_TARGET|SCROLL_CANCEL")) return plan;
            if(priorTarget>=0 && priorTarget!=target) shifts++;
            priorTarget=target;
            boolean hurt=previousHp>v.hp;
            previousHp=v.hp;
            boolean rogue=v.heroClass.equals("ROGUE");
            boolean hidden=v.buffs.contains(BuffIndicator.INVISIBLE)
                    || v.belongings.stream().anyMatch(i->v.source.rows.containsKey("cloaked"+i.id));
            int gap=distance(v.pos,target,v.width);
            if(v.ally>=0) {
                lastDuelAlly=v.ally;
                unseenDuelTurns=0;
            } else unseenDuelTurns++;
            int avoid=unseenDuelTurns>0 && unseenDuelTurns<=Integer.getInteger("trial.shadowGap",0)
                    ? lastDuelAlly:-1;
            boolean threatened=v.hp+v.shield<=Integer.getInteger("trial.reserveHP",12);
            boolean peerNear=v.ally>=0 && distance(v.ally,target,v.width)<=2;
            // After a jump, try to interpose the rogue on the *observed* line
            // while approaching. This does not predict which hero will be attacked.
            int stepBudget=Integer.getInteger("trial.interpose",0);
            if(rogue && !hidden && v.ally>=0 && shifts>0 && shieldSteps<stepBudget
                    && v.hp+v.shield>Integer.getInteger("trial.interposeHP",9)
                    && !behindCover(v,target,v.ally)) {
                if(gap==1 && (inRay(v,target,v.ally,v.pos)
                        || distance(v.ally,target,v.width)==1)) {
                    shieldSteps++;
                    return new Input("ATTACK",target,0);
                }
                if(gap>1 && distance(v.ally,target,v.width)>1) {
                    for(int step:around(v,v.pos)) {
                        if(!v.visible(step) || !safeTile(v,step) || !openStep(v,step)
                                || step==v.ally || step==lastFoot || dartHints.contains(step)
                                || v.source.rows.containsKey("cloud"+step)
                                || v.source.rows.containsKey("trap"+step)
                                || failedActions.contains(v.pos+"/MOVE/"+step+"/0")) continue;
                        if(distance(step,target,v.width)<gap && inRay(v,target,v.ally,step)) {
                            shieldSteps++;
                            return new Input("MOVE",step,0);
                        }
                    }
                }
            }
            if(!rogue) {
                // Avoid running straight back into the same adjacent volley.
                // A visible partner or a wall may offer a one-step screen.
                if(Boolean.getBoolean("trial.coverAfterHit") && hurt && gap==1
                        && v.hp*2<v.maxHp && retreats<2 && resource(v,"DRINK",0)==null
                        && resource(v,"GUIDING_LIGHT",target)==null) {
                    for(int cell:around(v,v.pos)) if(openStep(v,cell) && safeTile(v,cell)
                            && !dartHints.contains(cell) && !v.source.rows.containsKey("cloud"+cell)
                            && !failedActions.contains(v.pos+"/MOVE/"+cell+"/0")
                            && (partnerInLine(v,target,cell) || behindCover(v,target,cell))) {
                        retreats++;
                        return new Input("MOVE",cell,0);
                    }
                }
                Input escape=breakLine(v,target);
                if(escape!=null) return escape;
                if(!partnerInLine(v,v.pos,target) && !behindCover(v,v.pos,target)
                        && resource(v,"GUIDING_LIGHT",target)!=null) lightOpportunities++;
                Input guard=guardLight(v,target,hurt,gap);
                if(guard!=null) return guard;
                if(gap==1 && Boolean.getBoolean("trial.strikeMark")) return new Input("ATTACK",target,0);
                if(Boolean.getBoolean("trial.useLane") && !partnerInLine(v,v.pos,target) && !behindCover(v,v.pos,target)) {
                    Input light=resource(v,"GUIDING_LIGHT",target);
                    if(light!=null) return light;
                }
            }
            // At low health a visible partner may screen a projectile. Take a
            // bounded lateral step only if there is no immediate attack.
            int floor=Integer.getInteger("trial.screenHealth",0);
            if(!rogue && gap>1 && Boolean.getBoolean("trial.findLane") && lanesTried<3
                    && (partnerInLine(v,v.pos,target) || behindCover(v,v.pos,target))
                    && v.belongings.stream().anyMatch(i->i.kind.equals("TOME") && i.charges>0 && v.actions(i).contains("CAST"))) {
                int next=-1,cost=Integer.MAX_VALUE;
                for(int c:around(v,v.pos)) {
                    if(c==v.ally || !openStep(v,c) || !safeTile(v,c) || dartHints.contains(c) || c==avoid
                            || v.source.rows.containsKey("cloud"+c) || c==lastFoot
                            || partnerInLine(v,c,target) || behindCover(v,c,target)
                            || failedActions.contains(v.pos+"/MOVE/"+c+"/0")) continue;
                    int d=distance(c,target,v.width);
                    if(d>gap || d>1 && threatened) continue;
                    int score=d*3+visits.getOrDefault(c,0);
                    if(score<cost) {next=c;cost=score;}
                }
                if(next>=0) {lanesTried++;return new Input("MOVE",next,0);}
            }
            if(!rogue && gap>1 && v.hp<=floor && peerNear && screened<3
                    && resource(v,"DRINK",0)==null && resource(v,"GUIDING_LIGHT",target)==null) {
                if(partnerInLine(v,target,v.pos) && screened<2) {
                    screened++;
                    return new Input("WAIT",0,0);
                }
                for(int p:around(v,v.pos)) if(safeTile(v,p) && v.visible(p) && p!=lastFoot
                        && !dartHints.contains(p) && !v.source.rows.containsKey("cloud"+p)
                        && partnerInLine(v,target,p) && !failedActions.contains(v.pos+"/MOVE/"+p+"/0")) {
                    screened++;
                    return new Input("MOVE",p,0);
                }
            }
            Input heal=resource(v,"DRINK",0);
            if(heal!=null && (threatened || v.hp*2<v.maxHp)) return heal;
            if(rogue && !hidden) {
                Input cloak=resource(v,"CLOAK",0);
                // Do not withdraw from a shared front immediately after the
                // partner joins. Only our own health and a visible ally count.
                int floorHp=Integer.getInteger("trial.sharedFrontHP",12);
                if(gap==1 && cloak!=null && v.ally>=0 && v.visible(v.ally)
                        && distance(v.ally,target,v.width)==1 && v.hp+v.shield>floorHp
                        && sharedFront<Integer.getInteger("trial.sharedFront",0)) {
                    sharedFront++;
                    return new Input("ATTACK",target,0);
                }
                boolean leaveExposed=Boolean.getBoolean("trial.stayVisible") && !threatened
                        && v.ally>=0 && gap>1 && !behindCover(v,target,v.ally);
                // A visible scout can keep the line blocked. Give the partner a
                // short exchange without abandoning emergency concealment.
                if(v.ally>=0 && !threatened && gap==1 && cloak!=null
                        && deferredVeil<Integer.getInteger("trial.skipVeil",0)
                        && distance(v.ally,target,v.width)<=2) {
                    deferredVeil++;
                    return new Input("ATTACK",target,0);
                }
                boolean saveCharge=Boolean.getBoolean("trial.reserveVeil") && !threatened
                        && v.belongings.stream().anyMatch(i->i.kind.equals("CLOAK") && i.charges<=1);
                boolean keepFront=Boolean.getBoolean("trial.coverPartner") && !threatened && v.ally>=0
                        && !behindCover(v,target,v.ally) && (peerNear || partnerInLine(v,target,v.ally));
                if(keepFront && gap==1) return new Input("ATTACK",target,0);
                if(!leaveExposed && !saveCharge && !keepFront && cloak!=null && (gap==1 || threatened || hurt && peerNear ||
                        gap>=Integer.getInteger("trial.veilRange",Integer.MAX_VALUE) && !behindCover(v,target,v.pos)))
                    return cloak;
            }
            boolean exposed=!behindCover(v,target,v.pos);
            // An optional reserve is released as soon as the caster needs
            // protection. A clear shot is worth more than an unused charge.
            boolean holdOne=false;
            if(!rogue && Boolean.getBoolean("trial.checkCharge") && guardsCast==0
                    && v.source.rows.containsKey("talent"+Talent.SHIELD_OF_LIGHT.ordinal())
                    && !hurt && gap>2 && v.hp*2>v.maxHp && !v.buffs.contains(BuffIndicator.LIGHT_SHIELD)) {
                for(var book:v.belongings)
                    if(book.kind.equals("TOME") && book.charges==1 && v.actions(book).contains("CAST"))
                        holdOne=true;
            }
            if(!rogue && gap==1 && Boolean.getBoolean("trial.contactStrike") && v.hp*3>v.maxHp
                    && v.ally>=0 && peerNear) return new Input("ATTACK",target,0);
            if (holdOne && v.ally>=0 && v.visible(v.ally) && !partnerInLine(v,v.pos,target)
                    && !behindCover(v,v.pos,target)) {
                // Reassess a saved charge after the partner emerges or the
                // target changes cells. Use only this seat's visible positions.
                boolean shifted=lastReserveTarget>=0 && lastReserveTarget!=target;
                if (Boolean.getBoolean("trial.releaseBeside") && peerNear
                        || Boolean.getBoolean("trial.releaseAfterShift") && shifted) holdOne=false;
            }
            lastReserveTarget=target;
            int reserve=Integer.getInteger("trial.wardReserve",0);
            if(!rogue && Boolean.getBoolean("trial.endow") && !v.buffs.contains(BuffIndicator.HOLY_WEAPON)
                    && gap<=2) {
                for(var book:v.belongings) if(book.kind.equals("TOME") && book.charges>=2
                        && v.actions(book).contains("CAST")) {
                    Input cast=new Input("HOLY_WEAPON",v.pos,book.id);
                    if(!failedActions.contains(v.pos+"/"+cast)) return cast;
                }
            }
            if(!rogue && !v.buffs.contains(BuffIndicator.HOLY_ARMOR) && reserve>0 && exposed
                    && (hurt || threatened || gap==1 || Boolean.getBoolean("trial.wardEarly"))) {
                for(var book:v.belongings) if(book.kind.equals("TOME") && book.charges>=2
                        && book.charges<=reserve && v.actions(book).contains("CAST")) {
                    Input ward=new Input("HOLY_WARD",v.pos,book.id);
                    if(!failedActions.contains(v.pos+"/"+ward)) return ward;
                }
            }
            if(!rogue && !holdOne && !partnerInLine(v,v.pos,target) && !behindCover(v,v.pos,target)) {
                Input light=resource(v,"GUIDING_LIGHT",target);
                if(light!=null) return light;
            }
            if(gap==1) return new Input("ATTACK",target,0);
            if(!partnerInLine(v,v.pos,target) && !behindCover(v,v.pos,target)) {
                Input missile=resource(v,"THROW",target);
                if(missile!=null) return missile;
            }
            if(!rogue && resource(v,"GUIDING_LIGHT",target)==null && resource(v,"THROW",target)==null) {
                Input lateral=releaseLane(v,target,gap,avoid);
                if(lateral!=null) return lateral;
            }
            // Prefer a protected approach, then unoccupied adjacent squares.
            // Recompute on every public position change, with a bounded detour.
            int pick=-1,best=Integer.MAX_VALUE;
            for(int p:around(v,v.pos)) {
                if(!v.visible(p) || !safeTile(v,p) || p==lastFoot || dartHints.contains(p) || p==avoid
                        || v.source.rows.containsKey("cloud"+p) || failedActions.contains(v.pos+"/MOVE/"+p+"/0")) continue;
                int d=distance(p,target,v.width);
                boolean cover=behindCover(v,target,p);
                if(d>=gap && (!cover || !exposed || !threatened || screened>=2)) continue;
                int risk=hidden || cover?0:d==1?1:2;
                int deviation=v.ally<0?0:Math.max(0,distance(p,v.ally,v.width)-3);
                int price=5*d+risk*(threatened?8:2)+deviation+Math.min(3,visits.getOrDefault(p,0));
                if(Boolean.getBoolean("trial.cutAcross") && shifts>0 && d<gap) {
                    if(d==1) price-=5;
                    if(v.ally>=0 && partnerInLine(v,target,p)) price+=rogue?2:-3;
                    if(!rogue && !cover && !partnerInLine(v,p,target) && !threatened) price-=4;
                }
                // When the boss jumps, two shortest routes may be equally
                // long. Approach on different sides, so a disappearing
                // partner is less likely to block a follow-up move.
                if(shifts>=Integer.getInteger("trial.splitAfter",Integer.MAX_VALUE) && d<gap) {
                    int peer=v.ally>=0 ? v.ally : avoid;
                    if(peer>=0) {
                        int now=distance(p,peer,v.width);
                        if(now>1 && now<=3) price-=3;
                        if(now==1 && d>1) price+=2;
                    }
                    if(!rogue && !cover && d==1 && !partnerInLine(v,p,target)) price-=3;
                    int offset=(p%v.width-target%v.width)*(v.pos/v.width-target/v.width)
                            -(v.pos%v.width-target%v.width)*(p/v.width-target/v.width);
                    if(offset!=0) price+=Integer.signum(offset)*(rogue?1:-1)*Integer.getInteger("trial.arc",1);
                }
                // Reserve the projected lane of a visible ranged partner.
                if(Boolean.getBoolean("trial.flankLane") && v.ally>=0 && rogue &&
                        distance(v.ally,target,v.width)>1 && distance(v.ally,p,v.width)+d==distance(v.ally,target,v.width))
                    price+=4;
                if(price<best) {pick=p;best=price;}
            }
            if(pick<0 && avoid>=0 && Boolean.getBoolean("trial.stepAround") && screened<2) {
                for(int p:around(v,v.pos)) {
                    if(!v.visible(p) || !safeTile(v,p) || p==avoid || dartHints.contains(p)
                            || v.source.rows.containsKey("cloud"+p) || p==lastFoot
                            || failedActions.contains(v.pos+"/MOVE/"+p+"/0")) continue;
                    int d=distance(p,target,v.width);
                    if(d<=gap && (d==1 || behindCover(v,target,p))) {
                        screened++;
                        return new Input("MOVE",p,0);
                    }
                }
            }
            if(pick<0) {
                Input fallback=advanceOnBoss(v,target,plan);
                if(avoid>=0 && fallback.action.equals("MOVE") && fallback.cell==avoid)
                    return new Input("WAIT",0,0);
                return fallback;
            }
            if(distance(pick,target,v.width)>=gap) screened++;
            return new Input("MOVE",pick,0);
        }

        private int dodges;
        private Input fightExposure(PublicDungeon v,int target,Input plan,String policy) {
            boolean rogue=v.heroClass.equals("ROGUE");
            boolean hidden=v.buffs.contains(BuffIndicator.INVISIBLE) ||
                    v.belongings.stream().anyMatch(i->v.source.rows.containsKey("cloaked"+i.id));
            boolean near=adjacent(v.pos,target,v.width);
            boolean clear=!behindCover(v,v.pos,target) && !partnerInLine(v,v.pos,target);
            boolean danger=v.hp+v.shield<=Integer.getInteger("trial.guardHealth",12);
            Input cloak=hidden?null:resource(v,"CLOAK",0);
            Input light=clear?resource(v,"GUIDING_LIGHT",target):null;
            Input missile=clear?resource(v,"THROW",target):null;
            Input healing=resource(v,"DRINK",0);
            if(plan.action.matches("REVIVE|SCROLL_TARGET|SCROLL_CANCEL|TRAVEL|EAT")) return plan;
            if(healing!=null && (danger || v.hp*2<v.maxHp)) return healing;
            if(policy.matches("D|E|I") && !rogue && !v.buffs.contains(BuffIndicator.HOLY_ARMOR)
                    && (policy.equals("E") || danger || near)) {
                for(var book:v.belongings) if(book.kind.equals("TOME") && book.charges>=2 && v.actions(book).contains("CAST")) {
                    Input ward=new Input("HOLY_WARD",v.pos,book.id);
                    if(!failedActions.contains(v.pos+"/"+ward)) return ward;
                }
            }
            if(policy.matches("B|D|I") && cloak!=null && (!near || danger)) return cloak;
            if(policy.matches("C|E|I") && (danger || policy.equals("C") && !near && !hidden)
                    && dodges<Integer.getInteger("trial.breaks",3)) {
                int best=-1, price=Integer.MAX_VALUE;
                for(int p:around(v,v.pos)) {
                    if(!safeTile(v,p) || !v.visible(p) || p==lastFoot || dartHints.contains(p)
                            || v.source.rows.containsKey("cloud"+p) || !behindCover(v,target,p)
                            || failedActions.contains(v.pos+"/MOVE/"+p+"/0")) continue;
                    int cost=distance(p,target,v.width)+visits.getOrDefault(p,0);
                    if(cost<price) { best=p; price=cost; }
                }
                if(best>=0) {
                    dodges++;
                    return new Input("MOVE",best,0);
                }
            }
            if(!rogue && light!=null && (!near || policy.matches("D|E|I"))) return light;
            if(near) {
                if(cloak!=null && policy.matches("C|E|I")) return cloak;
                return new Input("ATTACK",target,0);
            }
            if(missile!=null) return missile;
            if(cloak!=null && (danger || policy.equals("F"))) return cloak;
            if(policy.matches("D|E|I") && !rogue && !clear && light==null && v.ally>=0) {
                for(int p:around(v,v.pos)) if(safeTile(v,p) && v.visible(p) && p!=lastFoot
                        && !dartHints.contains(p) && !v.source.rows.containsKey("cloud"+p)
                        && !behindCover(v,p,target) && !partnerInLine(v,p,target)
                        && distance(p,target,v.width)<distance(v.pos,target,v.width))
                    return new Input("MOVE",p,0);
            }
            if(plan.action.equals("DRINK")) return plan;
            return advanceOnBoss(v,target,plan);
        }

        private int mobDetours;
        private Input focusCaster(PublicDungeon v,Input plan) {
            String policy=System.getProperty("trial.caster","A");
            if(policy.equals("A") || mobDetours>=16 || !plan.action.matches("MOVE|WAIT|ATTACK|SEARCH")) return plan;
            for(int cell:new TreeSet<>(v.monsters.keySet())) {
                String kind=v.monsters.get(cell);
                if(!kind.matches("Necromancer|DM100") || !enemy(v,cell) || !v.visible(cell)) continue;
                mobDetours++;
                if(adjacent(v.pos,cell,v.width)) return new Input("ATTACK",cell,0);
                if(policy.matches("D|I")) {
                    if(!behindCover(v,v.pos,cell) && !partnerInLine(v,v.pos,cell)) {
                        Input light=resource(v,"GUIDING_LIGHT",cell);
                        if(light!=null) return light;
                        Input knife=resource(v,"THROW",cell);
                        if(knife!=null) return knife;
                    }
                    Input cloak=resource(v,"CLOAK",0);
                    if(cloak!=null && !v.buffs.contains(BuffIndicator.INVISIBLE)) return cloak;
                }
                int best=-1,score=Integer.MAX_VALUE;
                for(int p:around(v,v.pos)) if(safeTile(v,p) && v.visible(p) && p!=lastFoot && contacts(v,p)<=1) {
                    int cost=distance(p,cell,v.width)*4+contacts(v,p)*3;
                    if(policy.matches("E|I") && v.ally>=0) cost+=distance(p,v.ally,v.width)*3;
                    if(policy.matches("C|I") && behindCover(v,cell,p)) cost-=6;
                    if(policy.equals("F") || policy.equals("I") && v.hp<12)
                        cost=contacts(v,p)*8-distance(p,cell,v.width)-(behindCover(v,cell,p)?8:0);
                    if(cost<score) { best=p; score=cost; }
                }
                if(best>=0) return new Input("MOVE",best,0);
            }
            return plan;
        }

        private Input engage(PublicDungeon v,int cell,String mode,Input plan,boolean boss) {
            int d=distance(v.pos,cell,v.width);
            boolean line=!behindCover(v,v.pos,cell);
            Input light=resource(v,"GUIDING_LIGHT",cell), missile=resource(v,"THROW",cell);
            Input cloak=resource(v,"CLOAK",0), heal=resource(v,"DRINK",0);
            boolean hidden=v.buffs.contains(BuffIndicator.INVISIBLE)
                    || v.belongings.stream().anyMatch(i->v.source.rows.containsKey("cloaked"+i.id));
            boolean combined=mode.equals(boss?"H":"G");
            System.out.printf("WINDOW kind=%s hero=%s pos=%d target=%d hp=%d dist=%d peer=%d near=%d line=%b light=%b missile=%b cloak=%b heal=%b before=%s%n",
                    boss?"Tengu":"Guard",v.heroClass,v.pos,cell,v.hp,d,v.ally,contacts(v,v.pos),line,
                    light!=null,missile!=null,cloak!=null,heal!=null,plan);
            String exposure=System.getProperty("trial.duel","A");
            if(boss && exposure.equals("rotate")) return rotate(v,cell,plan);
            if(boss && exposure.matches("[B-FI]")) return fightExposure(v,cell,plan,exposure);
            if(mode.equals("A") || plan.action.matches("REVIVE|DRINK|EAT|CONSENT|TRAVEL|SCROLL_TARGET|SCROLL_CANCEL")) return plan;
            if((combined || mode.equals(boss?"E":"F")) && heal!=null && v.hp*2<v.maxHp) return heal;
            // Spend the rogue's charge just before a reachable attack. A visible,
            // unoccupied route and an available attack are different observations.
            if(boss && mode.equals("B") && !hidden && cloak!=null && d==1
                    && v.hp*100<=Integer.getInteger("trial.ambushBelow",0)*v.maxHp)
                return cloak;
            if(boss && mode.equals("B") && d>1 && !hidden && cloak!=null
                    && v.hp*100<=Integer.getInteger("trial.vanishBelow",0)*v.maxHp)
                return cloak;
            if((combined || mode.equals(boss?"B":"E")) && line) {
                if(light!=null && (d>1 || v.hp<12)) return light;
                if(missile!=null && d>1) return missile;
            }
            if((combined || mode.equals(boss?"C":"D")) && !hidden && cloak!=null
                    && (d>1 || v.hp*2<v.maxHp)) return cloak;
            if(!boss && !hidden && guardedSteps<Integer.getInteger("trial.guardSteps",4)) {
                boolean yield=(mode.equals("F") || combined) && d==1 && v.hp*2<v.maxHp;
                boolean corner=mode.equals("C") || combined;
                if(yield || d>=2 && d<5 && (corner || mode.equals("B"))) {
                    int best=-1,rank=Integer.MIN_VALUE;
                    for(int p:around(v,v.pos)) {
                        if(!v.visible(p) || !safeTile(v,p) || p==lastDanger || contacts(v,p)>0) continue;
                        int gap=distance(p,cell,v.width);
                        boolean cover=behindCover(v,cell,p);
                        if(!yield && !cover && (gap<=d || corner && gap<5)) continue;
                        int score=(cover?20:0)+gap+(v.ally>=0 && adjacent(v.ally,p,v.width)?3:0)-visits.getOrDefault(p,0);
                        if(score>rank) {best=p;rank=score;}
                    }
                    if(best>=0) {
                        guardedSteps++;
                        lastDanger=v.pos;
                        return new Input("MOVE",best,0);
                    }
                }
            }
            if(boss && (combined || mode.equals("D")) && d>1 && plan.action.equals("MOVE")
                    && (dartHints.contains(plan.cell) || v.source.rows.containsKey("trap"+plan.cell)))
                return advanceOnBoss(v,cell,plan);
            if((mode.equals("F") || combined) && d==1 && plan.action.matches("WAIT|MOVE"))
                return new Input("ATTACK",cell,0);
            return plan;
        }

        // While starving, value a visible meal or dew over a speculative chest.
        // Budget only the detour, and stop following a dropped item when it leaves sight.
        private int rationDepth=-1, foraging;
        private Input fieldRation(PublicDungeon v) {
            if(rationDepth!=v.depth) {
                rationDepth=v.depth;
                foraging=0;
            }
            boolean starving=v.buffs.contains(BuffIndicator.STARVATION);
            if(starving || v.buffs.contains(BuffIndicator.HUNGER)) {
                for(var item:v.belongings) if(v.actions(item).contains("EAT")
                        && !failedActions.contains(v.pos+"/EAT/0/"+item.id))
                    return new Input("EAT",0,item.id);
            }
            if(foraging>=Integer.getInteger("trial.foraging",12)) return null;
            for(int at:new TreeSet<>(v.floor.keySet())) {
                var item=v.floor.get(at);
                if(!v.visible(at) || v.chest(at) || rejectedItems.contains(item.id)
                        || v.source.rows.containsKey("quote"+at) || v.source.rows.containsKey("cloud"+at)
                        || dartHints.contains(at) || distance(at,v.pos,v.width)>4
                        || failedActions.contains(v.pos+"/PICK_UP/"+at+"/"+item.id)) continue;
                boolean dew=v.hp<v.maxHp && item.sprite==ItemSpriteSheet.DEWDROP;
                if(!dew && !item.kind.equals("FOOD") && !item.kind.equals("HEALING")) continue;
                if(at==v.pos) return new Input("PICK_UP",at,item.id);
                int p=advance(v,at);
                if(p>=0 && p!=v.ally && safeTile(v,p) && !dartHints.contains(p)
                        && !v.source.rows.containsKey("cloud"+p) && !failedActions.contains(v.pos+"/MOVE/"+p+"/0")) {
                    foraging++;
                    return new Input("MOVE",p,0);
                }
            }
            return null;
        }

        // Per seat, using only current public observations. Never postpone a meal or an attack.
        private int campTurns;
        Input camp(PublicDungeon v, Input plan) {
            int limit = Math.min(40, Integer.getInteger("trial.campTurns", 0));
            if (campTurns >= limit || v.depth != 7 || v.branch != 0 || !v.offered
                    || !plan.action.matches("WAIT|MOVE|SEARCH") || !calm(v)
                    || !"ALIVE".equals(v.source.rows.get("allylife"))
                    || v.ally < 0 || !v.visible(v.ally) || !adjacent(v.pos, v.ally, v.width)
                    || v.buffs.contains(BuffIndicator.STARVATION)
                    || v.source.rows.containsKey("cloud"+v.pos)) return plan;
            campTurns++;
            return new Input("WAIT", 0, 0);
        }

        // When separated under pressure, check each visible door to unknown ground at most once.
        private final Set<Integer> checkedDoors = new HashSet<>();
        Input shelter(PublicDungeon v,Input plan) {
            if (!Boolean.getBoolean("trial.shelterDoor") || v.depth!=8 || v.branch!=0 || !v.offered
                    || !lastAllyAlive || knownExit>=0 || v.ally>=0 || calm(v)
                    || !plan.action.equals("MOVE") || v.buffs.contains(BuffIndicator.BLINDNESS)) return plan;
            for (int door : around(v,v.pos)) {
                if (!adjacent(v.pos,door,v.width) || !openStep(v,door) || !safeTile(v,door)
                        || v.terrain(door)!=Terrain.DOOR || checkedDoors.contains(door)
                        || v.source.rows.containsKey("cloud"+door) || dartHints.contains(door)
                        || failedActions.contains(v.pos+"/MOVE/"+door+"/0")) continue;
                for (int p : around(v,door)) {
                    if (p>=0 && p<v.width*v.height && adjacent(door,p,v.width) && v.terrain(p)<0) {
                        checkedDoors.add(door);
                        return new Input("MOVE",door,0);
                    }
                }
            }
            return plan;
        }

        private int searches;
        private Input salvage(PublicDungeon v,Input plan) {
            if(!Boolean.getBoolean("trial.salvage") || searches>=30 || !calm(v)
                    || !plan.action.matches("MOVE|WAIT|SEARCH") || knownExit>=0) return plan;
            for(int at:new TreeSet<>(v.floor.keySet())) {
                var item=v.floor.get(at);
                if(!v.visible(at) || rejectedItems.contains(item.id) || v.source.rows.containsKey("quote"+at)
                        || failedActions.contains(v.pos+"/PICK_UP/"+at+"/"+item.id)) continue;
                if(!v.chest(at) && !item.kind.matches("FOOD|GOLD|POTION|HEALING|READ_SCROLL|IDENTIFY|UPGRADE|ARMOR|MELEE|WAND|UNIDENTIFIED_WAND")
                        && !PublicDungeon.isMissileKind(item.kind)
                        && !(item.sprite>=ItemSpriteSheet.POTION_CRIMSON && item.sprite<=ItemSpriteSheet.POTION_IVORY)
                        && !(item.sprite>=ItemSpriteSheet.SCROLL_KAUNAN && item.sprite<=ItemSpriteSheet.SCROLL_KAUNAN+11)) continue;
                if(v.chest(at) && rejectedChests.contains(at)) continue;
                searches++;
                if(v.chest(at) && adjacent(at,v.pos,v.width)) return new Input("OPEN",at,0);
                if(at==v.pos) return new Input("PICK_UP",at,item.id);
                int step=advance(v,at);
                if(step>=0) return new Input("MOVE",step,0);
            }
            return plan;
        }

        // Both guides choose the same turn relative to their survey bearing.
        // Only cells each player has actually seen are considered. Persist this
        // bearing for a bounded push through the first defended corridor.
        private int crossingLeft, sentryTurns, lostBy;
        private boolean reunion;
        // A cloaked player may still occupy the last observed cell. Do not
        // step there on a failed move. Defend the junction for a short time.
        private Input sentry(PublicDungeon v,Input plan) {
            int limit=Integer.getInteger("trial.sentry",0);
            if(limit<=0 || !v.heroClass.equals("CLERIC") || v.depth<7 || v.depth>=10
                    || v.stair>=0 || knownExit>=0) return plan;
            if(v.ally>=0) {
                lostBy=distance(v.ally,v.pos,v.width);
                reunion=true;
            } else if(reunion && lostBy<=2 && !calm(v)) {
                sentryTurns=limit;
                reunion=false;
            }
            if(sentryTurns<=0) return plan;
            sentryTurns--;
            if(!plan.action.matches("MOVE|WAIT") || v.hp<10 || v.ally>=0) return plan;
            for(int p:new TreeSet<>(v.monsters.keySet())) {
                if(!enemy(v,p) || !v.visible(p)) continue;
                if(adjacent(v.pos,p,v.width)) return new Input("ATTACK",p,0);
                if(Boolean.getBoolean("trial.sentryFire") && !behindCover(v,v.pos,p)) {
                    Input ray=resource(v,"GUIDING_LIGHT",p);
                    if(ray!=null) return ray;
                }
            }
            return new Input("WAIT",0,0);
        }
        private boolean brokeContact;
        private Input traverse(PublicDungeon v, Input plan) {
            String swing=System.getProperty("trial.turn","off");
            if(swing.equals("off") || v.depth<7 || v.depth>=10 || v.stair>=0 || knownExit>=0
                    || v.source.rows.containsKey("scrollphase")) return plan;
            boolean threat=!calm(v);
            if(threat && !brokeContact && (Boolean.getBoolean("trial.turnEarly") || contacts(v,v.pos)>0 || v.monsters.size()>1
                    || v.monsters.containsValue("DM100"))) {
                brokeContact=true;
                crossingLeft=Integer.getInteger("trial.push",24);
            }
            if(crossingLeft<=0) return plan;
            crossingLeft--;
            if(!plan.action.matches("MOVE|WAIT|ATTACK|GUIDING_LIGHT|SEARCH") || stalls>2) return plan;
            if(threat && v.heroClass.equals("ROGUE") && !v.buffs.contains(BuffIndicator.INVISIBLE)) {
                Input hide=resource(v,"CLOAK",0);
                if(hide!=null) return hide;
            }
            if(v.hp<6 && threat) return plan;
            charting=crossing=true;
            Input next;
            try {next=frontier(v,new Input("WAIT",0,0));}
            finally {charting=crossing=false;}
            if(!next.action.equals("MOVE") || contacts(v,next.cell)>Math.max(1,contacts(v,v.pos))) return plan;
            return next;
        }

        // Ballistica's major-axis step and tie rule, evaluated on the seat's
        // public cells only. A positive result vetoes a shot, never approves one.
        private boolean partnerInLine(PublicDungeon v,int from,int goal) {
            return v.ally>=0 && v.visible(v.ally) && inRay(v,from,goal,v.ally);
        }

        private boolean inRay(PublicDungeon v,int from,int goal,int probe) {
            if(from==goal) return false;
            int x=goal%v.width-from%v.width,y=goal/v.width-from/v.width;
            int dx=Math.abs(x),dy=Math.abs(y),major=Math.max(dx,dy);
            int primary=dx>dy ? Integer.signum(x) : Integer.signum(y)*v.width;
            int secondary=dx>dy ? Integer.signum(y)*v.width : Integer.signum(x);
            int err=major/2,cell=from;
            for(int step=1;step<major;step++) {
                cell+=primary;
                err+=Math.min(dx,dy);
                if(err>=major) {
                    err-=major;
                    cell+=secondary;
                }
                if(cell==probe) return true;
            }
            return false;
        }

        Input insight(PublicDungeon v,Input plan,int n) {
            if(v.offered && v.branch==0 && v.depth<=5 && Boolean.getBoolean("trial.sewerStudy"))
                return outfit(v,plan,calm(v) && !plan.action.matches("DRINK|EAT|REVIVE|CONSENT|TRAVEL"));
            if(!v.offered || v.branch!=0 || v.depth<6 || !Boolean.getBoolean("trial.insight")) return plan;
            Input out=outfit(v,plan,calm(v) && !plan.action.matches("EAT|DRINK|CONSENT|TRAVEL|REVIVE"));
            if(out==plan) out=traverse(v,plan);
            if(out==plan && !v.source.rows.containsKey("scrollphase")) {
                out=salvage(v,plan);
                for(int cell:new TreeSet<>(v.monsters.keySet())) {
                    String kind=v.monsters.get(cell);
                    if(!v.visible(cell) || !enemy(v,cell) || !kind.matches("Guard|Tengu")) continue;
                    out=engage(v,cell,System.getProperty("trial.tactic","A"),plan,kind.equals("Tengu"));
                    break;
                }
            }
            out=focusCaster(v,sentry(v,out));
            if(Boolean.getBoolean("trial.preserveLane") && out.action.equals("GUIDING_LIGHT")
                    && "Tengu".equals(v.monsters.get(out.cell)) && v.visible(out.cell)
                    && partnerInLine(v,v.pos,out.cell)) {
                int target=out.cell;
                int best=-1,cost=Integer.MAX_VALUE;
                for(int p:around(v,v.pos)) {
                    if(!v.visible(p) || !safeTile(v,p) || p==v.ally || v.monsters.containsKey(p)
                            || dartHints.contains(p) || v.source.rows.containsKey("cloud"+p)
                            || failedActions.contains(v.pos+"/MOVE/"+p+"/0")
                            || partnerInLine(v,p,target) || behindCover(v,p,target)) continue;
                    int rank=distance(p,target,v.width)+visits.getOrDefault(p,0);
                    if(rank<cost || rank==cost && p<best) {
                        cost=rank;
                        best=p;
                    }
                }
                if(best>=0) {
                    System.out.printf("LANE n=%d hero=%s pos=%d peer=%d goal=%d step=%d%n",
                            n,v.heroClass,v.pos,v.ally,target,best);
                    out=new Input("MOVE",best,0);
                }
            }
            if(!out.toString().equals(plan.toString()))
                System.out.printf("DECISION n=%d hero=%s from=%s to=%s%n",n,v.heroClass,plan,out);
            return out;
        }

        Input growth(PublicDungeon v,Input plan,int n) {
            String mode=System.getProperty("trial.growth","A");
            if(!mode.matches("[B-E]") || !v.offered || v.branch!=0 || v.depth<6 || v.depth>9) return plan;
            Input out=prepare(v,plan,mode);
            if(!out.toString().equals(plan.toString())) {
                diversions++;
                System.out.printf("TRAIN n=%d hero=%s mode=%s before=%s after=%s%n",n,v.heroClass,mode,plan,out);
            }
            return out;
        }

        private int seenBoss=-1, recoveryTurns, held;
        private final Set<Integer> dartHints=new HashSet<>();

        // Tengu flashes trap cells briefly. Only keep hints the current seat actually saw.
        private Input advanceOnBoss(PublicDungeon v,int goal,Input fallback) {
            int[] first=new int[v.width*v.height];
            Arrays.fill(first,-1);
            first[v.pos]=v.pos;
            Queue<Integer> route=new ArrayDeque<>();
            route.add(v.pos);
            while(!route.isEmpty()) {
                int p=route.remove();
                if(p!=v.pos && adjacent(p,goal,v.width)) {
                    held=0;
                    return new Input("MOVE",first[p],0);
                }
                for(int a:around(v,p)) {
                    if(!safeTile(v,a) || !adjacent(p,a,v.width) || !v.visible(a) || first[a]!=-1
                            || dartHints.contains(a) || v.source.rows.containsKey("cloud"+a)) continue;
                    if(p==v.pos && failedActions.contains(v.pos+"/MOVE/"+a+"/0")) continue;
                    first[a]=p==v.pos?a:first[p];
                    route.add(a);
                }
            }
            // A blocked firing lane may leave no reachable melee square. Try
            // the least-repeated safe approach inside this observer's own FOV.
            if(Boolean.getBoolean("trial.sideline")) {
                int best=-1, score=Integer.MAX_VALUE;
                for(int p=0;p<first.length;p++) if(first[p]>=0 && p!=v.pos) {
                    int d=distance(p,goal,v.width);
                    if(d>distance(v.pos,goal,v.width)) continue;
                    int price=10*d+Math.min(4,visits.getOrDefault(first[p],0))*4
                            +(first[p]==lastFoot?12:0);
                    if(price<score) { score=price; best=first[p]; }
                }
                if(best>=0) return new Input("MOVE",best,0);
                if(fallback.action.equals("MOVE")) return new Input("WAIT",0,0);
            }
            if(fallback.action.equals("MOVE") && (!safeTile(v,fallback.cell) || dartHints.contains(fallback.cell))) {
                // A partner can temporarily block the route. Avoid a permanent wait behind them.
                if(held++>=2) {
                    for(int a:around(v,v.pos)) if(safeTile(v,a) && adjacent(v.pos,a,v.width) && v.visible(a)
                            && a!=lastFoot && !dartHints.contains(a) && !v.source.rows.containsKey("cloud"+a)) {
                        held=0;
                        return new Input("MOVE",a,0);
                    }
                }
                return new Input("WAIT",0,0);
            }
            return fallback;
        }

        private boolean preparedMeal;
        private int wards;
        private Input duelBoss(PublicDungeon v, int enemy, Input fallback) {
            int mode=Integer.getInteger("trial.challenge",0);
            if(mode>=8) {
                if(seenBoss!=enemy) {
                    dartHints.clear();
                    seenBoss=enemy;
                }
                for(String key:v.source.rows.keySet()) if(key.matches("trap[0-9]+"))
                    dartHints.add(Integer.parseInt(key.substring(4)));
                boolean near=adjacent(v.pos,enemy,v.width);
                if(v.hp*2<v.maxHp) {
                    Input healing=resource(v,"DRINK",0);
                    if(healing!=null) return healing;
                }
                if(mode>=11 && v.heroClass.equals("CLERIC")) {
                    // The two instant blessings each need two real charges.
                    // Leave the remaining charge for a clear shot.
                    int casts=mode==12?2:1;
                    for(var tome:v.belongings) if(tome.kind.equals("TOME") && tome.charges>=2
                            && v.actions(tome).contains("CAST") && wards<casts) {
                        String spell=mode>=13 || wards>0?"HOLY_WARD":"HOLY_WEAPON";
                        wards++;
                        if(!v.buffs.contains(spell.equals("HOLY_WARD")?BuffIndicator.HOLY_ARMOR:BuffIndicator.HOLY_WEAPON))
                            return new Input(spell,v.pos,tome.id);
                    }
                }
                if(mode==9 && wards==0) {
                    for(var tome:v.belongings) if(tome.kind.equals("TOME") && tome.charges>=2 && v.actions(tome).contains("CAST")) {
                        wards++;
                        return new Input("HOLY_WARD",v.pos,tome.id);
                    }
                }
                Input light=resource(v,"GUIDING_LIGHT",enemy);
                if(light!=null && (mode<11 || !near)) return light;
                if((mode==14 || mode==16 && v.hp*2<v.maxHp) && !near && !v.buffs.contains(BuffIndicator.INVISIBLE)) {
                    // Optional, single public DRINK offer. The item's hidden identity is not used.
                    for(var bottle:v.belongings) if(bottle.kind.equals("POTION")
                            && v.actions(bottle).contains("DRINK") && attemptedPages.add(bottle.id))
                        return new Input("DRINK",0,bottle.id);
                }
                if(near) {
                    if(mode==10 || (mode>=15 && v.hp*2<v.maxHp)) {
                        Input sneak=resource(v,"CLOAK",0);
                        if(sneak!=null) return sneak;
                    }
                    return new Input("ATTACK",enemy,0);
                }
                Input cloak=resource(v,"CLOAK",0);
                if(cloak!=null && (mode<15 || v.hp*2<v.maxHp)) return cloak;
                Input missile=resource(v,"THROW",enemy);
                if(missile!=null) return missile;
                return advanceOnBoss(v,enemy,fallback);
            }
            if(mode>=4) {
                boolean close=adjacent(v.pos,enemy,v.width);
                if((mode==5 || mode==7) && v.hp*2<v.maxHp) {
                    Input heal=resource(v,"DRINK",0);
                    if(heal!=null) return heal;
                }
                if(mode==4 || mode==7) {
                    if(!close) {
                        for(String verb:new String[]{"GUIDING_LIGHT","THROW","CLOAK"}) {
                            Input ranged=resource(v,verb,verb.equals("CLOAK")?0:enemy);
                            if(ranged!=null) return ranged;
                        }
                    }
                    if(close) return new Input("ATTACK",enemy,0);
                }
                if(mode==6 || mode==7) {
                    if(close) return new Input("ATTACK",enemy,0);
                    int step=advance(v,enemy);
                    if(step>=0) return new Input("MOVE",step,0);
                }
                return fallback;
            }
            if (mode==0) return fallback;
            if(mode>=2 && v.heroClass.equals("CLERIC") && wards<2) {
                for(var book:v.belongings) if(book.kind.equals("TOME") && book.charges>0 && v.actions(book).contains("CAST")) {
                    Input cast=new Input(wards++==0?"HOLY_WARD":"HOLY_WEAPON",v.pos,book.id);
                    if(!failedActions.contains(v.pos+"/"+cast)) return cast;
                }
            }
            if(mode>=2 && v.heroClass.equals("ROGUE")) {
                Input hide=resource(v,"CLOAK",0);
                if(hide!=null && (distance(v.pos,enemy,v.width)>1 || mode>2)) return hide;
            }
            if(adjacent(v.pos,enemy,v.width)) return new Input("ATTACK",enemy,0);
            Input ray=resource(v,"GUIDING_LIGHT",enemy);
            if(ray!=null) return ray;
            if(mode>=3 && v.hp*2<v.maxHp) {
                for(var item:v.belongings) {
                    for(String verb:new String[]{"DRINK","READ_SCROLL"}) {
                        if(!v.actions(item).contains(verb) || !attemptedPages.add(item.id)) continue;
                        return new Input(verb,0,item.id);
                    }
                }
            }
            int best=-1,min=Integer.MAX_VALUE;
            for(int next:around(v,v.pos)) {
                if(!safeTile(v,next) || !v.visible(next) || !adjacent(v.pos,next,v.width)) continue;
                int score=distance(next,enemy,v.width)*6+(next==lastFoot?10:0);
                if(score<min) {min=score;best=next;}
            }
            return best>=0?new Input("MOVE",best,0):fallback;
        }

        private int rallied, lastDoor=-1, lastKey=-1, passAttempts;

        private Input cellBlock(PublicDungeon v, Input plan) {
            if(v.source.rows.containsKey("scrollphase")) return respond(v,plan);
            for(var row:v.source.rows.entrySet()) {
                if (!row.getKey().matches("m[0-9]+")) continue;
                String[] mob=row.getValue().split(",");
                if(mob.length<4 || !mob[1].equals("Tengu")) continue;
                int at=Integer.parseInt(mob[0]);
                if(!v.visible(at)) continue;
                System.out.printf("DUEL observer=%s pos=%d enemy=%d hp=%s/%s%n",v.heroClass,v.pos,at,mob[2],mob[3]);
                return duelBoss(v,at,plan);
            }
            boolean key=Integer.parseInt(v.source.rows.getOrDefault("keys","0"))>0;
            int goal=-1;
            for (int at=0;at<v.width*v.height;at++) {
                if (v.terrain(at)==Terrain.LOCKED_DOOR) lastDoor=at;
                var loot=v.floor.get(at);
                if(loot!=null && loot.sprite==com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet.IRON_KEY)
                    lastKey=at;
                else if(at==lastKey && v.visible(at)) lastKey=-1;
            }
            // Agreed, finite preparation interval after the shared key appears.
            // No inferred partner health or inventory. Threats end the interval.
            if(key && !preparedMeal && Boolean.getBoolean("trial.prepareCleric")
                    && v.heroClass.equals("CLERIC") && calm(v) && lastDoor>=0
                    && v.terrain(lastDoor)==Terrain.LOCKED_DOOR && v.hp<v.maxHp) {
                preparedMeal=true;
                for(var food:v.belongings) if(food.kind.equals("FOOD") && v.actions(food).contains("EAT"))
                    return pick("preparation-meal",new Input("EAT",0,food.id));
            }
            if(key && v.heroClass.equals("ROGUE") && v.ally>=0 && calm(v) && lastDoor>=0
                    && v.terrain(lastDoor)==Terrain.LOCKED_DOOR && !new Meals(v).starving
                    && heldForMeal<Integer.getInteger("trial.mealGrace",0)) {
                heldForMeal++;
                return pick("hold-door",new Input("WAIT",0,0));
            }
            int staging=Integer.getInteger("trial.rallyBudget",0);
            if(key && staging>0 && lastDoor>=0 && v.terrain(lastDoor)==Terrain.LOCKED_DOOR) {
                if(!calm(v) || new Meals(v).starving || v.source.rows.containsKey("cloud"+v.pos)
                        || v.source.rows.containsKey("trap"+v.pos)) rallied=staging;
                if(rallied<staging) {
                    rallied++;
                    return pick("key-rally",new Input("WAIT",0,0));
                }
            }
            if(key && Integer.getInteger("trial.challenge",0)>=8 && calm(v) && !new Meals(v).starving
                    && recoveryTurns<Integer.getInteger("trial.readyTurns",0) && v.hp<v.maxHp
                    && !v.source.rows.containsKey("cloud"+v.pos) && !v.source.rows.containsKey("trap"+v.pos)) {
                recoveryTurns++;
                return pick("prepare",new Input("WAIT",0,0));
            }
            if(key && lastDoor>=0 && v.terrain(lastDoor)==Terrain.LOCKED_DOOR) {
                goal=lastDoor;
                if(adjacent(v.pos,goal,v.width) && v.visible(goal))
                    return pick("iron",new Input("UNLOCK",goal,0));
            } else if(lastDoor>=0 && (v.terrain(lastDoor)==Terrain.DOOR || v.terrain(lastDoor)==Terrain.OPEN_DOOR)) {
                if(v.pos==lastDoor) {
                    // Aim through the doorway, avoiding the side just explored.
                    int next=-1,score=Integer.MAX_VALUE;
                    for(int at:around(v,v.pos)) if(safeTile(v,at) && v.visible(at)) {
                        int priority=visits.getOrDefault(at,0)*10 + (at==lastFoot?8:0);
                        if(priority<score) {next=at;score=priority;}
                    }
                    lastDoor=-1;
                    return next>=0?pick("cross-door",new Input("MOVE",next,0)):plan;
                }
                goal=lastDoor;
            } else if(!key && lastKey>=0) {
                goal=lastKey;
                if(goal==v.pos && v.floor.containsKey(goal))
                    return pick("key",new Input("PICK_UP",goal,v.floor.get(goal).id));
            }
            if(goal<0 || goal==v.pos || goal==v.ally || passAttempts>90 || !calm(v)) return plan;
            boolean adjacentOnly=v.terrain(goal)==Terrain.LOCKED_DOOR;
            int[] step=new int[v.width*v.height];
            Arrays.fill(step,-1);
            ArrayDeque<Integer> q=new ArrayDeque<>();
            q.add(v.pos);
            step[v.pos]=v.pos;
            while(!q.isEmpty()) {
                int p=q.remove();
                if(p!=v.pos && (adjacentOnly?adjacent(p,goal,v.width):p==goal)) {
                    passAttempts++;
                    return pick("to-lock",new Input("MOVE",step[p],0));
                }
                for(int a:around(v,p)) {
                    if(!safeTile(v,a) || !adjacent(p,a,v.width) || step[a]>=0) continue;
                    if(v.pos==p && !v.visible(a)) continue;
                    step[a]=p==v.pos?a:step[p];
                    q.add(a);
                }
            }
            return plan;
        }

        Input decideCombat(PublicDungeon v,Input plan,int n) {
            if(!v.offered || v.branch!=0 || v.depth<6 || policy.equals("A")) return plan;
            if(v.depth==10 && Boolean.getBoolean("trial.cellBlock") && !plan.action.matches("REVIVE|CONSENT|TRAVEL")) {
                Input step=cellBlock(v,plan);
                System.out.printf("GATE n=%d actor=%s pos=%d keys=%s door=%d keyCell=%d before=%s after=%s mobs=%s%n",
                        n,v.heroClass,v.pos,v.source.rows.get("keys"),lastDoor,lastKey,plan,step,v.monsters);
                lastFoot=v.pos;
                return step;
            }
            if(v.depth>9) return plan;
            int before=seenTerrain.size();
            for(int i=0;i<v.width*v.height;i++) if(v.terrain(i)>=0) seenTerrain.add(i);
            unchangedMap=before==seenTerrain.size()?unchangedMap+1:0;
            if(previousHealth<0 && Boolean.getBoolean("trial.describeGear")) {
                for(var i:v.belongings) System.out.printf("EQUIPMENT owner=%s kind=%s slot=%s sprite=%d up=%s count=%d actions=%s%n",
                        v.heroClass,i.kind,i.slot,i.sprite,i.upgrade,i.quantity,v.actions(i));
                System.out.println("PUBLIC offer="+v.heroClass+" map="+seenTerrain.size()+" pos="+v.pos);
                for(int y=0;y<v.height;y++) {
                    StringBuilder line=new StringBuilder();
                    for(int x=0;x<v.width;x++) {
                        int at=y*v.width+x;
                        line.append(v.pos==at?'@':v.ally==at?'&':v.terrain(at)<0?' ':v.monsters.containsKey(at)?'m':
                                downstairs(v.terrain(at))?'>':v.terrain(at)==Terrain.DOOR?'+':safeTile(v,at)?'.':'#');
                    }
                    if(!line.toString().trim().isEmpty())System.out.println("MAP "+line);
                }
            }
            observedHit=Math.max(Math.max(0,observedHit-1),previousHealth-v.hp);
            previousHealth=v.hp;
            nearby=contacts(v,v.pos);
            risk=nearby*Math.max(7,observedHit);
            dangerMemory.replaceAll((p,d)->d-1);
            dangerMemory.values().removeIf(d->d<=0);
            tactic="base";
            Input selected;
            if(retryCell>=0 && retryFrom==v.pos && canYield(v) && safeTile(v,retryCell)) {
                retriedCell=retryCell;
                retryCell=-1;
                selected=pick("yield",new Input("WAIT",0,0));
            } else if(doorQueue && retriedCell>=0 && retryFrom==v.pos && canYield(v)
                    && safeTile(v,retriedCell) && v.visible(retriedCell) && calmWaits==1) {
                retryFrom=-1;
                selected=pick("retry",new Input("MOVE",retriedCell,0));
                if (crossingQueue) failedActions.remove(v.pos+"/"+selected);
            } else {
                retryCell=-1;
                selected=respond(v,plan);
            }
            if(failedActions.contains(v.pos+"/"+selected) && selected!=plan) selected=pick("rejected",plan);
            if(selected.action.equals("WAIT")) calmWaits++; else calmWaits=0;
            if(calmWaits>Integer.getInteger("trial.waitLimit",5) && !calm(v)) {
                int step=escapeStep(v);
                if(step>=0) selected=pick("break-wait",new Input("MOVE",step,0));
            }
            if(selected.action.equals("MOVE")) {
                stalls=selected.cell==lastFoot?stalls+1:0;
                lastFoot=v.pos;
            }
            System.out.printf("TACTIC %d %s %s hp=%d shield=%d adjacent=%d risk=%d seen=%d new=%d plan=%s final=%s retreat=%d wait=%d enemies=%s%n",
                    n,policy,tactic,v.hp,v.shield,nearby,risk,seenTerrain.size(),seenTerrain.size()-before,plan,selected,withdrawal,calmWaits,v.monsters);
            return selected;
        }

        private int escapeStep(PublicDungeon v) {
            int best=-1, high=Integer.MIN_VALUE;
            for(int p:around(v,v.pos)) {
                if(!safeTile(v,p)||!v.visible(p)) continue;
                int exits=0;
                for(int after:around(v,p)) if(after!=v.pos && safeTile(v,after) && contacts(v,after)==0) exits++;
                int nearest=6;
                for(int foe:v.monsters.keySet()) if(enemy(v,foe)) nearest=Math.min(nearest,distance(p,foe,v.width));
                int score=nearest*18-contacts(v,p)*80+Math.min(exits,3)*6;
                if(v.ally>=0) score-=distance(v.ally,p,v.width)*7;
                if(p==lastFoot && stalls>=2)score-=45;
                if(score>high){high=score;best=p;}
            }
            return best;
        }

        // Paths stop at remembered terrain. Unknown cells only contribute to the
        // score of a reachable frontier, never to a path through fog.
        // When the escort loses sight of a cloaked companion, it may still see
        // the ranged attacker. Route to an observed passage before spending turns
        // casting. The scout and escort plan independently on their own charts.
        private boolean crossing;
        private int rushSteps, unchangedMap, escortSteps;
        // At an exposed junction, keep the last visible escort in reach.
        // A change of direction must follow an observed threat or stale frontier.
        private int sidestepBudget;
        private String sideDirection;
        private boolean returnedToEntrance, leftEntrance;
        private int surveyDepth=-1;


        private Input frontier(PublicDungeon v, Input fallback) {
            if(!fallback.action.matches("WAIT|MOVE|SEARCH") || knownExit>=0 && !charting) return fallback;
            int pace=Integer.getInteger("trial.formationLag",2);
            boolean leader=v.heroClass.equals(System.getProperty("trial.march"));
            // If the scout keeps retracing the same corridor, try another first step
            // for a short window. A new observation immediately ends the detour.
            boolean detour=Boolean.getBoolean("trial.unstick") && !charting
                    && unchangedMap>=6 && unchangedMap%12>=6 && visits.getOrDefault(v.pos,0)>2;
            if(!detour && !charting && v.ally>=0 && leader && distance(v.pos,v.ally,v.width)>pace && calmWaits<2)
                return pick("formation",new Input("WAIT",0,0));
            int target=v.ally>=0?v.ally:missingTurns<6?lastAlly:-1;
            boolean pressed=Boolean.getBoolean("trial.expedite")
                    && (v.buffs.contains(BuffIndicator.STARVATION) || unchangedMap>=5);
            boolean tight=Boolean.getBoolean("trial.closePair") && !charting;
            if(tight && (!pressed || !leader) && target>=0 && distance(v.pos,target,v.width)>pace+1 && escortSteps<4) {
                int step=tetherStep(v,target,lastFoot,false,false);
                if(step>=0 && !failedActions.contains(v.pos+"/MOVE/"+step+"/0")) {
                    escortSteps++;
                    return pick("rejoin",new Input("MOVE",step,0));
                }
            } else if(v.ally>=0 && distance(v.pos,v.ally,v.width)<=pace) escortSteps=0;
            int size=v.width*v.height;
            int[] first=new int[size],cost=new int[size];
            Arrays.fill(cost,Integer.MAX_VALUE);
            ArrayDeque<Integer> queue=new ArrayDeque<>();
            queue.add(v.pos);
            cost[v.pos]=0;
            int best=-1, high=Integer.MIN_VALUE;
            String direction=System.getProperty("trial.prisonSurvey","north");
            if (Boolean.getBoolean("trial.changeWing")) {
                if(surveyDepth!=v.depth) { surveyDepth=v.depth; returnedToEntrance=false; leftEntrance=false; }
                // Only pivot once the return path to the entrance is actually observed.
                boolean inView=false;
                for(int cell=0;cell<size;cell++) if(v.terrain(cell)==Terrain.ENTRANCE && v.visible(cell)) {
                    inView=true;
                    break;
                }
                if(!inView) leftEntrance=true;
                else if(leftEntrance) returnedToEntrance=true;
                if(returnedToEntrance) direction=System.getProperty("trial.nextWing","north");
            }
            if(crossingLeft>0) direction=System.getProperty("trial.turn",direction);
            if(!charting && Boolean.getBoolean("trial.fork") && sidestepBudget<=0 && unchangedMap>=5) {
                // Use the perpendicular axis through bounded periods of poor exploration.
                boolean across=direction.matches("north|south");
                boolean reverse=Boolean.getBoolean("trial.reverseFork");
                sideDirection=across?(reverse?"west":"east"):(reverse?"north":"south");
                sidestepBudget=12;
            }
            if(!charting && sidestepBudget>0) {
                direction=sideDirection;
                sidestepBudget--;
            }
            if(charting && dangerWindow>0) direction=System.getProperty("trial.divert",direction);
            int dx=direction.equals("east")?1:direction.equals("west")?-1:0;
            int dy=direction.equals("north")?-1:direction.equals("south")?1:0;
            // A bounded turn away from a crowd must not reset the party's
            // exploration direction indefinitely. A follower uses only the
            // last direct contact and its own recently discovered terrain.
            boolean column=Boolean.getBoolean("trial.column") && crossing && !leader && target>=0;
            int sideBias=Integer.getInteger("trial.sideBias",0);
            while(!queue.isEmpty()) {
                int p=queue.remove();
                int unknown=0;
                for(int a:around(v,p)) {
                    if(a<0 || a>=size || !adjacent(p,a,v.width)) continue;
                    if(v.terrain(a)<0){unknown++;continue;}
                    if(!safeTile(v,a) || p==v.pos && !v.visible(a)) continue;
                    int weight=cost[p]+3+Math.min(5,visits.getOrDefault(a,0))+dangerMemory.getOrDefault(a,0)*6;
                    if(tight && p==v.pos && target>=0) weight+=9*Math.max(0,distance(a,target,v.width)-pace);
                    if(detour && p==v.pos) weight+=Math.min(12,visits.getOrDefault(a,0))*16;
                    if(detour && !leader && v.ally>=0 && distance(a,v.ally,v.width)>5) continue;
                    if(crossing) weight+=contacts(v,a)*Integer.getInteger("trial.exposure",4);
                    if(column && p==v.pos) weight+=25*Math.max(0,distance(a,target,v.width)-1);
                    if(weight>=cost[a]) continue;
                    cost[a]=weight;
                    first[a]=p==v.pos?a:first[p];
                    queue.add(a);
                }
                if(p==v.pos)continue;
                int merit=unknown*7-cost[p]-visits.getOrDefault(p,0)*22
                        +Integer.getInteger("trial.bias",5)*(dx*(p%v.width)+dy*(p/v.width))
                        +sideBias*(dx*(p/v.width)-dy*(p%v.width));
                if(Boolean.getBoolean("trial.sweepEdges") && !charting && (leader || target<0)) {
                    // Reward frontiers reached through new cells. Penalize
                    // a return through a repeatedly explored first step.
                    merit+=4*unknown-Math.min(8,visits.getOrDefault(first[p],0))*6;
                    if(unchangedMap>=6 && first[p]==lastFoot) merit-=32;
                }
                if(column && distance(v.pos,target,v.width)>1) {
                    merit=180-45*distance(p,target,v.width)-cost[p];
                } else if(!detour && !charting && !leader && target>=0 && distance(v.pos,target,v.width)>1) {
                    merit=200-50*distance(p,target,v.width)-cost[p];
                } else if(unknown==0) {
                    if(!detour) continue;
                    merit-=80;
                }
                if (charting) {
                    merit-=contacts(v,p)*16;
                    for(int adj:around(v,p)) if(adj>=0 && adj<size && downstairs(v.terrain(adj))) merit=10000-cost[p];
                }
                if(pressed && !charting && (leader || target<0)) {
                    // Count only the observer’s unexplored edges and recent traversals.
                    merit+=10*unknown-2*cost[p]-Math.min(10,visits.getOrDefault(first[p],0))*8;
                    if(first[p]==lastFoot && unchangedMap>3) merit-=40;
                }
                if(stalls>1 && first[p]==lastFoot) merit-=160;
                if(merit>high){high=merit;best=first[p];}
            }
            if(!detour && !charting && !leader && v.ally>=0 && adjacent(v.pos,v.ally,v.width) && calmWaits<1)
                return pick("pace",new Input("WAIT",0,0));
            if(best<0) return fallback;
            return pick(detour?"detour":"frontier",new Input("MOVE",best,0));
        }

        // Use the observer's own exit tile. The separate RoomSync consent
        // handshake remains responsible for deciding when travel is available.
        private int exitHold;
        private Input approachObservedExit(PublicDungeon v) {
            for(int p=0;p<v.width*v.height;p++)
                if(v.visible(p) && downstairs(v.terrain(p))) knownExit=p;
            if(knownExit<0 || !downstairs(v.terrain(knownExit))) return null;
            if(adjacent(v.pos,knownExit,v.width)) {
                if(exitHold++>=Integer.getInteger("trial.gateHold",8)) return null;
                if(nearby>0 && v.heroClass.equals("ROGUE")) {
                    Input cloak=resource(v,"CLOAK",0);
                    if(cloak!=null) return cloak;
                }
                if(nearby==0) return new Input("WAIT",0,0);
                return null;
            }
            exitHold=0;
            int size=v.width*v.height;
            int[] first=new int[size],cost=new int[size];
            Arrays.fill(cost,Integer.MAX_VALUE);
            ArrayDeque<Integer> q=new ArrayDeque<>();
            q.add(v.pos);
            cost[v.pos]=0;
            int best=-1;
            while(!q.isEmpty()) {
                int p=q.remove();
                if(adjacent(p,knownExit,v.width) && (best<0 || cost[p]<cost[best])) best=p;
                for(int a:around(v,p)) {
                    if(!safeTile(v,a) || !adjacent(p,a,v.width)) continue;
                    if(p==v.pos && (!v.visible(a) || failedActions.contains(v.pos+"/"+new Input("MOVE",a,0)))) continue;
                    int weight=cost[p]+4+contacts(v,a)*Integer.getInteger("trial.gateRisk",3);
                    if(cost[a]<=weight) continue;
                    cost[a]=weight;
                    first[a]=p==v.pos?a:first[p];
                    q.add(a);
                }
            }
            return best<0?null:new Input("MOVE",first[best],0);
        }

        private boolean dReady(PublicDungeon v,int target) {
            return target>=0 && (distance(v.pos,target,v.width)>2 || v.hp<10);
        }

        private int braceWaits,plannedReleases;
        private Input holdCorner(PublicDungeon v,int target,int count,Input plan) {
            // Track exposure from direct observations. No remembered enemy is
            // treated as occupying a square once it leaves the seat's view.
            if(!Boolean.getBoolean("trial.corner") || target<0 || knownExit>=0) return null;
            int gap=distance(v.pos,target,v.width);
            boolean rogue=v.heroClass.equals("ROGUE");
            boolean close=v.ally>=0 && distance(v.pos,v.ally,v.width)<=2;
            int hp=v.hp+v.shield;
            boolean risky=hp<13 || count>1 && !close;
            if(!rogue && !behindCover(v,v.pos,target) && !partnerInLine(v,v.pos,target)) {
                Input light=resource(v,"GUIDING_LIGHT",target);
                if(light!=null && (risky || gap>=2 || v.monsters.get(target).contains("Skeleton"))) return light;
            }
            if(gap==1 && v.monsters.get(target).contains("Skeleton") && hp<=12 && plannedReleases<3) {
                int away=escapeStep(v);
                if(away>=0 && distance(away,target,v.width)>1 && contacts(v,away)==0 && away!=lastFoot) {
                    plannedReleases++;
                    return new Input("MOVE",away,0);
                }
            }
            if(gap==1 && hp>10 && !failedActions.contains(v.pos+"/ATTACK/"+target+"/0")) {
                braceWaits=0;
                return new Input("ATTACK",target,0);
            }
            // Draw a melee opponent toward the pair rather than entering an
            // occupied doorway. Never wait in the open against ranged attackers.
            if(close && gap>1 && gap<=3 && count==1 && braceWaits<2
                    && v.monsters.get(target).matches("Skeleton|Swarm|Thief|Bandit")
                    && safeTile(v,v.pos) && !new Meals(v).starving) {
                braceWaits++;
                return new Input("WAIT",0,0);
            }
            if(gap>1 && !close && !rogue && plan.action.equals("MOVE")
                    && contacts(v,plan.cell)>0 && plannedReleases<4) {
                int away=escapeStep(v);
                if(away>=0 && contacts(v,away)==0 && away!=lastFoot) {
                    plannedReleases++;
                    return new Input("MOVE",away,0);
                }
            }
            return null;
        }

        private Input respond(PublicDungeon v,Input plan) {
            if(v.source.rows.containsKey("scrollphase")) {
                for(var item:v.belongings) {
                    if(v.source.rows.containsKey("scrollgear"+item.id) && "identify".equals(v.source.rows.get("scrollkey")))
                        return pick("select",new Input("SCROLL_TARGET",0,item.id));
                }
                return pick("close-scroll",new Input("SCROLL_CANCEL",0,0));
            }
            if(plan.action.matches("DRINK|EAT|CONSENT|TRAVEL|REVIVE|BUY|UNLOCK|OPEN|INVEST_TALENT")) return plan;
            int target=-1,score=Integer.MIN_VALUE,total=0;
            boolean bone=false,swarm=false;
            for(int p:new TreeSet<>(v.monsters.keySet())) if(enemy(v,p)) {
                total++;
                int d=distance(v.pos,p,v.width);
                String kind=v.monsters.get(p);
                int rank=-100*d;
                if(kind.equals("Skeleton") && d<=1) {
                    bone=true;
                    if(use("C")) risk+=10;
                    if(use("D")) rank+=25;
                }
                if(kind.equals("Swarm")) {
                    swarm=true;
                    if(use("D")) rank-=5*roomToSplit(v,p,v.pos);
                }
                if(d==2) risk+=4;
                if(rank>score){ score=rank;target=p; }
                dangerMemory.put(p,8);
            }
            // Both clients may elect a short rest after a floor change. A
            // companion's health and inventory never enter this decision.
            if(Boolean.getBoolean("trial.rushExit")) {
                Input approach=approachObservedExit(v);
                if(approach!=null) return pick("observed-exit",approach);
            }
            Input corner=holdCorner(v,target,total,plan);
            if(corner!=null) return pick("corner",corner);
            if (!departed && muster<Integer.getInteger("trial.muster",0)) {
                if (v.ally<0 || target>=0 || new Meals(v).starving || v.source.rows.containsKey("trap"+v.pos)
                        || v.source.rows.containsKey("aim"+v.pos)) {
                    departed=true;
                } else {
                    muster++;
                    return pick("muster",new Input("WAIT",0,0));
                }
            }
            if (target<0 && !new Meals(v).starving && v.hp<v.maxHp && knownExit<0
                    && v.hp*5<v.maxHp*4 && breath<Integer.getInteger("trial.camp",0)
                    && !v.source.rows.containsKey("aim"+v.pos) && !v.source.rows.containsKey("trap"+v.pos)) {
                breath++;
                if(peaceful++<8) return pick("rest",new Input("WAIT",0,0));
                peaceful=0;
            }
            String emergency=System.getProperty("trial.lastPage","");
            if (v.heroClass.equals("CLERIC") && v.ally<0 && target>=0
                    && (emergency.equals("crowd") && total>1
                        || emergency.equals("wounded") && v.hp*2<=v.maxHp
                        || emergency.equals("contact") && nearby>0
                        || emergency.equals("notice"))) {
                for(var page:v.belongings)
                    if(page.kind.equals("READ_SCROLL") && v.actions(page).contains("READ_SCROLL")
                            && attemptedPages.add(page.id)) return pick("emergency",new Input("READ_SCROLL",0,page.id));
            }
            // Losing sight immediately after a scroll need not mean the corridor is safe.
            if(Boolean.getBoolean("trial.blindCover") && v.buffs.contains(BuffIndicator.BLINDNESS)) {
                Input cover=resource(v,"CLOAK",0);
                if(cover!=null) return pick("lost-sight",cover);
            }
            // In a crowd a nearby sentry can pull the scout off the intended route.
            // Spend a finite sprint on observed exits and visible open tiles.
            if (total>0 && v.ally<0 && rushSteps<Integer.getInteger("trial.breakAway",0)
                    && (total>=2 || v.hp*2<v.maxHp) && stalls<2) {
                boolean hidden=v.belongings.stream().anyMatch(it->v.source.rows.containsKey("cloaked"+it.id));
                if (v.heroClass.equals("ROGUE") && !hidden && !v.buffs.contains(BuffIndicator.BLINDNESS)) {
                    Input hide=resource(v,"CLOAK",0);
                    if(hide!=null) return pick("cover-break",hide);
                }
                if(!v.buffs.contains(BuffIndicator.BLINDNESS)) {
                    charting=crossing=true;
                    Input advance=frontier(v,new Input("WAIT",0,0));
                    charting=crossing=false;
                    if(advance.action.equals("MOVE") && v.visible(advance.cell)
                            && contacts(v,advance.cell)<=nearby && safeTile(v,advance.cell)) {
                        rushSteps++;
                        return pick("break-away",advance);
                    }
                }
            }
            if(Boolean.getBoolean("trial.fieldRead") && (total>1 || dReady(v,target))
                    && v.hp*100 <= v.maxHp*Integer.getInteger("trial.readBelow",100)) {
                // Public READ_SCROLL only. No use of item class, type mapping or server RNG.
                var pages=new ArrayList<PublicDungeon.Loot>();
                for(var page:v.belongings) if(page.kind.equals("READ_SCROLL") && v.actions(page).contains("READ_SCROLL"))
                    pages.add(page);
                if (!pages.isEmpty()) Collections.rotate(pages,-Integer.getInteger("trial.rotatePages",0));
                for(var page:pages) if(attemptedPages.add(page.id)) return pick("read",new Input("READ_SCROLL",0,page.id));
            }
            if(target<0) {
                withdrawal=0;
                if(Boolean.getBoolean("trial.frontier65")) return frontier(v,plan);
                if(use("B") && v.hp*3<v.maxHp*2 && !new Meals(v).hungry && calmWaits<4)
                    return pick("recover",new Input("WAIT",0,0));
                return plan;
            }
            int health=v.hp+v.shield;
            int d=distance(v.pos,target,v.width);
            boolean threatened=health<=risk+Integer.getInteger("trial.margin",6) || nearby>=2;
            if(Boolean.getBoolean("trial.lastBottle") && health*3<v.maxHp) {
                for (var i:v.belongings) {
                    if (!i.kind.equals("POTION") || !v.actions(i).contains("DRINK")) continue;
                    Input use=new Input("DRINK",0,i.id);
                    if (!failedActions.contains(v.pos+"/"+use)) return pick("bottle",use);
                }
            }
            if(Boolean.getBoolean("trial.evadeSight") && v.heroClass.equals("CLERIC")
                    && health>Integer.getInteger("trial.crossMin",8)
                    && rushSteps<24 && stalls<2 && (v.ally<0 || (v.monsters.containsValue("DM100") && (total>=2 || crossingQueue)))) {
                charting=crossing=true;
                Input run=frontier(v,plan);
                charting=crossing=false;
                if(run.action.equals("MOVE") && safeTile(v,run.cell)
                        && contacts(v,run.cell)<=Math.max(nearby,Integer.getInteger("trial.exposeMax",1))) {
                    rushSteps++;
                    return pick("leave-line",run);
                }
            }
            if(doorQueue && v.heroClass.equals("CLERIC") && v.ally<0 && d>1 && total>=1
                    && Boolean.getBoolean("trial.followThrough") && health>=risk+3) {
                charting=true;
                Input crossing=frontier(v,new Input("WAIT",0,0));
                charting=false;
                if(crossing.action.equals("MOVE") && contacts(v,crossing.cell)==0 && stalls<2)
                    return pick("cross",crossing);
            }
            if(use("E") && health<v.maxHp*2/3) {
                Input heal=resource(v,"DRINK",0);
                if(heal!=null) return pick("heal",heal);
            }
            if((slip || Boolean.getBoolean("trial.marchVisible")) && v.heroClass.equals("ROGUE") && ahead<Integer.getInteger("trial.scoutSteps",28)) {
                boolean hidden=v.belongings.stream().anyMatch(it->v.source.rows.containsKey("cloaked"+it.id));
                if(slip && !hidden && d<=3) {
                    Input hide=resource(v,"CLOAK",0);
                    if(hide!=null) return pick("pass-by",hide);
                }
                if(hidden || d>3 || Boolean.getBoolean("trial.marchVisible")) {
                    charting=true;
                    Input next=frontier(v,new Input("WAIT",0,0));
                    charting=false;
                    if(next.action.equals("MOVE") && stalls<=1) {
                        ahead++;
                        return pick("scout",next);
                    }
                }
            }
            if (Boolean.getBoolean("trial.coverArm")) {
                for (var item:v.belongings) {
                    if (item.kind.equals("TOME") && item.charges>0 && v.actions(item).contains("CAST")) {
                        // Ward and Weapon run for 50 ticks even as we move.
                        for(int icon:new int[]{BuffIndicator.HOLY_ARMOR,BuffIndicator.HOLY_WEAPON}) {
                            if(v.source.rows.entrySet().stream().anyMatch(e->e.getKey().matches("b[0-9]+")
                                    && e.getValue().startsWith(icon+","))) continue;
                            Input cast=new Input(icon==BuffIndicator.HOLY_ARMOR?"HOLY_WARD":"HOLY_WEAPON",v.pos,item.id);
                            if(!failedActions.contains(v.pos+"/"+cast)) return pick("protection",cast);
                        }
                    }
                }
                if (nearby==1 && total==1 && d==1 && health>=Integer.getInteger("trial.duelHp",15)) {
                    if(plan.action.equals("CLOAK") && !swarm) return pick("ambush",plan);
                    if(!bone || v.ally<0 || !adjacent(v.ally,target,v.width) || health>=20)
                        return pick("duel",new Input("ATTACK",target,0));
                }
            }
            boolean blast=use("C") && bone && (health<=12 || v.ally>=0 && adjacent(v.ally,target,v.width));
            boolean pull=use("D") && swarm && (total>1 || roomToSplit(v,target,v.pos)>1);
            if((use("B") && threatened || blast || pull) && withdrawal<Integer.getInteger("trial.backsteps",3)) {
                int step=escapeStep(v);
                if(step>=0 && (contacts(v,step)<nearby || d==2 && distance(step,target,v.width)>d)) {
                    withdrawal++;
                    return pick(blast?"blast":pull?"choke":"risk",new Input("MOVE",step,0));
                }
            }
            if(use("E") && (d>1 || threatened)) {
                for(String verb:new String[]{"GUIDING_LIGHT","THROW","ZAP","SHOOT"}) {
                    Input shot=resource(v,verb,target);
                    if(shot!=null) return pick("ranged",shot);
                }
                if(threatened) {
                    Input hide=resource(v,"CLOAK",0);
                    if(hide!=null) return pick("vanish",hide);
                }
            }
            if(use("D") && d==1 && plan.action.matches("MOVE|ATTACK|WAIT") && !blast)
                return pick("priority",new Input("ATTACK",target,0));
            if(use("B") && plan.action.equals("MOVE") && d<=3 && contacts(v,plan.cell)>nearby && calmWaits<2)
                return pick("let-approach",new Input("WAIT",0,0));
            return plan;
        }

        Input choose(PublicDungeon v) {
            visits.merge(v.pos, 1, Integer::sum);
            boolean avoidGolem=avoidUnarmedGolem && v.branch!=0 && v.belongings.stream().noneMatch(it -> it.slot.equals("WEAPON"));
            if (avoidGolem) {
                if (++golemAge>4 || golemCell>=0 && v.visible(golemCell) && !v.monsters.containsKey(golemCell)) golemCell=-1;
                for (int cell:new TreeSet<>(v.monsters.keySet())) {
                    if ("VaultGolem".equals(v.monsters.get(cell)) && (golemCell<0 || distance(v.pos,cell,v.width)<=distance(v.pos,golemCell,v.width))) {
                        golemCell=cell;
                        golemAge=0;
                    }
                }
            }
            if (v.ally>=0) {
                if (missingTurns>0) reunions++;
                missingTurns=0;
                lastAlly=v.ally;
                lastAllyAlive="ALIVE".equals(v.source.rows.get("allylife"));
                if (adjacent(v.pos,v.ally,v.width) && exposedTo(v,v.pos)==0 && exposedTo(v,v.ally)==0)
                    rendezvous=Math.min(v.pos,v.ally);
            } else missingTurns++;
            boolean returning = rendezvous>=0 && !regroup.equals("off") && (missingTurns>0
                    || regroup.equals("cover") && v.ally>=0 && distance(v.pos,v.ally,v.width)>3);
            int meetingCell = v.ally>=0 ? v.ally : rendezvous;
            boolean escort=regroup.equals("escort") || doorwayStrategy();
            if (escort && v.ally>=0)
                returning=escortFollower && distance(v.pos,v.ally,v.width)>2;
            // A player remembers their own last step onto a threshold, even if the ally disappears.
            boolean restUnderCover = team && regroup.equals("recoverexit");
            boolean avoidFire = team && (regroup.equals("coverexit") || useSideCover() || restUnderCover);
            if (avoidFire) rememberShooters(v);
            boolean crossing = team && (regroup.equals("crossonce") || avoidFire);
            if (crossing) {
                if (holdDirection > 0) holdDirection--;
                if (previousPos >= 0 && v.pos != previousPos && visibleDoor(v, v.pos)) {
                    lastDoorSide = previousPos;
                    doorEntry = v.pos;
                    holdDirection = 5;
                }
                previousPos = v.pos;
                if (escortFollower && lastAlly >= 0 && (v.ally >= 0 || missingTurns <= 6)) {
                    meetingCell = lastAlly;
                    returning = v.ally < 0 || distance(v.pos, lastAlly, v.width) > 1;
                }
            }
            if (!reviveDenied && v.ally>=0 && adjacent(v.pos,v.ally,v.width) && "DOWNED".equals(v.source.rows.get("allylife"))) {
                return new Input("REVIVE",v.ally,0);
            }
            // Remember a threatened exit only after this seat has already crossed another observed door.
            if (team && escortFollower && (regroup.equals("handoff") || regroup.equals("safeexit"))) {
                if (visibleDoor(v,v.pos)) walkedDoor=v.pos;
                if (v.hp*3<v.maxHp && !Guide.calm(v) && walkedDoor>=0 && v.ally!=walkedDoor
                        && visibleDoor(v,v.ally) && adjacent(v.pos,v.ally,v.width)) {
                    crossingDoor=v.ally;
                    crossingTurns=4;
                }
                if (crossingTurns>0) {
                    crossingTurns--;
                    if (v.pos!=crossingDoor && v.ally!=crossingDoor && visibleDoor(v,crossingDoor)
                            && adjacent(v.pos,crossingDoor,v.width) && !blocked.contains(crossingDoor)
                            && !v.monsters.containsKey(crossingDoor) && !v.source.rows.containsKey("aim"+crossingDoor)
                            && !v.source.rows.containsKey("trap"+crossingDoor))
                        return new Input("MOVE",crossingDoor,0);
                    if (v.pos==crossingDoor && v.ally>=0 && !visibleDoor(v,v.ally)) {
                        returning=true;
                        meetingCell=v.ally;
                    }
                }
            }
            boolean trail=team && regroup.equals("trail");
            if (trail && previousPos!=v.pos) {
                if (visibleDoor(v,previousPos) && !visibleDoor(v,v.pos)) {
                    recentlyExited=previousPos;
                    regroupSteps=2;
                }
                previousPos=v.pos;
            }
            if (trail && !escortFollower && regroupSteps>0 && recentlyExited>=0 && v.ally>=0
                    && distance(v.pos,v.ally,v.width)>1 && Guide.calm(v) && exposedTo(v,v.pos)==0) {
                regroupSteps--;
                return new Input("WAIT",0,0);
            }
            if (trail && escortFollower && v.ally<0 && lastAlly>=0 && missingTurns<=6) {
                returning=true;
                meetingCell=lastAlly;
            }
            boolean protectExit = (regroup.equals("exitcover") || regroup.equals("safeexit") || crossing || trail) && escortFollower && v.hp*3<v.maxHp;
            if ((regroup.equals("followdoor") || protectExit) && escortFollower && team) {
                // Follow a door actually seen under the ally. Give the ally a chance to clear it.
                if (visibleDoor(v,v.ally) && v.hp*3<v.maxHp) allyDoor=v.ally;
                if (allyDoor==v.pos || allyDoor>=0 && (visits.getOrDefault(allyDoor,0)>2
                        || v.monsters.containsKey(allyDoor) || v.source.rows.containsKey("aim"+allyDoor))) allyDoor=-1;
                if (visibleDoor(v,allyDoor) && adjacent(v.pos,allyDoor,v.width)
                        && !blocked.contains(allyDoor) && !v.source.rows.containsKey("trap"+allyDoor)
                        && exposedTo(v,allyDoor)<=exposedTo(v,v.pos)) {
                    if (allyDoor!=v.ally) return new Input("MOVE",allyDoor,0);
                    if (dangerDistance(v,v.pos)>1) return new Input("WAIT",0,0);
                }
            }
            for (int c : new TreeSet<>(v.floor.keySet())) {
                if (v.chest(c) && c!=v.pos && adjacent(v.pos,c,v.width) && !rejectedChests.contains(c)) return new Input("OPEN",c,0);
            }
            boolean quietShop = Boolean.getBoolean("trial.restAtShop") && v.depth == 6
                    && v.monsters.containsValue("Shopkeeper") && calm(v)
                    && recentShooters.isEmpty() && !v.source.rows.containsKey("trap"+v.pos)
                    && !v.source.rows.containsKey("aim"+v.pos);
            Meals meals = new Meals(v);
            boolean hungry = meals.hungryForRest();
            for (PublicDungeon.Loot i : v.belongings) {
                if (meals.eat(i.kind, Guide.calm(v) || quietShop) && v.actions(i).contains("EAT"))
                    return new Input("EAT",0,i.id);
                if (v.hp * 3 < v.maxHp && !Guide.calm(v) && !rejectedItems.contains(i.id) && v.actions(i).contains("VAULT_RECALL")) return new Input("VAULT_RECALL",0,i.id);
                if (v.hp * 2 < v.maxHp && v.actions(i).contains("DRINK") && (!Boolean.getBoolean("trial.defensivePair") || i.kind.equals("HEALING"))) return new Input("DRINK", 0, i.id);
                if (!rejectedItems.contains(i.id) && v.actions(i).contains("EQUIP")
                        && (i.kind.equals("MELEE") || i.kind.equals("ARMOR"))
                        && v.belongings.stream().noneMatch(e -> e.slot.equals(i.kind.equals("MELEE")?"WEAPON":"ARMOR"))) return new Input("EQUIP",0,i.id);
            }
            if (Boolean.getBoolean("trial.defensivePair") && Guide.calm(v)) {
                for (PublicDungeon.Loot stone : v.belongings) {
                    if (!v.actions(stone).contains("GUESS_ITEM") || rejectedItems.contains(stone.id)) continue;
                    for (PublicDungeon.Loot bottle : v.belongings) {
                        String selection=v.source.rows.get("guessgear"+bottle.id);
                        if (selection==null || !selection.endsWith(",potion") || healingGuesses.contains(bottle.id)) continue;
                        for (int i=0; v.source.rows.containsKey("guesspotion"+i); i++) {
                            if ("items.potions.potionofhealing".equals(v.source.rows.get("guesspotion"+i))) {
                                healingGuesses.add(bottle.id);
                                int slot=Integer.parseInt(selection.substring(0,selection.indexOf(',')));
                                return new Input("GUESS_ITEM", slot*com.shatteredpixel.shatteredpixeldungeon.CoopRuneStones.OPTIONS_PER_ITEM+i, stone.id);
                            }
                        }
                    }
                }
            }
            if (avoidGolem && Boolean.getBoolean("vault.guide.seekVisibleWeapon")) {
                if (Boolean.getBoolean("vault.guide.seekHealing") && v.hp<v.maxHp) {
                    Input healing=seekVisibleSupply(v,"HEALING");
                    if (healing!=null) return healing;
                }
                Input pickup=seekVisibleSupply(v,"MELEE");
                if (pickup!=null) return pickup;
            }
            int retreatFrom = golemAge == 0 ? golemCell : -1;
            if (avoidGolem && Boolean.getBoolean("vault.guide.avoidUnarmedSkeleton")) {
                for (int cell : new TreeSet<>(v.monsters.keySet())) {
                    if ("VaultSkeleton".equals(v.monsters.get(cell)) && v.visible(cell)
                            && (retreatFrom < 0 || distance(v.pos,cell,v.width) < distance(v.pos,retreatFrom,v.width))) {
                        retreatFrom = cell;
                    }
                }
            }
            if (golemRetreat && avoidGolem && retreatFrom >= 0
                    && distance(v.pos, retreatFrom, v.width) <= 3) {
                int best = -1, bestScore = Integer.MIN_VALUE;
                int currentGap = distance(v.pos, retreatFrom, v.width);
                boolean paired = Boolean.getBoolean("vault.guide.pairedRetreat") && v.ally >= 0 && v.visible(v.ally);
                for (int dy=-1; dy<=1; dy++) for (int dx=-1; dx<=1; dx++) {
                    int x=v.pos%v.width+dx, y=v.pos/v.width+dy;
                    if (x<0 || x>=v.width || y<0 || y>=v.height) continue;
                    int c=y*v.width+x, tile=v.terrain(c);
                    if (tile<0 || !v.visible(c) || (Terrain.flags[tile]&Terrain.PASSABLE)==0
                            || c==v.ally || blocked.contains(c) || v.monsters.containsKey(c)
                            || v.source.rows.containsKey("trap"+c) || v.source.rows.containsKey("aim"+c)) continue;
                    int gap=distance(c,retreatFrom,v.width);
                    int separation = v.ally < 0 ? 0 : distance(v.ally,c,v.width);
                    boolean sidewaysCover = paired && gap==currentGap && separation<distance(v.pos,v.ally,v.width)
                            && gap>1 && !behindCover(v,c,v.ally);
                    if (gap<=currentGap && !sidewaysCover || exposedTo(v,c)>exposedTo(v,v.pos)) continue;
                    int score=20*gap-30*exposedTo(v,c)-visits.getOrDefault(c,0)
                            - (paired ? 15 : 3)*separation;
                    if (Boolean.getBoolean("vault.guide.unvisitedCover") && paired)
                        score -= 8 * visits.getOrDefault(c,0);
                    if (score>bestScore) { best=c; bestScore=score; }
                }
                if (best>=0) return new Input("MOVE",best,0);
            }
            boolean exposedParty = team && (regroup.equals("shelterexit") || doorCover()) && !recentShooters.isEmpty()
                    && (v.hp * 3 < 2 * v.maxHp || v.ally >= 0 && v.hp < v.maxHp);
            if (escortCover() && escortFollower && v.ally>=0 && v.hp*2>=v.maxHp) {
                for (int shooter : new TreeSet<>(recentShooters.keySet())) {
                    if (!v.visible(shooter) || !v.monsters.containsKey(shooter) || behindCover(v,v.pos,shooter)
                            || behindCover(v,v.ally,shooter)) continue;
                    for (PublicDungeon.Loot item:v.belongings) {
                        if (v.actions(item).contains("THROW") && item.kind.equals("DART")
                                && !rejectedItems.contains(item.id) && !blockedShots.contains(shotKey(item.id,v.pos,shooter))
                                && (!Boolean.getBoolean("trial.clearThrows") || publicShot(v,v.pos,shooter,false,v.ally)))
                            return new Input("THROW",shooter,item.id);
                    }
                }
            }
            if (exposedParty && exposedTo(v,v.pos)>0) {
                int cover = retreat(v);
                if (cover >= 0) return new Input("MOVE",cover,0);
            }
            // A visible neutral shopkeeper does not prevent a fed hero from regenerating.
            // End the pause as soon as a hostile or a danger marker enters this seat's view.
            if (quietShop && v.hp*5 < v.maxHp*4 && !hungry
                    && recoveryWaits < 48 && supplyPricePriority(v, v.pos) == 0) {
                recoveryWaits++;
                return new Input("WAIT", v.pos, 0);
            }
            if (Boolean.getBoolean("trial.restTogether")) {
                boolean onGuard = v.ally>=0 && lastAllyAlive && distance(v.pos,v.ally,v.width)<=4
                        && !hungry && Guide.calm(v) && !v.source.rows.containsKey("trap"+v.pos);
                if (onGuard && v.hp*5<v.maxHp*4 && recoveryWaits<32) {
                    recoveryWaits++;
                    return new Input("WAIT",0,0);
                }
                if (!onGuard || v.hp*5>=v.maxHp*4) recoveryWaits=0;
            }
            if (restUnderCover) {
                if (!Guide.calm(v)) recoveryWaits = 0;
                if (!hungry && Guide.calm(v) && recentShooters.isEmpty() && v.ally >= 0
                        && distance(v.pos,v.ally,v.width) <= 2 && v.hp * 4 < v.maxHp * 3
                        && !visibleDoor(v,v.pos) && !v.source.rows.containsKey("aim"+v.pos) && recoveryWaits < 32) {
                    recoveryWaits++;
                    return new Input("WAIT",0,0);
                }
            }
            boolean hasWornKey=v.depth==5 && v.branch==0 && v.source.rows.containsKey("wornkeys");
            if (hasWornKey) {
                for (int cell=0;cell<v.width*v.height;cell++) {
                    if (v.visible(cell) && adjacent(cell,v.pos,v.width) && v.terrain(cell)==Terrain.LOCKED_EXIT)
                        return new Input("UNLOCK",cell,0);
                }
            }
            if (supplyPricePriority(v,v.pos)>0 && dangerDistance(v,v.pos)>2) {
                long handle=Long.parseLong(v.source.rows.get("quote"+v.pos).split(",")[0]);
                return new Input("BUY",v.pos,handle);
            }
            PublicDungeon.Loot feet = v.floor.get(v.pos);
            if (crossing && !Guide.calm(v) && (v.hp*2 < v.maxHp || returning)) feet = null;
            if (feet!=null && !(feet.sprite==com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet.DEWDROP && v.hp==v.maxHp) && !rejectedItems.contains(feet.id) && !v.chest(v.pos)) return new Input("PICK_UP",v.pos,feet.id);
            for (Map.Entry<Integer,String> monster : new TreeMap<>(v.monsters).entrySet()) {
                int cell=monster.getKey();
                if (!adjacent(v.pos,cell,v.width)) continue;
                String offer=v.source.rows.get("vaultnpc"+cell);
                if ("take".equals(offer) || "open".equals(offer)) return new Input("VAULT_INTERACT",cell,0);
            }
            // An injured leader can hold a covered cell while the visible follower catches up.
            // Walking from cover into a remembered shooter's line merely to gain a step is unsafe.
            if (regroup.equals("holdcover") && !escortFollower && v.hp*2 < v.maxHp
                    && !recentShooters.isEmpty() && rememberedExposure(v,v.pos)==0
                    && !v.source.rows.containsKey("aim"+v.pos) && dangerDistance(v,v.pos)>1
                    && v.ally>=0 && distance(v.pos,v.ally,v.width)>1 && coveredWaits<3) {
                coveredWaits++;
                return new Input("WAIT",v.pos,0);
            }
            coveredWaits=0;
            int retreatCell=retreat(v);
            if (retreatCell>=0) return new Input("MOVE",retreatCell,0);
            for (Map.Entry<Integer,String> monster : new TreeMap<>(v.monsters).entrySet()) {
                String kind=monster.getValue();
                if (!enemy(v,monster.getKey())) continue;
                int cell=monster.getKey();
                if (adjacent(v.pos,cell,v.width) && !v.source.rows.containsKey("aim"+v.pos) && !(avoidGolem && cell==golemCell)) return new Input("ATTACK",cell,0);
                for (PublicDungeon.Loot item : v.belongings) {
                    for (String verb : Arrays.asList("ZAP","SHOOT","THROW")) {
                        if (campaignGuide && verb.equals("THROW") && (v.actions(item).contains("EAT") || v.actions(item).contains("DRINK"))) continue;
                        if (v.actions(item).contains(verb) && !rejectedItems.contains(item.id) && !blockedShots.contains(shotKey(item.id,v.pos,cell))
                                && (!verb.equals("THROW") || !Boolean.getBoolean("trial.clearThrows")
                                || publicShot(v,v.pos,cell,false,v.ally))) return new Input(verb,cell,item.id);
                    }
                }
            }
            if (escort && escortFollower && v.ally>=0 && !returning && Guide.calm(v) && v.floor.isEmpty())
                return new Input("WAIT",0,0);
            if (returning && v.pos==meetingCell && Guide.calm(v)) return new Input("WAIT",0,0);
            boolean adjacentExit=Boolean.getBoolean("trial.adjacentExit") && campaignGuide && v.branch==0;
            if (adjacentExit) {
                for (int cell=0;cell<v.width*v.height;cell++) {
                    if (v.visible(cell) && downstairs(v.terrain(cell))) {
                        knownExit=cell;
                        break;
                    }
                }
            }
            boolean seekStairs=rendezvousAtStairs && campaignGuide && v.branch==0
                    && (calm(v));
            boolean stayAtExit = meetOnStair && (!hungry || Boolean.getBoolean("trial.holdKnownExit"));
            if (seekStairs && stayAtExit && knownExit>=0 && v.visible(knownExit)
                    && distance(v.pos,knownExit,v.width)<=1) {
                return new Input("WAIT",v.pos,0);
            }
            if (seekStairs && v.ally>=0 && knownExit>=0 && distance(v.ally,knownExit,v.width)<=2) {
                scoutingTurns=0;
                waitingAtExit=0;
            }
            if (seekStairs && scoutingTurns==0 && knownExit>=0 && distance(v.pos,knownExit,v.width)<=1) {
                // Both players must see the stair. A healthy seat can wait there for its partner.
                int waitLimit=waitAtVisibleExit && v.visible(knownExit) && !hungry && v.hp*3>=v.maxHp*2 ? 32 : 4;
                if (++waitingAtExit<=waitLimit) return new Input("WAIT",v.pos,0);
                // Retrace a public sighting or explore a frontier, then return to our own known stair.
                scoutingTurns=12;
                waitingAtExit=0;
            }
            boolean lookingForPartner=seekStairs && scoutingTurns>0;
            if (lookingForPartner) scoutingTurns--;
            if ((!seekStairs || knownExit<0) && investigateWalls(v)) return new Input("SEARCH",v.pos,0);
            boolean avoidBacktrack = crossing && holdDirection > 0 && !returning && exposedTo(v, v.pos) == 0;
            if (!seekStairs && campaignGuide && v.branch==0 && downstairs(v.terrain(v.pos)) && exitWaits<3) {
                exitWaits++;
                return new Input("WAIT",v.pos,0);
            }
            if (!downstairs(v.terrain(v.pos))) exitWaits=0;
            int n=v.width*v.height;
            int[] first=new int[n], dist=new int[n], queue=new int[n];
            Arrays.fill(first,-1); queue[0]=v.pos; first[v.pos]=v.pos;
            int best=-1, bestCell=-1, high=Integer.MIN_VALUE;
            reachableFrontier=0;
            for (int head=0,tail=1;head<tail;head++) {
                int at=queue[head++];
                for (int dy=-1;dy<=1;dy++) for (int dx=-1;dx<=1;dx++) {
                    int x=at%v.width+dx, y=at/v.width+dy;
                    if (x<0 || x>=v.width || y<0 || y>=v.height) continue;
                    int c=y*v.width+x;
                    if (first[c]>=0 || blocked.contains(c) || v.ally==c || v.monsters.containsKey(c)) continue;
                    int tile=v.terrain(c);
                    if (tile<0 || (Terrain.flags[tile]&Terrain.PASSABLE)==0 || v.source.rows.containsKey("aim"+c)
                            || v.source.rows.containsKey("trap"+c)) continue;
                    if (at==v.pos && !v.visible(c)) continue;
                    if (adjacentExit && (downstairs(tile) || tile==Terrain.ENTRANCE)) continue;
                    dist[c]=dist[at]+1; first[c]=at==v.pos?c:first[at]; queue[tail++]=c;
                    int value=-3*dist[c] - 20*visits.getOrDefault(c,0) - 10*visits.getOrDefault(first[c],0);
                    if (Boolean.getBoolean("trial.shopSupplies") && dangerDistance(v,v.pos)>2) value+=supplyPricePriority(v,c);
                    if (v.depth==5 && v.branch==0) {
                        PublicDungeon.Loot visibleItem=v.floor.get(c);
                        if (visibleItem!=null && visibleItem.sprite==com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet.WORN_KEY
                                && !rejectedItems.contains(visibleItem.id)) value+=2500;
                        if (hasWornKey) {
                            for (int yy=Math.max(y-1,0);yy<=Math.min(v.height-1,y+1);yy++)
                                for (int xx=Math.max(x-1,0);xx<=Math.min(v.width-1,x+1);xx++)
                                    if (v.terrain(yy*v.width+xx)==Terrain.LOCKED_EXIT) value+=2500;
                        }
                    }
                    boolean frontier=false;
                    if (!adjacentExit && downstairs(tile)) knownExit=c;
                    for (int neighbor : new int[]{c-1,c+1,c-v.width,c+v.width}) {
                        if (neighbor>=0 && neighbor<n && v.terrain(neighbor)<0) { value+=8; frontier=true; }
                    }
                    if (frontier) {
                        reachableFrontier++;
                        if (Boolean.getBoolean("trial.frontierGuide") && v.branch==0)
                            value += 80 / (1+visits.getOrDefault(c,0));
                    }
                    if (exposedParty && rememberedExposure(v,first[c])>0) value-=170;
                    if (exposedParty && v.ally>=0 && first[c]==v.ally) continue;
                    if (!lookingForPartner && v.branch==0 && downstairs(tile)) value+=campaignGuide ? 600 : 220;
                    if (campaignGuide && v.branch==0 && v.ally>=0 && downstairs(v.terrain(v.ally))
                            && adjacent(c,v.ally,v.width)) value+=600;
                    if (v.ally>=0) value-=2*Math.max(Math.abs(c%v.width-v.ally%v.width), Math.abs(c/v.width-v.ally/v.width));
                    if (team && lastAlly>=0) value-=8*Math.max(0,distance(c,lastAlly,v.width)-3);
                    PublicDungeon.Loot item=v.floor.get(c);
                    if (!protectExit && !exposedParty && item!=null && !rejectedItems.contains(item.id) && !(item.sprite==
                            com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet.DEWDROP && v.hp==v.maxHp)) {
                        value+=150;
                        if (team && v.visible(c) && (item.kind.equals("MELEE") || item.sprite==
                                com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet.DART)) value+=90;
                    }
                    for (Map.Entry<Integer,String> m:v.monsters.entrySet()) {
                        if (adjacent(c,m.getKey(),v.width) && ("VaultMirror".equals(m.getValue()) || "VaultTokenDoor".equals(m.getValue()))
                                && !adjacent(v.pos,m.getKey(),v.width)) value+=35;
                    }
                    // Retain an observed objective between adjacent moves even as the ally takes a turn.
                    if (doorwayStrategy() && v.ally>=0 && escortFollower && v.visible(c) &&
                            (tile==Terrain.DOOR || tile==Terrain.OPEN_DOOR) && adjacent(c,v.ally,v.width))
                        value+=30/(1+visits.getOrDefault(c,0));
                    if (escortCover() && coveredByAlly(v,first[c])) value+=50;
                    if (team && c==destination && !v.monsters.containsKey(c)) value+=20;
                    if (doorCover() && !returning && v.ally>=0
                            && (tile==Terrain.DOOR || tile==Terrain.OPEN_DOOR) && c!=doorEntry
                            && !visits.containsKey(c) && rememberedExposure(v,first[c])==0) {
                        // An already observed, untried exit takes precedence over loot.
                        // The companion still needs a free, known and safe approach.
                        if (distance(first[c],v.ally,v.width)<=3) value+=360;
                    }
                    if (returning) value=-100*distance(c,meetingCell,v.width)-dist[c]-20*exposedTo(v,c);
                    if (protectExit && lastAlly>=0 && (v.ally>=0 || missingTurns<=6))
                        value-=35*Math.max(0,distance(c,lastAlly,v.width)-1);
                    if (trail && !escortFollower && c==recentlyExited && v.pos!=recentlyExited && Guide.calm(v))
                        value-=75;
                    if (avoidBacktrack) {
                        int backward = v.pos == doorEntry ? lastDoorSide : doorEntry;
                        if (first[c] == backward) value -= 160;
                    }
                    if (avoidFire && !recentShooters.isEmpty() && v.hp*3 < v.maxHp*2) {
                        value -= 140*rememberedExposure(v,first[c]) + 100*rememberedExposure(v,c);
                    }
                    // Two equally good regroup paths sometimes differ only in the first step.
                    // Use the recently crossed doorway last if the other first step is just as safe.
                    boolean forwardTie = value == high && useSideCover() && escortFollower
                            && holdDirection > 0 && best == doorEntry && first[c] != doorEntry
                            && rememberedExposure(v,first[c]) <= rememberedExposure(v,best);
                    if (seekStairs) {
                        if (Boolean.getBoolean("trial.retracePartner") && v.ally < 0 && lastAlly >= 0
                                && (!Boolean.getBoolean("trial.safeRetrace") || v.hp*3>=v.maxHp*2
                                && dangerDistance(v,first[c])>2 && exposedTo(v,first[c])==0
                                && calm(v))
                                && missingTurns < 12 && v.pos != lastAlly && c == lastAlly && !v.visible(c))
                            value += 320 / (1 + visits.getOrDefault(first[c],0));
                        if (lookingForPartner) {
                            if (lastAlly>=0 && lastAlly!=v.pos && distance(lastAlly,knownExit,v.width)>2)
                                value+=Math.max(0,600-90*distance(c,lastAlly,v.width));
                            if (frontier) value+=180/(1+visits.getOrDefault(c,0));
                        } else if (knownExit>=0 && (c==knownExit || adjacent(c,knownExit,v.width)))
                            value+=1200-20*dist[c];
                        else if (knownExit<0 && v.ally>=0 && distance(v.pos,v.ally,v.width)>3
                                && distance(c,v.ally,v.width)<=2)
                            value+=200;
                    }
                    if (avoidGolem && golemCell>=0) {
                        value-=500*Math.max(0,3-distance(first[c],golemCell,v.width));
                        value-=100*Math.max(0,4-distance(c,golemCell,v.width));
                    }
                    // Once both have independently discovered the stair, visit counts should not
                    // drive a healthy player away from it just because they have crossed this hall before.
                    if (seekStairs && stayAtExit && knownExit>=0
                            && (c==knownExit || adjacent(c,knownExit,v.width))) {
                        value=10000-dist[c];
                    }
                    if (value>high || forwardTie) {best=first[c]; bestCell=c; high=value;}
                }
            }
            destination=bestCell;
            return best<0 ? new Input("WAIT",v.pos,0) : new Input("MOVE",best,0);
        }
    }

    private static PublicDungeon view(RoomSync room, DisplayReplica replica, int seat) throws java.io.IOException {
        replica.refresh(cmd -> {
            String[] f=cmd.split(" ");
            return f[0].equals("SYNC") ? room.sync(seat,Long.parseLong(f[1]),f[2])
                    : room.part(seat,Long.parseLong(f[1]),Integer.parseInt(f[2]));
        });
        return new PublicDungeon(replica.image());
    }

    private static String send(CoopSession game, RoomSync room, PublicDungeon v, int seat, long id, Input input) {
        String[] action={"","","","",Long.toString(game.player(seat)),Integer.toString(seat),
                v.source.rows.get("self").split(",")[0],Long.toString(id),Long.toString(v.source.version),
                v.source.rows.get("turn"),input.action,Integer.toString(input.cell),Long.toString(input.item)};
        String result=room.action(seat,action);
        return result.substring(result.lastIndexOf(' ')+1);
    }

    private static void run(int seed, int budget) throws Exception {
        String resume = System.getProperty("vault.guide.resume");
        CoopSession initial;
        if (resume == null) {
            initial = ImpVaultTest.openAtVaultEntrance(seed);
        } else {
            try (java.io.InputStream input = java.nio.file.Files.newInputStream(java.nio.file.Paths.get(resume))) {
                initial = CoopSession.restore(com.watabou.utils.Bundle.read(input));
            }
        }
        try (CoopSession game = initial) {
            if (resume != null && (Dungeon.seed != seed || Dungeon.branch != 1
                    || !(Dungeon.level instanceof com.shatteredpixel.shatteredpixeldungeon.levels.VaultLevel))) {
                throw new IllegalArgumentException("Checkpoint does not match the requested vault seed");
            }
            UUID session=UUID.randomUUID();
            RoomSync room=new RoomSync(session,game);
            DisplayReplica[] replica={new DisplayReplica(session,0),new DisplayReplica(session,1)};
            Guide[] guide={new Guide(),new Guide()};
            guide[1].escortFollower=true;
            long[] ids={0,0};
            int applied=0;
            for (int attempts=0;attempts<budget && !game.defeated() && !game.stopped();attempts++) {
                int seat=game.activeSeat();
                PublicDungeon v=view(room,replica[seat],seat);
                String savePath=System.getProperty("vault.guide.checkpoint");
                if (savePath!=null && v.hp>0 && v.ally>=0 && Guide.calm(v)) {
                    PublicDungeon partner=view(room,replica[1-seat],1-seat);
                    if (partner.hp>0 && Guide.calm(partner)) {
                        // Record an observer-only save; neither guide receives the partner image.
                        java.nio.file.Path file=java.nio.file.Paths.get(savePath);
                        try (java.io.OutputStream out=java.nio.file.Files.newOutputStream(file)) {
                            com.watabou.utils.Bundle.write(game.checkpoint(),out);
                        }
                        System.out.printf("SAFE_STATE\t%d\t%d\t%s\t%s%n",applied,seat,v.source.checksum,partner.source.checksum);
                    }
                }
                int escapeThreshold=Integer.getInteger("vault.guide.escapeAt",0);
                String score=v.source.rows.get("vaultscore");
                if (escapeThreshold>0 && score!=null && Integer.parseInt(score)>=escapeThreshold && Integer.parseInt(score)<500) {
                    int cell=Integer.parseInt(v.source.rows.get("stair").split(",")[0]);
                    int ally=1-seat;
                    PublicDungeon other=view(room,replica[ally],ally);
                    if (!score.equals(other.source.rows.get("vaultscore"))) throw new AssertionError("disagreeing offers");
                    String consent=send(game,room,other,ally,++ids[ally],new Input("CONSENT",cell,0));
                    String travel=send(game,room,view(room,replica[seat],seat),seat,++ids[seat],new Input("TRAVEL",cell,0));
                    if (!consent.equals("APPLIED") || !travel.equals("APPLIED")) throw new AssertionError(consent+"/"+travel);
                    PublicDungeon city=view(room,replica[seat],seat);
                    if (city.branch!=0 || city.depth!=v.depth || !com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Imp.Quest.isCompleted())
                        throw new AssertionError("escape did not complete");
                    System.out.printf("PUBLIC_ESCAPE\t%d\t%d\t%s\t%d\t%d\t%d\t%d%n",seed,applied,score,city.branch,city.depth,game.hero(0).HP,game.hero(1).HP);
                    return;
                }
                Input i=guide[seat].choose(v);
                if (v.pos == Integer.getInteger("vault.guide.auditCell", -1)) {
                    guide[seat].auditNeighbours(v, applied+1, seat);
                }
                if (applied==123 || applied==124) System.out.printf("SIGHT\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%s%n",
                        applied,seat,v.pos,v.ally,guide[seat].lastAlly,guide[seat].rendezvous,v.hp,v.source.checksum);

                String outcome=send(game,room,v,seat,++ids[seat],i);
                if (outcome.equals("REJECT_INVALID") && i.action.equals("PICK_UP")) {
                    // Diagnostics only, after the public decision. Never identify a potion, scroll or ring here.
                    com.shatteredpixel.shatteredpixeldungeon.items.Item item =
                            com.shatteredpixel.shatteredpixeldungeon.Dungeon.level.heaps.get(v.pos).peek();
                    String publicKind = item instanceof com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion
                            || item instanceof com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll
                            || item instanceof com.shatteredpixel.shatteredpixeldungeon.items.rings.Ring ? "unidentified" : item.getClass().getSimpleName();
                    System.out.printf("AUDIT_PICKUP\t%d\t%s%n",v.pos,publicKind);
                }
                if (i.action.equals("MOVE") && outcome.equals("APPLIED")) {
                    // Observer-only traversal evidence. The guide never receives room identities or layouts.
                    com.shatteredpixel.shatteredpixeldungeon.levels.VaultLevel level =
                            (com.shatteredpixel.shatteredpixeldungeon.levels.VaultLevel)com.shatteredpixel.shatteredpixeldungeon.Dungeon.level;
                    for (com.shatteredpixel.shatteredpixeldungeon.levels.rooms.Room ring:level.rooms()) {
                        if (!(ring instanceof com.shatteredpixel.shatteredpixeldungeon.levels.rooms.quest.vault.VaultRingRoom)) continue;
                        boolean wasInside=ring.inside(level.cellToPoint(v.pos));
                        boolean nowInside=ring.inside(level.cellToPoint(game.hero(seat).pos));
                        if (wasInside!=nowInside) System.out.printf("RING_CROSS\t%d\t%d\t%d,%d\t%s\t%d\t%d\t%d/%d%n",
                                applied+1,seat,ring.left,ring.top,nowInside?"ENTER":"EXIT",v.pos,game.hero(seat).pos,game.hero(0).HP,game.hero(1).HP);
                        for (com.watabou.utils.Point door:ring.connected.values()) {
                            int cell=level.pointToCell(door), pos=game.hero(seat).pos;
                            if (pos==cell || v.pos==cell) {
                                System.out.printf("RING_DOOR_MOVE\t%d\t%d\t%d,%d\t%d\t%d\t%d\t%d/%d%n",
                                        applied+1,seat,ring.left,ring.top,cell,v.pos,pos,game.hero(0).HP,game.hero(1).HP);
                            }
                        }
                    }
                }
                if (outcome.equals("APPLIED") || outcome.equals("PARTY_DEFEATED")) applied++;
                else if (i.action.equals("OPEN")) guide[seat].rejectedChests.add(i.cell);
                else if (i.action.equals("REVIVE")) guide[seat].reviveDenied=true;
                else if (guide[seat].team && (i.action.equals("THROW") || i.action.equals("ZAP") || i.action.equals("SHOOT")))
                    guide[seat].blockedShots.add(guide[seat].shotKey(i.item,v.pos,i.cell));
                else if (i.item!=0) guide[seat].rejectedItems.add(i.item);
                else if (i.action.equals("MOVE")) guide[seat].blocked.add(i.cell);
                else throw new AssertionError(outcome);
                ArrayList<String> bag=new ArrayList<>();
                for (PublicDungeon.Loot it:v.belongings) bag.add(it.slot+"/"+it.kind+"/"+it.sprite+"x"+it.quantity);
                Map<Integer,String> floor=new TreeMap<>();
                v.floor.forEach((c,it)->floor.put(c,it.kind+"/"+it.sprite));
                System.out.printf("INPUT\t%d\t%d\t%d\t%d\t%d\t%s\t%s\t%s\t%s\t%d\t%s%n",applied,seat,v.pos,v.hp,v.maxHp,bag,floor,new TreeMap<>(v.monsters),i.action,i.cell,outcome);
            }
            String finalCheckpoint = System.getProperty("vault.guide.endCheckpoint");
            if (finalCheckpoint != null) {
                // Engine-only research checkpoint. Never overwrite the input or another branch.
                try (java.io.OutputStream out = java.nio.file.Files.newOutputStream(
                        java.nio.file.Paths.get(finalCheckpoint), java.nio.file.StandardOpenOption.CREATE_NEW)) {
                    com.watabou.utils.Bundle.write(game.checkpoint(), out);
                }
            }
            System.out.printf("OBSERVED_REUNIONS\t%d\t%d%n",guide[0].reunions,guide[1].reunions);
            System.out.printf("PUBLIC_ROUTE\t%d\t%d\t%d\t%d\t%d\t%s\t%s%n",seed,applied,game.stairs.vaultScore(),
                    game.hero(0).HP,game.hero(1).HP,game.defeated(),game.stopReason());
        }
    }
    public static void main(String[] args) throws Exception {
        ImpVaultTest test=new ImpVaultTest();
        test.temporary.create();test.startBackend();
        try { run(Integer.parseInt(args[0]),Integer.parseInt(args[1])); }
        finally { test.stopBackend();test.temporary.delete(); }
    }
}
