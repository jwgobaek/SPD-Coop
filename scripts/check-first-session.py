"""Smoke-test a normal first room and a cold restart on IPv4 loopback only."""
import argparse
import os
from pathlib import Path
import subprocess
import tempfile

SCRIPTS = Path(__file__).resolve().parent
ASSETS = SCRIPTS.parent / "core/src/main/assets"
CHECK = "com.shatteredpixel.shatteredpixeldungeon.FirstSession"


def run(cp):
    with tempfile.TemporaryDirectory(prefix="first-session-") as temp:
        root = Path(temp).resolve()
        subprocess.run(["javac", "--release", "11", "-cp", cp, "-d", root,
                        SCRIPTS / "verification/FirstSession.java"], check=True)
        for resume in ("false", "true"):
            sync = root / resume
            sync.mkdir()
            children = []
            try:
                for seat in ("0", "1"):
                    home = root / seat
                    home.mkdir(exist_ok=True)
                    children.append(subprocess.Popen([
                        "java", "-Xmx384m", f"-Duser.home={home}", f"-Djava.io.tmpdir={home}",
                        f"-Dcheck.seat={seat}", f"-Dcheck.resume={resume}", f"-Dcheck.sync={sync}",
                        "-cp", str(root) + os.pathsep + cp, "org.junit.runner.JUnitCore", CHECK
                    ], cwd=ASSETS))
                if any(p.wait(timeout=60) for p in children):
                    raise SystemExit("First session check failed")
            finally:
                for p in children:
                    if p.poll() is None:
                        p.kill()
                    p.wait()
    print("PASS: two fresh seats, save, cold resume and both follow-up actions")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("classpath", help="absolute :core:coopTestClasspath output")
    run(parser.parse_args().classpath)
