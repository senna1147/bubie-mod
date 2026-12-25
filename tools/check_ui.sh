#!/bin/sh
# Plays the scenes of the mockups with the real scripts, draws them and checks them (see check_screens.py).
#   tools/check_ui.sh out-folder [bedrock-samples] [font.woff] [spare-font.ttf]
set -e
cd "$(dirname "$0")/.."
mkdir -p "$1"
node --import ./tests/sim/register.mjs tools/dump_screens.mjs "$1/scenes.json"
python3 tools/check_screens.py "$1/scenes.json" "$1" ${2:+--samples "$2"} ${3:+--font "$3"} ${4:+--spare "$4"}
