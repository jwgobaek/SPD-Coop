package com.shatteredpixel.shatteredpixeldungeon;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.*;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.TormentedSpirit;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.MirrorImage;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.curses.AntiEntropy;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.UnstableSpellbook;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.Ring;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.*;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.*;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.curses.Wayward;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Dagger;
import com.shatteredpixel.shatteredpixeldungeon.lan.ProjectionChecks;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import java.util.Arrays;
import org.junit.Test;

import static com.shatteredpixel.shatteredpixeldungeon.CoopFloorsTest.step;
import static com.shatteredpixel.shatteredpixeldungeon.CoopSession.Action.*;
import static org.junit.Assert.*;

public class CoopReadingTest extends HeadlessDungeon {
    private static CoopSession open(int seat) {
        CoopSession game = CoopSession.open(572, 11, HeroClass.WARRIOR);
        game.join(22, HeroClass.WARRIOR);
        CoopMageTest.encounter(game, seat);
        return game;
    }

    private static ScrollOfRemoveCurse scroll(CoopSession game, int seat, boolean known) {
        ScrollOfRemoveCurse page = new ScrollOfRemoveCurse();
        if (known) page.identify();
        assertEquals(known, page.isKnown());
        MultiAlchemyTest.pick(game, seat, page.quantity(2));
        return page;
    }

    static StagedInput stage(CoopSession game, int seat, String stage) {
        if (stage.startsWith("readingpass") || stage.startsWith("readingblocked"))
            return PassageTest.stage(game,seat,stage);
        if (stage.startsWith("readingmorph")) return PhysicalTransmutationTest.stage(game,seat,stage);
        CoopMageTest.encounter(game, seat);
        Hero hero = game.hero(seat);
        if (stage.startsWith("readingsong")) {
            UnstableSpellbook book=prepareDraw(game,seat,ScrollOfLullaby.class);
            try { assertTrue(step(game,BOOK_READ,0,book)); } finally { Random.popGenerator(); }
            if (stage.startsWith("readingsonghit")) {
                assertTrue(step(game,BOOK_CHOOSE,1,null));
                return new StagedInput(game,"SCROLL_AIM",hero.pos+3);
            }
            return new StagedInput(game,"BOOK_CHOOSE",1);
        }
        if (stage.startsWith("readingbook")) {
            if (stage.startsWith("readingbookdraw")) {
                prepareDraw(game,seat);
                return new StagedInput(game,"BOOK_READ",0);
            }
            drawRemove(game,seat);
            return new StagedInput(game,"BOOK_CHOOSE",stage.startsWith("readingbookalt") ? 1 : 0);
        }
        Scroll page;
        if (stage.startsWith("readingsiren")) {
            page = new ScrollOfSirensSong();
            MultiAlchemyTest.pick(game,seat,page);
            if (stage.startsWith("readingsirenhit")) {
                assertTrue(step(game,READ_SCROLL,0,page));
                return new StagedInput(game,"SCROLL_AIM",hero.pos+3);
            }
            return new StagedInput(game,"READ_SCROLL",0);
        }
        if (stage.startsWith("readingchallenge")) page = new ScrollOfChallenge();
        else if (stage.startsWith("readingprism")) page = new ScrollOfPrismaticImage();
        else if (stage.startsWith("readingretribution")) page = new ScrollOfRetribution();
        else if (stage.startsWith("readingblast")) page = new ScrollOfPsionicBlast();
        else if (stage.startsWith("readingtele")) page = new ScrollOfTeleportation();
        else if (stage.startsWith("readingmirror")) page = new ScrollOfMirrorImage();
        else if (stage.startsWith("readinganti")) page = new ScrollOfAntiMagic();
        else if (stage.startsWith("readingenergy")) page = new ScrollOfMysticalEnergy();
        else if (stage.startsWith("readingforesight")) page = new ScrollOfForesight();
        else if (stage.startsWith("readingdivination")) page = new ScrollOfDivination();
        else {
            page = scroll(game, seat, false);
            hero.belongings.weapon().cursed = true;
            Buff.affect(hero, Degrade.class, 30);
            if (stage.startsWith("readingtarget") || stage.startsWith("readingcancel")) {
                assertTrue(step(game, READ_SCROLL, 0, page));
                return new StagedInput(game, stage.startsWith("readingcancel") ? "SCROLL_CANCEL" : "SCROLL_TARGET", 0);
            }
            if (stage.startsWith("readingspirit")) {
                TormentedSpirit spirit = new TormentedSpirit();
                spirit.adjustStats(7);
                spirit.pos = hero.pos - 1;
                GameScene.add(spirit, 200);
                game.observe(seat);
            }
            return new StagedInput(game, "READ_SCROLL", 0);
        }
        MultiAlchemyTest.pick(game, seat, page);
        return new StagedInput(game, "READ_SCROLL", 0);
    }

