#!/bin/bash
# try_world.sh <server folder>: plays dist/Bubie-Trailer.mcworld on a Bedrock server with a simulated player (which needs the
# beta APIs, so only this copy of the world has them switched on).
set -e
here=$(cd "$(dirname "$0")" && pwd); root=$here/../..; s=$(realpath "$1"); w=$s/worlds/trailer
cd "$root"; python3 tools/trailer/make_world.py
rm -rf "$w"; mkdir -p "$w"; python3 -c "import sys,zipfile; zipfile.ZipFile(sys.argv[1]).extractall(sys.argv[2])" dist/Bubie-Trailer.mcworld "$w"
python3 - "$w" <<'P'
import json, struct, sys
w = sys.argv[1]
f = w + "/behavior_packs/bubie_tr/manifest.json"
m = json.load(open(f)); m["dependencies"].append({"module_name": "@minecraft/server-gametest", "version": "1.0.0-beta"}); json.dump(m, open(f, "w"))
d = open(w + "/level.dat", "rb").read()[8:-1]
name = lambda t: struct.pack("<H", len(t)) + t.encode()
d += bytes([10]) + name("experiments") + b"".join(bytes([1]) + name(n) + b"\1" for n in ("gametest", "experiments_ever_used", "saved_with_toggled_experiments")) + b"\0\0"
open(w + "/level.dat", "wb").write(struct.pack("<ii", 10, len(d)) + d)
P
npx --yes esbuild tools/trailer/main_test.js --bundle --format=esm --charset=utf8 --log-level=error --external:@minecraft/* --define:SPOT='{"x":-35,"y":72,"z":-71}' --outfile="$w/behavior_packs/bubie_tr/scripts/main.js"
sed -i 's/^level-name=.*/level-name=trailer/;s/^level-seed=.*/level-seed=99/' "$s/server.properties"
grep -q content-log-console "$s/server.properties" || echo content-log-console-output-enabled=true >> "$s/server.properties"
cd "$s"; mkfifo -m 600 in.$$; (LD_LIBRARY_PATH=. timeout 400 ./bedrock_server < in.$$ > try.log 2>&1 &); exec 3> in.$$; rm in.$$
for i in $(seq 380); do sleep 1; grep -q '\[TR\] END' try.log && break; done
echo stop >&3; sleep 5; exec 3>&-
grep -hE '\[TR\]|ERROR|WARN.*(Script|Pack|Json)|Bubie|experiment' try.log | sort -u | cut -c1-400 | head -40
