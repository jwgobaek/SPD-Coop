package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.*;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroSubClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.Ankh;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTransmutation;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.*;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.HeavyBoomerang.CircleBack;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.Shuriken.ShurikenInstantTracker;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Bundle;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.SkeletonInsertTest.room;

public class UpperThrowTest extends HeadlessDungeon {
    static MissileWeapon arm(CoopSession g,int seat,MissileWeapon m,int count) {
        Hero h=g.hero(seat);
        h.STR=20;
        MultiAlchemyTest.pick(g,seat,m.quantity(count));
        Buff.prolong(h,Invisibility.class,5f);
        return m;
    }

    static StagedInput stage(CoopSession g,int seat,String feature) {
        var rat=CoopMageTest.encounter(g,seat);
        if (feature.contains("star")) arm(g,seat,new Shuriken(),2);
        else if (feature.contains("cube")) arm(g,seat,new ForceCube(),1);
        else arm(g,seat,new HeavyBoomerang(),1);
        return new StagedInput(g,"THROW",rat.pos);
    }

    static boolean published(CoopSession g,int seat,String feature) {
        Hero h=g.hero(seat);
        var rat=(Rat)Actor.findChar(h.pos+3);
        if (rat==null || rat.HP>=rat.HT) return false;
        if (feature.contains("star")) return h.buff(ShurikenInstantTracker.class)!=null
                && h.belongings.getItem(Shuriken.class).quantity()==1 && rat.buff(PinCushion.class)!=null;
        if (feature.contains("cube")) return Dungeon.level.heaps.get(rat.pos).peek() instanceof ForceCube;
        CircleBack flight=h.buff(CircleBack.class);
        return flight!=null && flight.matches(h) && flight.returnPos()==h.pos && flight.origin()==rat.pos
                && g.ownership.owner(flight.projectile())==g.player(seat)
                && h.belongings.getItem(HeavyBoomerang.class)==null;
    }

    static String signature(CoopSession g,int seat) {
        var h=g.hero(seat);
        var flight=h.buff(CircleBack.class);
        var star=h.buff(ShurikenInstantTracker.class);
        return g.turn()+"/"+h.id()+"/"+Actor.findChar(h.pos+3).HP+"/"+(star==null?0:star.id())+"/"
                +(flight==null?"-":flight.id()+"/"+flight.turnsLeft()+"/"+g.ownership.identity(flight.projectile()));
    }

    @Test public void firstShurikenIsInstantAndSecondMissSpendsNativeDelay() throws Exception {
        for(int seat=0;seat<2;seat++){
            Bundle save;
            int tracker;
            long id;
            try(var g=room()){
                var input=stage(g,seat,"star");
                var h=g.hero(seat);
                var star=h.belongings.getItem(Shuriken.class);
                id=g.ownership.identity(star);
                assertEquals(0f,star.castDelay(h,input.cell),0f);
                float time=Actor.now();
                assertTrue(step(g,THROW,input.cell,star));
                assertTrue(published(g,seat,"star"));
                assertEquals(time,Actor.now(),0f);
                tracker=h.buff(ShurikenInstantTracker.class).id();
                assertNull(g.hero(1-seat).buff(ShurikenInstantTracker.class));
                assertTrue(star.durabilityLeft()<100);
                save=g.checkpoint();
            }
            try(var g=CoopSession.restore(save)){
                SewerBeeTest.offer(g,seat);
                var h=g.hero(seat);
                var star=h.belongings.getItem(Shuriken.class);
                assertEquals(tracker,h.buff(ShurikenInstantTracker.class).id());
                int cell=h.pos+3;
                float delay=star.castDelay(h,cell);
                assertTrue(delay>0);
                float time=Actor.now(),wear=star.durabilityLeft();
                Buff.affect(Actor.findChar(cell),MonkEnergy.MonkAbility.Focus.FocusBuff.class);
                assertTrue(step(g,THROW,cell,star));
                assertEquals(delay,Actor.now()-time+h.cooldown(),0.001f);
                var missed=(Shuriken)Dungeon.level.heaps.get(cell).peek();
                assertEquals(id,g.ownership.identity(missed));
                assertEquals(wear,missed.durabilityLeft(),0f);
                assertFalse(g.ownership.allowed(missed,g.player(1-seat)));
                for(int n=0;n<46;n++) assertTrue(step(g,WAIT,0,null));
                assertNull(h.buff(ShurikenInstantTracker.class));
            }
        }
    }