    static String signature(CoopSession game, int seat, String stage) {
        Hero hero = game.hero(seat);
        CoopReading pending = game.reading(seat);
        String sig = game.turn()+"/"+hero.id()+"/"+game.ownership.identity(hero.belongings.weapon())
                +"/"+hero.belongings.weapon().cursed+"/"+images(hero)+"/"+hero.pos;
        if (stage.startsWith("readingmorph")) sig+="/"+hero.belongings.weapon().getClass().getSimpleName();
        if (stage.startsWith("readingspirit"))
            sig += "/"+game.ownership.identity(Dungeon.level.heaps.get(hero.pos-1).peek());
        if (pending != null) sig += "/"+pending.phase()+"/"+pending.key(false);
        UnstableSpellbook book = hero.belongings.getItem(UnstableSpellbook.class);
        if (book != null) sig += "/"+game.ownership.identity(book)+"/"+book.charges();
        if (stage.startsWith("readingpass")) sig+="/"+Dungeon.depth+"/"+game.proposedPassage();
        return sig;
    }

    private static int images(Hero hero) {
        return (int)Dungeon.level.mobs.stream().filter(m -> m instanceof MirrorImage && CoopSession.summonerOf(m) == hero).count();
    }

    static boolean published(CoopSession game, int seat, String stage) {
        if (stage.startsWith("readingpass") || stage.startsWith("readingblocked"))
            return PassageTest.published(game,seat,stage);
        if (stage.startsWith("readingmorph")) return PhysicalTransmutationTest.published(game,seat,stage);
        Hero hero = game.hero(seat);
        if (stage.startsWith("readingbook")) {
            UnstableSpellbook book = hero.belongings.getItem(UnstableSpellbook.class);
            if (new ScrollOfRemoveCurse().isKnown() || book == null) return false;
            if (stage.startsWith("readingbookdraw")) return book.charges() == 1 && game.reading(seat) != null
                    && game.reading(seat).phase().equals("CHOICE") && game.reading(seat).key(false).endsWith("scrollofremovecurse");
            if (stage.startsWith("readingbookalt")) return book.charges() == 0 && hero.buff(MagicImmune.class) != null;
            return book.charges() == 1 && game.reading(seat) != null && game.reading(seat).phase().equals("ANONYMOUS");
        }
        if (stage.startsWith("readingsong")) {
            UnstableSpellbook book=hero.belongings.getItem(UnstableSpellbook.class);
            if (book == null || book.charges()!=0) return false;
            if (stage.startsWith("readingsonghit")) return published(game,seat,"readingsirenhit");
            return game.reading(seat)!=null && game.reading(seat).aiming()
                    && game.reading(seat).phase().equals("ANONYMOUS");
        }
        if (stage.startsWith("readingsirenhit")) return game.reading(seat)==null && Dungeon.level.mobs.stream()
                .anyMatch(m->m.buff(ScrollOfSirensSong.Enthralled.class)!=null);
        if (stage.startsWith("readingsiren")) return game.reading(seat)!=null && game.reading(seat).aiming();
        if (stage.startsWith("readingchallenge")) return hero.buff(ScrollOfChallenge.ChallengeArena.class) != null;
        if (stage.startsWith("readingprism")) return hero.buff(PrismaticGuard.class) != null || Dungeon.level.mobs.stream()
                .anyMatch(m -> m instanceof com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.PrismaticImage && CoopSession.summonerOf(m)==hero);
        if (stage.startsWith("readingretribution")) return hero.buff(Weakness.class) != null && hero.buff(Blindness.class) != null;
        if (stage.startsWith("readingblast")) return hero.HP < hero.HT && hero.buff(Weakness.class) != null;
        if (stage.startsWith("readingtele")) return hero.pos != Dungeon.level.length()/2/Dungeon.level.width()*Dungeon.level.width()+Dungeon.level.width()/2 && hero.belongings.getItem(ScrollOfTeleportation.class)==null;
        if (stage.startsWith("readingmirror")) return images(hero) == 2;
        if (stage.startsWith("readinganti")) return hero.buff(MagicImmune.class) != null;
        if (stage.startsWith("readingenergy")) return hero.buff(ArtifactRecharge.class) != null;
        if (stage.startsWith("readingforesight")) return hero.buff(Foresight.class) != null;
        if (stage.startsWith("readingdivination")) return hero.belongings.getItem(ScrollOfDivination.class) == null;
        ScrollOfRemoveCurse left = hero.belongings.getItem(ScrollOfRemoveCurse.class);
        if (left == null || !left.isKnown() || left.quantity() != 1) return false;
        if (stage.startsWith("readingbegin")) return game.reading(seat) != null && game.reading(seat).phase().equals("CONSUMED");
        if (game.reading(seat) != null) return false;
        if (stage.startsWith("readingcancel")) return hero.belongings.weapon().cursed;
        if (stage.startsWith("readingspirit")) {
            Item reward = Dungeon.level.heaps.get(hero.pos - 1).peek();
            return game.ownership.owner(reward) == game.player(seat) && !reward.cursed && reward.cursedKnown
                    && (reward instanceof Weapon && ((Weapon)reward).enchantment != null
                    || reward instanceof Armor && ((Armor)reward).glyph != null)
                    && Actor.findChar(hero.pos - 1) == null && hero.buff(Degrade.class) == null;
        }
        return hero.buff(Degrade.class) == null && !hero.belongings.weapon().cursed;
    }

