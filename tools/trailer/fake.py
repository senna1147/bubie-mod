#!/usr/bin/env python3
"""A stand-in for the phone's recording, to try edit.py: every shot is a flat colour with its name and a clock."""
import re, subprocess, sys
from pathlib import Path
src = (Path(__file__).parent / "director.js").read_text()
shots = [(m[1], int(m[2]) / 20) for m in re.finditer(r'\{ name: "(\w+)", ticks: (\d+)', src)]
parts, f = [], ""
seg = lambda c, d, text: parts.append(f"color=c={c}:s=2340x1080:r=60:d={d}" + (f",drawgrid=w=117:h=108:t=2:c=white@0.25,drawtext=text='{text} %{{pts\\:hms}}':fontsize=70:fontcolor=white:x=(w-tw)/2:y=(h-th)/2" if text else ""))
seg("gray", 4, "waiting")
for i, (n, d) in enumerate(shots):
    seg("0xff00ff", 1.7, None), seg(["0x3a6b35", "0x35506b", "0x6b5235"][i % 3], d, n)
seg("0xff00ff", 1.5, None), seg("gray", 2, "done")
g = ";".join(f"{p}[s{i}]" for i, p in enumerate(parts)) + ";" + "".join(f"[s{i}]" for i in range(len(parts))) + f"concat=n={len(parts)}[o]"
subprocess.run(["ffmpeg", "-v", "error", "-y", "-filter_complex", g, "-map", "[o]", "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p", sys.argv[1]], check=True)
