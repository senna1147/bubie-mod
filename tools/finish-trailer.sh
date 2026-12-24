#!/usr/bin/env bash
# DEV ONLY: turns the raw 1080p60 recording from tools/record-trailer.sh into the finished Bubie 3.1.0 trailer:
# - beat-aligned soft dissolves between shots (0.25s)
# - drops Shot 9 (Creeper) and removes the 1-frame glitch at raw frame 2487 (and trailing stopCam frame 2540)
# - animated 3D Minecraft "BUBIE" logo banner: slides smoothly up from bottom, holds 4.0s, pushes briskly down,
#   leaving exactly 10.0s of banner-free finale (DJ 3D headphones + aerial village pull-back) before ending
# - music bed + synthesized Bubie 3.0/3.1 CRT sound effects mixed at exact shot timestamps
set -euo pipefail
cd "$(dirname "$0")/.."
dir=${TRAILER_DIR:-runs/trailer-shaders/trailer}
in="$dir/bubie-trailer.mp4"
music="${1:-run/trailer/music-xmas-chill.mp3}"
banner="${BANNER:-$dir/bubie-banner.png}"
captions_dir="$dir/captions"
sounds="src/main/resources/assets/bubie/sounds"

[ -s "$in" ] || { echo "missing $in (run tools/record-trailer.sh first)"; exit 1; }
[ -s "$music" ] || { echo "missing $music"; exit 1; }
[ -s "$dir/shots.txt" ] || { echo "missing $dir/shots.txt (record again)"; exit 1; }
[ -s "$banner" ] || { echo "missing $banner"; exit 1; }

python3 tools/gen_trailer_captions.py "$captions_dir" >/dev/null

