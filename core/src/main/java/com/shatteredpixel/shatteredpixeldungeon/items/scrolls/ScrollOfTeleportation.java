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

package com.shatteredpixel.shatteredpixeldungeon.items.scrolls;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Roots;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.effects.CellEmitter;
import com.shatteredpixel.shatteredpixeldungeon.effects.Speck;
import com.shatteredpixel.shatteredpixeldungeon.levels.RegularLevel;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.GatewayTrap;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.TeleportationTrap;
import com.shatteredpixel.shatteredpixeldungeon.plants.Fadeleaf;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.Room;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.quest.vault.treasure.VaultTreasureRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.secret.SecretRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.special.SpecialRoom;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.watabou.noosa.Camera;
import com.watabou.noosa.audio.Sample;
import com.watabou.noosa.tweeners.AlphaTweener;
import com.watabou.utils.BArray;
import com.watabou.utils.PathFinder;
import com.watabou.utils.Point;
import com.watabou.utils.Random;

import java.util.ArrayList;

public class ScrollOfTeleportation extends Scroll {

	{
		icon = ItemSpriteSheet.Icons.SCROLL_TELEPORT;
	}

	@Override
	public void doRead() {

		readFor(curUser);
	}

	public void readFor(Hero reader) {
		detach(reader.belongings.backpack);
		Sample.INSTANCE.play( Assets.Sounds.READ );
		if (teleportPreferringUnseen(reader)) {
			// Another player can receive the next turn. Commit the reader's landing
			// sight now, as in solo play, instead of discovering heaps on reconnect.
			if (Dungeon.coop != null) Dungeon.level.updateFieldOfView(reader, reader.fieldOfView);
			finishReading(reader);
		}
		identify();
	}

	// Inspect all possible final cells without rolling or changing their weights.
	public static boolean safeForParty(Hero hero) {
		return safeLandings(possibleLandings(hero));
	}

	// Phase Shift uses normal respawns, never the reader's unseen-room preference.
	public static boolean safeForShift(Hero caster, Char target) {
		var level = Dungeon.level;
		Class<?> type = level.getClass();
		if (Dungeon.branch != 0 || level.locked || caster.fieldOfView == null
				|| !(type == com.shatteredpixel.shatteredpixeldungeon.levels.SewerLevel.class
				|| type == com.shatteredpixel.shatteredpixeldungeon.levels.PrisonLevel.class
				|| type == com.shatteredpixel.shatteredpixeldungeon.levels.CavesLevel.class
				|| type == com.shatteredpixel.shatteredpixeldungeon.levels.CityLevel.class
				|| type == com.shatteredpixel.shatteredpixeldungeon.levels.HallsLevel.class)) return false;
		return safeLandings(((RegularLevel)level).possibleRespawns(target, caster.fieldOfView));
	}

	private static boolean safeLandings(ArrayList<Integer> cells) {
		for (int pos : cells) {
			if (!com.shatteredpixel.shatteredpixeldungeon.CoopSession.supportedLanding(pos)) return false;
			// A second relocation has different candidates after the first move. A Warden
			// might even change floors. No consent or preflight for that second jump yet.
			if (Dungeon.level.plants.get(pos) instanceof Fadeleaf) return false;
			var trap = Dungeon.level.traps.get(pos);
			if ((trap instanceof TeleportationTrap || trap instanceof GatewayTrap) && trap.active) return false;
		}
		return true;
	}

	static ArrayList<Integer> possibleLandings(Hero hero) {
		if (!(Dungeon.level instanceof RegularLevel) || Dungeon.level.locked) {
			if (Char.hasProp(hero, Char.Property.IMMOVABLE)) return new ArrayList<>();
			return pathableCandidates(hero, true);
		}
		RegularLevel level = (RegularLevel) Dungeon.level;
		ArrayList<Integer> cells = unseenCandidates(level, hero);
		if (cells.isEmpty()) {
			if (Char.hasProp(hero, Char.Property.IMMOVABLE) || hero.isImmune(ScrollOfTeleportation.class)) return cells;
			return level.possibleRespawns(hero);
		}
		for (int i = 0; i < cells.size(); i++) cells.set(i, new Landing(level, cells.get(i)).pos);
		return cells;
	}

	private static boolean visited(Char ch, int cell) {
		return Dungeon.coop != null && ch instanceof Hero
				? Dungeon.coop.knowledge((Hero)ch).visited(cell) : Dungeon.level.visited[cell];
	}
	
	public static boolean teleportToLocation(Char ch, int pos){
		PathFinder.buildDistanceMap(pos, BArray.or(Dungeon.level.passable, Dungeon.level.avoid, null));
		if (PathFinder.distance[ch.pos] == Integer.MAX_VALUE
				|| (!Dungeon.level.passable[pos] && !Dungeon.level.avoid[pos])
				|| (Actor.findChar(pos) != null && Actor.findChar(pos) != ch)){
			if (ch == Dungeon.hero){
				GLog.w( Messages.get(ScrollOfTeleportation.class, "cant_reach") );
			}
			return false;
		}
		
		appear( ch, pos );
		if (Dungeon.coop == null) Dungeon.level.occupyCell( ch );
		Buff.detach(ch, Roots.class);
		if (Dungeon.coop == null && ch == Dungeon.hero) {
			Dungeon.observe();
			GameScene.updateFog();
		}
		return true;
		
	}

