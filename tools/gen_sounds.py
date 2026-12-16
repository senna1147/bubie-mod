#!/usr/bin/env python3
"""Synthesizes warm retro CRT robot sound effects for the Bubie mod.

Pure Python stdlib DSP + ffmpeg (mono OGG Vorbis, required for Minecraft 3D positional audio).
Run from the repository root:  python3 tools/gen_sounds.py
"""
import math
import os
import random
import struct
import subprocess
import tempfile
import wave

SR = 44100
OUT = os.path.join(
    os.path.dirname(os.path.abspath(__file__)),
    "..", "src", "main", "resources", "assets", "bubie", "sounds",
)


def clamp(v, lo=-1.0, hi=1.0):
    return lo if v < lo else (hi if v > hi else v)


def smoothstep(x):
    x = clamp(x, 0.0, 1.0)
    return x * x * (3.0 - 2.0 * x)


def env_ad(t, dur, a=0.008, d=0.06):
    if t < 0.0 or t >= dur:
        return 0.0
    if t < a:
        return smoothstep(t / max(1e-6, a))
    rem = dur - t
    if rem < d:
        return smoothstep(rem / max(1e-6, d))
    return 1.0


def soft_wave(phase, warmth=0.22):
    """Warm retro tone: clean sine core + subtle 2nd/3rd harmonics (never harsh square)."""
    return (
        math.sin(phase)
        + warmth * math.sin(2.0 * phase)
        + (warmth * 0.35) * math.sin(3.0 * phase)
    ) / (1.0 + warmth * 1.35)


def lowpass(buf, cutoff_hz):
    rc = 1.0 / (2.0 * math.pi * cutoff_hz)
    dt = 1.0 / SR
    alpha = dt / (rc + dt)
    out = [0.0] * len(buf)
    y = 0.0
    for i, x in enumerate(buf):
        y += alpha * (x - y)
        out[i] = y
    return out


def highpass(buf, cutoff_hz):
    rc = 1.0 / (2.0 * math.pi * cutoff_hz)
    dt = 1.0 / SR
    alpha = rc / (rc + dt)
    out = [0.0] * len(buf)
    y = 0.0
    prev_x = 0.0
    for i, x in enumerate(buf):
        y = alpha * (y + x - prev_x)
        prev_x = x
        out[i] = y
    return out


def mix_into(dst, start_s, src, gain=1.0):
    off = int(start_s * SR)
    for i, s in enumerate(src):
        idx = off + i
        if 0 <= idx < len(dst):
            dst[idx] += s * gain


def synth_chirp(f0, f1, dur, warmth=0.22, vibrato_hz=0.0, vibrato_depth=0.0, curve=1.0):
    n = int(dur * SR)
    buf = [0.0] * n
    phase = 0.0
    for i in range(n):
        t = i / SR
        u = (t / max(1e-6, dur)) ** curve
        freq = f0 * ((f1 / f0) ** u)
        if vibrato_hz > 0.0:
            freq *= 1.0 + vibrato_depth * math.sin(2.0 * math.pi * vibrato_hz * t)
        phase += 2.0 * math.pi * freq / SR
        e = env_ad(t, dur, a=min(0.012, dur * 0.2), d=min(0.055, dur * 0.45))
        buf[i] = soft_wave(phase, warmth) * e
    return buf


def synth_click(dur=0.025, tone_hz=1400.0, seed=1):
    rng = random.Random(seed)
    n = int(dur * SR)
    buf = [0.0] * n
    for i in range(n):
        t = i / SR
        decay = math.exp(-t * 170.0)
        body = math.sin(2.0 * math.pi * tone_hz * t) * 0.6
        noise = (rng.random() * 2.0 - 1.0) * 0.4
        buf[i] = (body + noise) * decay
    return lowpass(buf, 3600.0)


def synth_noise(dur, cutoff_lo=250.0, cutoff_hi=2800.0, seed=42, attack=0.01, release=0.08):
    rng = random.Random(seed)
    n = int(dur * SR)
    buf = [(rng.random() * 2.0 - 1.0) * env_ad(i / SR, dur, attack, release) for i in range(n)]
    buf = lowpass(buf, cutoff_hi)
    if cutoff_lo > 0:
        buf = highpass(buf, cutoff_lo)
    return buf


def normalize(buf, peak=0.82):
    m = max((abs(x) for x in buf), default=0.0)
    if m < 1e-6:
        return buf
    scale = peak / m
    return [clamp(x * scale) for x in buf]


