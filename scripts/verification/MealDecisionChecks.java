package com.shatteredpixel.shatteredpixeldungeon.lan;

import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import java.util.*;
import static org.junit.Assert.*;

/** Synthetic public observations only. No authority state or saved characters are edited. */
public final class MealDecisionChecks {
    private static PublicDungeon view(int seat, int hp, int hunger, int count, boolean extra, boolean horn,
                                      boolean danger, boolean atExit) {
        Map<String,String> rows = new TreeMap<>();
        rows.put("status","IN_GAME");
        rows.put("active",""+seat);
        rows.put("width","9");
        rows.put("height","9");
        rows.put("floor","0,4");
        rows.put("self","1,40,"+hp+",20,"+(seat==0?"ROGUE":"CLERIC")+",3,0");
        if (!atExit) {
            rows.put("ally","2,39,"+(seat==0?"CLERIC":"ROGUE"));
            rows.put("allylife","ALIVE");
        }
        for (int i=1;i<8;i++) for (int j=1;j<8;j++) rows.put("t"+(i*9+j), ""+Terrain.EMPTY);
        if (atExit) rows.put("t41",""+Terrain.EXIT);
        if (danger) rows.put("m1","41,Rat,5,8");
        if (count>0) rows.put("i1","BAG,FOOD,"+ItemSpriteSheet.RATION+","+count+",0");
        if (extra) {
            rows.put("i2","BAG,FOOD,"+ItemSpriteSheet.OVERPRICED+",1,0");
            rows.put("i3","BAG,FOOD,"+ItemSpriteSheet.BERRY+",2,0");
        }
        if (horn) {
            rows.put("i4","ARTIFACT,HORN,1,1,0,3,10");
            rows.put("snack4","1");
        }
        if (hunger>=0) rows.put("b1",Integer.toString(hunger));
        return new PublicDungeon(new StateImage(new UUID(1,1),seat,5,rows));
    }