	public static boolean teleportChar( Char ch ) {
		return teleportChar( ch, ScrollOfTeleportation.class );
	}

	public static boolean teleportChar( Char ch, Class source ) {
		return teleportChar(ch, source, null);
	}

	public static boolean teleportChar(Char ch, Class source, Hero caster) {

		//in locked levels, we must do a pathfind check, so just default to non-regular level logic
		if (!(Dungeon.level instanceof RegularLevel) || Dungeon.level.locked){
			return teleportInNonRegularLevel( ch, false );
		}

		if (Char.hasProp(ch, Char.Property.IMMOVABLE) || ch.isImmune(source)){
			GLog.w( Messages.get(ScrollOfTeleportation.class, "no_tele") );
			return false;
		}
		
		int count = 20;
		int pos;
		do {
			pos = caster == null ? Dungeon.level.randomRespawnCell( ch )
					: ((RegularLevel)Dungeon.level).randomRespawnCell(ch, caster.fieldOfView);
			if (count-- <= 0) {
				break;
			}
		} while (pos == -1 || Dungeon.level.secret[pos]);
		
		if (pos == -1) {
			
			GLog.w( Messages.get(ScrollOfTeleportation.class, "no_tele") );
			return false;
			
		} else {
			
			appear( ch, pos );
			if (Dungeon.coop == null) Dungeon.level.occupyCell( ch );
			Buff.detach(ch, Roots.class);
			
			if (Dungeon.coop != null && ch instanceof Hero) {
				((Hero)ch).interrupt();
			} else if (ch == Dungeon.hero) {
				GLog.i( Messages.get(ScrollOfTeleportation.class, "tele") );
				
				Dungeon.observe();
				GameScene.updateFog();
				Dungeon.hero.interrupt();
			}
			return true;
			
		}
	}
	
	public static boolean teleportPreferringUnseen( Hero hero ){

		//in locked levels, we must do a pathfind check, so just default to non-regular level logic
		if (!(Dungeon.level instanceof RegularLevel) || Dungeon.level.locked){
			return teleportInNonRegularLevel( hero, true );
		}
		
		RegularLevel level = (RegularLevel) Dungeon.level;
		ArrayList<Integer> candidates = unseenCandidates(level, hero);
		if (candidates.isEmpty()){
			return teleportChar( hero );
		} else {
			Landing destination = new Landing(level, Random.element(candidates));
			int pos = destination.pos;
			int doorPos = destination.doorPos;
			GLog.i( Messages.get(ScrollOfTeleportation.class, "tele") );
			appear( hero, pos );
			if (Dungeon.coop == null) Dungeon.level.occupyCell( hero );
			Buff.detach(hero, Roots.class);
			if (destination.secretDoor && level.map[doorPos] == Terrain.SECRET_DOOR){
				Sample.INSTANCE.play( Assets.Sounds.SECRET );
				int oldValue = Dungeon.level.map[doorPos];
				if (Dungeon.coop == null) GameScene.discoverTile( doorPos, oldValue );
				Dungeon.level.discover( doorPos );
				if (Dungeon.coop == null) ScrollOfMagicMapping.discover( doorPos );
				else Dungeon.coop.knowledge(hero).reveal(level, doorPos);
			}
			if (Dungeon.coop == null) {
				Dungeon.observe();
				GameScene.updateFog();
			}
			return true;
		}

	}

	private static ArrayList<Integer> unseenCandidates(RegularLevel level, Hero hero) {
		ArrayList<Integer> candidates = new ArrayList<>();
		
		for (Room r : level.rooms()){
			if (r instanceof SpecialRoom || r instanceof VaultTreasureRoom){
				int terr;
				boolean locked = false;
				for (Point p : r.getPoints()){
					terr = level.map[level.pointToCell(p)];
					if (terr == Terrain.LOCKED_DOOR || terr == Terrain.CRYSTAL_DOOR || terr == Terrain.BARRICADE){
						locked = true;
						break;
					}
				}
				if (locked){
					continue;
				}
			}
			
			int cell;
			for (Point p : r.charPlaceablePoints(level)){
				cell = level.pointToCell(p);
				if (level.passable[cell] && !visited(hero, cell) && !level.secret[cell] && Actor.findChar(cell) == null){
					candidates.add(cell);
				}
			}
		}
		return candidates;
	}

	private static final class Landing {
		int pos, doorPos = -1;
		boolean secretDoor;

		Landing(RegularLevel level, int pos) {
			this.pos = pos;
			Room room = level.room(pos);
			if (room instanceof SpecialRoom || room instanceof VaultTreasureRoom){
				Room.Door entrance = null;
				if (room instanceof SpecialRoom) entrance = ((SpecialRoom) room).entrance();
				if (room instanceof VaultTreasureRoom) entrance = ((VaultTreasureRoom) room).entrance();
				if (entrance != null){
					doorPos = level.pointToCell(entrance);
					for (int i : PathFinder.NEIGHBOURS8){
						if (!room.inside(level.cellToPoint(doorPos + i))
								&& level.passable[doorPos + i]
								&& Actor.findChar(doorPos + i) == null){
							secretDoor = room instanceof SecretRoom;
							this.pos = doorPos + i;
							break;
						}
					}
				}
			}
		}
	}

