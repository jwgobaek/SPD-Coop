#!/usr/bin/env python3
"""Compare complete checkpoints produced by RecoveryPasses, including both seat maps."""
from collections import Counter
import argparse
import csv
import gzip
import hashlib
import json
from pathlib import Path
import runpy

compare = runpy.run_path(str(Path(__file__).with_name("check-campaign-saves.py")))["compare"]


def load(path):
    data = json.loads(gzip.decompress(path.read_bytes()))
    normalized = json.dumps(data, sort_keys=True, ensure_ascii=False, separators=(",", ":")).encode()
    return data, hashlib.sha256(normalized).hexdigest()


def audit(root, results, baseline, destination):
    with baseline.open() as stream:
        expected = {row["group"]+"/"+row["file"]: row["sha256"]
                    for row in csv.DictReader(stream, delimiter="\t")}
    paths = (results/"inputs.txt").read_text().splitlines()
    assert len(paths) == len(set(paths)) and set(expected) <= set(paths)
    for stage in ("first", "second"):
        messages = (results/(stage+".log")).read_text().splitlines()
        assert Counter(x[5:] for x in messages if x.startswith("PASS ")) == Counter(paths)
    stats = Counter()
    with destination.open("x") as stream:
        writer = csv.writer(stream, delimiter="\t", lineterminator="\n")
        writer.writerow("group file sha256 origin schema read firstEqual secondEqual waitApplied initial first second afterWait firstDiff secondDiff".split())
        for path in paths:
            group, name = path.rsplit("/", 1)
            source = root/path
            raw = hashlib.sha256(source.read_bytes()).hexdigest()
            if path in expected:
                assert raw == expected[path], path
            origin = "SYNC68 matrix" if path in expected else "pinned writer 68" if group.endswith("writer68") else "additional archived"
            original, a = load(source)
            first, b = load(results/"one"/path)
            second, c = load(results/"two"/path)
            after = results/"wait"/path
            wait = ""
            if after.exists():
                advanced, wait = load(after)
                assert advanced["turn"] == first["turn"]+1
            one, two = compare(original, first), compare(first, second)
            assert bool(one) == (a != b) and bool(two) == (b != c), path
            writer.writerow([group, name, raw, origin, original["schema"], 1, int(a==b), int(b==c),
                             int(bool(wait)), a, b, c, wait, one, two])
            stats[(origin,a==b,b==c,bool(wait))] += 1
    print(len(paths), "read twice", stats)


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__)
    for arg in ("root", "results", "baseline", "destination"):
        p.add_argument(arg, type=Path)
    audit(**vars(p.parse_args()))