    public static void main(String[] args) {
        for (String flag : new String[]{"campaignGuide","restTogether","stairRendezvous","waitAtVisibleExit","adjacentExit"})
            System.setProperty("trial."+flag,"true");
        int hungry=BuffIndicator.HUNGER;
        for(int seat=0;seat<2;seat++) {
            for(String mode : new String[]{"now","legacy","split","units"}) {
                System.setProperty("trial.saveLastMeal",Boolean.toString(mode.equals("legacy")));
                System.setProperty("trial.meals",mode);
                for(int count : new int[]{1,2}) {
                    PublicDungeon v=view(seat,14,hungry,count,false,false,false,false);
                    var m=new VaultPublicRoute.Meals(v);
                    assertEquals(count,m.units);
                    assertTrue(m.hungry);
                    boolean holds=!mode.equals("now") && !(mode.equals("units") && count>1);
                    assertEquals(holds,m.defer("FOOD"));
                    assertEquals(!mode.equals("legacy"),m.hungryForRest());
                    var g=new VaultPublicRoute.Guide();
                    String action=g.choose(v).action;
                    assertEquals(!holds,action.equals("EAT"));
                    assertEquals(mode.equals("legacy") ? 1 : 0,g.recoveryWaits);
                    System.out.printf("PAIR seat=%d mode=%s units=%d action=%s rests=%d%n",seat,mode,count,action,g.recoveryWaits);
                }
                var exit=view(seat,17,hungry,1,false,false,false,true);
                var g=new VaultPublicRoute.Guide();
                for(int step=0;step<5;step++) {
                    String action=g.choose(exit).action;
                    if(mode.equals("now")) assertEquals("EAT",action);
                    else if(step<4 || mode.equals("legacy")) assertEquals("WAIT",action);
                }
                assertEquals(mode.equals("split") || mode.equals("units"),g.scoutingTurns>0);
                for(int hp:new int[]{9,10,11}) {
                    var boundary=new VaultPublicRoute.Meals(view(seat,hp,hungry,1,false,false,false,false));
                    assertEquals(hp>10 && !mode.equals("now"),boundary.defer("FOOD"));
                }
                var danger=view(seat,8,hungry,1,false,false,true,false);
                assertNotEquals("EAT",new VaultPublicRoute.Guide().choose(danger).action);
                var starving=view(seat,14,BuffIndicator.STARVATION,1,false,false,false,false);
                assertTrue(new VaultPublicRoute.Meals(starving).starving);
                assertEquals("EAT",new VaultPublicRoute.Guide().choose(starving).action);
                var fed=view(seat,14,-1,1,false,false,false,false);
                assertEquals("WAIT",new VaultPublicRoute.Guide().choose(fed).action);
            }
            // A nearby summon occupies its square but is not an attack target.
            for (String ally : new String[]{"Ward","EarthGuardian","Lotus","LightAlly","ShadowAlly","HawkAlly","AfterImage","NinjaLog"}) {
                var rows=new TreeMap<>(view(seat,20,-1,0,false,false,false,false).source.rows);
                rows.put("m1","41,"+ally+",5,8");
                rows.put("m2","31,Rat,5,8");
                var publicView=new PublicDungeon(new StateImage(new UUID(1,1),seat,6,rows));
                var choice=new VaultPublicRoute.Guide().choose(publicView);
                assertFalse(VaultPublicRoute.Guide.hostile(ally));
                assertEquals("ATTACK",choice.action);
                assertEquals(31,choice.cell);
                for (int friend:new int[]{31,41}) {
                    int enemy=72-friend;
                    for (boolean starving:new boolean[]{false,true}) {
                        var own=new TreeMap<>(view(seat,14,starving?BuffIndicator.STARVATION:-1,1,false,false,false,false).source.rows);
                        own.put("m1",friend+","+ally+",5,8");
                        var one=new PublicDungeon(new StateImage(new UUID(1,1),seat,6,own));
                        var guide=new VaultPublicRoute.Guide();
                        assertTrue(one.monsters.containsKey(friend));
                        assertTrue(VaultPublicRoute.Guide.calm(one));
                        assertTrue(guide.dangerDistance(one,one.pos)>1);
                        assertTrue(ExperienceProgress.visibleAttackTargets(one).isEmpty());
                        assertEquals(starving?"EAT":"WAIT",guide.choose(one).action);
                        own.put("m2",enemy+",Rat,5,8");
                        var both=new PublicDungeon(new StateImage(new UUID(1,1),seat,7,own));
                        assertEquals(List.of(enemy),ExperienceProgress.visibleAttackTargets(both));
                        assertEquals(1,guide.dangerDistance(both,both.pos));
                        var next=guide.choose(both);
                        if(!starving) assertEquals("ATTACK",next.action);
                        if(next.action.equals("ATTACK")) assertEquals(enemy,next.cell);
                        if(next.action.equals("MOVE")) assertNotEquals(friend,next.cell);
                    }
                }
                System.out.println("PASS paired targets "+ally+" seat="+seat);
            }
            var twins=new TreeMap<>(view(seat,20,-1,0,false,false,false,false).source.rows);
            twins.put("m1","31,NewbornFireElemental,5,8");
            twins.put("friendly31","1");
            twins.put("m2","41,NewbornFireElemental,5,8");
            assertEquals(List.of(41),ExperienceProgress.visibleAttackTargets(
                    new PublicDungeon(new StateImage(new UUID(1,1),seat,7,twins))));
            var mixed=new VaultPublicRoute.Meals(view(seat,14,hungry,0,true,false,false,false));
            assertEquals(3,mixed.units);
            assertEquals(2,mixed.food.size());
            assertFalse(mixed.defer("FOOD"));
            for(int food : new int[]{0,1}) {
                var v=view(seat,17,hungry,food,false,true,false,false);
                var m=new VaultPublicRoute.Meals(v);
                assertTrue(m.snack && m.hornMeal);
                assertEquals(3,m.horn);
                assertEquals(food,m.units);
                assertEquals(4,new VaultPublicRoute.Guide().choose(v).item);
            }
            System.out.println("PASS meal comparisons seat="+seat);
        }
    }
}
