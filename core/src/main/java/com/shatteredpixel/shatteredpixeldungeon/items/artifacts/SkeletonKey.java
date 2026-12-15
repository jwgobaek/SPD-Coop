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

package com.shatteredpixel.shatteredpixeldungeon.items.artifacts;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.CoopSession;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Blob;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Regeneration;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.effects.BlobEmitter;
import com.shatteredpixel.shatteredpixeldungeon.effects.CellEmitter;
import com.shatteredpixel.shatteredpixeldungeon.effects.Speck;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.SpectralWallParticle;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.keys.CrystalKey;
import com.shatteredpixel.shatteredpixeldungeon.items.keys.GoldenKey;
import com.shatteredpixel.shatteredpixeldungeon.items.keys.IronKey;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfEnergy;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfBlastWave;
import com.shatteredpixel.shatteredpixeldungeon.journal.Catalog;
import com.shatteredpixel.shatteredpixeldungeon.journal.Notes;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.CellSelector;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.watabou.noosa.audio.Sample;
import com.watabou.utils.Bundle;
import com.watabou.utils.Callback;
import com.watabou.utils.PathFinder;
import com.watabou.utils.Random;

import java.util.ArrayList;
import java.util.Arrays;

public class SkeletonKey extends Artifact {

	{
		image = ItemSpriteSheet.ARTIFACT_KEY;

		levelCap = 10;

		charge = 3+level()/2;
		partialCharge = 0;
		chargeCap = 3+level()/2;

		defaultAction = AC_INSERT;
	}

	public static final String AC_INSERT = "INSERT";

	@Override
	public ArrayList<String> actions(Hero hero) {
		ArrayList<String> actions = super.actions(hero);
		if (isEquipped(hero)
				&& hero.buff(MagicImmune.class) == null
				&& !cursed) {
			actions.add(AC_INSERT);
		}
		return actions;
	}

	@Override
	public void execute(Hero hero, String action) {
		super.execute(hero, action);

		if (hero.buff(MagicImmune.class) != null) return;

		if (action.equals(AC_INSERT)){

			curUser = hero;

			if (!isEquipped( hero )) {
				GLog.i( Messages.get(Artifact.class, "need_to_equip") );

			} else if (cursed) {
				GLog.w( Messages.get(this, "cursed") );

			} else {
				GameScene.selectCell(targeter);
			}

		}
	}

	//levels when used, with bonus xp for opening locks that could be opened with keys
	public void gainExp( int xpGain ){
		if (level() == levelCap){
			return;
		}

		exp += xpGain;
		if (exp > 4+level()){
			exp -= 4+level();
			upgrade();
			GLog.p(Messages.get(this, "levelup"));
			Catalog.countUse(SkeletonKey.class);
		}

	}

	public CellSelector.Listener targeter = new CellSelector.Listener(){

		@Override
		public void onSelect(Integer target) {

			insert(curUser, target);
		}

		@Override
		public String prompt() {
			return Messages.get(SkeletonKey.class, "prompt");
		}
	};

	public int charges() { return charge; }
	public int capacity() { return chargeCap; }
	public boolean canInsert(Hero owner) {
		return isEquipped(owner) && !cursed && owner.buff(MagicImmune.class) == null;
	}

	public boolean insertForSeat(Hero owner, int cell) {
		if (Dungeon.coop == null || !canInsert(owner) || !Dungeon.level.insideMap(cell)) return false;
		var memory = Dungeon.coop.knowledge(owner);
		if (!memory.visited(cell) && !memory.mapped(cell)) return false;
		if (Dungeon.level.adjacent(cell, owner.pos)) {
			int tile = Dungeon.level.map[cell];
			Heap heap = Dungeon.level.heaps.get(cell);
			if (tile == Terrain.DOOR || tile == Terrain.OPEN_DOOR) {
				Char ch = Actor.findChar(cell);
				// Scattering an owned heap into arbitrary terrain isn't a supported landing.
				if (heap != null || ch != null && (!memory.visible(cell) || ch.invisible > 0
						|| ch.alignment != Char.Alignment.ENEMY || !CoopSession.basicMob(ch))) return false;
			} else if (heap != null && (heap.type == Heap.Type.LOCKED_CHEST || heap.type == Heap.Type.CRYSTAL_CHEST)
					&& (heap.hidden || heap.haunted || Actor.findChar(cell) != null)) return false;
		}
		return insert(owner, cell);
	}

