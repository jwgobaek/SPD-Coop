#!/usr/bin/env python3
"""Join self-reported FD snapshots and the process-lifetime observer. No system-wide scan."""
from collections import Counter, defaultdict
from pathlib import Path
import argparse
import csv
import runpy

states = runpy.run_path(str(Path(__file__).with_name("sample-room-sockets.py")))["STATES"]


def collect(logs, samples, output):
    counters = Counter()
    after = defaultdict(set)
    with output.open("x") as stream:
        write = csv.writer(stream, delimiter="\t", lineterminator="\n").writerow
        write("file pid clock reading phase listener fdCount lanWorkers fd inode protocol localPort state".split())
        for source in logs:
            with source.open() as log:
                for line in log:
                    if not line.startswith("SOCKET "):
                        continue
                    _, pid, tick, phase, port, count, workers, fd, inode, proto, local, state = line.split()
                    if proto.startswith("tcp"):
                        state = states.get(int(state, 16), state)
                    if phase in {"settled","cleanup"}:
                        after[pid].add((inode, proto, state))
                    counters[phase,proto] += 1
                    write([source.name, pid, "monotonic_ns", tick, phase, port, count, workers,
                           fd, inode, proto, local, state])
        if samples:
            with samples.open() as file:
                for row in csv.DictReader(file, delimiter="\t"):
                    write([samples.name,row["pid"],"elapsed_s",row["elapsed_s"],"sample","",row["fd_count"],
                           "",row["fd"],row["inode"],row["protocol"],row["local_port"],row["state"]])
    print("Observed after settling or cleanup", dict(after))
    print("Records by phase and protocol", counters)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    parser.add_argument("logs", type=Path, nargs="+")
    parser.add_argument("--samples", type=Path)
    collect(**vars(parser.parse_args()))