    @Test public void degradedEquipmentUsesItsActualReaderAndRejectsOtherSeat() {
        for (int seat=0; seat<2; seat++) try (CoopSession game=open(seat)) {
            Hero reader=game.hero(seat), other=game.hero(1-seat);
            Scroll page=scroll(game,seat,true);
            Item weapon=reader.belongings.weapon();
            weapon.identify();
            long id=game.ownership.identity(weapon);
            assertFalse(ScrollOfRemoveCurse.uncursable(reader,weapon));
            Buff.affect(reader,Degrade.class,30);
            assertTrue(ScrollOfRemoveCurse.uncursable(reader,weapon));
            assertFalse(ScrollOfRemoveCurse.uncursable(other,weapon));
            assertTrue(step(game,READ_SCROLL,0,page));
            assertFalse(step(game,SCROLL_TARGET,0,other.belongings.weapon()));
            assertFalse(step(game,SCROLL_TARGET,0,page));
            assertTrue(step(game,SCROLL_TARGET,0,weapon));
            assertNull(reader.buff(Degrade.class));
            assertEquals(id,game.ownership.identity(weapon));
            assertEquals(1,page.quantity());
        }
    }

    @Test public void unknownScrollAndHiddenWeaponRemainDistinctAcrossSelectionRestore() throws Exception {
        for (int seat=0; seat<2; seat++) {
            Bundle saved;
            long id;
            try (CoopSession game=open(seat)) {
                Dagger blade=new Dagger();
                blade.enchant(new Wayward());
                blade.cursed=true;
                blade.levelKnown=false;
                MultiAlchemyTest.pick(game,seat,blade);
                id=game.ownership.identity(blade);
                Scroll page=scroll(game,seat,false);
                var before=ProjectionChecks.decodedSeat(game,seat).source.rows;
                assertFalse(before.toString().toLowerCase().contains("removecurse"));
                assertTrue(step(game,READ_SCROLL,0,page));
                assertEquals(1,page.quantity());
                assertTrue(page.isKnown());
                assertFalse(step(game,WAIT,0,null));
                assertEquals("CONSUMED",ProjectionChecks.decodedSeat(game,seat).source.rows.get("scrollphase"));
                assertFalse(ProjectionChecks.decodedSeat(game,1-seat).source.rows.containsKey("scrollkey"));
                saved=game.checkpoint();
                assertEquals(29,saved.getInt("schema"));
            }
            try (CoopSession game=CoopSession.restore(saved)) {
                Dagger blade=game.hero(seat).belongings.getItem(Dagger.class);
                assertEquals(id,game.ownership.identity(blade));
                assertTrue(step(game,SCROLL_TARGET,0,blade));
                assertTrue(blade.cursedKnown);
                assertFalse(blade.cursed || blade.hasCurseEnchant() || blade.levelKnown);
                assertEquals(1,game.hero(seat).belongings.getItem(ScrollOfRemoveCurse.class).quantity());
            }
        }
    }

