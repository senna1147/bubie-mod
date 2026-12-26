#!/usr/bin/env python3
"""Cuts the phone's recording into the vertical trailer: edit.py <recording> <out.mp4> [--font minecraft.woff] [--music file]

The recording has every shot between two magenta screens (see director.js). Each cut below names a shot, where in it to
start, how fast to play it and for how many beats (120 a minute). The music is made here, from scratch."""
import argparse, json, math, subprocess, sys, tempfile
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent
SOUNDS = ROOT / "packs/Bubie_RP/sounds/bubie"
W, H, FPS, BEAT, SR = 1080, 1920, 60, 0.5, 44100
SHOTS = ["tree", "turn", "boot", "menu", "farm", "mine", "quarry", "guard", "charge", "outfits", "crowd", "pet"]
TICKS = {"tree": 170, "turn": 90, "boot": 100, "menu": 170, "farm": 130, "mine": 130, "quarry": 130, "guard": 130, "charge": 140, "outfits": 170, "crowd": 200, "pet": 130}
# shot, from (seconds), speed, beats, caption, colour of the caption's light, how it is framed
CUTS = [
    ("tree", 0.3, 1.0, 4, "I don't chop\ntrees anymore.", "amber", "crop"),
    ("turn", 1.15, 1.0, 5, "He does.", "amber", "crop"),
    ("menu", 0.95, 1.0, 2, "Tap.", "cyan", "menu"),
    ("menu", 3.3, 1.0, 2, "Pick a job.", "cyan", "menu"),
    ("menu", 5.8, 1.0, 2, "Pick a job.", "cyan", "menu"),
    ("farm", 1.0, 1.2, 3, "Farms.", "green", "crop"),
    ("mine", 0.8, 1.2, 3, "Mines.", "cyan", "crop"),
    ("quarry", 1.6, 1.4, 3, "Digs.", "amber", "crop"),
    ("guard", 1.0, 1.0, 4, "Protects.", "red", "crop"),
    ("charge", 1.6, 1.4, 3, "Recharges himself.", "green", "crop"),
    ("outfits", 0.05, 2.1, 8, "Make it yours.", "pink", "crop"),
    ("crowd", 0.5, 1.45, 11, "Now imagine 20.", "amber", "crop"),
    ("pet", 0.35, 1.0, 9, None, "amber", "crop"),
]
LIGHT = {"amber": (244, 191, 105), "cyan": (114, 239, 221), "green": (143, 209, 138), "red": (232, 106, 90), "pink": (255, 143, 163)}


def run(*a, **k):
    return subprocess.run([str(x) for x in a], check=True, **k)


def find_shots(src):
    """Where each shot starts and ends, in seconds, from the magenta between them."""
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", str(src), "-vf", f"fps={FPS},scale=32:16:flags=area", "-f", "rawvideo", "-pix_fmt", "rgb24", "-"], check=True, capture_output=True).stdout
    f = np.frombuffer(raw, np.uint8).reshape(-1, 16, 32, 3).astype(int)
    m = f[:, 4:12, 8:24].mean((1, 2))
    mark = (m[:, 0] > 170) & (m[:, 1] < 90) & (m[:, 2] > 170)
    runs, start = [], None
    for i, on in enumerate(list(mark) + [False]):
        if on and start is None:
            start = i
        elif not on and start is not None:
            if i - start >= FPS * 0.4:
                runs.append((start, i))
            start = None
    shots = [(a[1] / FPS, b[0] / FPS) for a, b in zip(runs, runs[1:])]
    print(f"{len(runs)} marks, {len(shots)} shots:", " ".join(f"{b - a:.1f}s" for a, b in shots))
    # a take that was started again leaves shots behind: keep the last whole one
    for k in range(len(shots) - len(SHOTS), -1, -1):
        part = shots[k:k + len(SHOTS)]
        if all(abs((b - a) - TICKS[n] / 20) < 1.5 + TICKS[n] / 60 for n, (a, b) in zip(SHOTS, part)):
            return dict(zip(SHOTS, part))
    sys.exit("The shots do not match the script: was the recording stopped early?")


# ---------------------------------------------------------------------------------------------------- pictures
def font(path, size):
    return ImageFont.truetype(str(path), size)


