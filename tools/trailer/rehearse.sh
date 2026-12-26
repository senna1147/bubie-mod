#!/bin/bash
# rehearse.sh <server folder> <seed>: builds the trailer's set on a Bedrock server in a new world, plays every shot with a
# stand-in for the player and leaves the log in <server folder>/trailer.log and the world in worlds/trailer.
set -e
here=$(cd "$(dirname "$0")" && pwd); root=$here/../..; s=$1
rm -rf "$s/worlds/trailer" "$s/behavior_packs/bubie_trailer"
mkdir -p "$s/worlds/trailer" "$s/behavior_packs/bubie_trailer/scripts"
cp -r "$root"/packs/Bubie_BP/. "$s/behavior_packs/bubie_trailer/"; rm -rf "$s/behavior_packs/bubie_trailer/scripts"/*
cd "$root" && npx --yes esbuild tools/trailer/main.js --bundle --format=esm --charset=utf8 --log-level=error --external:@minecraft/server --external:@minecraft/server-ui --outfile="$s/behavior_packs/bubie_trailer/scripts/main.js"
python3 - "$s" "$2" <<'P'
import json, sys
s, seed = sys.argv[1:]
f = s + "/behavior_packs/bubie_trailer/manifest.json"
m = json.load(open(f)); m["dependencies"] = [d for d in m["dependencies"] if "module_name" in d]; json.dump(m, open(f, "w"))
json.dump([{"pack_id": m["header"]["uuid"], "version": m["header"]["version"]}], open(s + "/worlds/trailer/world_behavior_packs.json", "w"))
want = {"level-name": "trailer", "level-seed": seed, "allow-cheats": "true", "content-log-console-output-enabled": "true", "tick-distance": "4"}
p = s + "/server.properties"
keep = [l for l in open(p).read().split("\n") if l.split("=")[0] not in want]
open(p, "w").write("\n".join(keep + [f"{k}={v}" for k, v in want.items()]) + "\n")
P
cd "$s"; mkfifo -m 600 in.$$; (LD_LIBRARY_PATH=. timeout 700 ./bedrock_server < in.$$ > trailer.log 2>&1 &) ; exec 3> in.$$; rm in.$$
for i in $(seq 650); do sleep 1; grep -q '\[TR\] END' trailer.log && break; done
echo stop >&3; sleep 6; exec 3>&-
grep -hE 'SPOT|spot|BROKE|ERROR' trailer.log | cut -c1-400