    @Test public void cancelAndReselectPayOnlyTheNativeCost() {
        for (int seat=0; seat<2; seat++) for (boolean known:new boolean[]{false,true}) try (CoopSession game=open(seat)) {
            Scroll page=scroll(game,seat,known);
            Hero hero=game.hero(seat);
            Armor armor=hero.belongings.armor();
            armor.inscribe(new AntiEntropy());
            long turn=game.turn();
            assertTrue(step(game,READ_SCROLL,0,page));
            assertTrue(step(game,SCROLL_CANCEL,0,null));
            assertEquals(known?2:1,page.quantity());
            assertEquals(known,game.turn()==turn);
            assertTrue(armor.hasCurseGlyph());
            SewerBeeTest.offer(game,seat);
            assertTrue(step(game,READ_SCROLL,0,page));
            assertTrue(step(game,SCROLL_TARGET,0,armor));
            assertFalse(armor.hasCurseGlyph());
            assertEquals(known,hero.belongings.backpack.contains(page));
        }
    }

    @Test public void spiritCleansesOnceWithOriginalEquipmentAndOwner() throws Exception {
        for (int seat=0; seat<2; seat++) {
            Bundle save;
            long id;
            try (CoopSession game=open(seat)) {
                stage(game,seat,"readingspirit");
                Hero hero=game.hero(seat);
                assertTrue(step(game,READ_SCROLL,0,hero.belongings.getItem(ScrollOfRemoveCurse.class)));
                assertTrue(published(game,seat,"readingspirit"));
                Item reward=Dungeon.level.heaps.get(hero.pos-1).peek();
                assertFalse(game.ownership.allowed(reward,game.player(1-seat)));
                id=game.ownership.identity(reward);
                save=game.checkpoint();
            }
            try (CoopSession game=CoopSession.restore(save)) {
                assertTrue(published(game,seat,"readingspirit"));
                assertEquals(id,game.ownership.identity(Dungeon.level.heaps.get(game.hero(seat).pos-1).peek()));
            }
        }
    }

    @Test public void imageRetainsActualCommanderThroughRestoreAndCombat() throws Exception {
        for (int seat=0; seat<2; seat++) {
            Bundle saved;
            int imageId;
            try (CoopSession game=open(seat)) {
                stage(game,seat,"readingmirror");
                Hero reader=game.hero(seat);
                reader.lvl=seat==0?1:4;
                assertTrue(step(game,READ_SCROLL,0,reader.belongings.getItem(ScrollOfMirrorImage.class)));
                assertEquals(2,images(reader));
                assertEquals(0,images(game.hero(1-seat)));
                imageId=Dungeon.level.mobs.stream().filter(m->m instanceof MirrorImage).findFirst().get().id();
                saved=game.checkpoint();
            }
            try (CoopSession game=CoopSession.restore(saved)) {
                MirrorImage image=(MirrorImage)Actor.findById(imageId);
                var projection=ProjectionChecks.decodedSeat(game,seat);
                assertEquals("MirrorImage",projection.monsters.get(image.pos));
                assertEquals("1",projection.source.rows.get("imageveil"+imageId));
                var partner=ProjectionChecks.decodedSeat(game,1-seat);
                assertFalse(partner.source.rows.containsKey("imageform"+imageId));
                assertFalse(partner.source.rows.containsKey("m"+imageId));
                assertEquals(game.hero(seat).heroClass.name()+","+game.hero(seat).tier(),projection.source.rows.get("imageform"+imageId));
                assertEquals(1,image.HP);
                assertEquals(9+game.hero(seat).lvl,image.attackSkill(game.hero(1-seat)));
                var foe=Dungeon.level.mobs.stream().filter(m->m instanceof com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat).findFirst().get();
                for (int i=0; i<24 && foe.HP==foe.HT; i++) assertTrue(step(game,WAIT,0,null));
                assertTrue(foe.HP<foe.HT);
            }
        }
    }

