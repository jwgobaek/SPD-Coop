#!/usr/bin/env python3
"""Build a source inventory. Registration and isolated draws do not prove release coverage."""
import argparse
import csv
from pathlib import Path
import re
from collections import Counter

ROOT = Path(__file__).resolve().parents[1]
CORE = ROOT / 'core/src/main/java/com/shatteredpixel/shatteredpixeldungeon'
ITEMS = CORE / 'items'


def save(path, fields, rows):
    with path.open('x', newline='', encoding='utf-8') as stream:
        writer = csv.writer(stream, delimiter='\t')
        writer.writerow(fields.split())
        writer.writerows(rows)


def trinity():
    source = (CORE / 'TrinityDiscoveries.java').read_text()
    registration = {(form.title(), item.split('.')[-1]): code
                    for code, form, item in re.findall(
                        r'([A-Z_]+)\(-\d+, Talent\.(\w+)_FORM, ([\w.]+)\.class\)', source)}
    with (ROOT / 'docs/coop/trinity-discovery-forms.tsv').open() as stream:
        candidates = list(csv.DictReader(stream, delimiter='\t'))
    rows = []
    for row in candidates:
        key = (row['form'], row['original_candidate'])
        rows.append([*key, row['catalog'], registration.pop(key, 'UNSUPPORTED')])
    if registration or len(rows) != 113:
        raise ValueError(('Trinity catalog drift', registration))
    print('Trinity registered', Counter(r[0] for r in rows if r[3] != 'UNSUPPORTED'))
    return rows


def random_effects():
    spell = (ITEMS / 'spells/UnstableSpell.java').read_text()
    weights = re.findall(r'scrollChances.put\( (\w+).class,\s+(\d+)f ', spell)
    rows = []
    for candidate, weight in weights:
        contexts = [pool for pool in ['combatScrolls', 'nonCombatScrolls']
                    if f'{pool}.add( {candidate}.class ' in spell]
        rows.append(['UnstableSpell', candidate, weight, ','.join(contexts), '-',
                     'ISOLATED_EFFECT' if candidate in ('ScrollOfRecharging','ScrollOfTerror','ScrollOfRetribution','ScrollOfLullaby','ScrollOfRage') else 'NOT_VERIFIED'])
    cursed = (ITEMS / 'wands/CursedWand.java').read_text()
    chances = re.search(r'EFFECT_CAT_CHANCES = new float\[\]\{([\d, ]+)\}', cursed)
    groups = ['COMMON', 'UNCOMMON', 'RARE', 'VERY_RARE']
    category = dict(zip(groups, map(int, chances[1].split(','))))
    effects = re.findall(r'(\w+)_EFFECTS.add\(new (\w+)\(\)\)', cursed)
    sizes = Counter(group for group, _ in effects)
    if len(weights) != 11 or len(category) != 4 or set(sizes) != set(groups):
        raise ValueError('Inspect changed random pools')
    for group, candidate in effects:
        rows.append(['WildEnergy', candidate, category[group], group, sizes[group],
                     'ISOLATED_EFFECT' if candidate in ('SpawnRegrowth','SelfOoze','Alarm','MassInvuln','RandomGas','BurnAndFreeze','Levitate') else 'NOT_VERIFIED'])
    return rows


def weapons():
    groups = {
        'Cleave': 'WornShortsword Shortsword Sword Longsword Greatsword',
        'Lunge': 'Rapier Katana', 'DefensiveStance': 'Quarterstaff', 'Guard': 'RoundShield Greatshield',
        'ChargedShot': 'Crossbow', 'Sneak': 'Dirk Dagger AssassinsBlade', 'Harvest': 'Sickle WarScythe',
        'HeavyBlow': 'HandAxe Cudgel Mace BattleAxe WarHammer', 'Spike': 'Spear Glaive',
        'SwordDance': 'Scimitar', 'ComboStrike': 'Gloves Sai Gauntlet', 'Retribution': 'Greataxe',
        'RunicSlash': 'RunicBlade', 'Lash': 'Whip', 'Spin': 'Flail',
    }
    mapping = {item: skill for skill, names in groups.items() for item in names.split()}
    files = {p.stem for p in (ITEMS / 'weapon/melee').glob('*.java')
             if re.search(r'^public class ', p.read_text(), re.M)}
    files.discard('MeleeWeapon')
    if set(mapping) | {'MagesStaff'} != files:
        raise ValueError(('Inspect melee roster', files.symmetric_difference(mapping)))
    return [(name, mapping.get(name, 'NOT_COVERED'),
             'UNENCHANTED_ONLY' if name in ('Flail', 'Whip') else '-') for name in sorted(files)]


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('out', type=Path)
    dest = parser.parse_args().out
    dest.mkdir(parents=True, exist_ok=True)
    forms, spells, melee = trinity(), random_effects(), weapons()
    save(dest/'trinity67.tsv', 'form original catalog registered', forms)
    save(dest/'random67.tsv', 'spell draw raw_weight pool_or_context pool_size sample', spells)
    save(dest/'melee67.tsv', 'weapon skill restriction', melee)
