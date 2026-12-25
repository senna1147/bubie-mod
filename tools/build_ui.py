#!/usr/bin/env python3
"""Draws what the menus and the status line show: a page of small pictures for text (font/glyph_EB.png) and the
button pictures of "Edit my Bubie" (textures/bubie/ui/): a little bust of a Bubie for every casing, hoodie, screen
light, pair of eyes, mouth and outfit.

    python3 tools/build_ui.py /path/to/bubie-mod

Needs Pillow. The palettes and the face pieces come from build_assets.py (which reads the Java mod).
"""
import json
import subprocess
import sys
from pathlib import Path

from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))
import build_assets as A  # noqa: E402  (reads the Java mod's path from the command line)

ROOT = Path(__file__).resolve().parent.parent
RP = ROOT / "packs" / "Bubie_RP"
UI = RP / "textures" / "bubie" / "ui"

# ------------------------------------------------------------------------------------------------ text pictures
#: The page of the private-use area the pictures live on: "\uEB00" is the first one. Vanilla leaves E2 to F8 free.
PAGE = 0xEB
TEXT_ROW = 4
INK = {
    "K": (43, 43, 51), "W": (255, 255, 255), "Y": (255, 206, 74), "O": (232, 150, 40), "R": (232, 72, 72),
    "r": (160, 40, 48), "B": (176, 118, 60), "b": (96, 60, 30), "I": (208, 214, 224), "i": (130, 140, 155),
    "G": (98, 206, 104), "g": (48, 130, 60), "D": (150, 154, 166), "d": (72, 74, 84), "C": (110, 220, 235),
    "P": (247, 168, 196), "A": (244, 191, 105), "E": (243, 231, 213), "e": (191, 165, 134),
}
#: 8x8 pictures, drawn dot for dot: measured on a phone (1.26.71), one pixel of a 256x256 page is one dot of the
#: game's letters, and a capital letter covers rows 4 to 10 of the 16-row cell (TEXT_ROW). The order is the
#: order of GLYPH in the scripts' const.js; check_packs.py holds the two together.
PICTURES = {
    "bolt": ["...YY...", "..YY....", ".YY.....", ".YYYY...", "...YY...", "..YY....", ".YY.....", "........"],
    "heart": [".RR.RR..", "RWRRRRR.", "RRRRRRR.", "RRRRRRR.", ".RRRRR..", "..RRR...", "...R....", "........"],
    "chest": ["........", "bbbbbbb.", "bBBBBBb.", "bbbIbbb.", "bBBIBBb.", "bBBBBBb.", "bbbbbbb.", "........"],
    "warn": ["...Y....", "..YYY...", "..YKY...", ".YYKYY..", ".YYYYY..", "YYYKYYY.", "YYYYYYY.", "........"],
    "follow": ["........", ".G..G...", "..G..G..", "...G..G.", "..G..G..", ".G..G...", "........", "........"],
    "stay": ["........", ".CC.CC..", ".CC.CC..", ".CC.CC..", ".CC.CC..", ".CC.CC..", "........", "........"],
    "work": [".IIII...", "....BI..", "...B.I..", "..B..I..", ".B......", "B.......", "........", "........"],
    "off": ["...D....", ".D.D.D..", "D..D..D.", "D..D..D.", "D.....D.", ".D...D..", "..DDD...", "........"],
    "note": ["..PPPPP.", "..P...P.", "..P...P.", "..P...P.", ".PP..PP.", "PPP.PPP.", ".P...P..", "........"],
    "bubie": [".EEEEEE.", "EKKKKKKE", "EKAKKAKE", "EKKKKKKE", "EKKAAKKE", ".EEEEEE.", "..e..e..", "........"],
    "home": ["...GG...", "..GGGG..", ".GGGGGG.", "GGGGGGGG", ".GKKGGG.", ".GKKGGG.", ".GGGGGG.", "........"],
    "check": ["........", "......G.", ".....GG.", "G...GG..", "GG.GG...", ".GGG....", "..G.....", "........"],
    "seg_good": ["........", "GG......", "GG......", "GG......", "GG......", "GG......", "........", "........"],
    "seg_mid": ["........", "YY......", "YY......", "YY......", "YY......", "YY......", "........", "........"],
    "seg_low": ["........", "RR......", "RR......", "RR......", "RR......", "RR......", "........", "........"],
    "seg_none": ["........", "dd......", "dd......", "dd......", "dd......", "dd......", "........", "........"],
    "on": ["........", "..GGG...", ".GGGGG..", ".GGGGG..", ".GGGGG..", "..GGG...", "........", "........"],
    "not": ["........", "..DDD...", ".D...D..", ".D...D..", ".D...D..", "..DDD...", "........", "........"],
    "next": ["..W.....", "..WW....", "..WWW...", "..WWWW..", "..WWW...", "..WW....", "..W.....", "........"],
    "prev": ["....W...", "...WW...", "..WWW...", ".WWWW...", "..WWW...", "...WW...", "....W...", "........"],
    "live": ["........", "..RRR...", ".RRRRR..", ".RRWRR..", ".RRRRR..", "..RRR...", "........", "........"],
}