def write_ogg(name, samples):
    os.makedirs(OUT, exist_ok=True)
    out_path = os.path.join(OUT, f"{name}.ogg")
    samples = normalize(samples, peak=0.80)
    pcm = bytearray()
    for s in samples:
        pcm.extend(struct.pack("<h", int(clamp(s) * 32767.0)))
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as tmp:
        wav_path = tmp.name
    try:
        with wave.open(wav_path, "wb") as wf:
            wf.setnchannels(1)
            wf.setsampwidth(2)
            wf.setframerate(SR)
            wf.writeframes(bytes(pcm))
        subprocess.run(
            [
                "ffmpeg", "-y", "-loglevel", "error",
                "-i", wav_path,
                "-ac", "1", "-ar", str(SR),
                "-c:a", "libvorbis", "-q:a", "5",
                out_path,
            ],
            check=True,
        )
        print("wrote", os.path.relpath(out_path))
    finally:
        if os.path.exists(wav_path):
            os.remove(wav_path)


def make_boot():
    # Power button click + warm CRT degauss hum + 3 bright rising startup chirps
    buf = [0.0] * int(1.25 * SR)
    mix_into(buf, 0.0, synth_click(0.03, 1200.0, seed=10), 0.75)
    # Warm CRT degauss swell
    n = int(0.55 * SR)
    degauss = [0.0] * n
    ph1 = ph2 = 0.0
    for i in range(n):
        t = i / SR
        f = 95.0 + 135.0 * (1.0 - math.exp(-t * 7.0))
        ph1 += 2.0 * math.pi * f / SR
        ph2 += 2.0 * math.pi * (f * 2.01) / SR
        e = env_ad(t, 0.55, a=0.04, d=0.35) * math.exp(-t * 2.6)
        degauss[i] = (0.65 * math.sin(ph1) + 0.35 * math.sin(ph2)) * e
    mix_into(buf, 0.03, lowpass(degauss, 900.0), 0.42)
    mix_into(buf, 0.05, synth_noise(0.30, 1200.0, 5200.0, seed=11, attack=0.02, release=0.22), 0.14)
    # Rising three-note chime (C5 -> E5 -> G5 with gentle portamento)
    mix_into(buf, 0.42, synth_chirp(510.0, 523.25, 0.13, warmth=0.20), 0.65)
    mix_into(buf, 0.56, synth_chirp(640.0, 659.25, 0.13, warmth=0.22), 0.70)
    mix_into(buf, 0.70, synth_chirp(760.0, 783.99, 0.28, warmth=0.18, vibrato_hz=7.0, vibrato_depth=0.008), 0.78)
    return buf


def make_shutdown():
    # Soft click + descending CRT beam collapse + quiet static wisp
    buf = [0.0] * int(0.90 * SR)
    mix_into(buf, 0.0, synth_click(0.025, 900.0, seed=20), 0.55)
    mix_into(buf, 0.02, synth_chirp(740.0, 520.0, 0.14, warmth=0.20), 0.50)
    mix_into(buf, 0.13, synth_chirp(520.0, 95.0, 0.52, warmth=0.28, curve=1.25), 0.72)
    mix_into(buf, 0.20, synth_noise(0.55, 600.0, 3200.0, seed=21, attack=0.02, release=0.45), 0.16)
    return buf


def make_chirp_happy():
    # 3 cheerful melodic variations (BMO / cozy robot vibe)
    b1 = [0.0] * int(0.36 * SR)
    mix_into(b1, 0.00, synth_chirp(620.0, 740.0, 0.11, warmth=0.20), 0.70)
    mix_into(b1, 0.10, synth_chirp(780.0, 988.0, 0.21, warmth=0.18, vibrato_hz=8.0, vibrato_depth=0.009), 0.80)

    b2 = [0.0] * int(0.40 * SR)
    mix_into(b2, 0.00, synth_chirp(587.0, 660.0, 0.09, warmth=0.20), 0.65)
    mix_into(b2, 0.09, synth_chirp(784.0, 880.0, 0.10, warmth=0.20), 0.72)
    mix_into(b2, 0.19, synth_chirp(880.0, 1046.5, 0.17, warmth=0.16), 0.78)

    b3 = [0.0] * int(0.34 * SR)
    mix_into(b3, 0.00, synth_chirp(698.0, 880.0, 0.14, warmth=0.22, curve=0.8), 0.75)
    mix_into(b3, 0.12, synth_chirp(784.0, 932.0, 0.17, warmth=0.18), 0.72)
    return [b1, b2, b3]