    static void settle(CoopSession g, Hero h) {
        for(int i=0;i<14 && h.buff(CircleBack.class)!=null;i++) assertTrue(step(g,WAIT,0,null));
        assertNull(h.buff(CircleBack.class));
    }

    @Test public void returningIdentitySurvivesSaveCatchMissMovedAndFull() throws Exception {
        for(int seat=0;seat<2;seat++) for(int mode=0;mode<5;mode++){
            Bundle saved;
            long id;
            int left,actor,origin;
            float wear;
            try(var g=room()){
                var input=stage(g,seat,"return");
                var h=g.hero(seat);
                var item=h.belongings.getItem(HeavyBoomerang.class);
                id=g.ownership.identity(item);
                if (mode==1) Buff.affect(Actor.findChar(input.cell),MonkEnergy.MonkAbility.Focus.FocusBuff.class);
                assertTrue(step(g,THROW,input.cell,item));
                var flight=h.buff(CircleBack.class);
                assertSame(item,flight.projectile());
                assertNull(g.hero(1-seat).buff(CircleBack.class));
                wear=item.durabilityLeft();
                assertEquals(mode==1,wear==100);
                actor=flight.id(); left=flight.turnsLeft(); origin=h.pos;
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)){
                var h=g.hero(seat);
                var flight=h.buff(CircleBack.class);
                assertEquals(left,flight.turnsLeft());
                assertEquals(actor,flight.id());
                assertEquals(origin,flight.returnPos());
                assertEquals(wear,flight.projectile().durabilityLeft(),0f);
                assertEquals(id,g.ownership.identity(flight.projectile()));
                assertNull(h.belongings.getItem(HeavyBoomerang.class));
                if(mode==2) while(new Ankh().collect(h.belongings.backpack)) {}
                if(mode>=3){
                    SewerBeeTest.offer(g,seat);
                    assertTrue(step(g,MOVE,origin-1,null));
                    if(mode==4) {
                        var rat=Actor.findChar(origin+3);
                        rat.pos=origin;
                        Buff.prolong(h,Invisibility.class,10f);
                    }
                }
                settle(g,h);
                var returned=mode>=2?Dungeon.level.heaps.get(origin).peek():h.belongings.getItem(HeavyBoomerang.class);
                assertEquals(id,g.ownership.identity(returned));
                assertFalse(g.ownership.allowed(returned,g.player(1-seat)));
                if(mode==4) assertTrue(((HeavyBoomerang)returned).durabilityLeft()<wear);
                g.checkpoint();
            }
        }
    }

    @Test public void suspendedFlightDoesNotCountAnotherFloor() throws Exception {
        for(int seat=0;seat<2;seat++){
            Bundle saved;
            int left,actor;
            try(var g=room()) {
                var input=stage(g,seat,"return");
                Hero h=g.hero(seat);
                assertTrue(step(g,THROW,input.cell,h.belongings.getItem(HeavyBoomerang.class)));
                actor=h.buff(CircleBack.class).id();
                SewerBeeTest.cross(g,Dungeon.level.exit());
                left=h.buff(CircleBack.class).turnsLeft();
                for(int i=0;i<14;i++) assertTrue(step(g,WAIT,0,null));
                assertEquals(left,h.buff(CircleBack.class).turnsLeft());
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)){
                Hero h=g.hero(seat);
                assertEquals(left,h.buff(CircleBack.class).turnsLeft());
                assertEquals(actor,h.buff(CircleBack.class).id());
                int home=h.buff(CircleBack.class).returnPos();
                long id=g.ownership.identity(h.buff(CircleBack.class).projectile());
                SewerBeeTest.cross(g,Dungeon.level.entrance());
                settle(g,h);
                assertEquals(id,g.ownership.identity(Dungeon.level.heaps.get(home).peek()));
            }
        }
    }

    @Test public void aFlightRequiresTheOriginalItemPathAndAnActualReturnFloor() {
        for (int seat=0;seat<2;seat++) for (String field:new String[]{"id","return_depth","return_pos"}) {
            Bundle state;
            try (var g=room()) {
                var action=stage(g,seat,"return");
                assertTrue(step(g,THROW,action.cell,g.hero(seat).belongings.getItem(HeavyBoomerang.class)));
                SewerBeeTest.cross(g,Dungeon.level.exit());
                state=g.checkpoint();
            }
            var hero=seat==0 ? state.getBundle("world").getBundle("hero") : state.getBundle("guest");
            int changed=0;
            for (var buff:hero.getBundleArray("buffs")) if (buff.contains("coop_left")) {
                buff.put(field,field.equals("id") ? hero.getInt("id") : field.equals("return_depth") ? 25 : 99999);
                changed++;
            }
            assertEquals(1,changed);
            assertThrows(field,IllegalArgumentException.class,()->{
                try (var ignored=CoopSession.restore(state)) { fail("Invalid return binding"); }
            });
        }
    }

    @Test public void cubeRejectsPeerAndSniperKeepsPrimary() throws Exception {
        for(int seat=0;seat<2;seat++) try(var g=room()){
            var input=stage(g,seat,"cube");
            var h=g.hero(seat);
            var cube=h.belongings.getItem(ForceCube.class);
            h.subClass=HeroSubClass.SNIPER;
            long id=g.ownership.identity(cube);
            var primary=Actor.findChar(input.cell);
            Rat second=new Rat();
            second.pos=input.cell+1;
            second.HP=second.HT=200;
            GameScene.add(second,2000);
            g.observe(seat);
            assertFalse(step(g,THROW,h.pos+1,cube));
            assertEquals(100,cube.durabilityLeft(),0f);
            assertTrue(step(g,THROW,input.cell,cube));
            assertTrue(primary.HP<primary.HT);
            assertTrue(second.HP<second.HT);
            assertEquals(primary.id(),h.buff(SnipersMark.class).object);
            assertNull(g.hero(1-seat).buff(SnipersMark.class));
            assertEquals(id,g.ownership.identity(Dungeon.level.heaps.get(input.cell).peek()));
            g.checkpoint();
        }
    }

    @Test public void actualThrowsAndOwnershipAcrossAllGeneratedTiers() throws Exception {
        for(int seat=0;seat<2;seat++) for(int tier=2;tier<=5;tier++) {
            for(var cls: Generator.Category.valueOf("MIS_T"+tier).classes) try(var g=room()) {
                var rat=CoopMageTest.encounter(g,seat);
                var m=arm(g,seat,(MissileWeapon)cls.getDeclaredConstructor().newInstance(),1);
                long id=g.ownership.identity(m);
                var image=ProjectionChecks.decodedSeat(g,seat);
                assertTrue(image.belongings.stream().anyMatch(i->i.sprite==m.image() && !i.stackType.isEmpty() && image.actions(i).contains("THROW")));
                assertTrue(cls.getSimpleName(),step(g,THROW,rat.pos,m));
                assertTrue(cls.getSimpleName(),rat.HP<rat.HT);
                if(m instanceof Bolas) assertNotNull(rat.buff(Cripple.class));
                if(m instanceof Tomahawk) assertNotNull(rat.buff(Bleeding.class));
                assertTrue(m.durabilityLeft()<100);
                assertFalse(g.hero(seat).belongings.contains(m));
                assertEquals(g.player(seat),g.ownership.owner(m));
                assertEquals(id,g.ownership.identity(m));
                g.checkpoint();
            }
        }
    }

    @Test public void realScrollRetiresEachUpperSetOnceAndTheResultCanBeThrown() throws Exception {
        for(int seat=0;seat<2;seat++) for(int tier=2;tier<=5;tier++) {
            var pool=Generator.Category.valueOf("MIS_T"+tier).classes;
            var outcomes=new java.util.HashSet<Class<?>>();
            for(int run=0;run<48 && outcomes.size()<pool.length;run++){
                Bundle save;
                long id,oldSet;
                Class<?> type;
                try(var g=room()){
                    CoopMageTest.encounter(g,seat);
                    Hero h=g.hero(seat);
                    var m=arm(g,seat,(MissileWeapon)pool[run%pool.length].getDeclaredConstructor().newInstance(),3);
                    m.identify(false);
                    m.upgradeForSeat(h);
                    m.damage(9f);
                    int quantity=m.quantity();
                    id=g.ownership.identity(m);
                    oldSet=m.setID;
                    var page=new ScrollOfTransmutation();
                    if (run%2==0) page.identify();
                    MultiAlchemyTest.pick(g,seat,page);
                    assertTrue(step(g,READ_SCROLL,0,page));
                    com.watabou.utils.Random.pushGenerator(9000+run);
                    try {assertTrue(step(g,SCROLL_TARGET,0,m));}
                    finally {com.watabou.utils.Random.popGenerator();}
                    assertFalse(h.belongings.contains(page));
                    assertFalse(h.belongings.contains(m));
                    type=null;
                    for(var it:h.belongings) if (g.ownership.identity(it)==id) {
                        var result=(MissileWeapon)it;
                        assertEquals(quantity,result.quantity());
                        assertEquals(tier,result.tier);
                        assertNotEquals(oldSet,result.setID);
                        assertEquals(91f,result.durabilityLeft(),0.001f);
                        assertEquals(m.trueLevel(),result.trueLevel());
                        type=result.getClass();
                    }
                    assertNotNull(type);
                    assertNotEquals(m.getClass(),type);
                    outcomes.add(type);
                    save=g.checkpoint();
                }
                try(var g=CoopSession.restore(save)){
                    Hero h=g.hero(seat);
                    var m=h.belongings.getItem(type.asSubclass(MissileWeapon.class));
                    assertEquals(id,g.ownership.identity(m));
                    assertFalse(g.ownership.allowed(m,g.player(1-seat)));
                    assertEquals(Integer.valueOf(Integer.MAX_VALUE),h.buff(MissileWeapon.UpgradedSetTracker.class).levelThresholds.get(oldSet));
                    SewerBeeTest.offer(g,seat);
                    assertTrue(step(g,THROW,h.pos+3,m));
                    g.checkpoint();
                }
            }
            assertEquals(java.util.Set.of(pool),outcomes);
        }
    }

    @Test public void aFallenThrowersClockIsFrozenUntilAnkhRevival() throws Exception {
        for(int seat=0;seat<2;seat++) for(boolean ankh:new boolean[]{false,true}){
            int left;
            Bundle saved;
            try(var g=room()){
                var input=stage(g,seat,"return");
                var h=g.hero(seat);
                if (ankh) assertTrue(new Ankh().collect(h.belongings.backpack));
                assertTrue(step(g,THROW,input.cell,h.belongings.getItem(HeavyBoomerang.class)));
                left=h.buff(CircleBack.class).turnsLeft();
                h.damage(500,Actor.findChar(input.cell));
                g.finishEffects();
                assertEquals(ankh?CoopSession.Life.DOWNED:CoopSession.Life.DEAD,g.life(seat));
                saved=g.checkpoint();
            }
            try(var g=CoopSession.restore(saved)){
                var h=g.hero(seat);
                for(int n=0;n<7;n++) assertTrue(step(g,WAIT,0,null));
                assertEquals(left,h.buff(CircleBack.class).turnsLeft());
                if(ankh){
                    assertTrue(step(g,REVIVE,h.pos,null));
                    settle(g,h);
                    assertNotNull(h.belongings.getItem(HeavyBoomerang.class));
                }
                g.checkpoint();
            }
        }
    }
}
