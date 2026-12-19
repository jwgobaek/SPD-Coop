package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.quest.vault.VaultBossElemental;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.quest.vault.VaultFinalRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.VaultLevel;
import java.util.ArrayList;
import static org.junit.Assert.*;

/** Continuous seed on branch zero. Staged stair placement and boosted boss combat. */
public class VaultAscentRoutes extends HeadlessDungeon {
    public static void actors(String phase) {
        String living=Dungeon.level.mobs.stream().map(m -> m.getClass().getSimpleName()+"@"+m.pos+"/"+m.HP)
                .sorted().collect(java.util.stream.Collectors.joining(","));
        System.out.printf("YOG_BOUNDARY phase=%s seed=%d active=%d turn=%d time=%s actors=%d residents=%s%n",
                phase,Dungeon.seed,Dungeon.coop.activeSeat(),Dungeon.coop.turn(),
                com.shatteredpixel.shatteredpixeldungeon.actors.Actor.now(),
                com.shatteredpixel.shatteredpixeldungeon.actors.Actor.all().size(),living);
    }

    static boolean seededRoute(int seed) {
        try (CoopSession game=CavesInteriorTest.open(seed)) {
            try {
                YogArenaTest.arrive(game,seed);
                assertEquals(seed,Dungeon.seed);
                YogArenaTest.start(game);
                ArrayList<String> fists=new ArrayList<>();
                YogArenaTest.fight(game,fists);
                // awaitExit stages BOTH positions at the gate. Capture the
                // end of the fight first, including the non-acting seat.
                for (int seat=0;seat<2;seat++) {
                    Hero h=game.hero(seat);
                    System.out.printf("POST_YOG seed=%d seat=%d active=%d turn=%d time=%s life=%s hp=%d cell=%d%n",
                            seed,seat,game.activeSeat(),game.turn(),com.shatteredpixel.shatteredpixeldungeon.actors.Actor.now(),
                            game.life(seat),h.HP,h.pos);
                }
                actors("before_exit_setup");
                for (int seat=0;seat<2;seat++) {
                    assertEquals("Staged hero lost before exit placement, seat "+seat,
                            CoopSession.Life.ALIVE,game.life(seat));
                }
                YogArenaTest.awaitExit(game);
                actors("after_exit_setup");
                CoopFloorsTest.cross(game);
                assertEquals(26,Dungeon.depth);
                YogArenaTest.takeAmulet(game);
                int owner=game.amuletOwner();
                assertTrue(game.chooseEnding(owner,true));
                assertTrue(game.chooseEnding(1-owner,true));
                assertTrue(game.won());
                System.out.printf("ROUTE\t%d\t26\tordinary victory\t%s%n",seed,String.join(",",fists));
                return true;
            } catch(AssertionError | RuntimeException refusal) {
                int exit=Dungeon.level.exit();
                for (int seat=0;seat<2;seat++) {
                    Hero h=game.hero(seat);
                    System.out.printf("ROUTE_STOP seat=%d life=%s hp=%d cell=%d exit=%d distance=%d sees=%s rooted=%s paralysis=%d locked=%s%n",
                            seat,game.life(seat),h.HP,h.pos,exit,Dungeon.level.distance(h.pos,exit),
                            game.knowledge(h).visible(exit),h.rooted,h.paralysed,Dungeon.level.locked);
                }
                System.out.printf("ROUTE\t%d\t%d\t%s\t%s%n",seed,Dungeon.depth,
                        refusal.getClass().getSimpleName(),String.valueOf(refusal.getMessage()).replace('\n',' '));
                return false;
            }
        }
    }

    static void vaultTrial() {
        try (CoopSession game=CavesInteriorTest.open(572)) {
            ImpVaultTest.entrance(game);
            // Discard any earlier boss-fixture health boost before the original vault full heal.
            for(int seat=0;seat<2;seat++) {
                Hero hero=game.hero(seat);
                if(Boolean.getBoolean("trace.vaultGear")) {
                    // Staged control only. Keep the same gate and repeated placement
                    // as the unarmed run. Use ordinary level-derived maximum health.
                    hero.lvl=14;
                    hero.STR=16;
                }
                hero.HTBoost=0;hero.updateHT(false);
            }
            CoopFloorsTest.cross(game);
            // The vault transition stows carried gear. Equip the control on arrival.
            if (Boolean.getBoolean("trace.vaultGear")) {
                for (int seat=0;seat<2;seat++) {
                    Hero hero=game.hero(seat);
                    hero.belongings.weapon=new com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Longsword();
                    hero.belongings.armor=new com.shatteredpixel.shatteredpixeldungeon.items.armor.ScaleArmor();
                    hero.belongings.weapon.upgrade(3).identify();
                    hero.belongings.armor.upgrade(3).identify();
                    game.ownership.claim(hero.belongings.weapon,game.player(seat));
                    game.ownership.claim(hero.belongings.armor,game.player(seat));
                    assertNotNull(hero.belongings.weapon());
                    assertNotNull(hero.belongings.armor());
                }
            }
            VaultLevel level=(VaultLevel)Dungeon.level;
            VaultFinalRoom room=(VaultFinalRoom)level.room(VaultFinalRoom.class);
            int center=level.pointToCell(room.center()),door=level.pointToCell(room.lockedDoor);
            int offset=(door-center)/6,active=game.activeSeat();
            game.hero(active).pos=center+2*offset;
            game.hero(1-active).pos=center-offset;
            game.observe(0);game.observe(1);
            for(int seat=0;seat<2;seat++) {
                Hero h=game.hero(seat);
                System.out.printf("VAULT_START\t%d\t%d\t%d\t%d\t%s%n",seat,h.lvl,h.STR,h.HP,
                        h.belongings.weapon()==null?"unarmed":h.belongings.weapon().getClass().getSimpleName());
            }
            actors("vault_before_entry");
            VaultElementalTest.move(game,center+3*offset);
            actors("vault_spawn");
            int actions=1;
            while(VaultElementalTest.boss()!=null && !game.defeated() && !game.stopped() && actions<250) {
                actors("vault_before_strike");
                VaultElementalTest.strike(game);actions++;
                actors("vault_after_strike");
            }
            VaultBossElemental boss=VaultElementalTest.boss();
            System.out.printf("VAULT_RESULT\t%d\t%s\t%d\t%d\t%d%n",actions,game.defeated()?"party defeat":game.stopReason(),boss==null?0:boss.HP,game.hero(0).HP,game.hero(1).HP);
        }
    }

    public static void main(String[] args) throws Exception {
        VaultAscentRoutes p=new VaultAscentRoutes();p.temporary.create();p.startBackend();
        try {
            ArrayList<Integer> failures=new ArrayList<>();
            if (args.length==1 && args[0].equals("--vault")) {
                vaultTrial();
            } else if (args.length>0) {
                for (String value:args) {
                    int seed=Integer.parseInt(value);
                    if (!seededRoute(seed)) failures.add(seed);
                }
            } else {
                for (int seed=570;seed<=581;seed++) {
                    if (!seededRoute(seed)) failures.add(seed);
                }
                vaultTrial();
            }
            assertTrue("Staged ordinary victory failed for seeds "+failures,failures.isEmpty());
        } finally {p.stopBackend();p.temporary.delete();}
    }
}