def make_chirp_idle():
    # 3 soft, short, gentle inquisitive boops (never piercing)
    b1 = [0.0] * int(0.24 * SR)
    mix_into(b1, 0.00, synth_chirp(520.0, 580.0, 0.10, warmth=0.16), 0.60)
    mix_into(b1, 0.09, synth_chirp(590.0, 650.0, 0.12, warmth=0.16), 0.55)

    b2 = [0.0] * int(0.22 * SR)
    mix_into(b2, 0.00, synth_chirp(610.0, 550.0, 0.09, warmth=0.16), 0.55)
    mix_into(b2, 0.09, synth_chirp(560.0, 640.0, 0.11, warmth=0.15), 0.60)

    b3 = [0.0] * int(0.20 * SR)
    mix_into(b3, 0.00, synth_chirp(540.0, 630.0, 0.16, warmth=0.14, curve=0.9), 0.58)
    return [b1, b2, b3]


def make_error():
    # Friendly retro 404 "uh-oh": two soft descending tones with light CRT buzz
    buf = [0.0] * int(0.45 * SR)
    mix_into(buf, 0.00, synth_chirp(440.0, 392.0, 0.15, warmth=0.32), 0.72)
    mix_into(buf, 0.17, synth_chirp(349.0, 293.0, 0.24, warmth=0.35), 0.78)
    mix_into(buf, 0.02, synth_noise(0.10, 400.0, 1800.0, seed=30, attack=0.01, release=0.06), 0.10)
    return buf


def make_hurt():
    # Quick electric glitch "bzz-oop"
    buf = [0.0] * int(0.28 * SR)
    mix_into(buf, 0.00, synth_chirp(520.0, 210.0, 0.22, warmth=0.45, vibrato_hz=38.0, vibrato_depth=0.06), 0.75)
    mix_into(buf, 0.00, synth_noise(0.16, 700.0, 3600.0, seed=40, attack=0.005, release=0.12), 0.28)
    return buf


def make_charge():
    # Feeding redstone / powering up: warm rising electric hum + bright sparkle chime
    buf = [0.0] * int(0.48 * SR)
    mix_into(buf, 0.00, synth_chirp(360.0, 720.0, 0.20, warmth=0.25, vibrato_hz=22.0, vibrato_depth=0.02), 0.55)
    mix_into(buf, 0.02, synth_noise(0.16, 1500.0, 5000.0, seed=50, attack=0.01, release=0.12), 0.12)
    mix_into(buf, 0.17, synth_chirp(784.0, 1046.5, 0.13, warmth=0.15), 0.72)
    mix_into(buf, 0.26, synth_chirp(1046.5, 1318.5, 0.20, warmth=0.12), 0.78)
    return buf


def make_chip_install():
    # Crisp cartridge click + bright confirmation double-chime
    buf = [0.0] * int(0.36 * SR)
    mix_into(buf, 0.00, synth_click(0.025, 1800.0, seed=60), 0.75)
    mix_into(buf, 0.04, synth_chirp(740.0, 784.0, 0.09, warmth=0.16), 0.65)
    mix_into(buf, 0.12, synth_chirp(988.0, 1175.0, 0.20, warmth=0.14), 0.78)
    return buf


def make_pack_up():
    # Fast cute folding zip-boop + soft snap
    buf = [0.0] * int(0.28 * SR)
    mix_into(buf, 0.00, synth_chirp(860.0, 340.0, 0.18, warmth=0.22, curve=1.2), 0.75)
    mix_into(buf, 0.17, synth_click(0.022, 1100.0, seed=70), 0.65)
    return buf


def make_steps():
    # 3 very soft, muffled, warm little taps
    out = []
    for idx, (f0, f1, seed) in enumerate([(230.0, 120.0, 81), (255.0, 130.0, 82), (210.0, 110.0, 83)]):
        buf = [0.0] * int(0.09 * SR)
        mix_into(buf, 0.0, synth_chirp(f0, f1, 0.055, warmth=0.18), 0.70)
        mix_into(buf, 0.0, synth_noise(0.045, 150.0, 1100.0, seed=seed, attack=0.004, release=0.035), 0.35)
        out.append(lowpass(buf, 1400.0))
    return out


