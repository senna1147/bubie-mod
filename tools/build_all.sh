#!/bin/sh
# Rebuilds both packs from the Java mod's assets and the design folder.   tools/build_all.sh /path/to/bubie-mod
set -e
cd "$(dirname "$0")/.."
python3 tools/build_assets.py "$1"
python3 tools/build_rp.py
python3 tools/build_bp.py
python3 tools/build_ui.py "$1"
python3 tools/build_screens.py "$1"
python3 tools/build_extra.py
