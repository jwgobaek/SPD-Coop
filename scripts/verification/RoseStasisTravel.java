package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.cleric.PowerOfMany;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.Stasis;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose.GhostHero;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.HolyTome;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition;
import com.watabou.utils.Bundle;
import java.nio.file.Files;
import java.nio.file.Path;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

/** Carry an outfitted, stored ghost through a real two-seat floor transition and a new process. */
public class RoseStasisTravel extends HeadlessDungeon {
    static void write(Path file, int seat, boolean mine) throws Exception {
        try (CoopSession room = CoopSession.open(571,11,HeroClass.CLERIC)) {
            room.join(22,HeroClass.CLERIC);
            if (mine) MiningBranchTest.prepareEntrance(room,571);
            // Isolate transport from damage taken during the staged descent to the mine.
            if (mine && Boolean.getBoolean("rose.transportOnly")) for (int i=0;i<2;i++) {
                Hero h=room.hero(i);
                assertTrue(h.isAlive());
                System.out.println("MINE_FIXTURE seat="+i+" arrivalHP="+h.HP+" max="+h.HT);
                h.HP=h.HT;
            }
            StagedInput equip = RoseCompanionTest.stage(room,seat,"roseoutfit");
            Hero hero = room.hero(seat);
            DriedRose rose = hero.belongings.getItem(DriedRose.class);
            assertTrue(CoopFloorsTest.step(room,ROSE_WEAPON,equip.cell,rose));
            GhostHero ghost = rose.activeGhost(hero);
            PoweredWandSummonTest.empower(room,seat,ghost);
            PoweredWandSummonTest.hold(room,seat,ghost);
            assertNull(Actor.findById(ghost.id()));
            if (mine) MiningBranchTest.atBranchGate(room,Dungeon.level.getTransition(LevelTransition.Type.BRANCH_EXIT).cell());
            else SewerSpecialActorTest.atGate(room,Dungeon.level.exit());
            CoopFloorsTest.cross(room);
            assertEquals(mine ? 1 : 0,Dungeon.branch);
            assertSame(ghost,Stasis.getStasisAlly(hero));
            Bundle saved = new Bundle();
            saved.put("room",room.checkpoint());
            saved.put("actor",ghost.id());
            saved.put("hp",ghost.HP);
            saved.put("rose",room.ownership.identity(rose));
            saved.put("weapon",room.ownership.identity(rose.outfit(true)));
            try (var stream=Files.newOutputStream(file)) { Bundle.write(saved,stream); }
        }
    }

    static void read(Path file, int seat, boolean mine) throws Exception {
        Bundle saved;
        try (var stream=Files.newInputStream(file)) { saved=Bundle.read(stream); }
        try (CoopSession room=CoopSession.restore(saved.getBundle("room"))) {
            Hero hero=room.hero(seat);
            DriedRose rose=hero.belongings.getItem(DriedRose.class);
            GhostHero ghost=(GhostHero)Stasis.getStasisAlly(hero);
            assertNotNull(ghost);
            assertNull(Actor.findById(saved.getInt("actor")));
            assertNull(rose.activeGhost(hero));
            assertSame(hero,ghost.commander());
            assertEquals(saved.getInt("actor"),ghost.id());
            assertEquals(saved.getInt("hp"),ghost.HP);
            assertSame(rose.outfit(true),ghost.weapon());
            assertEquals(saved.getLong("rose"),room.ownership.identity(rose));
            assertEquals(saved.getLong("weapon"),room.ownership.identity(ghost.weapon()));
            SewerBeeTest.offer(room,seat);
            HolyTome tome=hero.belongings.getItem(HolyTome.class);
            int charge=tome.charges();
            assertTrue(CoopFloorsTest.step(room,STASIS,hero.pos,tome));
            assertSame(ghost,rose.activeGhost(hero));
            assertSame(ghost,PowerOfMany.getPoweredAlly(hero));
            assertTrue(ghost.buff(PowerOfMany.PowerBuff.class).belongsTo(hero));
            assertEquals(charge,tome.charges());
            if (mine) MiningBranchTest.atBranchGate(room,Dungeon.level.getTransition(LevelTransition.Type.BRANCH_ENTRANCE).cell());
            else SewerSpecialActorTest.atGate(room,Dungeon.level.entrance());
            CoopFloorsTest.cross(room);
            assertSame(ghost,rose.activeGhost(hero));
            assertEquals(0,Dungeon.branch);
            room.validateActorGraph();
            System.out.printf("PASS %s seat=%d actor=%d rose=%d weapon=%d hp=%d%n",
                    mine ? "mine" : "stairs",seat,ghost.id(),saved.getLong("rose"),saved.getLong("weapon"),saved.getInt("hp"));
        }
    }

    public static void main(String[] args) throws Exception {
        RoseStasisTravel test = new RoseStasisTravel();
        test.temporary.create();
        test.startBackend();
        try {
            Path file=Path.of(args[1]);
            int seat=Integer.parseInt(args[2]);
            boolean mine=args[3].equals("mine");
            if (args[0].equals("write")) write(file,seat,mine);
            else read(file,seat,mine);
        } finally {
            test.stopBackend();
            test.temporary.delete();
        }
    }
}