	private boolean safeWall(Hero user, int index, int dir) {
		for (int i = -1; i <= 1; i++) {
			int offset = PathFinder.CIRCLE8[(index+i+8)%8];
			int count = index%2 == 0 && i != 0 ? 2 : 1;
			for (int n = 1; n <= count; n++) {
				int cell = user.pos + offset*n;
				if (!Dungeon.level.insideMap(cell) || Dungeon.level.getTransition(cell) != null) return false;
				Char ch = Actor.findChar(cell);
				if (ch == null) continue;
				if (ch.alignment != Char.Alignment.ENEMY || !CoopSession.basicMob(ch)
						|| !Dungeon.coop.knowledge(user).visible(cell) || ch.invisible > 0
						|| !WandOfBlastWave.safeCoopKnockback(ch, new Ballistica(cell, cell+dir, Ballistica.PROJECTILE), 1)) return false;
			}
		}
		return true;
	}

	private static void operate(Hero user, int cell, Callback complete) {
		if (Dungeon.coop != null) complete.call();
		else {
			user.sprite.operate(cell, complete);
			user.busy();
		}
	}

	// Same native branches for the local selector and a seat-bound host action.
	private boolean insert(final Hero curUser, Integer target) {
		if (target != null && (Dungeon.coop != null || Dungeon.level.visited[target] || Dungeon.level.mapped[target])){

			if (target == curUser.pos){
				GLog.w(Messages.get(SkeletonKey.class, "invalid_target"));
				return false;
			}

			if (Dungeon.level.adjacent(target, curUser.pos)) {
				if (Dungeon.level.map[target] == Terrain.LOCKED_EXIT){
					GLog.w(Messages.get(SkeletonKey.class, "wont_open"));
					return false;
				}
				if (Dungeon.level.map[target] == Terrain.LOCKED_DOOR){
					if (Dungeon.level.locked || Dungeon.branch != 0){
						GLog.w(Messages.get(SkeletonKey.class, "wont_open"));
						return false;
					}
					if (charge < 1){
						GLog.i( Messages.get(SkeletonKey.class, "iron_charges") );
						return false;
					}
					Sample.INSTANCE.play(Assets.Sounds.UNLOCK);
					operate(curUser, target, new Callback() {
						@Override
						public void call() {
							Buff.affect(curUser, KeyReplacementTracker.class).processIronLockOpened();
							Level.set(target, Terrain.DOOR);
							GameScene.updateMap(target);
							charge -= 1;
							gainExp(2 + 1);
							Talent.onArtifactUsed(curUser);
							curUser.spendAndNext(Actor.TICK);
							if (Dungeon.coop == null) curUser.sprite.idle();
						}
					});
					return true;

				} else if (Dungeon.level.map[target] == Terrain.HERO_LKD_DR) {

					Sample.INSTANCE.play(Assets.Sounds.UNLOCK);
					operate(curUser, target, new Callback() {
						@Override
						public void call() {
							Level.set(target, Terrain.DOOR);
							GameScene.updateMap(target);
							//no charge cost, no artifact on-use
							curUser.spendAndNext(Actor.TICK);
							if (Dungeon.coop == null) curUser.sprite.idle();
						}
					});
					return true;
				} else if (Dungeon.level.map[target] == Terrain.CRYSTAL_DOOR) {

					if (charge < 5) {
						GLog.i(Messages.get(SkeletonKey.class, "crystal_charges"));
						return false;
					}
					Sample.INSTANCE.play(Assets.Sounds.UNLOCK);
					operate(curUser, target, new Callback() {
						@Override
						public void call() {
							Buff.affect(curUser, KeyReplacementTracker.class).processCrystalLockOpened();
							Level.set(target, Terrain.EMPTY);
							GameScene.updateMap(target);
							charge -= 5;
							gainExp(2 + 5);
							Talent.onArtifactUsed(curUser);
							Sample.INSTANCE.play(Assets.Sounds.TELEPORT);
							if (Dungeon.coop == null) CellEmitter.get( target ).start( Speck.factory( Speck.DISCOVER ), 0.025f, 20 );
							curUser.spendAndNext(Actor.TICK);
							if (Dungeon.coop == null) curUser.sprite.idle();

							//if there is a distant well landmark above, remove it, as we just opened the door
							Notes.remove(Notes.Landmark.DISTANT_WELL, Dungeon.depth-1);
						}
					});
					return true;
				} else if (Dungeon.level.map[target] == Terrain.DOOR || Dungeon.level.map[target] == Terrain.OPEN_DOOR){

					if (charge < 2) {
						GLog.i(Messages.get(SkeletonKey.class, "lock_charges"));
						return false;
					}

					//attempt to knock back char
					if (Actor.findChar(target) != null){

						Char toMove = Actor.findChar(target);

						int pushCell = -1;

						//try to push to the cell opposite the hero...
						int oppositeCell = target + (target - curUser.pos);
						if (!Dungeon.level.solid[oppositeCell]
								&& Actor.findChar(oppositeCell) == null
								&& (Dungeon.level.openSpace[oppositeCell] || !Char.hasProp(toMove, Char.Property.LARGE))){
							pushCell = oppositeCell;
						} else {
							//otherwise push to the furthest open cell
							for (int i : PathFinder.NEIGHBOURS8) {
								if (!Dungeon.level.solid[target + i]
										&& Actor.findChar(target + i) == null
										&& (Dungeon.level.openSpace[target + i] || !Char.hasProp(toMove, Char.Property.LARGE))
										&& (pushCell == -1 || Dungeon.level.trueDistance(curUser.pos, pushCell) < Dungeon.level.trueDistance(curUser.pos, target + i))) {
									pushCell = target + i;
								}
							}
						}

						if (pushCell != -1 && !Char.hasProp(toMove, Char.Property.IMMOVABLE)){
							Ballistica push = new Ballistica(target, pushCell, Ballistica.PROJECTILE);
							if (Dungeon.coop != null && (toMove.rooted || !WandOfBlastWave.safeCoopKnockback(toMove, push, 1))) return false;
                                WandOfBlastWave.throwChar(toMove, push, 1, false, false, this);
							artifactProc(curUser, toMove, visiblyUpgraded(), 2);
						} else {
							GLog.w(Messages.get(SkeletonKey.class, "lock_no_space"));
							return false;
						}
					}

					Sample.INSTANCE.play(Assets.Sounds.UNLOCK);
					operate(curUser, target, new Callback() {
						@Override
						public void call() {
							Level.set(target, Terrain.HERO_LKD_DR);
							GameScene.updateMap(target);
							charge -= 2;
							gainExp(2);
							Talent.onArtifactUsed(curUser);
							curUser.spendAndNext(Actor.TICK);
							if (Dungeon.coop == null) curUser.sprite.idle();

							//throw items inside the door in random directions
							if (Dungeon.level.heaps.get(target) != null){
								ArrayList<Integer> candidates = new ArrayList<>();
								for (int n : PathFinder.NEIGHBOURS8){
									if (Dungeon.level.passable[target+n]){
										candidates.add(target+n);
									}
								}
								if (!candidates.isEmpty()){
									Heap heap = Dungeon.level.heaps.get(target);
									while (!heap.isEmpty()) {
										Dungeon.level.drop(heap.pickUp(), Random.element(candidates)).sprite.drop(target);
									}
								}
							}
						}
					});
					return true;

				} else if (Dungeon.level.heaps.get(target) != null && Dungeon.level.heaps.get(target).type == Heap.Type.LOCKED_CHEST){
					if (charge < 2) {
						GLog.i(Messages.get(SkeletonKey.class, "gold_charges"));
						return false;
					}
					Sample.INSTANCE.play(Assets.Sounds.UNLOCK);
					operate(curUser, target, new Callback() {
						@Override
						public void call() {
							Buff.affect(curUser, KeyReplacementTracker.class).processGoldLockOpened();
							Dungeon.level.heaps.get(target).open(curUser);
							charge -= 2;
							gainExp(2 + 2);
							Talent.onArtifactUsed(curUser);
							curUser.spendAndNext(Actor.TICK);
							if (Dungeon.coop == null) curUser.sprite.idle();
						}
					});
					return true;

				} else if (Dungeon.level.heaps.get(target) != null && Dungeon.level.heaps.get(target).type == Heap.Type.CRYSTAL_CHEST){
					if (charge < 5) {
						GLog.i(Messages.get(SkeletonKey.class, "crystal_charges"));
						return false;
					}
					Sample.INSTANCE.play(Assets.Sounds.UNLOCK);
					operate(curUser, target, new Callback() {
						@Override
						public void call() {
							Buff.affect(curUser, KeyReplacementTracker.class).processCrystalLockOpened();
							Dungeon.level.heaps.get(target).open(curUser);
							charge -= 5;
							gainExp(2 + 5);
							Talent.onArtifactUsed(curUser);
							curUser.spendAndNext(Actor.TICK);
							if (Dungeon.coop == null) curUser.sprite.idle();
						}
					});
					return true;

				}
			}

			if (charge < 2){
				GLog.i(Messages.get(SkeletonKey.class, "wall_charges"));
				return false;
			}

			int closest = curUser.pos;
			int closestIdx = -1;

			for (int i = 0; i < PathFinder.CIRCLE8.length; i++){
				int ofs = PathFinder.CIRCLE8[i];
				if (Dungeon.level.trueDistance(target, curUser.pos+ofs) < Dungeon.level.trueDistance(target, closest)){
					closest = curUser.pos+ofs;
					closestIdx = i;
				}
			}

			int knockBackDir = PathFinder.CIRCLE8[closestIdx];

			if (Dungeon.level.solid[closest]){
				GLog.w(Messages.get(SkeletonKey.class, "invalid_target"));
				return false;
			}

			if (Dungeon.coop != null && !safeWall(curUser, closestIdx, knockBackDir)) return false;
                int finalClosestIdx = closestIdx;
			Sample.INSTANCE.play(Assets.Sounds.UNLOCK);
			operate(curUser, target, new Callback() {
				@Override
				public void call() {
					placeWall(curUser, curUser.pos+PathFinder.CIRCLE8[finalClosestIdx], knockBackDir);
					placeWall(curUser, curUser.pos+PathFinder.CIRCLE8[(finalClosestIdx +7)%8], knockBackDir);
					placeWall(curUser, curUser.pos+PathFinder.CIRCLE8[(finalClosestIdx +1)%8], knockBackDir);

					//if we're in a diagonal direction
					if (finalClosestIdx % 2 == 0){
						placeWall(curUser, curUser.pos+2*PathFinder.CIRCLE8[(finalClosestIdx +7)%8], knockBackDir);
						placeWall(curUser, curUser.pos+2*PathFinder.CIRCLE8[(finalClosestIdx +1)%8], knockBackDir);
					}

					charge -= 2;
					gainExp(2);

					if (Dungeon.coop == null) Dungeon.observe();
					GameScene.updateFog();
					Sample.INSTANCE.play(Assets.Sounds.TELEPORT);

					Talent.onArtifactUsed(curUser);
					curUser.spendAndNext(Actor.TICK);
					if (Dungeon.coop == null) curUser.sprite.idle();
				}
			});
			return true;

		}

		return false;
	}

