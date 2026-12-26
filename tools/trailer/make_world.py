#!/usr/bin/env python3
"""Packs the world that films the trailer: make_world.py -> dist/Bubie-Trailer.mcworld

The packs inside are copies of the add-on under ids of their own, so they never mix with an installed Bubie. The ground
is not in the file: the game makes it again from the seed, and the director builds its set there the first time."""
import json, shutil, struct, subprocess, tempfile, time, uuid, zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent
SPOT = {"x": -35, "y": 72, "z": -71}  # where rehearse.sh found its place with seed 1234567

SEED = 1234567


def level_dat():
    """The world's settings, in the game's own format (little-endian NBT behind a version and a length)."""
    byte, num, long, text, ints = 1, 3, 4, 8, 9
    tags = [
        (long, "RandomSeed", SEED), (num, "Generator", 1), (text, "LevelName", "Bubie Trailer"), (num, "GameType", 1), (num, "Difficulty", 2),
        (num, "SpawnX", SPOT["x"]), (num, "SpawnY", SPOT["y"]), (num, "SpawnZ", SPOT["z"] + 12), (long, "Time", 10500), (long, "currentTick", 0),
        (num, "StorageVersion", 10), (num, "NetworkVersion", 2259), (num, "WorldVersion", 1), (num, "Platform", 2), (long, "LastPlayed", int(time.time())),
        (text, "InventoryVersion", "1.26.71"), (ints, "MinimumCompatibleClientVersion", [1, 26, 70, 0, 0]), (ints, "lastOpenedWithVersion", [1, 26, 71, 1, 0]),
        (byte, "cheatsEnabled", 1), (byte, "commandsEnabled", 1), (byte, "hasBeenLoadedInCreative", 1), (byte, "MultiplayerGame", 0), (byte, "LANBroadcast", 0),
        (byte, "domobspawning", 0), (byte, "dodaylightcycle", 0), (byte, "doweathercycle", 0), (byte, "dofiretick", 0), (byte, "sendcommandfeedback", 0),
        (byte, "bonusChestEnabled", 0), (byte, "startWithMapEnabled", 0), (byte, "ForceGameType", 0), (num, "randomtickspeed", 0), (num, "serverChunkTickRange", 4),
        (num, "NetherScale", 8), (num, "LimitedWorldOriginX", SPOT["x"]), (num, "LimitedWorldOriginY", 32767), (num, "LimitedWorldOriginZ", SPOT["z"]),
    ]
    name = lambda t: struct.pack("<H", len(t.encode())) + t.encode()
    pack = {byte: lambda v: struct.pack("<b", v), num: lambda v: struct.pack("<i", v), long: lambda v: struct.pack("<q", v), text: name,
            ints: lambda v: struct.pack("<bi", 3, len(v)) + b"".join(struct.pack("<i", x) for x in v)}
    body = bytes([10]) + name("") + b"".join(bytes([k]) + name(n) + pack[k](v) for k, n, v in tags) + bytes([0])
    return struct.pack("<ii", 10, len(body)) + body


own = lambda name: str(uuid.uuid5(uuid.NAMESPACE_URL, "https://github.com/senna1147/bubie-mod/trailer/" + name))
with tempfile.TemporaryDirectory() as t:
    t = Path(t)
    bp, rp = t / "behavior_packs/bubie_tr", t / "resource_packs/bubie_tr"
    shutil.copytree(ROOT / "packs/Bubie_BP", bp, ignore=shutil.ignore_patterns("scripts"))
    shutil.copytree(ROOT / "packs/Bubie_RP", rp)
    subprocess.run(["npx", "--yes", "esbuild", str(HERE / "main.js"), "--bundle", "--format=esm", "--charset=utf8", "--log-level=error",
                    "--external:@minecraft/server", "--external:@minecraft/server-ui", f"--outfile={bp}/scripts/main.js",
                    "--define:SPOT=" + json.dumps(SPOT)], check=True, cwd=ROOT)
    old = {}
    for kind, d in (("bp", bp), ("rp", rp)):
        m = json.loads((d / "manifest.json").read_text())
        old[m["header"]["uuid"]] = own(kind)
        m["header"]["uuid"], m["header"]["name"] = own(kind), "Bubie Trailer"
        for i, mod in enumerate(m["modules"]):
            mod["uuid"] = own(f"{kind}{i}")
            if mod["type"] == "script":
                mod["entry"] = "scripts/main.js"
        (d / "manifest.json").write_text(json.dumps(m, indent=1))
    for kind, d, name in (("bp", bp, "behavior"), ("rp", rp, "resource")):
        m = json.loads((d / "manifest.json").read_text())
        for dep in m.get("dependencies", []):
            dep["uuid"] = old[dep["uuid"]] if dep.get("uuid") in old else dep.get("uuid")
            if dep["uuid"] is None:
                del dep["uuid"]
        (d / "manifest.json").write_text(json.dumps(m, indent=1))
        (t / f"world_{name}_packs.json").write_text(json.dumps([{"pack_id": own(kind), "version": m["header"]["version"]}]))
    (t / "level.dat").write_bytes(level_dat())
    (t / "levelname.txt").write_text("Bubie Trailer")
    (t / "db").mkdir()
    out = ROOT / "dist/Bubie-Trailer.mcworld"
    out.unlink(missing_ok=True)
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("db/", "")
        for f in sorted(t.rglob("*")):
            if f.is_file():
                z.write(f, f.relative_to(t))
    print(out, out.stat().st_size // 1024, "KB")