    @Test public void challengePreservesWearerArenaAndTeleportUsesPersonalExploration() throws Exception {
        for (int seat=0;seat<2;seat++) for (String stage:new String[]{"readingchallenge","readingtele"}) {
            Bundle save;
            try (CoopSession game=open(seat)) {
                stage(game,seat,stage);
                Hero hero=game.hero(seat);
                int origin=hero.pos, peer=game.hero(1-seat).pos;
                boolean[] visited=new boolean[Dungeon.level.length()];
                for (int cell=0;cell<visited.length;cell++) visited[cell]=game.knowledge(hero).visited(cell);
                Scroll scroll=stage.endsWith("tele")?hero.belongings.getItem(ScrollOfTeleportation.class)
                        :hero.belongings.getItem(ScrollOfChallenge.class);
                assertTrue(step(game,READ_SCROLL,0,scroll));
                assertTrue(published(game,seat,stage));
                assertEquals(peer,game.hero(1-seat).pos);
                if (stage.endsWith("tele")) {
                    assertNotEquals(origin,hero.pos);
                    assertFalse(visited[hero.pos]);
                    assertTrue(CoopSession.supportedLanding(hero.pos));
                }
                save=game.checkpoint();
            }
            try (CoopSession game=CoopSession.restore(save)) {
                assertTrue(published(game,seat,stage));
                assertNull(game.hero(1-seat).buff(ScrollOfChallenge.ChallengeArena.class));
            }
        }
    }

    @Test public void blastsUseReaderHealthSightAndNativeDamageSource() throws Exception {
        for (int seat=0;seat<2;seat++) for (boolean blast:new boolean[]{false,true}) {
            Bundle save;
            String stage=blast?"readingblast":"readingretribution";
            try (CoopSession game=open(seat)) {
                stage(game,seat,stage);
                Hero hero=game.hero(seat), peer=game.hero(1-seat);
                int before=peer.HP;
                var rat=Dungeon.level.mobs.stream().filter(m->m instanceof com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat).findFirst().get();
                assertTrue(game.knowledge(hero).visible(rat.pos));
                hero.HP=hero.HT/2;
                var seal=hero.buff(com.shatteredpixel.shatteredpixeldungeon.items.BrokenSeal.WarriorShield.class);
                assertFalse(seal.coolingDown());
                int shield=hero.shielding()+seal.maxShield();
                Scroll scroll=blast?hero.belongings.getItem(ScrollOfPsionicBlast.class):hero.belongings.getItem(ScrollOfRetribution.class);
                assertTrue(step(game,READ_SCROLL,0,scroll));
                if (blast) {
                    assertTrue(rat.wasDefeatedBy(hero));
                    assertTrue(seal.coolingDown());
                    assertEquals("seal activates at half HP",hero.HT/2+shield-Math.round(hero.HT*0.45f),hero.HP+hero.shielding());
                } else {
                    assertEquals(80,rat.HP);
                    assertNotNull(rat.buff(Blindness.class));
                }
                assertEquals(before,peer.HP);
                assertNull(peer.buff(Weakness.class));
                assertNull(scroll.damageReader());
                save=game.checkpoint();
            }
            try (CoopSession game=CoopSession.restore(save)) {
                assertTrue(published(game,seat,stage));
            }
        }
    }

    @Test public void prismaticGuardSpawnsOnlyForItsReaderAndReturnsBeforeTravel() throws Exception {
        for (int seat=0;seat<2;seat++) {
            Bundle save;
            int id;
            try (CoopSession game=open(seat)) {
                stage(game,seat,"readingprism");
                Hero hero=game.hero(seat);
                var rat=Dungeon.level.mobs.stream().filter(m->m instanceof com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat).findFirst().get();
                rat.state=rat.HUNTING;
                hero.checkVisibleMobs();
                assertTrue(step(game,READ_SCROLL,0,hero.belongings.getItem(ScrollOfPrismaticImage.class)));
                for (int i=0; i<8 && hero.buff(PrismaticGuard.class)!=null; i++) assertTrue(step(game,WAIT,0,null));
                var image=Dungeon.level.mobs.stream().filter(m->m instanceof com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.PrismaticImage).findFirst().get();
                assertSame(hero,CoopSession.summonerOf(image));
                assertEquals(PrismaticGuard.maxHP(hero),image.HT);
                id=image.id();
                save=game.checkpoint();
            }
            try (CoopSession game=CoopSession.restore(save)) {
                var image=(com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.PrismaticImage)Actor.findById(id);
                assertSame(game.hero(seat),CoopSession.summonerOf(image));
                var projection=ProjectionChecks.decodedSeat(game,seat);
                assertEquals("PrismaticImage",projection.monsters.get(image.pos));
                assertEquals(game.hero(seat).heroClass.name()+","+game.hero(seat).tier(),projection.source.rows.get("imageform"+id));
                SewerSpecialActorTest.atGate(game,Dungeon.level.exit());
                CoopFloorsTest.cross(game);
                assertNull(Actor.findById(id));
                assertNotNull(game.hero(seat).buff(PrismaticGuard.class));
                assertNull(game.hero(1-seat).buff(PrismaticGuard.class));
            }
        }
    }