	private Bundle savedRecharge;

	@Override
	protected ArtifactBuff passiveBuff() {
		keyRecharge buff = new keyRecharge();
		if (savedRecharge != null) {
			buff.restoreFromBundle(savedRecharge);
			savedRecharge = null;
		}
		return buff;
	}

	@Override
	public void storeInBundle(Bundle bundle) {
		super.storeInBundle(bundle);
		if (Dungeon.coop != null && passiveBuff != null && passiveBuff.target != null) {
			Bundle state = new Bundle();
			passiveBuff.storeInBundle(state);
			bundle.put("coop_recharge", state);
		}
	}

	@Override
	public void restoreFromBundle(Bundle bundle) {
		super.restoreFromBundle(bundle);
		if (Dungeon.coop != null && bundle.contains("coop_recharge"))
			savedRecharge = bundle.getBundle("coop_recharge");
	}

	@Override
	public void charge(Hero target, float amount) {
		if (charge < chargeCap && !cursed && target.buff(MagicImmune.class) == null){
			partialCharge += 0.133f*amount;
			while (partialCharge >= 1){
				partialCharge--;
				charge++;
			}
			if (charge >= chargeCap){
				partialCharge = 0;
			}
			updateQuickslot();
		}
	}

	@Override
	public String desc() {
		String desc = super.desc();

		if ( isEquipped (Dungeon.hero) ){
			if (cursed){
				desc += "\n\n" + Messages.get(this, "desc_cursed");
			} else {
				desc += "\n\n" + Messages.get(this, "desc_worn");
			}
		}

		return desc;
	}

