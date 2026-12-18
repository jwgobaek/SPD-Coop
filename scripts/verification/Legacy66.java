package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Blindness;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Cripple;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Guard;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.*;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.LeatherArmor;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfStrength;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.*;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Shortsword;
import com.shatteredpixel.shatteredpixeldungeon.lan.BuildRevision;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Bundle;
import java.nio.file.*;
import static org.junit.Assert.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;

/** Staged fixtures only. Compile against each actual game classpath independently. */
public final class Legacy66 extends HeadlessDungeon {
    private static void check(Path dir,boolean write,int seat,String name) throws Exception {
        Path file=dir.resolve(name+"-"+seat+".bundle"), proof=Path.of(file+".txt");
        Bundle data=null;
        if(!write) try(var in=Files.newInputStream(file)) { data=Bundle.read(in); }
        try(var g=write?CoopSession.open(572,11,HeroClass.CLERIC):CoopSession.restore(data)) {
            if(write) g.join(22,HeroClass.CLERIC);
            var h=g.hero(seat);
            if(write) {
                Rat rat=CoopMageTest.encounter(g,seat);
                SewerBeeTest.offer(g,seat);
                if(name.startsWith("chain")) {
                    Guard guard=new Guard();
                    int delta=1;
                    if(name.equals("chainDiagonal")) delta+=Dungeon.level.width();
                    guard.pos=h.pos+2*delta;
                    GameScene.add(guard,2000);
                    guard.aggro(h);
                    guard.fieldOfView=new boolean[Dungeon.level.length()];
                    if(name.equals("chainWall")) Level.set(h.pos+1,Terrain.WALL);
                    if(name.equals("chainPit")) Level.set(h.pos+1,Terrain.CHASM);
                    if(name.equals("chainPeer")) g.hero(1-seat).pos=h.pos+1;
                    g.observe(0);
                    g.observe(1);
                    Dungeon.level.updateFieldOfView(guard,guard.fieldOfView);
                    if(!name.equals("chainBefore")) {
                        int pos=h.pos;
                        boolean expected=name.equals("chain") || name.equals("chainDiagonal");
                        assertTrue(guard.HUNTING.act(true,false));
                        assertEquals(expected,h.pos!=pos);
                        if(expected) assertEquals(pos+delta,h.pos);
                        assertEquals(expected,h.buff(Cripple.class)!=null);
                    }
                } else {
                    Item i;
                    switch(name) {
                        case "blind": i=new ScrollOfRetribution(); break;
                        case "potion": case "strength": i=new PotionOfStrength().identify();break;
                        case "upgrade": i=new ScrollOfUpgrade().identify(); break;
                        case "armor": i=new LeatherArmor().identify(); break;
                        case "weapon": i=new Shortsword().identify(); break;
                        default: throw new AssertionError(name);
                    }
                    MultiAlchemyTest.pick(g,seat,i);
                    switch(name) {
                        case "blind": assertTrue(step(g,READ_SCROLL,0,i)); break;
                        case "potion": break;
                        case "strength": assertTrue(step(g,DRINK,0,i)); break;
                        case "upgrade": assertTrue(step(g,UPGRADE,RoseCompanionTest.index(h,h.belongings.armor),i));break;
                        default: h.STR=12;assertTrue(step(g,EQUIP,0,i));
                    }
                }
            }
            String details;
            if(name.startsWith("chain")) {
                Guard guard=SewerSpecialActorTest.actor(Guard.class);
                boolean used=name.equals("chain") || name.equals("chainDiagonal");
                Bundle b=new Bundle();
                guard.storeInBundle(b);
                assertEquals(used,b.getBoolean("chainsused"));
                assertEquals(used,h.buff(Cripple.class)!=null);
                details=guard.id()+"/"+guard.pos+"/"+used+"/"+g.hero(1-seat).pos;
            } else if(name.equals("blind")) {
                var rat=SewerSpecialActorTest.actor(Rat.class);
                details=rat.id()+"/"+rat.HP+"/"+rat.buff(Blindness.class).id()+"/"+h.buff(Blindness.class).id();
            } else {
                if(name.equals("strength")) assertEquals(11,h.STR);
                if(name.equals("potion")) assertTrue(h.belongings.getItem(PotionOfStrength.class).isKnown());
                if(name.equals("upgrade")) assertEquals(1,h.belongings.armor.trueLevel());
                if(name.equals("armor")) assertTrue(h.belongings.armor instanceof LeatherArmor);
                if(name.equals("weapon")) assertTrue(h.belongings.weapon instanceof Shortsword);
                details=h.STR+"/"+g.ownership.identity(h.belongings.armor)+"/"+g.ownership.identity(h.belongings.weapon);
            }
            String state=g.turn()+"/"+g.activeSeat()+"/"+h.pos+"/"+details;
            if(write) {
                try(var out=Files.newOutputStream(file,StandardOpenOption.CREATE_NEW)) {
                    assertTrue(Bundle.write(g.checkpoint(),out));
                }
                Files.writeString(proof,state,StandardOpenOption.CREATE_NEW);
            } else {
                assertEquals(Files.readString(proof),state);
                assertTrue(step(g,WAIT,0,null));
                g.validateActorGraph();
                g.checkpoint();
            }
        }
    }
    public static void main(String[] args) throws Exception {
        if(args.length!=2 || !args[0].matches("write|read")) throw new IllegalArgumentException("write|read dir");
        boolean write=args[0].equals("write");
        if(write) assertEquals("06ec61be409b",BuildRevision.ID);
        System.out.println("ENGINE_BUILD "+BuildRevision.ID);
        Path path=Path.of(args[1]);
        var env=new Legacy66();
        env.temporary.create();
        env.startBackend();
        try {
            for(String name:new String[]{"chainBefore","chain","chainWall","chainPit","chainPeer","chainDiagonal",
                    "blind","potion","strength","armor","weapon","upgrade",
                    "bodyPROJECTING","bodyVAMPIRIC","bodyVENOMOUS","ice","terror","mimic","pause","arena","mask"}) {
                int seats=name.matches("mimic|pause|arena")?1:2;
                for(int seat=0;seat<seats;seat++) {
                    if(name.startsWith("body")) Legacy60.run(path,write,seat,name);
                    else if(name.matches("ice|terror|mimic|pause|arena|mask")) PrisonMigration.check(path,write,seat,name);
                    else check(path,write,seat,name);
                    System.out.println("VERIFIED66 "+name+" seat="+seat);
                }
            }
        } finally { env.stopBackend(); env.temporary.delete(); }
    }
}