	//teleports to a random pathable location on the floor
	//prefers not seen(optional) > not visible > visible
	private static boolean teleportInNonRegularLevel(Char ch, boolean preferNotSeen ){

		if (Char.hasProp(ch, Char.Property.IMMOVABLE)){
			GLog.w( Messages.get(ScrollOfTeleportation.class, "no_tele") );
			return false;
		}

		ArrayList<Integer> cells = pathableCandidates(ch, preferNotSeen);
		if (cells.isEmpty()) {
			GLog.w( Messages.get(ScrollOfTeleportation.class, "no_tele") );
			return false;
		}

		int pos = Random.element(cells);
		appear( ch, pos );
		if (Dungeon.coop == null) Dungeon.level.occupyCell( ch );

		Buff.detach(ch, Roots.class);

		if (Dungeon.coop != null && ch instanceof Hero) {
			((Hero)ch).interrupt();
		} else if (ch == Dungeon.hero) {
			GLog.i( Messages.get(ScrollOfTeleportation.class, "tele") );

			Dungeon.observe();
			GameScene.updateFog();
			Dungeon.hero.interrupt();
		}

		return true;

	}

	private static ArrayList<Integer> pathableCandidates(Char ch, boolean preferNotSeen) {
		ArrayList<Integer> visibleValid = new ArrayList<>();
		ArrayList<Integer> notVisibleValid = new ArrayList<>();
		ArrayList<Integer> notSeenValid = new ArrayList<>();

		boolean[] passable = Dungeon.level.passable;

		if (Char.hasProp(ch, Char.Property.LARGE)){
			passable = BArray.and(passable, Dungeon.level.openSpace, null);
		}

		PathFinder.buildDistanceMap(ch.pos, passable);

		for (int i = 0; i < Dungeon.level.length(); i++){
			if (PathFinder.distance[i] < Integer.MAX_VALUE
					&& !Dungeon.level.secret[i]
					&& Actor.findChar(i) == null){
				if (preferNotSeen && !visited(ch, i)){
					notSeenValid.add(i);
				} else if (Dungeon.coop != null && ch instanceof Hero ? Dungeon.coop.knowledge((Hero)ch).visible(i) : Dungeon.level.heroFOV[i]){
					visibleValid.add(i);
				} else {
					notVisibleValid.add(i);
				}
			}
		}
		if (!notSeenValid.isEmpty()) return notSeenValid;
		return notVisibleValid.isEmpty() ? visibleValid : notVisibleValid;
	}

	public static void appear( Char ch, int pos ) {
		if (Dungeon.coop != null) {
			if (!com.shatteredpixel.shatteredpixeldungeon.CoopSession.supportedLanding(pos))
				throw new UnsupportedOperationException("Unsupported teleport landing effect");
			ch.move(pos,false);
			return;
		}

		ch.sprite.interruptMotion();

		if (Dungeon.level.heroFOV[pos] || Dungeon.level.heroFOV[ch.pos]){
			Sample.INSTANCE.play(Assets.Sounds.TELEPORT);
		}

		if (Dungeon.level.heroFOV[ch.pos] && ch != Dungeon.hero ) {
			CellEmitter.get(ch.pos).start(Speck.factory(Speck.LIGHT), 0.2f, 3);
		}

		ch.move( pos, false );
		if (ch.pos == pos) {
			ch.sprite.interruptMotion();
			ch.sprite.place(pos);
		}

		if (ch.invisible == 0) {
			ch.sprite.alpha( 0 );
			ch.sprite.parent.add( new AlphaTweener( ch.sprite, 1, 0.4f ) );
		}

		if (Dungeon.level.heroFOV[pos] || ch == Dungeon.hero ) {
			ch.sprite.emitter().start(Speck.factory(Speck.LIGHT), 0.2f, 3);
		} else {
			if (Camera.main.followTarget() == ch.sprite){
				//clear the follow in this case as the teleport target is going out of vision
				Camera.main.panFollow(null, 5f);
			}
		}
	}

	//just plays the VFX for teleporting, without any position changes, does re-press cells though
	public static void appearVFX( Char ch ){
		if (Dungeon.level.heroFOV[ch.pos]){
			Sample.INSTANCE.play(Assets.Sounds.TELEPORT);
		}

		Dungeon.level.occupyCell(ch);

		if (ch.invisible == 0) {
			ch.sprite.alpha( 0 );
			ch.sprite.parent.add( new AlphaTweener( ch.sprite, 1, 0.4f ) );
		}

		if (Dungeon.level.heroFOV[ch.pos]) {
			ch.sprite.emitter().start(Speck.factory(Speck.LIGHT), 0.2f, 3);
		}
	}
	
	@Override
	public int value() {
		return isKnown() ? 30 * quantity : super.value();
	}
}