    @Test public void dreadFallsBackToTerrorForNativeBossImmunity() {
        for (int seat=0;seat<2;seat++) try (CoopSession game=open(seat)) {
            Hero hero=game.hero(seat);
            var page=new ScrollOfDread();
            MultiAlchemyTest.pick(game,seat,page);
            var goo=new com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Goo();
            goo.pos=hero.pos-2;
            GameScene.add(goo,200);
            game.observe(seat);
            assertTrue(goo.isImmune(Dread.class));
            assertFalse(goo.isImmune(Terror.class));
            assertTrue(step(game,READ_SCROLL,0,page));
            assertNull(goo.buff(Dread.class));
            assertEquals(hero.id(),goo.buff(Terror.class).object);
        }
    }

    @Test public void uncurseRefreshesWandCapacityAndMightOnlyOnItsWearer() {
        for (int seat=0;seat<2;seat++) try (CoopSession game=open(seat)) {
            Hero hero=game.hero(seat);
            var ring=new com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfMight();
            ring.upgrade(3);
            ring.identify();
            MultiAlchemyTest.pick(game,seat,ring);
            assertTrue(step(game,EQUIP,0,ring));
            int healthy=hero.HT, other=game.hero(1-seat).HT;
            ring.cursed=true;
            hero.updateHT(false);
            assertTrue(hero.HT<healthy);
            var wand=new com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfMagicMissile();
            wand.cursed=true;
            MultiAlchemyTest.pick(game,seat,wand);
            Scroll page=scroll(game,seat,true);
            assertTrue(step(game,READ_SCROLL,0,page));
            assertTrue(step(game,SCROLL_TARGET,0,ring));
            assertEquals(healthy,hero.HT);
            assertEquals(other,game.hero(1-seat).HT);
            SewerBeeTest.offer(game,seat);
            int capacity=wand.maxCharges;
            wand.maxCharges=1;
            assertTrue(step(game,READ_SCROLL,0,page));
            assertTrue(step(game,SCROLL_TARGET,0,wand));
            assertFalse(wand.cursed);
            assertTrue(wand.cursedKnown);
            assertEquals(capacity,wand.maxCharges);
        }
    }

    @Test public void tamperedChoiceCannotChangeOwnerPhaseOrSource() {
        for (String field:new String[]{"reader","source","phase","type","consumed"}) {
            Bundle save;
            try (CoopSession game=open(1)) {
                drawRemove(game,1);
                save=game.checkpoint();
                Bundle pending=save.getBundle("reading");
                if (field.equals("phase")) pending.put(field,"KNOWN");
                else if (field.equals("type")) pending.put(field,"ScrollOfTransmutation");
                else pending.put(field,field.equals("consumed")?1:0);
            }
            assertThrows(IllegalArgumentException.class,()->CoopSession.restore(save));
        }
    }

    private static int unknown() {
        return Potion.getUnknown().size()+Ring.getUnknown().size()+Scroll.getUnknown().size();
    }

