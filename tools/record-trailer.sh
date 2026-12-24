#!/usr/bin/env bash
# DEV ONLY: builds the 3.0.0 trailer studio and pipes every 1080p60 frame to ffmpeg (src/dev: TrailerDirector).
# SHADERS=1 (default) records with Iris, Sodium and Complementary Reimagined in runs/trailer-shaders.
# SHADERS=0 records vanilla in run/trailer.
set -euo pipefail
cd "$(dirname "$0")/.."
export JAVA_HOME="${JAVA_HOME:-$HOME/.gradle/jdks/eclipse_adoptium-21-amd64-linux.2}"
command -v ffmpeg >/dev/null || { echo "ffmpeg is needed"; exit 1; }
if [ "${SHADERS:-1}" = 1 ]; then
  task=runTrailerShaders
  game=runs/trailer-shaders
  out=runs/trailer-shaders/trailer
else
  task=runTrailer
  game=run
  out=run/trailer
fi
mkdir -p "$out"
rm -f "$out/bubie-trailer.mp4" "$out/shots.txt"
world="Trailer300-$(date +%H%M%S)"
[ -d "$game/saves/New World" ] || { echo "needs a base world: $game/saves/New World"; exit 1; }
cp -r "$game/saves/New World" "$game/saves/$world"
./gradlew "$task" -PtrailerWorld="$world" 2>&1 | tee "$out/run.log" | grep --line-buffered -E "TRAILER|trailer:|error|FAILED" || true
rm -rf "$game/saves/$world"
[ -s "$out/bubie-trailer.mp4" ] && echo "done: $out/bubie-trailer.mp4" || { echo "no video was written"; exit 1; }