	public class keyRecharge extends ArtifactBuff {
		@Override
		public boolean act() {
			if (charge < chargeCap
					&& !cursed
					&& target.buff(MagicImmune.class) == null
					&& Regeneration.regenOn((Hero)target)) {
				//120 turns to charge at full, 60 turns to charge at 0/8
				float chargeGain = 1 / (120f - (chargeCap - charge)*7.5f);
				chargeGain *= RingOfEnergy.artifactChargeMultiplier(target);
				partialCharge += chargeGain;

				while (partialCharge >= 1) {
					partialCharge --;
					charge ++;

					if (charge == chargeCap){
						partialCharge = 0;
					}
				}
			}

			updateQuickslot();

			spend( TICK );

			return true;
		}
	}

	@Override
	public Item upgrade() {
		chargeCap = 3 + (level()+1)/2;
		return super.upgrade();
	}

	private void placeWall(Hero owner, int pos, int knockbackDIR ){
		Blob wall = Dungeon.level.blobs.get(KeyWall.class);
		if (!Dungeon.level.solid[pos] || (wall != null && wall.cur[pos] > 0)) {
			GameScene.add(Blob.seed(pos, 10, KeyWall.class));

			Char ch = Actor.findChar(pos);
			if (ch != null && ch.alignment == Char.Alignment.ENEMY){
				WandOfBlastWave.throwChar(ch, new Ballistica(pos, pos+knockbackDIR, Ballistica.PROJECTILE), 1, false, false, this);
				artifactProc(owner, ch, visiblyUpgraded(), 2);
			}
		}
	}