    @Test public void physicalExoticsUseTheirReaderAndRestoreTheirNativeBuffs() throws Exception {
        for (int seat=0; seat<2; seat++) for (String stage:new String[]{"readinganti","readingenergy","readingforesight","readingdivination"}) {
            Bundle saved;
            try (CoopSession game=open(seat)) {
                stage(game,seat,stage);
                Scroll page=game.hero(seat).belongings.getItem(ExoticScroll.class);
                assertNotNull(page);
                int count=unknown();
                assertTrue(step(game,READ_SCROLL,0,page));
                assertFalse(game.hero(seat).belongings.backpack.contains(page));
                assertTrue(published(game,seat,stage));
                if (stage.equals("readingdivination")) assertTrue(count-unknown()>=4 && count-unknown()<=5);
                saved=game.checkpoint();
            }
            try (CoopSession game=CoopSession.restore(saved)) {
                assertTrue(published(game,seat,stage));
                assertNull(game.hero(1-seat).buff(ArtifactRecharge.class));
                assertNull(game.hero(1-seat).buff(MagicImmune.class));
                assertNull(game.hero(1-seat).buff(Foresight.class));
            }
        }
    }

    private static UnstableSpellbook prepareDraw(CoopSession game, int seat) {
        return prepareDraw(game,seat,ScrollOfRemoveCurse.class);
    }

    private static UnstableSpellbook prepareDraw(CoopSession game, int seat, Class<? extends Scroll> type) {
        Hero hero=game.hero(seat);
        UnstableSpellbook book=new UnstableSpellbook();
        Bundle loaded=new Bundle();
        book.storeInBundle(loaded);
        loaded.put("scrolls",Arrays.stream(loaded.getClassArray("scrolls"))
                .filter(c -> c!=type).toArray(Class[]::new));
        book.restoreFromBundle(loaded);
        MultiAlchemyTest.pick(game,seat,book);
        assertTrue(step(game,EQUIP,0,book));
        SewerBeeTest.offer(game,seat);
        assertFalse(step(game,BOOK_READ,0,book));
        game.beginBookTrial();
        int seed=0;
        for (;seed<1000;seed++) {
            Random.pushGenerator(seed);
            try { if (type.isInstance(UnstableSpellbook.drawScroll())) break; }
            finally { Random.popGenerator(); }
        }
        assertTrue(seed<1000);
        // Snapshot the initial generator in this isolated fixture, not a rolled candidate.
        Random.pushGenerator(seed);
        return book;
    }

    @Test public void cancellingSongAimDoesNotUndoTheFirstCostOrAdvanceTheScheduler() {
        for (int seat=0;seat<2;seat++) {
            try (CoopSession game=open(seat)) {
                stage(game,seat,"readingsonghit");
                Hero hero=game.hero(seat);
                long turn=game.turn();
                assertTrue(step(game,SCROLL_CANCEL,0,null));
                assertEquals(0,hero.belongings.getItem(UnstableSpellbook.class).charges());
                assertFalse(new ScrollOfLullaby().isKnown());
                assertEquals(turn,game.turn());
                assertNull(game.reading(seat));
            }
            try (CoopSession game=open(seat)) {
                Hero hero=game.hero(seat);
                Scroll page=new ScrollOfSirensSong();
                MultiAlchemyTest.pick(game,seat,page.quantity(2));
                long turn=game.turn();
                for (int i=0;i<2;i++) {
                    assertTrue(step(game,READ_SCROLL,0,page));
                    assertTrue(step(game,SCROLL_CANCEL,0,null));
                    assertEquals(turn,game.turn());
                    assertEquals(1,page.quantity());
                    assertTrue(page.isKnown());
                }
            }
        }
    }