def make_purr():
    # Cozy electronic purr-trill + happy affectionate chirp when petted
    buf = [0.0] * int(0.56 * SR)
    n = int(0.36 * SR)
    purr = [0.0] * n
    ph = 0.0
    for i in range(n):
        t = i / SR
        f = 240.0 + 45.0 * (t / 0.36)
        ph += 2.0 * math.pi * f / SR
        am = 0.65 + 0.35 * math.sin(2.0 * math.pi * 24.0 * t)
        purr[i] = soft_wave(ph, 0.20) * am * env_ad(t, 0.36, a=0.03, d=0.12)
    mix_into(buf, 0.0, lowpass(purr, 1200.0), 0.55)
    mix_into(buf, 0.24, synth_chirp(720.0, 960.0, 0.14, warmth=0.16), 0.70)
    mix_into(buf, 0.36, synth_chirp(880.0, 1120.0, 0.16, warmth=0.14, vibrato_hz=8.0, vibrato_depth=0.01), 0.75)
    return buf


def make_alert():
    # Crisp 2-tone radar alert when spotting a Creeper nearby
    buf = [0.0] * int(0.36 * SR)
    mix_into(buf, 0.00, synth_chirp(840.0, 920.0, 0.10, warmth=0.28), 0.72)
    mix_into(buf, 0.13, synth_chirp(1080.0, 1180.0, 0.17, warmth=0.28), 0.82)
    return buf


def make_startle():
    # Quick startled squeak + tiny static pop on nearby lightning
    buf = [0.0] * int(0.34 * SR)
    mix_into(buf, 0.00, synth_chirp(620.0, 1160.0, 0.10, warmth=0.30, curve=0.7), 0.75)
    mix_into(buf, 0.09, synth_chirp(1050.0, 460.0, 0.18, warmth=0.32, vibrato_hz=28.0, vibrato_depth=0.04), 0.70)
    mix_into(buf, 0.00, synth_noise(0.10, 900.0, 4200.0, seed=91, attack=0.004, release=0.08), 0.22)
    return buf


def make_chat():
    # 3 expressive conversational babble snippets for Bubie-to-Bubie chat
    c1 = [0.0] * int(0.42 * SR)
    mix_into(c1, 0.00, synth_chirp(560.0, 700.0, 0.10, warmth=0.20), 0.68)
    mix_into(c1, 0.11, synth_chirp(640.0, 580.0, 0.09, warmth=0.20), 0.62)
    mix_into(c1, 0.21, synth_chirp(660.0, 860.0, 0.17, warmth=0.18), 0.74)

    c2 = [0.0] * int(0.38 * SR)
    mix_into(c2, 0.00, synth_chirp(720.0, 620.0, 0.09, warmth=0.20), 0.65)
    mix_into(c2, 0.10, synth_chirp(620.0, 780.0, 0.12, warmth=0.18), 0.72)
    mix_into(c2, 0.23, synth_chirp(740.0, 680.0, 0.12, warmth=0.18), 0.64)

    c3 = [0.0] * int(0.40 * SR)
    mix_into(c3, 0.00, synth_chirp(520.0, 640.0, 0.08, warmth=0.20), 0.64)
    mix_into(c3, 0.09, synth_chirp(700.0, 820.0, 0.11, warmth=0.18), 0.72)
    mix_into(c3, 0.21, synth_chirp(860.0, 760.0, 0.15, warmth=0.18, vibrato_hz=9.0, vibrato_depth=0.01), 0.70)
    return [c1, c2, c3]


def main():
    write_ogg("boot", make_boot())
    write_ogg("shutdown", make_shutdown())
    for i, s in enumerate(make_chirp_happy(), 1):
        write_ogg(f"chirp_happy_{i}", s)
    for i, s in enumerate(make_chirp_idle(), 1):
        write_ogg(f"chirp_idle_{i}", s)
    write_ogg("error", make_error())
    write_ogg("hurt", make_hurt())
    write_ogg("charge", make_charge())
    write_ogg("chip_install", make_chip_install())
    write_ogg("pack_up", make_pack_up())
    for i, s in enumerate(make_steps(), 1):
        write_ogg(f"step_{i}", s)
    write_ogg("purr", make_purr())
    write_ogg("alert", make_alert())
    write_ogg("startle", make_startle())
    for i, s in enumerate(make_chat(), 1):
        write_ogg(f"chat_{i}", s)


if __name__ == "__main__":
    main()