def order():
    """The pictures in the order the scripts number them (GLYPH in const.js), so the two cannot drift apart."""
    c = json.loads(subprocess.run(["node", "--import", "./tests/sim/register.mjs", "tools/dump_const.mjs"], cwd=ROOT,
                                  check=True, capture_output=True, text=True).stdout)
    if c["glyphPage"] != PAGE:
        raise SystemExit(f"the scripts use page {c['glyphPage']:02X}, this draws page {PAGE:02X}")
    missing = [n for n in c["glyphs"] if n not in PICTURES]
    if missing:
        raise SystemExit(f"no picture drawn for {missing}")
    return c["glyphs"]


def glyph_page():
    """One 256x256 sheet of 16x16 cells: cell number n is the character PAGE * 256 + n."""
    sheet = Image.new("RGBA", (256, 256), (0, 0, 0, 0))
    px = sheet.load()
    names = order()
    for n, name in enumerate(names):
        ox, oy = (n % 16) * 16, (n // 16) * 16
        rows = PICTURES[name]
        assert len(rows) == 8 and all(len(r) == 8 for r in rows), name
        for y, row in enumerate(rows):
            for x, ch in enumerate(row):
                if ch == ".":
                    continue
                px[ox + x, oy + TEXT_ROW + y] = INK[ch] + (255,)
    out = RP / "font" / f"glyph_{PAGE:02X}.png"
    out.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(out)
    return len(names)


# ------------------------------------------------------------------------------------------------ button pictures
SCREEN = (20, 19, 24)
DEFAULT = {"shell": 0, "cloth": 0, "glow": 0, "eyes": 0, "mouth": 1}


def ramp(hexes):
    return [A.hexrgb(h) for h in hexes]


def bust(shell=0, cloth=0, glow=0, eyes=0, mouth=1, body=None, trim=None):
    """A 32x32 bust: the casing with its screen (30x15, the real face pieces) and the top of what it wears."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    px = img.load()
    s = ramp(A.SHELLS[shell][1])
    g = ramp(A.GLOWS[glow][1])
    c = ramp(A.CLOTHS[cloth][1])
    top, mid, low, line = (c[0], c[1], c[2], c[4]) if body is None else body

    def put(x, y, rgb):
        if 0 <= x < 32 and 0 <= y < 32:
            px[x, y] = rgb + (255,)

    # what it wears: shoulders under the head
    for y in range(22, 32):
        inset = max(0, 3 - (y - 22))
        for x in range(2 + inset, 30 - inset):
            edge = x in (2 + inset, 29 - inset)
            put(x, y, line if edge else top if y < 25 else mid if y < 29 else low)
    if trim is not None:
        for x in range(10, 22):
            put(x, 23, trim)
            put(x, 24, trim)
    # the casing
    for y in range(1, 23):
        for x in range(0, 32):
            if (x in (0, 31) and y in (1, 22)):
                continue
            edge = x in (0, 31) or y in (1, 22)
            put(x, y, s[3] if edge else s[0] if y < 4 else s[2] if y > 20 else s[1])
    # the screen, 30x15, with the face on it
    for y in range(15):
        for x in range(30):
            put(1 + x, 5 + y, SCREEN)
    for part in (f"eyes_{A.EYES[eyes]}", f"mouth_{A.MOUTHS[mouth]}"):
        for (x, y), key in A.PARTS[part].items():
            put(1 + x, 5 + y, g[0] if key == A.GLOW_KEYS[0] else g[2] if key == A.GLOW_KEYS[2] else g[1])
    return img


#: What each outfit's bust wears: top, middle, bottom, outline, and a trim under the chin (entity/Outfit.java).
OUTFIT_BUST = {
    "santa": (("C93434", "B02A2E", "8E2026", "5E1218"), "FFFDF8"),
    "elf": (("2F8A4E", "277542", "1D5C33", "123E22"), "C93434"),
    "maid": (("38333A", "2B272E", "1B181E", "0E0C10"), "FFFDF8"),
    "wizard": (("31427A", "283666", "1D2547", "121733"), "F4BF69"),
    "astro": (("F5F3EE", "DDD9D0", "BDB8AC", "8A857A"), "E87A35"),
    "cat": (("4A4352", "3C3644", "2C2733", "1B1720"), "F7A8C4"),
}

SIGNS = {
    # 16x16, drawn twice as big
    "next": ["................", "................", ".....KK.........", ".....KWK........", ".....KWWK.......", ".....KWWWK......",
             ".....KWWWWK.....", ".....KWWWWWK....", ".....KWWWWK.....", ".....KWWWK......", ".....KWWK.......", ".....KWK........",
             ".....KK.........", "................", "................", "................"],
    "random": ["................", "..KKKKKKKKKKKK..", ".KWWWWWWWWWWWWK.", ".KWKKWWWWWWKKWK.", ".KWKKWWWWWWKKWK.", ".KWWWWWWWWWWWWK.",
               ".KWWWWWKKWWWWWK.", ".KWWWWWKKWWWWWK.", ".KWWWWWWWWWWWWK.", ".KWWWWWWWWWWWWK.", ".KWKKWWWWWWKKWK.", ".KWKKWWWWWWKKWK.",
               ".KWWWWWWWWWWWWK.", "..KKKKKKKKKKKK..", "................", "................"],
    "undo": ["................", "................", "....K...........", "...KWK..........", "..KWWKKKKKK.....", ".KWWWWWWWWWKK...",
             "..KWWKKKKWWWWK..", "...KWK...KKWWK..", "....K......KWWK.", "...........KWWK.", "..........KWWK..", "....KKKKKKKWWK..",
             "....KWWWWWWWK...", "....KKKKKKKK....", "................", "................"],
    "hat": ["................", "................", "......KKKK......", ".....KAAAAK.....", "....KAAAAAAK....", "....KAAAAAAK....",
            "....KOOOOOOK....", "....KAAAAAAK....", ".KKKKAAAAAAKKKK.", "KAAAAAAAAAAAAAAK", "KAAAAAAAAAAAAAAK", ".KKKKKKKKKKKKKK.",
            "................", "................", "................", "................"],
    "done": ["................", "................", "............KK..", "...........KGGK.", "..........KGGGK.", ".........KGGGK..",
             "..KK....KGGGK...", ".KGGK..KGGGK....", ".KGGGKKGGGK.....", "..KGGGGGGK......", "...KGGGGK.......", "....KGGK........",
             ".....KK.........", "................", "................", "................"],
}


def sign(name, flip=False):
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    px = img.load()
    rows = SIGNS[name]
    assert len(rows) == 16 and all(len(r) == 16 for r in rows), name
    for y, row in enumerate(rows):
        for x, ch in enumerate(row[::-1] if flip else row):
            if ch == ".":
                continue
            for dy in (0, 1):
                for dx in (0, 1):
                    px[x * 2 + dx, y * 2 + dy] = INK[ch] + (255,)
    return img


def buttons():
    UI.mkdir(parents=True, exist_ok=True)
    for old in UI.glob("*.png"):
        old.unlink()
    A.load_parts()
    count = 0

    def save(img, name):
        nonlocal count
        img.save(UI / f"{name}.png")
        count += 1

    for i in range(len(A.SHELLS)):
        save(bust(shell=i), f"shell_{i}")
    for i in range(len(A.CLOTHS)):
        save(bust(cloth=i), f"cloth_{i}")
    for i in range(len(A.GLOWS)):
        save(bust(glow=i), f"glow_{i}")
    for i in range(len(A.EYES)):
        save(bust(eyes=i), f"eyes_{i}")
    for i in range(len(A.MOUTHS)):
        save(bust(mouth=i), f"mouth_{i}")
    for i, name in enumerate(A.OUTFITS):
        if name == "none":
            save(bust(), f"outfit_{i}")
            continue
        colors, trim = OUTFIT_BUST[name]
        save(bust(body=tuple(A.hexrgb(h) for h in colors), trim=A.hexrgb(trim)), f"outfit_{i}")
    # the four voices of the Firmware: the same bust with a face of its own
    for i, (eyes, mouth) in enumerate((("wide", "smile"), ("happy", "cat"), ("happy", "grin"), ("uuu", "dot"))):
        save(bust(eyes=A.EYES.index(eyes), mouth=A.MOUTHS.index(mouth)), f"fw_{i}")
    save(sign("next"), "next")
    save(sign("next", flip=True), "prev")
    for name in ("random", "undo", "hat", "done"):
        save(sign(name), name)
    return count


def main():
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    n = glyph_page()
    print(f"text pictures: {n} on font/glyph_{PAGE:02X}.png; button pictures: {buttons()}")


if __name__ == "__main__":
    main()