plan=$(python3 - "$dir/shots.txt" "$sounds" "$captions_dir" <<'PY'
import os, sys

marks = [int(x) for x in open(sys.argv[1]).read().split()]
sounds_dir = sys.argv[2]
captions_dir = sys.argv[3]
fps, xfade = 60.0, 0.25
n_raw = len(marks) - 1

# Keep all shots (0..14) for the 9:16 YouTube Shorts / TikTok cut (< 60s).
skip_shots = set()

# Per-shot frame exclusions (empty for fresh recording)
drop_frames = {}

kept = [i for i in range(n_raw) if i not in skip_shots]
parts = []
durs = []

# Pre-compute total trims so we decode [0:v] ONCE via split (much faster!)
trim_specs = []
for idx, raw_i in enumerate(kept):
    a, b = marks[raw_i], marks[raw_i + 1]
    bad = sorted(f for f in drop_frames.get(raw_i, set()) if a <= f < b)
    segs = []
    cur = a
    total_f = 0
    for bf in bad:
        if bf > cur:
            segs.append((cur, bf))
            total_f += bf - cur
        cur = bf + 1
    if b > cur:
        segs.append((cur, b))
        total_f += b - cur
    trim_specs.append((idx, segs))
    durs.append(total_f / fps)

total_trims = sum(len(segs) for _, segs in trim_specs)
split_outs = "".join(f"[v{k}]" for k in range(total_trims))
parts.append(f"[0:v]split={total_trims}{split_outs}")

v_i = 0
for idx, segs in trim_specs:
    if len(segs) == 1:
        sa, sb = segs[0]
        parts.append(f"[v{v_i}]trim=start_frame={sa}:end_frame={sb},setpts=PTS-STARTPTS,settb=1/15360[s{idx}]")
        v_i += 1
    else:
        seg_lbls = []
        for k, (sa, sb) in enumerate(segs):
            lbl = f"s{idx}p{k}"
            parts.append(f"[v{v_i}]trim=start_frame={sa}:end_frame={sb},setpts=PTS-STARTPTS[{lbl}]")
            seg_lbls.append(f"[{lbl}]")
            v_i += 1
        parts.append(f"{''.join(seg_lbls)}concat=n={len(segs)}:v=1:a=0,setpts=PTS-STARTPTS,settb=1/15360[s{idx}]")

starts = {}
last = "s0"
starts[kept[0]] = 0.0
acc = durs[0]
for idx in range(1, len(kept)):
    offset = max(0.0, acc - xfade)
    starts[kept[idx]] = offset
    parts.append(f"[{last}][s{idx}]xfade=transition=fade:duration={xfade}:offset={offset:.3f}[x{idx}]")
    last = f"x{idx}"
    acc = offset + durs[idx]

total = acc
grade = os.environ.get("GRADE", "eq=contrast=1.04:saturation=1.10,unsharp=5:5:0.35,vignette=PI/7")
parts.append(f"[{last}]scale=1080:1920:flags=lanczos,{grade}[graded]")

# Banner timing: ends 8.5s before the video ends (leaving DJ + aerial pull-back banner-free)
# Slide UP (0.45s cubic ease-out) -> Hold (3.60s) -> Slide DOWN (0.38s cubic ease-in)
d_in, d_hold, d_out = 0.45, 3.60, 0.38
t_gone = max(5.0, total - 8.5)
t_out = t_gone - d_out
t_hold = t_out - d_hold
t_in = t_hold - d_in

y_rest = "(H-h)/2"
y_off = "(H+40)"
y_in = f"({y_off}+({y_rest}-{y_off})*(1-pow(1-(t-{t_in:.3f})/{d_in:.3f},3)))"
y_stay = f"({y_rest}+sin((t-{t_hold:.3f})*3.0)*4)"
y_out = f"({y_rest}+({y_off}-{y_rest})*pow((t-{t_out:.3f})/{d_out:.3f},3))"
y_expr = f"if(lt(t,{t_hold:.3f}),{y_in},if(lt(t,{t_out:.3f}),{y_stay},{y_out}))"

f0 = round(total - 1.5, 2)
parts.append("[2:v]scale=960:-1[banner]")
parts.append(
    f"[graded][banner]overlay=x=(W-w)/2:y='{y_expr}':enable='between(t,{t_in:.3f},{t_gone:.3f})':shortest=1[with_banner]"
)

# Short-form animated text callouts (top-center safe zone, below 9:16 status bar)
# (raw_shot_idx_or_tuple, rel_start, rel_end_margin, png_name, y_pos)
caption_specs = [
    (0, 0.25, 0.35, "cap_00.png", 160),
    (1, 0.25, 0.35, "cap_01.png", 160),
    (2, 0.25, 0.35, "cap_02.png", 160),
    (3, 0.25, 0.35, "cap_03.png", 160),
    (4, 0.25, 0.35, "cap_04.png", 160),
    (5, 0.25, 0.35, "cap_05.png", 160),
    (6, 0.25, 0.35, "cap_06.png", 160),
    (7, 0.20, 0.20, "cap_07.png", 230),
    (9, 0.20, 0.25, "cap_09.png", 160),
    (10, 0.20, 0.25, "cap_10.png", 160),
    (11, 0.20, 0.25, "cap_11.png", 160),
    (13, 0.25, 0.35, "cap_13.png", 160),
    (14, 0.20, 0.90, "cap_14.png", 160),
]

cap_inputs = []
cur_v = "with_banner"
inp_idx = 3
for cap_i, (shot_i, rs, re, fname, ypos) in enumerate(caption_specs):
    fpath = os.path.join(captions_dir, fname)
    if shot_i in starts and os.path.isfile(fpath):
        idx_pos = kept.index(shot_i)
        dur_s = durs[idx_pos]
        if shot_i == 7 and 8 in starts:
            dur_s += durs[kept.index(8)] - xfade
        t0 = starts[shot_i] + rs
        t1 = max(t0 + 0.5, starts[shot_i] + dur_s - re)
        cap_inputs.append(fpath)
        nxt_v = f"vc{cap_i}"
        # Smooth cubic ease-out slide-in from y-35 over first 0.25s
        y_anim = f"({ypos}-35*pow(1-min(1,max(0,(t-{t0:.3f})/0.25)),3))"
        parts.append(f"[{cur_v}][{inp_idx}:v]overlay=x=(W-w)/2:y='{y_anim}':enable='between(t,{t0:.3f},{t1:.3f})':shortest=1[{nxt_v}]")
        cur_v = nxt_v
        inp_idx += 1

parts.append(f"[{cur_v}]fade=t=out:st={f0}:d=1.5[v]")

# Synthesized CRT sound effects mapped by RAW shot index
cue_specs = [
    (0, 0.30, "boot.ogg", 0.90),
    (0, 1.60, "chirp_happy_1.ogg", 0.85),
    (1, 0.55, "purr.ogg", 0.90),
    (1, 2.15, "charge.ogg", 0.85),
    (2, 4.75, "chip_install.ogg", 0.85),
    (2, 5.30, "chirp_happy_2.ogg", 0.80),
    (9, 1.10, "purr.ogg", 0.85),
    (10, 1.05, "startle.ogg", 0.95),
    (11, 0.40, "chat_1.ogg", 0.80),
    (11, 1.20, "chat_2.ogg", 0.80),
    (11, 2.00, "chirp_happy_3.ogg", 0.75),
    (12, 0.50, "chirp_idle_1.ogg", 0.70),
]

sfx_inputs = []
sfx_filters = []
sfx_labels = ["[m]"]
for raw_i, rel_t, fname, vol in cue_specs:
    fpath = os.path.join(sounds_dir, fname)
    if raw_i in starts and os.path.isfile(fpath):
        ms = int(round((starts[raw_i] + rel_t) * 1000))
        if ms < int(total * 1000):
            sfx_inputs.append(fpath)
            lbl = f"sf{inp_idx}"
            sfx_filters.append(f"[{inp_idx}:a]aformat=sample_rates=48000:channel_layouts=stereo,volume={vol},adelay={ms}|{ms}[{lbl}]")
            sfx_labels.append(f"[{lbl}]")
            inp_idx += 1

fade_from = round(total - 2.2, 2)
music_f = (
    f"[1:a]atrim=start=0.5,asetpts=PTS-STARTPTS,aformat=sample_rates=48000:channel_layouts=stereo,"
    f"loudnorm=I=-19:TP=-2:LRA=7,volume=0.56,afade=t=in:st=0:d=0.8,afade=t=out:st={fade_from}:d=2.2,atrim=end={total:.3f}[m]"
)
mix_f = f"{''.join(sfx_labels)}amix=inputs={len(sfx_labels)}:duration=first:normalize=0:dropout_transition=0,alimiter=limit=0.95[aout]"

print("TOTAL", f"{total:.3f}")
print("BANNER_WINDOW", f"{t_in:.2f}s -> {t_hold:.2f}s (4.0s hold) -> {t_out:.2f}s -> {t_gone:.2f}s (then {total-t_gone:.2f}s banner-free!)")
print("CAP_LIST", "|".join(cap_inputs))
print("SFX_LIST", "|".join(sfx_inputs))
print("FILTER", ";".join(parts + [music_f] + sfx_filters + [mix_f]))
PY
)

