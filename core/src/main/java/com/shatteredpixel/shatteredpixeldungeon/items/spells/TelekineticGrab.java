/*
 * Pixel Dungeon
 * Copyright (C) 2012-2015 Oleg Dolya
 *
 * Shattered Pixel Dungeon
 * Copyright (C) 2014-2026 Evan Debenham
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>
 */

package com.shatteredpixel.shatteredpixeldungeon.items.spells;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.PinCushion;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.DwarfKing;
import com.shatteredpixel.shatteredpixeldungeon.effects.MagicMissile;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.LiquidMetal;
import com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.watabou.noosa.audio.Sample;
import com.watabou.utils.Callback;
import com.shatteredpixel.shatteredpixeldungeon.CoopSession;
import com.shatteredpixel.shatteredpixeldungeon.CoopAlchemy;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Invisibility;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.watabou.utils.Random;

public class TelekineticGrab extends TargetedSpell {

	{
		image = ItemSpriteSheet.TELE_GRAB;

		talentChance = 1/(float)Recipe.OUT_QUANTITY;
	}

	@Override
	protected void fx(Ballistica bolt, Callback callback) {
		MagicMissile.boltFromChar( curUser.sprite.parent,
				MagicMissile.BEACON,
				curUser.sprite,
				bolt.collisionPos,
				callback);
		Sample.INSTANCE.play( Assets.Sounds.ZAP );
	}

	@Override
	protected float timeToCast() {
		//time is processed in the spell's logic, as it relates to items picked up
		return 0;
	}

	@Override
	protected void affectTarget(Ballistica bolt, Hero hero) {
		retrieve(bolt,hero);
		onSpellused();
	}

	private static boolean eligible(Hero user,Item item) {
		return Dungeon.coop.ownership.allowed(item,Dungeon.coop.playerOf(user))
				&& (CoopSession.basicMissile(item) || CoopSession.basicFood(item)
				|| item instanceof LiquidMetal || CoopAlchemy.isSeed(item));
	}

	public boolean useFor(Hero hero,int cell) {
		if (Dungeon.coop==null || hero.buff(MagicImmune.class)!=null || !Dungeon.level.insideMap(cell)
				|| !Dungeon.coop.knowledge(hero).visible(cell)) return false;
		Ballistica bolt=new Ballistica(hero.pos,cell,collisionProperties);
		// Only direct, observed targets. Validate the entire batch, including hidden
		// lower heap entries, before the first grabOne or doPickUp can mutate it.
		if (bolt.collisionPos!=cell || !CoopSession.supportedLanding(cell)) return false;
		Char target=Actor.findChar(cell);
		Heap heap=Dungeon.level.heaps.get(cell);
		if (heap!=null && (heap.hidden || heap.type!=Heap.Type.HEAP)) return false;
		if (target!=null) {
			if (target.alignment!=Char.Alignment.ENEMY || target.invisible>0 || !target.isAlive()) return false;
			PinCushion pins=target.buff(PinCushion.class);
			if (pins==null || pins.getStuckItems().isEmpty()) return false;
			for (Item item:pins.getStuckItems()) if (!eligible(hero,item)) return false;
		} else {
			// Do not probe the unseen cell behind a solid throne.
			if (Dungeon.level.solid[cell] || heap==null || heap.isEmpty()) return false;
			for (Item item:heap.items) if (!eligible(hero,item)) return false;
		}
		retrieve(bolt,hero);
		if (detach(hero.belongings.backpack)==null) throw new IllegalStateException("Missing grab spell");
		Invisibility.dispel(hero);
		hero.spendAndNext(timeToCast());
		if (Random.Float()<talentChance) Talent.onScrollUsed(hero,hero.pos,talentFactor,getClass());
		return true;
	}

	private void retrieve(Ballistica bolt, Hero hero) {
		Char ch = Actor.findChar(bolt.collisionPos);

		//special logic for DK when he is on his throne
		if (Dungeon.coop == null && ch == null && bolt.path.size() > bolt.dist+1){
			ch = Actor.findChar(bolt.path.get(bolt.dist+1));
			if (!(ch instanceof DwarfKing && Dungeon.level.solid[ch.pos])){
				ch = null;
			}
		}

		float totalpickupTime = 0;

		if (ch != null && ch.buff(PinCushion.class) != null){

			while (ch.buff(PinCushion.class) != null) {
				Item item = ch.buff(PinCushion.class).grabOne();

				if (item.doPickUp(hero, ch.pos)) {
					totalpickupTime += item.pickupDelay();
					GLog.i( Messages.capitalize(Messages.get(hero, "you_now_have", item.name())) );

				} else {
					GLog.w(Messages.get(this, "cant_grab"));
					Heap dropped=Dungeon.level.drop(item,ch.pos);
					if (dropped.sprite!=null) dropped.sprite.drop();
					break;
				}

			}

			//casting the spell takes at most 1 turn
			if (totalpickupTime > 1){
				hero.spend(-(totalpickupTime-1));
			}

		} else if (Dungeon.level.heaps.get(bolt.collisionPos) != null){

			Heap h = Dungeon.level.heaps.get(bolt.collisionPos);

			if (h.type != Heap.Type.HEAP){
				GLog.w(Messages.get(this, "cant_grab"));
				hero.spend(Actor.TICK);
				if (h.sprite!=null) h.sprite.drop();
			} else {

				while (!h.isEmpty()) {
					Item item = h.peek();
					if (item.doPickUp(hero, h.pos)) {
						h.pickUp();
						totalpickupTime += item.pickupDelay();
						GLog.i(Messages.capitalize(Messages.get(hero, "you_now_have", item.name())));

					} else {
						GLog.w(Messages.get(this, "cant_grab"));
						if (h.sprite!=null) h.sprite.drop();
						break;
					}
				}

				//casting the spell takes at most 1 turn
				if (totalpickupTime > 1) {
					hero.spend(-(totalpickupTime - 1));
				}
			}

		} else {
			GLog.w(Messages.get(this, "no_target"));
			hero.spend(Actor.TICK);
		}

	}

	@Override
	public int value() {
		return (int)(50 * (quantity/(float)Recipe.OUT_QUANTITY));
	}

	@Override
	public int energyVal() {
		return (int)(10 * (quantity/(float)Recipe.OUT_QUANTITY));
	}

	public static class Recipe extends com.shatteredpixel.shatteredpixeldungeon.items.Recipe.SimpleRecipe {

		private static final int OUT_QUANTITY = 8;

		{
			inputs =  new Class[]{LiquidMetal.class};
			inQuantity = new int[]{10};

			cost = 10;

			output = TelekineticGrab.class;
			outQuantity = OUT_QUANTITY;
		}

	}

}