	public static class KeyWall extends Blob {

		{
			alwaysVisible = true;
		}

		@Override
		protected void evolve() {

			int cell;
			boolean cellEnded = false;

			Level l = Dungeon.level;
			for (int i = area.left; i < area.right; i++){
				for (int j = area.top; j < area.bottom; j++){
					cell = i + j*l.width();
					off[cell] = cur[cell] > 0 ? cur[cell] - 1 : 0;

					if (cur[cell] > 0 && off[cell] == 0){
						cellEnded = true;
					}

					//caps at 10 turns
					off[cell] = Math.min(off[cell], 9);

					volume += off[cell];

					if (off[cell] == 0 && cur[cell] > 0){
						cellsToFlagUpdate.add(cell);
					}
				}
			}

			if (cellEnded && Dungeon.coop == null){
				Dungeon.observe();
			}
		}

		@Override
		public void seed(Level level, int cell, int amount) {
			super.seed(level, cell, amount);
			level.updateCellFlags(cell);
		}

		@Override
		public void clear(int cell) {
			super.clear(cell);
			if (cur == null) return;
			Dungeon.level.updateCellFlags(cell);
		}

		@Override
		public void fullyClear() {
			super.fullyClear();
			Dungeon.level.buildFlagMaps();
		}

		@Override
		public void onBuildFlagMaps(Level l) {
			if (volume > 0){
				for (int i=0; i < l.length(); i++) {
					onUpdateCellFlags(l, i);
				}
			}
		}

