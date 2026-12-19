package com.shatteredpixel.shatteredpixeldungeon;
import com.shatteredpixel.shatteredpixeldungeon.items.*;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.*;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Dagger;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.*;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.UnstableSpell;
import com.watabou.utils.Random;
import static org.junit.Assert.*;
public final class DrawFixture extends HeadlessDungeon {
 public static long prepare(CoopSession game,int seat,String scenario) {
  game.beginElementalTrial();
  var h=game.hero(seat);
  boolean curse=scenario.startsWith("remove"), identify=scenario.startsWith("identify");
  var type=curse?ScrollOfRemoveCurse.class:identify?ScrollOfIdentify.class:ScrollOfTransmutation.class;
  Item target=curse?new Dagger():identify?new PotionOfHaste():new PotionOfHealing();
  if(curse)target.cursed=target.cursedKnown=true;
  assertTrue(target.collect(h.belongings.backpack));
  assertTrue(new UnstableSpell().collect(h.belongings.backpack));
  SewerBeeTest.offer(game,seat);
  Random.pushGenerator(TrialDrawTest.stream(game,seat,type));
  return game.ownership.identity(target);
 }
}
