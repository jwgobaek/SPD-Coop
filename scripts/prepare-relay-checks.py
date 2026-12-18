#!/usr/bin/env python3
"""Emit isolated reader diagnostics or a trial registry outside a pinned game tree."""
from pathlib import Path
import argparse

PACKAGE = "com.shatteredpixel.shatteredpixeldungeon"
SOURCES = Path("core/src/main/java") / PACKAGE.replace(".", "/")


def inject(source, marker, addition):
    if source.count(marker) != 1:
        raise ValueError("expected exactly one " + marker)
    return source.replace(marker, marker + "\n" + addition)


def reader(source):
    source = inject(source, 'knowledge(i).load(b.getBundle("sight"+i));',
                    '            SightStages.capture(this,i,"S1");')
    block = "h.ready=i==activeSeat;\n            level.updateFieldOfView(h,h.fieldOfView);"
    if source.count(block+"\n            observe(i);") != 1:
        raise ValueError("unexpected restore sequence")
    source = inject(source, block, '            SightStages.capture(this,i,"S2");')
    return inject(source, 'SightStages.capture(this,i,"S2");\n            observe(i);',
                  '            SightStages.capture(this,i,"S3");')


def registry(source):
    candidates = (
        ("KINETIC", "BODY", "weapon.enchantments.Kinetic"),
        ("SHOCKING", "BODY", "weapon.enchantments.Shocking"),
        ("CHAINS", "SPIRIT", "artifacts.EtherealChains"),
        ("TALISMAN", "SPIRIT", "artifacts.TalismanOfForesight")
    )
    lines = [f"        {name}(-{number}, Talent.{form}_FORM, {PACKAGE}.items.{kind}.class),"
             for number, (name, form, kind) in enumerate(candidates, 701)]
    return inject(source, "public enum Choice {", "\n".join(lines))


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("mode", choices=["sight", "forms"])
    p.add_argument("game", type=Path)
    p.add_argument("output", type=Path)
    a = p.parse_args()
    if a.game.resolve() in a.output.resolve().parents or a.game.resolve() == a.output.resolve():
        p.error("keep generated test sources outside the game tree")
    filename, prepare = (("CoopSession.java", reader) if a.mode=="sight"
                         else ("TrinityDiscoveries.java", registry))
    result = prepare((a.game/SOURCES/filename).read_text())
    a.output.mkdir(parents=True, exist_ok=True)
    with (a.output/filename).open("x") as f:
        f.write(result)