		@Override
		public void onUpdateCellFlags(Level l, int cell) {
			if (volume > 0 && cur[cell] > 0) {
				l.losBlocking[cell] =  true;
				l.solid[cell] = true;
				l.passable[cell] = false;
				l.avoid[cell] = false;
				//openSpace will be updated as part of updating flags in Level
			}
		}

		@Override
		public void use(BlobEmitter emitter) {
			super.use( emitter );
			emitter.pour(SpectralWallParticle.FACTORY, 0.05f );
		}

		@Override
		public String tileDesc() {
			return Messages.get(this, "desc");
		}

	}

	public static class KeyReplacementTracker extends Buff {

		private static final int LAST_DEPTH = 26;
		public int[] ironKeysNeeded, goldenKeysNeeded, crystalKeysNeeded;

		{
			revivePersists = true;
			ironKeysNeeded = new int[LAST_DEPTH + 1];
			Arrays.fill(ironKeysNeeded, -1);
			goldenKeysNeeded = new int[LAST_DEPTH + 1];
			Arrays.fill(goldenKeysNeeded, -1);
			crystalKeysNeeded = new int[LAST_DEPTH + 1];
			Arrays.fill(crystalKeysNeeded, -1);
		}

		// The other seat may have opened a shared lock since the last use.
		public static KeyReplacementTracker forLocks(Hero user) {
			if (Dungeon.coop != null && Dungeon.branch != 0) return null;
			KeyReplacementTracker tracker = user.buff(KeyReplacementTracker.class);
			if (Dungeon.coop != null) {
				if (tracker == null) {
					Hero other = Dungeon.coop.hero(0) == user ? Dungeon.coop.hero(1) : Dungeon.coop.hero(0);
					if (other != null) tracker = other.buff(KeyReplacementTracker.class);
				}
				if (tracker != null) tracker.setupKeysForDepth();
			}
			return tracker;
		}

		public void setupKeysForDepth(){
			if (Dungeon.coop != null && Dungeon.branch != 0) return;
			ironKeysNeeded[Dungeon.depth] = 0;
			goldenKeysNeeded[Dungeon.depth] = 0;
			crystalKeysNeeded[Dungeon.depth] = 0;

			for (Heap h : Dungeon.level.heaps.valueList()){
				if (h.type == Heap.Type.LOCKED_CHEST){
					goldenKeysNeeded[Dungeon.depth]++;
				} else if (h.type == Heap.Type.CRYSTAL_CHEST){
					crystalKeysNeeded[Dungeon.depth]++;
				}
			}

			for (int i = 0; i < Dungeon.level.length(); i++){
				if (Dungeon.level.map[i] == Terrain.LOCKED_DOOR){
					ironKeysNeeded[Dungeon.depth]++;
				} else if (Dungeon.level.map[i] == Terrain.CRYSTAL_DOOR){
					crystalKeysNeeded[Dungeon.depth]++;
				}
			}
		}

		//used if a level was reset, e.g. via unblessed ankh vs. boss
		public void clearDepth(){
			if (Dungeon.coop != null && Dungeon.branch != 0) return;
			ironKeysNeeded[Dungeon.depth] = -1;
			goldenKeysNeeded[Dungeon.depth] = -1;
			crystalKeysNeeded[Dungeon.depth] = -1;
		}