    @Test public void songKeepsChargesAndTargetsOnlyTheReadersViewAcrossRestore() throws Exception {
        for (int seat=0; seat<2; seat++) for (boolean anonymous:new boolean[]{true,false}) {
            Bundle pending,done;
            int target,secondary;
            try (CoopSession game=open(seat)) {
                Hero hero=game.hero(seat);
                if (anonymous) {
                    UnstableSpellbook book=prepareDraw(game,seat,ScrollOfLullaby.class);
                    try { assertTrue(step(game,BOOK_READ,0,book)); } finally { Random.popGenerator(); }
                    assertTrue(step(game,BOOK_CHOOSE,1,null));
                    assertEquals(0,book.charges());
                    assertNull(hero.belongings.getItem(Scroll.class));
                } else {
                    Scroll page=new ScrollOfSirensSong();
                    MultiAlchemyTest.pick(game,seat,page.quantity(2));
                    assertFalse(page.isKnown());
                    assertTrue(step(game,READ_SCROLL,0,page));
                    assertTrue(page.isKnown());
                    assertEquals(1,page.quantity());
                }
                var other=new com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat();
                other.pos=hero.pos-3;
                GameScene.add(other,2000);
                game.observe(seat);
                target=Actor.findChar(hero.pos+3).id();
                secondary=other.id();
                assertTrue(game.reading(seat).aiming());
                assertFalse(step(game,SCROLL_AIM,game.hero(1-seat).pos,null));
                assertFalse(step(game,SCROLL_TARGET,0,hero.belongings.weapon()));
                assertFalse(ProjectionChecks.decodedSeat(game,1-seat).source.rows.containsKey("scrollaim"));
                pending=game.checkpoint();
            }
            try (CoopSession game=CoopSession.restore(pending)) {
                Hero hero=game.hero(seat);
                assertEquals(anonymous?"ANONYMOUS":"CONSUMED",game.reading(seat).phase());
                assertTrue(ProjectionChecks.decodedSeat(game,seat).source.rows.containsKey("songtarget"+(hero.pos+3)));
                assertTrue(step(game,SCROLL_AIM,hero.pos+3,null));
                assertNull(game.reading(seat));
                assertFalse(step(game,SCROLL_AIM,hero.pos+3,null));
                if (anonymous) {
                    assertEquals(0,hero.belongings.getItem(UnstableSpellbook.class).charges());
                    assertFalse(new ScrollOfLullaby().isKnown());
                } else assertEquals(1,hero.belongings.getItem(ScrollOfSirensSong.class).quantity());
                done=game.checkpoint();
            }
            try (CoopSession game=CoopSession.restore(done)) {
                var ally=(com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat)Actor.findById(target);
                var charmed=(com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat)Actor.findById(secondary);
                assertNotNull(ally.buff(ScrollOfSirensSong.Enthralled.class));
                assertEquals(game.hero(seat).id(),charmed.buff(Charm.class).object);
                assertNull(game.hero(1-seat).buff(Charm.class));
            }
        }
    }

    private static void drawRemove(CoopSession game, int seat) {
        UnstableSpellbook book=prepareDraw(game,seat);
        try { assertTrue(step(game,BOOK_READ,0,book)); } finally { Random.popGenerator(); }
        assertEquals("CHOICE",game.reading(seat).phase());
        assertEquals(1,book.charges());
        assertFalse(step(game,SCROLL_CANCEL,0,null));
        assertFalse(step(game,BOOK_READ,0,book));

    }

    @Test public void bookChoiceAndAnonymousCancelOrTargetSurviveReopen() throws Exception {
        for (int seat=0; seat<2; seat++) for (int outcome=0; outcome<3; outcome++) {
            Bundle save;
            try (CoopSession game=open(seat)) {
                drawRemove(game,seat);
                assertTrue(ProjectionChecks.decodedSeat(game,seat).source.rows.get("scrollkey").endsWith("scrollofremovecurse"));
                assertNull(ProjectionChecks.decodedSeat(game,1-seat).source.rows.get("scrollkey"));
                save=game.checkpoint();
            }
            try (CoopSession game=CoopSession.restore(save)) {
                Hero hero=game.hero(seat);
                assertEquals("CHOICE",game.reading(seat).phase());
                assertTrue(step(game,BOOK_CHOOSE,outcome==2?1:0,null));
                assertEquals(outcome==2?0:1,hero.belongings.getItem(UnstableSpellbook.class).charges());
                assertFalse(new ScrollOfRemoveCurse().isKnown());
                if (outcome==2) {
                    assertNotNull(hero.buff(MagicImmune.class));
                    continue;
                }
                assertEquals("ANONYMOUS",game.reading(seat).phase());
                save=game.checkpoint();
            }
            try (CoopSession game=CoopSession.restore(save)) {
                Hero hero=game.hero(seat);
                hero.belongings.weapon().cursed=true;
                long turn=game.turn();
                assertTrue(step(game,outcome==0?SCROLL_CANCEL:SCROLL_TARGET,0,outcome==0?null:hero.belongings.weapon()));
                assertTrue(game.turn()>turn);
                assertEquals(outcome==0,hero.belongings.weapon().cursed);
                assertFalse(new ScrollOfRemoveCurse().isKnown());
                assertEquals(1,hero.belongings.getItem(UnstableSpellbook.class).charges());
            }
        }
    }
}