total=$(printf '%s\n' "$plan" | sed -n 's/^TOTAL //p')
banner_win=$(printf '%s\n' "$plan" | sed -n 's/^BANNER_WINDOW //p')
cap_list=$(printf '%s\n' "$plan" | sed -n 's/^CAP_LIST //p')
sfx_list=$(printf '%s\n' "$plan" | sed -n 's/^SFX_LIST //p')
filter=$(printf '%s\n' "$plan" | sed -n 's/^FILTER //p')

echo "Total duration: ${total}s | Banner: ${banner_win}"

extra_inputs=()
if [ -n "$cap_list" ]; then
  IFS='|' read -r -a cap_arr <<< "$cap_list"
  for f in "${cap_arr[@]}"; do
    extra_inputs+=(-loop 1 -i "$f")
  done
fi
if [ -n "$sfx_list" ]; then
  IFS='|' read -r -a sfx_arr <<< "$sfx_list"
  for f in "${sfx_arr[@]}"; do
    extra_inputs+=(-i "$f")
  done
fi

ffmpeg -y -loglevel error \
  -i "$in" -i "$music" -loop 1 -i "$banner" "${extra_inputs[@]}" \
  -filter_complex "$filter" -map "[v]" -map "[aout]" \
  -c:v libx264 -preset medium -crf 19 -pix_fmt yuv420p -c:a aac -b:a 192k -movflags +faststart -r 60 \
  "$dir/bubie-trailer-3.1.0-shorts.mp4"

cp "$dir/bubie-trailer-3.1.0-shorts.mp4" "$dir/bubie-trailer-3.1.0-final.mp4"

echo "done: $dir/bubie-trailer-3.1.0-shorts.mp4"