def plate(path, text, light, size):
    """A caption on a little CRT, like the ones of the Java trailer."""
    f, px = font(path, size), 6
    lines = text.split("\n")
    tw = max(f.getlength(l) for l in lines)
    lh = round(size * 1.12)
    w, h = round((tw + 110) / px) * px, round((lh * len(lines) + 74) / px) * px
    im = Image.new("RGBA", (w + 24, h + 30), (0, 0, 0, 0))
    ImageDraw.Draw(im).rectangle([12, 18, w + 12, h + 18], fill=(8, 7, 11, 110))
    im = im.filter(ImageFilter.GaussianBlur(5))
    d = ImageDraw.Draw(im)
    x, y = 12, 6
    box = lambda i, c: d.rectangle([x + i, y + i, x + w - i - 1, y + h - i - 1], fill=c)
    box(0, (59, 53, 55, 255)), box(px, (243, 231, 213, 255))
    d.rectangle([x + px, y + px, x + w - px - 1, y + 2 * px - 1], fill=(255, 249, 238, 255))
    d.rectangle([x + px, y + h - 2 * px, x + w - px - 1, y + h - px - 1], fill=(191, 165, 134, 255))
    box(3 * px, (42, 38, 41, 255))
    for yy in range(y + 3 * px, y + h - 3 * px, 2 * px):
        d.rectangle([x + 3 * px, yy, x + w - 3 * px - 1, yy + px - 1], fill=(36, 32, 37, 255))
    d.rectangle([x + w - 6 * px, y + h - 2 * px, x + w - 4 * px - 1, y + h - px - 1], fill=light + (255,))
    for i, l in enumerate(lines):
        tx, ty = x + (w - f.getlength(l)) / 2, y + 37 + i * lh
        d.text((tx + 5, ty + 5), l, font=f, fill=(20, 17, 22, 255))
        d.text((tx, ty), l, font=f, fill=(255, 246, 226, 255))
    return im