		public void processIronLockOpened(){
			if (Dungeon.coop != null && Dungeon.branch != 0) return;
			if (Dungeon.coop != null || ironKeysNeeded[Dungeon.depth] == -1){
				setupKeysForDepth();
			}
			ironKeysNeeded[Dungeon.depth] -= 1;
			processExcessKeys();
		}

		public void processGoldLockOpened(){
			if (Dungeon.coop != null && Dungeon.branch != 0) return;
			if (Dungeon.coop != null || goldenKeysNeeded[Dungeon.depth] == -1){
				setupKeysForDepth();
			}
			goldenKeysNeeded[Dungeon.depth] -= 1;
			processExcessKeys();
		}

		public void processCrystalLockOpened(){
			if (Dungeon.coop != null && Dungeon.branch != 0) return;
			if (Dungeon.coop != null || crystalKeysNeeded[Dungeon.depth] == -1){
				setupKeysForDepth();
			}
			crystalKeysNeeded[Dungeon.depth] -= 1;
			processExcessKeys();
		}

		public void processExcessKeys(){
			if (Dungeon.coop != null && Dungeon.branch != 0) return;
			int keysNeeded = ironKeysNeeded[Dungeon.depth];
			boolean removed = false;
			if (keysNeeded >= 0) {
				while (Notes.keyCount(new IronKey(Dungeon.depth)) > keysNeeded) {
					Notes.remove(new IronKey(Dungeon.depth));
					removed = true;
				}
			}
			keysNeeded = goldenKeysNeeded[Dungeon.depth];
			if (keysNeeded >= 0) {
				while (Notes.keyCount(new GoldenKey(Dungeon.depth)) > keysNeeded) {
					Notes.remove(new GoldenKey(Dungeon.depth));
					removed = true;
				}
			}
			keysNeeded = crystalKeysNeeded[Dungeon.depth];
			if (keysNeeded >= 0) {
				while (Notes.keyCount(new CrystalKey(Dungeon.depth)) > keysNeeded) {
					Notes.remove(new CrystalKey(Dungeon.depth));
					removed = true;
				}
			}
			if (removed){
				GameScene.updateKeyDisplay();
				GLog.i(Messages.get(SkeletonKey.class, "discard"));
			}
		}

		public static String IRON_NEEDED = "iron_needed";
		public static String GOLDEN_NEEDED = "golden_needed";
		public static String CRYSTAL_NEEDED = "crystal_needed";

		@Override
		public void storeInBundle(Bundle bundle) {
			super.storeInBundle(bundle);
			bundle.put(IRON_NEEDED, ironKeysNeeded);
			bundle.put(GOLDEN_NEEDED, goldenKeysNeeded);
			bundle.put(CRYSTAL_NEEDED, crystalKeysNeeded);
		}

		// Depth is one-based. Old saves end at depth 25. Never index a branch
		// with the lock counts of the main floor at the same depth.
		private static int[] counts(Bundle source, String key, int length) {
			int[] old = source.getBoundedIntArray(key, length, -1, 65536);
			if (length == LAST_DEPTH+1) return old;
			int[] result = Arrays.copyOf(old, LAST_DEPTH+1);
			result[LAST_DEPTH] = -1;
			return result;
		}

		private void loadAll(Bundle bundle, int length) {
			ironKeysNeeded = counts(bundle, IRON_NEEDED, length);
			goldenKeysNeeded = counts(bundle, GOLDEN_NEEDED, length);
			crystalKeysNeeded = counts(bundle, CRYSTAL_NEEDED, length);
		}

		@Override
		public void restoreFromBundle(Bundle bundle) {
			super.restoreFromBundle(bundle);
			try {
				loadAll(bundle, LAST_DEPTH+1);
			} catch (IllegalArgumentException oldOrInvalid) {
				// Only a complete triple from the old writer is a valid migration.
				loadAll(bundle, LAST_DEPTH);
			}
		}

	}
}
