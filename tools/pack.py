#!/usr/bin/env python3
"""Zips the two packs into dist/Bubie-Bedrock.mcaddon (what Minecraft opens), after checking them."""
import json
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PACKS = ROOT / "packs"


def main():
    if subprocess.run([sys.executable, str(ROOT / "tools" / "check_packs.py")]).returncode != 0:
        raise SystemExit("not packed: fix the problems above first")
    version = ".".join(str(n) for n in json.loads((PACKS / "Bubie_BP" / "manifest.json").read_text())["header"]["version"])
    out = ROOT / "dist" / "Bubie-Bedrock.mcaddon"
    out.parent.mkdir(exist_ok=True)
    count = 0
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        for pack in ("Bubie_BP", "Bubie_RP"):
            for path in sorted((PACKS / pack).rglob("*")):
                if path.is_file() and not path.name.startswith("."):
                    z.write(path, path.relative_to(PACKS).as_posix())
                    count += 1
    print(f"{out.relative_to(ROOT)} (version {version}): {count} files, {out.stat().st_size / 1024:.0f} KB")


if __name__ == "__main__":
    main()