def end_card(path):
    im = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    for text, light, size, y in (("BUBIE", (244, 191, 105), 170, 250), ("now on Bedrock", (143, 209, 138), 70, 520)):
        p = plate(path, text, light, size)
        im.alpha_composite(p, ((W - p.width) // 2, y))
    d, f = ImageDraw.Draw(im), font(path, 28)
    t = "Not an official Minecraft product."
    for o, c in ((3, (0, 0, 0, 200)), (0, (255, 255, 255, 230))):
        d.text(((W - f.getlength(t)) / 2 + o, 1530 + o), t, font=f, fill=c)
    return im


# ---------------------------------------------------------------------------------------------------- sound
def tone(freq, dur, kind="square", decay=6.0, duty=0.5):
    t = np.arange(int(dur * SR)) / SR
    ph = (freq * t) % 1
    if kind == "square":
        w = np.where(ph < duty, 1.0, -1.0)
        w = np.convolve(w, np.ones(6) / 6, "same")
    elif kind == "tri":
        w = 4 * np.abs(ph - 0.5) - 1
    else:
        w = np.sin(2 * np.pi * freq * t)
    return w * np.exp(-decay * t) * np.minimum(1, t / 0.004) * np.minimum(1, (dur - t) / 0.01)


def load(path):
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", str(path), "-f", "f32le", "-ac", "1", "-ar", str(SR), "-"], check=True, capture_output=True).stdout
    return np.frombuffer(raw, np.float32).astype(float)


def music(beats, starts):
    """Warm chip music: soft for the first two cuts, the drums come with the menu, everything drops out at the end."""
    rng = np.random.default_rng(7)
    out = np.zeros((int((beats * BEAT + 2) * SR), 2))

    def put(sig, at, gain=1.0, pan=0.0):
        i = int(at * SR)
        n = min(len(sig), len(out) - i)
        if n > 0:
            out[i:i + n, 0] += sig[:n] * gain * (1 - max(0, pan))
            out[i:i + n, 1] += sig[:n] * gain * (1 + min(0, pan))

    hz = lambda n: 440 * 2 ** ((n - 69) / 12)
    chords = [(57, 60, 64, 67), (53, 57, 60, 64), (48, 52, 55, 59), (55, 59, 62, 64)]  # Am7 Fmaj7 Cmaj7 G6
    tune = [76, None, 79, 81, None, 79, 76, 74, 72, None, 76, 77, None, 76, 72, 69, 67, None, 72, 76, None, 79, 76, 72, 74, None, 71, 74, None, 79, 78, 79]
    drums, end = starts["menu"], starts["pet"]
    noise = rng.standard_normal(SR)
    t = np.arange(int(0.16 * SR)) / SR
    kick = np.sin(2 * np.pi * (48 * t + 9 * (1 - np.exp(-t * 32)))) * np.exp(-t * 17)
    n = np.arange(int(0.14 * SR)) / SR
    snare = (noise[:len(n)] * 0.55 + np.sin(2 * np.pi * 190 * n) * 0.5) * np.exp(-n * 26)
    k = np.arange(int(0.035 * SR)) / SR
    hat = np.diff(noise[:len(k) + 1]) * np.exp(-k * 130)
    for b in range(beats):
        at, c = b * BEAT, chords[(b // 4) % 4]
        last = at >= end
        if b % 4 == 0:
            for j, note in enumerate(c):
                put(tone(hz(note), 2.0 if not last else 3.0, "tri", 1.1), at + j * 0.012, 0.085, (j - 1.5) * 0.25)
        if last:
            if b % 2 == 0:
                put(tone(hz(c[(b // 2) % 4] + 12), 1.0, "sine", 3), at, 0.1)
            continue
        for h in (0, 0.5):
            put(tone(hz(c[0] - 12), 0.22, "tri", 5), at + h * BEAT, 0.24 if at >= drums else 0.12)
        for s in range(2):
            note = tune[(b * 2 + s) % 32]
            if note and at >= drums - 0.01:
                put(tone(hz(note), 0.26, "square", 7, 0.25), at + s * BEAT / 2, 0.055, 0.2)
                put(tone(hz(note), 0.26, "square", 9, 0.25), at + s * BEAT / 2 + 0.19, 0.02, -0.5)
        for s in range(4):
            put(tone(hz(c[s % 4] + 12), 0.12, "square", 16, 0.12), at + s * BEAT / 4, 0.02, -0.35)
        if at >= drums:
            put(kick, at, 0.6)
            if b % 2:
                put(snare, at, 0.25)
            for s in range(4):
                put(hat, at + s * BEAT / 4, 0.07 if s % 2 else 0.12, 0.3)
    return out


def effects(length, starts, spans):
    out = np.zeros((int(length * SR) + SR * 2, 2))

    def put(sig, at, gain):
        i = max(0, int(at * SR))
        n = min(len(sig), len(out) - i)
        out[i:i + n] += (sig[:n] * gain)[:, None]

    s = {p.stem: load(p) for p in SOUNDS.glob("*.ogg")}
    rng = np.random.default_rng(3)
    x = np.arange(int(0.11 * SR)) / SR
    chop = (rng.standard_normal(len(x)) * 0.5 + np.sin(2 * np.pi * 170 * x)) * np.exp(-x * 42)
    pick = (rng.standard_normal(len(x)) * 0.35 + np.sin(2 * np.pi * 1150 * x) * 0.4) * np.exp(-x * 70)
    click = np.sin(2 * np.pi * 1500 * x) * np.exp(-x * 120)
    whoosh = np.convolve(rng.standard_normal(int(0.22 * SR)), np.ones(24) / 24, "same") * np.sin(np.linspace(0, np.pi, int(0.22 * SR))) ** 2
    for k in range(3):
        put(chop, starts["tree"] + 0.15 + k * 0.5, 0.5)
    put(s["chirp_happy_1"], starts["turn"] + 1.75, 0.8)
    for k, a in enumerate(spans["menu"]):
        put(click, a + 0.12, 0.6), put(s["chirp_idle_%d" % (k + 1)], a + 0.2, 0.35)
    for k in range(3):
        put(pick, starts["mine"] + k * BEAT, 0.5), put(pick, starts["quarry"] + 0.12 + k * BEAT, 0.4), put(chop, starts["farm"] + k * BEAT, 0.25)
    put(s["alert"], starts["guard"], 0.6)
    for k in (1, 2, 3):
        put(whoosh, starts["guard"] + k * BEAT - 0.08, 1.4), put(chop, starts["guard"] + k * BEAT, 0.5)
    put(s["charge"], starts["charge"] + 0.1, 0.8)
    for k in range(8):
        put(s["chip_install"], starts["outfits"] + k * BEAT, 0.3)
    put(whoosh, starts["crowd"] + 0.3, 1.5)
    for k in range(9):
        put(s["chirp_happy_%d" % (k % 3 + 1)], starts["crowd"] + 3.0 + k * 0.16, 0.32)
    put(s["purr"], starts["pet"] + 0.25, 1.0), put(s["purr"], starts["pet"] + 2.0, 0.6)
    return out


# ---------------------------------------------------------------------------------------------------- the cut
def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("src"), ap.add_argument("out")
    ap.add_argument("--font", default="/tmp/font/package/files/minecraft.woff")
    ap.add_argument("--music")
    o = ap.parse_args()
    shots = find_shots(o.src)
    info = json.loads(subprocess.run(["ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries", "stream=width,height", "-of", "json", o.src], check=True, capture_output=True).stdout)["streams"][0]
    sw, sh = info["width"], info["height"]
    starts, spans, at = {}, {}, 0.0
    for c in CUTS:
        starts.setdefault(c[0], at)
        spans.setdefault(c[0], []).append(at)
        at += c[3] * BEAT
    total = at
    with tempfile.TemporaryDirectory() as t:
        t = Path(t)
        parts = []
        cw = math.floor(sh * 9 / 16 / 2) * 2
        for i, (shot, off, speed, beats, text, light, how) in enumerate(CUTS):
            a, b = shots[shot]
            dur, take = beats * BEAT, beats * BEAT * speed
            begin = a + max(0, min(off, (b - a) - take - 0.05))
            base = f"setpts=(PTS-STARTPTS)/{speed},fps={FPS}"
            if how == "crop":
                v = f"[0:v]{base},crop={cw}:{sh}:(iw-{cw})/2:0,scale={W}:{H}:flags=lanczos,unsharp=5:5:0.4,eq=contrast=1.04:saturation=1.12[v]"
            else:  # a menu is wider than the cut: the whole of it in the middle, the scene blurred around it
                mw = math.floor(sw * 0.66 / 2) * 2
                v = (f"[0:v]{base},split[x][y];[x]crop={cw}:{sh}:(iw-{cw})/2:0,scale=270:480,gblur=sigma=9,scale={W}:{H},eq=brightness=-0.12[bg];"
                     f"[y]crop={mw}:{sh}:(iw-{mw})/2:0,scale={W}:-2:flags=lanczos,unsharp=5:5:0.3[fg];[bg][fg]overlay=0:(H-h)/2+60[v]")
            args = ["-ss", f"{begin:.3f}", "-t", f"{take + 0.2:.3f}", "-i", o.src]
            card = end_card(o.font) if text is None else None
            if text:
                p = plate(o.font, text, LIGHT[light], 84 if len(text) < 14 else 72)
                card = Image.new("RGBA", (W, H), (0, 0, 0, 0))
                card.alpha_composite(p, ((W - p.width) // 2, 330 - p.height // 2 + (40 if "\n" in text else 0)))
            card.save(t / f"c{i}.png")
            # the caption pops in on the beat; the next cut with the same words keeps it still
            same = i and CUTS[i - 1][4] == text
            delay = 0.9 if text is None else 0.06
            y = "0" if same else f"if(lt(t,{delay}),-H,-46*pow(max(0,1-(t-{delay})/0.16),2))"
            v += f";[1:v]format=rgba[c];[v][c]overlay=0:'{y}',format=yuv420p[o]"
            run("ffmpeg", "-v", "error", "-y", *args, "-loop", "1", "-t", f"{dur + 0.2:.3f}", "-i", t / f"c{i}.png", "-filter_complex", v, "-map", "[o]",
                "-frames:v", round(dur * FPS), "-r", FPS, "-c:v", "libx264", "-preset", "fast", "-crf", "15", t / f"p{i}.mp4")
            parts.append(f"file 'p{i}.mp4'")
        (t / "list.txt").write_text("\n".join(parts))
        if o.music:
            m = load(o.music)[:int(total * SR)]
            mix = np.zeros((int(total * SR), 2)); mix[:len(m)] = (m * 0.5)[:, None]
        else:
            mix = music(round(total / BEAT), starts)[:int(total * SR)]
        mix = mix * 0.8 + effects(total, starts, spans)[:len(mix)] * 0.75
        fade = int(0.25 * SR)
        mix[-fade:] *= np.linspace(1, 0, fade)[:, None]
        mix = np.tanh(mix / max(1e-6, np.percentile(np.abs(mix), 99.9)) * 0.95)
        (t / "a.raw").write_bytes((mix * 0.89 * 32767).astype("<i2").tobytes())
        run("ffmpeg", "-v", "error", "-y", "-f", "concat", "-i", t / "list.txt", "-f", "s16le", "-ar", SR, "-ac", 2, "-i", t / "a.raw", "-c:v", "copy", "-af", "loudnorm=I=-14:TP=-1.5:LRA=9",
            "-ar", "48000", "-c:a", "aac", "-b:a", "192k", "-movflags", "+faststart", "-shortest", o.out)
    print(o.out, f"{total:.1f}s")


main()
