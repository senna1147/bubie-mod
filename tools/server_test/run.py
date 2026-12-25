#!/usr/bin/env python3
"""Plays selftest.js on a Bedrock Dedicated Server: run.py <server folder> [seconds for the first start]

The server comes from minecraft.net and has its own licence (minecraft.net/eula). This makes a new world "selftest" in
it, puts the behavior pack in with the tests bundled into its script, and starts it twice: to play, and to look at what
was saved. ONLY=guard,miner plays just those scenes (and the crowd). Prints the results; ends with 1 if something failed.
"""
import json
import os
import re
import shutil
import subprocess
import sys
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent
SERVER = Path(sys.argv[1]).resolve()
FIRST = int(sys.argv[2]) if len(sys.argv) > 2 else 1500


def install():
    pack = SERVER / "behavior_packs" / "bubie_selftest"
    world = SERVER / "worlds" / "selftest"
    shutil.rmtree(pack, ignore_errors=True)
    shutil.rmtree(world, ignore_errors=True)
    shutil.copytree(ROOT / "packs" / "Bubie_BP", pack, ignore=shutil.ignore_patterns("scripts"))
    subprocess.run(["npx", "--yes", "esbuild", str(HERE / "all.js"), "--bundle", "--format=esm", "--charset=utf8", "--log-level=error",
                    "--external:@minecraft/server", "--external:@minecraft/server-ui", f"--outfile={pack}/scripts/main.js",
                    "--define:SELFTEST_ONLY=" + json.dumps(os.environ.get("ONLY", ""))], check=True)
    m = json.loads((pack / "manifest.json").read_text())
    m["dependencies"] = [d for d in m["dependencies"] if "module_name" in d]  # there is no resource pack here
    (pack / "manifest.json").write_text(json.dumps(m))
    world.mkdir(parents=True)
    (world / "world_behavior_packs.json").write_text(json.dumps([{"pack_id": m["header"]["uuid"], "version": m["header"]["version"]}]))
    want = {"level-name": "selftest", "allow-cheats": "true", "content-log-console-output-enabled": "true", "tick-distance": "4"}
    props = SERVER / "server.properties"
    keep = [line for line in props.read_text().split("\n") if line.split("=")[0] not in want]
    props.write_text("\n".join(keep + [f"{k}={v}" for k, v in want.items()]) + "\n")


def start(n, seconds):
    path = SERVER / f"selftest{n}.log"
    with path.open("w") as out:
        p = subprocess.Popen(["./bedrock_server"], cwd=SERVER, stdin=subprocess.PIPE, stdout=out, stderr=out, env=dict(os.environ, LD_LIBRARY_PATH="."))
        for _ in range(seconds):
            time.sleep(1)
            if p.poll() is not None or "[TEST] END" in path.read_text(errors="replace"):
                break
        try:
            p.communicate(b"stop\n", timeout=60)
        except (subprocess.TimeoutExpired, BrokenPipeError):
            p.kill()
            print("the server had to be killed")
    text = path.read_text(errors="replace")
    print(f"== start {n}")
    for line in text.split("\n"):
        if re.search(r"\[TEST\]|\[Scripting\]| ERROR\]|\[(Json|Item|Block|Entity|Actor|Recipes?|Molang)[^\]]*\]", line):
            print(re.sub(r"^\[[^\]]*? (INFO|WARN|ERROR)\] *(\[Scripting\] )?(\[TEST\] )?", "", line)[:600])
    return "[TEST] END" in text and "FAIL  " not in text


if __name__ == "__main__":
    install()
    good = start(1, FIRST)
    # after a first start that broke off, the second would play the same scenes again among what they left lying about
    if "[TEST] first start: " in (SERVER / "selftest1.log").read_text(errors="replace"):
        good = start(2, 180) and good
    else:
        good = False
        print("the first start did not get to its end: nothing saved to look at")
    print("all good" if good else "SOMETHING FAILED")
    sys.exit(0 if good else 1)
