package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.SkeletonKey;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.Ring;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.Recycle;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.TelekineticGrab;
import com.watabou.utils.Bundle;
import java.nio.file.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static org.junit.Assert.*;

/** Build with bf39b5a on write and again using the actual candidate on read. */
public final class Legacy60 extends HeadlessDungeon {
    private static CoopSession read(Path file) throws Exception {
        try(var in=Files.newInputStream(file)) { return CoopSession.restore(Bundle.read(in)); }
    }

    static void run(Path dir,boolean write,int seat,String feature) throws Exception {
        boolean body=feature.startsWith("body");
        var kind=body ? HeroClass.CLERIC : feature.startsWith("combo") ? HeroClass.DUELIST : HeroClass.WARRIOR;
        if(body) System.setProperty("spd.selector.glyph",feature.substring(4));
        Path file=dir.resolve(feature+"-"+seat+".bundle");
        Path expected=Path.of(file+".txt");
        try(var g=write ? CoopSession.open(572,11,kind) : read(file)) {
            if(write) g.join(22,kind);
            var h=g.hero(seat);
            String state;
            if(body) {
                if(write) {
                    var rat=CoopMageTest.encounter(g,seat);
                    SewerBeeTest.offer(g,seat);
                    var pick=SealArtsTest.stage(g,"trinitybodyhistory",seat,rat);
                    assertTrue(step(g,BODY_FORM,pick.cell,h.belongings.artifact));
                    SewerBeeTest.offer(g,seat);
                    assertTrue(step(g,ARMOR_ABILITY,h.pos,h.belongings.armor()));
                }
                assertTrue(SealArtsTest.published(g,"trinity",seat));
                assertFalse(ProjectionChecks.decodedSeat(g,1-seat).source.rows.containsKey(SealArtsTest.stagedBody().rowKey()));
                state=h.id()+"/"+g.ownership.identity(h.belongings.armor());
            } else if(feature.startsWith("combo")) {
                if(write) {
                    var request=WeaponFamilyTest.stage(g,seat,feature);
                    assertTrue(step(g,WEAPON_ABILITY,request.cell,h.belongings.weapon));
                }
                assertTrue(WeaponFamilyTest.published(g,seat,feature));
                state=WeaponFamilyTest.signature(g,seat);
            } else if(feature.startsWith("grab")) {
                if(write) {
                    var request=RemoteGrabTest.stage(g,seat,feature);
                    assertTrue(step(g,GRAB,request.cell,h.belongings.getItem(TelekineticGrab.class)));
                }
                assertTrue(RemoteGrabTest.published(g,seat,feature));
                state=RemoteGrabTest.signature(g,seat);
            } else if(feature.equals("recyclecast")) {
                if(write) {
                    var request=RecycleTest.stage(g,seat,feature);
                    assertTrue(step(g,RECYCLE,request.cell,h.belongings.getItem(Recycle.class)));
                }
                assertTrue(RecycleTest.published(g,seat,feature));
                state=RecycleTest.signature(g,seat);
            } else {
                if(write) {
                    ArtifactExchangeTest.stage(g,seat,feature);
                    assertTrue(step(g,SCROLL_TARGET,0,h.belongings.getItem(SkeletonKey.class)));
                }
                assertTrue(ArtifactExchangeTest.published(g,seat,feature));
                Item item=feature.contains("spent")?h.belongings.getItem(Ring.class):h.belongings.artifact;
                state=item.getClass().getName()+"/"+g.ownership.identity(item)+"/"+item.trueLevel();
            }
            state=g.turn()+"/"+g.activeSeat()+"/"+state;
            if(write) {
                try(var out=Files.newOutputStream(file,StandardOpenOption.CREATE_NEW)) {
                    assertTrue(Bundle.write(g.checkpoint(),out));
                }
                Files.writeString(expected,state,StandardOpenOption.CREATE_NEW);
            } else {
                assertEquals(Files.readString(expected),state);
                assertTrue(step(g,WAIT,0,null));
                g.checkpoint();
            }
            System.out.println((write?"WRITE60 ":"RESTORE60 ")+feature+" seat="+seat+" "+state);
        }
    }
    public static void main(String[] args) throws Exception {
        if(args.length!=2 || !args[0].matches("write|read")) throw new IllegalArgumentException("write|read directory");
        var backend=new Legacy60();
        backend.temporary.create();
        backend.startBackend();
        try {
            for (String name:new String[]{"readingmorpharttarget","readingmorphspenttarget","recyclecast","grabcast",
                    "grabpins","combogloves","combosai","combogauntlet","bodyFLOW","bodyBRIMSTONE"})
                for(int seat=0;seat<2;seat++) run(Path.of(args[1]),"write".equals(args[0]),seat,name);
        } finally {backend.stopBackend();backend.temporary.delete();}
    }
}
