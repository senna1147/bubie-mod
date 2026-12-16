#!/usr/bin/env python3
"""Draws every texture of the Bubie mod into src/main/resources/assets/bubie/textures.

Pure Python (no Pillow): each texture is painted pixel by pixel from the bubie.gg palette
(bubie/frontend/features/my-bubie/manifest.ts, RAMP_KEYS) and written as a PNG.
Run from the repository root:  python tools/gen_textures.py
"""
import os
import struct
import zlib

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "bubie", "textures")


def rgb(h, a=255):
    h = h.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


CLEAR = (0, 0, 0, 0)
# shell (ivory)
SH0, SH1, SH2, SH3 = rgb("FFF9EE"), rgb("F3E7D5"), rgb("DDCBB2"), rgb("BFA586")
# limbs (the two-tone ivory of the base body)
L1, L2 = rgb("F7EEE1"), rgb("E2D2BC")
# amber glow
G0, G1, G2 = rgb("FFE6B0"), rgb("F4BF69"), rgb("C98F3A")
# hoodie (cloth: black)
C0, C1, C2, C3, C4 = rgb("4C4547"), rgb("38333A"), rgb("29252B"), rgb("736B6C"), rgb("1B181E")
SCREEN, SCREEN_DEEP, SCREEN_HI = rgb("2A2629"), rgb("1B181E"), rgb("3A3540")
OUTLINE = rgb("3B3537")

class Img:
    def __init__(self, w, h, fill=CLEAR):
        self.w, self.h = w, h
        self.px = [fill] * (w * h)

    def set(self, x, y, c):
        if 0 <= x < self.w and 0 <= y < self.h:
            self.px[y * self.w + x] = c

    def rect(self, x, y, w, h, c):
        for yy in range(y, y + h):
            for xx in range(x, x + w):
                self.set(xx, yy, c)

    def grid(self, x, y, rows, palette):
        for r, row in enumerate(rows):
            for c, ch in enumerate(row):
                if ch in palette:
                    self.set(x + c, y + r, palette[ch])

    def save(self, *path):
        full = os.path.join(ROOT, *path)
        os.makedirs(os.path.dirname(full), exist_ok=True)
        raw = bytearray()
        for y in range(self.h):
            raw.append(0)
            for x in range(self.w):
                raw.extend(bytes(self.px[y * self.w + x]))

        def chunk(kind, data):
            body = kind + data
            return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body) & 0xFFFFFFFF)

        png = b"\x89PNG\r\n\x1a\n"
        png += chunk(b"IHDR", struct.pack(">IIBBBBB", self.w, self.h, 8, 6, 0, 0, 0))
        png += chunk(b"IDAT", zlib.compress(bytes(raw), 9))
        png += chunk(b"IEND", b"")
        with open(full, "wb") as f:
            f.write(png)
        print("wrote", os.path.relpath(full))


# ------------------------------------------------------------------ entity
# Box UV layout (see client/BubieModel.java): for a box at (u, v) of size w x h x d,
#   top (u+d, v) w x d, bottom (u+d+w, v) w x d,
#   right (u, v+d) d x h, front (u+d, v+d) w x h, left (u+d+w, v+d) d x h, back (u+d+w+d, v+d) w x h.

def box_faces(u, v, w, h, d):
    return {
        "top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d),
        "right": (u, v + d, d, h), "front": (u + d, v + d, w, h),
        "left": (u + d + w, v + d, d, h), "back": (u + d + w + d, v + d, w, h),
    }


HEAD = box_faces(0, 0, 12, 8, 8)
TUBE = box_faces(0, 16, 8, 6, 3)
TORSO = box_faces(0, 26, 6, 5, 4)
HOOD = box_faces(24, 26, 5, 2, 2)
ARM_R, ARM_L = box_faces(42, 0, 2, 5, 2), box_faces(42, 8, 2, 5, 2)
LEG_R, LEG_L = box_faces(52, 0, 2, 3, 2), box_faces(52, 6, 2, 3, 2)


def entity():
    img = Img(64, 64)
    # --- head: the CRT casing
    x, y, w, h = HEAD["top"]
    img.rect(x, y, w, h, SH0)
    img.rect(x, y, w, 1, SH1)
    img.rect(x, y + h - 1, w, 1, SH1)
    x, y, w, h = HEAD["bottom"]
    img.rect(x, y, w, h, SH3)
    for side in ("right", "left"):
        x, y, w, h = HEAD[side]
        img.rect(x, y, w, h, SH1)
        img.rect(x, y, w, 1, SH0)
        img.rect(x, y + h - 1, w, 1, SH2)
        for vy in (2, 4):
            img.rect(x + 2, y + vy, 4, 1, SH3)  # vents
    x, y, w, h = HEAD["back"]
    img.rect(x, y, w, h, SH2)
    img.rect(x, y, w, 1, SH1)
    img.rect(x, y + h - 1, w, 1, SH3)
    # front: bezel, recessed screen (10x5), clean chin
    x, y, w, h = HEAD["front"]
    img.rect(x, y, w, h, SH1)
    img.rect(x, y, w, 1, SH0)
    img.rect(x, y, 1, h, SH0)
    img.rect(x + w - 1, y, 1, h, SH2)
    img.rect(x, y + h - 1, w, 1, SH2)
    img.rect(x + 1, y + 1, 10, 5, SCREEN)
    img.rect(x + 1, y + 1, 10, 1, SCREEN_DEEP)
    img.rect(x + 1, y + 1, 1, 5, SCREEN_DEEP)
    img.set(x + 9, y + 2, SCREEN_HI)
    img.set(x + 10, y + 2, SCREEN_HI)
    img.set(x + 9, y + 3, SCREEN_HI)
    # --- tube behind the head
    for name, color in (("top", SH1), ("bottom", SH3), ("right", SH2), ("left", SH2), ("front", SH2), ("back", SH2)):
        x, y, w, h = TUBE[name]
        img.rect(x, y, w, h, color)
    x, y, w, h = TUBE["back"]
    img.rect(x, y, w, 1, SH1)
    for vy in (2, 4):
        img.rect(x + 2, y + vy, 4, 1, SH3)
    # --- torso: the hoodie
    x, y, w, h = TORSO["front"]
    img.grid(x, y, ["2s22s2", "1s11s1", "111111", "122221", "222222"], {"1": C1, "2": C2, "s": C3})
    for side in ("right", "left"):
        x, y, w, h = TORSO[side]
        img.rect(x, y, w, h, C1)
        img.rect(x, y + h - 1, w, 1, C2)
    x, y, w, h = TORSO["back"]
    img.rect(x, y, w, h, C1)
    img.rect(x, y + h - 1, w, 1, C2)
    img.rect(*TORSO["top"], C0)
    img.rect(*TORSO["bottom"], C2)
    # hood, lying down the back
    for name, color in (("front", C1), ("back", C1), ("right", C1), ("left", C1), ("top", C2), ("bottom", C2)):
        img.rect(*HOOD[name], color)
    x, y, w, h = HOOD["back"]
    img.rect(x, y, w, 1, C0)
    x, y, w, h = HOOD["top"]
    img.rect(x, y, w, 1, C0)
    # --- arms: black sleeves, cream hands
    for arm in (ARM_R, ARM_L):
        for side in ("right", "front", "left", "back"):
            x, y, w, h = arm[side]
            img.rect(x, y, w, 3, C1)
            img.rect(x, y + 3, w, 1, C2)
            img.rect(x, y + 4, w, 1, L1)
        img.rect(*arm["top"], C0)
        img.rect(*arm["bottom"], L2)
    # --- legs: cream with light feet
    for leg in (LEG_R, LEG_L):
        for side in ("right", "front", "left", "back"):
            x, y, w, h = leg[side]
            img.rect(x, y, w, 2, L1 if side in ("front", "back") else L2)
            img.rect(x, y + 2, w, 1, SH0)
        img.rect(*leg["top"], L1)
        img.rect(*leg["bottom"], L2)
    img.save("entity", "bubie.png")



# ------------------------------------------------------------------ items

def item_bubie():
    img = Img(16, 16)
    img.grid(0, 0, [
        "................",
        "..OOOOOOOOOOOO..",
        ".OhhhhhhhhhhhhO.",
        ".OhDDDDDDDDDDdO.",
        ".OhDSSSSSSSSSdO.",
        ".OhDSaaSSaaSSdO.",
        ".OhDSaaSSaaSSdO.",
        ".OhDSSSSSSSSSdO.",
        ".OhDSSSaaSSSSdO.",
        ".OccccccccccccO.",
        ".OddddddddddddO.",
        "..OOOOOOOOOOOO..",
        "....OKKssKKO....",
        "...OcKKKKKKcO...",
        "....OKKKKKKO....",
        ".....OfOOfO.....",
    ], {"O": OUTLINE, "h": SH0, "c": SH1, "d": SH2, "D": SCREEN_DEEP, "S": SCREEN, "a": G1, "L": G1, "l": G2,
        "K": C1, "s": C3, "f": SH0})
    img.save("item", "bubie.png")


def item_clipboard():
    img = Img(16, 16)
    board, board_dark, paper, line = rgb("9C6B3C"), rgb("6E4824"), SH0, SH2
    img.rect(2, 2, 12, 14, board_dark)
    img.rect(3, 3, 10, 12, board)
    img.rect(4, 4, 8, 10, paper)
    img.rect(4, 13, 8, 1, SH1)
    # the clip
    img.rect(6, 1, 4, 3, G2)
    img.rect(7, 1, 2, 1, G0)
    img.rect(6, 3, 4, 1, OUTLINE)
    # an area drawn on the paper: amber box with corner dots
    for x in range(5, 11):
        img.set(x, 6, G1)
        img.set(x, 11, G1)
    for y in range(6, 12):
        img.set(5, y, G1)
        img.set(10, y, G1)
    img.set(5, 6, G2)
    img.set(10, 11, G2)
    img.rect(7, 8, 2, 2, line)
    img.save("item", "bubie_clipboard.png")


def item_wireless_station():
    """A cream handheld with an antenna and a little Bubie face on its screen."""
    img = Img(16, 16)
    rows = [
        "..........a.....",
        "..........o.....",
        "..........o.....",
        "...oooooooooo...",
        "...ohhhhhhhdo...",
        "...ohKKKKKKdo...",
        "...ohKakkaKdo...",
        "...ohKkkkkKdo...",
        "...ohKkaakKdo...",
        "...ohKKKKKKdo...",
        "...ohsssssddo...",
        "...ohcscsasdo...",
        "...ohsssssddo...",
        "...ohcscscsdo...",
        "...osddddddDo...",
        "....oooooooo....",
    ]
    assert all(len(row) == 16 for row in rows)
    img.grid(0, 0, rows, {"o": OUTLINE, "h": SH0, "s": SH1, "d": SH2, "D": SH3, "k": SCREEN, "K": SCREEN_DEEP,
                          "a": G1, "c": C0})
    img.save("item", "wireless_station.png")


CHIP_SYMBOLS = {
    "speed": (rgb("FFE066"), ["..#.", ".##.", "##..", ".#.."]),
    "storage": (SH1, ["####", "#..#", "####", "####"]),
    "range": (rgb("7F9CCB"), ["####", "#..#", "#..#", "####"]),
    "magnet": (rgb("E05A4E"), ["#..#", "#..#", "#..#", ".##."]),
    "smelting": (rgb("F08A3C"), [".#..", ".##.", "####", ".##."]),
    "efficiency": (rgb("8FD18A"), ["..##", ".###", "###.", "#..."]),
    "program": (rgb("B48CF2"), ["#.#.", ".#.#", "#.#.", ".#.#"]),
}


def item_chips():
    for name, (color, rows) in CHIP_SYMBOLS.items():
        img = Img(16, 16)
        # gold pins on all four sides
        for i in range(4, 12, 2):
            img.rect(i, 1, 1, 2, G2)
            img.rect(i, 13, 1, 2, G2)
            img.rect(1, i, 2, 1, G2)
            img.rect(13, i, 2, 1, G2)
        img.rect(3, 3, 10, 10, C4)
        img.rect(4, 4, 8, 8, C2)
        img.rect(4, 4, 8, 1, C0)
        img.set(4, 11, G1)  # pin-1 dot
        img.grid(6, 6, rows, {"#": color})
        img.save("item", "chip_" + name + ".png")


# ------------------------------------------------------------------ station block

def station():
    front = Img(16, 16, SH1)
    front.rect(0, 0, 16, 1, SH0)
    front.rect(0, 0, 1, 16, SH0)
    front.rect(15, 0, 1, 16, SH2)
    front.rect(0, 15, 16, 1, SH3)
    front.rect(2, 2, 12, 8, SCREEN)
    front.rect(2, 2, 12, 1, SCREEN_DEEP)
    front.rect(2, 2, 1, 8, SCREEN_DEEP)
    front.rect(1, 1, 14, 1, SH2)
    front.rect(1, 1, 1, 10, SH2)
    front.rect(14, 1, 1, 10, SH0)
    front.rect(1, 10, 14, 1, SH0)
    front.grid(3, 3, ["..........", ".##....##.", ".##....##.", "..........", "...####...", ".........."]
               [0:6], {"#": G1})
    front.set(12, 3, SCREEN_HI)
    # the charging slot with its amber light
    front.rect(4, 12, 8, 2, OUTLINE)
    front.rect(5, 12, 6, 1, G1)
    front.rect(5, 13, 6, 1, G2)
    front.save("block", "bubie_station_front.png")

    side = Img(16, 16, SH1)
    side.rect(0, 0, 16, 1, SH0)
    side.rect(0, 15, 16, 1, SH3)
    side.rect(15, 0, 1, 16, SH2)
    for y in (4, 6, 8, 10):
        side.rect(3, y, 10, 1, SH3)
        side.rect(3, y + 1, 10, 1, SH0)
    side.rect(13, 2, 1, 1, G1)
    side.save("block", "bubie_station_side.png")

    top = Img(16, 16, SH0)
    top.rect(0, 0, 16, 16, SH1)
    top.rect(1, 1, 14, 14, SH0)
    top.rect(3, 3, 10, 10, OUTLINE)
    top.rect(4, 4, 8, 8, SCREEN)
    for i in range(4, 12):
        top.set(i, 4, G2)
        top.set(i, 11, G2)
        top.set(4, i, G2)
        top.set(11, i, G2)
    top.grid(6, 5, ["..#.", ".##.", "####", ".##.", ".#..", "#..."][0:6], {"#": G1})
    top.save("block", "bubie_station_top.png")

    bottom = Img(16, 16, SH2)
    bottom.rect(1, 1, 14, 14, SH3)
    bottom.save("block", "bubie_station_bottom.png")




# ------------------------------------------------------------------ outfits (Christmas set)
# Body overlays use the same 64x64 box layout as entity/bubie.png: a pixel painted here covers the hoodie,
# sleeves and legs, and a transparent pixel keeps the Bubie's own skin (head, tube, hands).
# The _3d textures map the boxes drawn by client/BubieOutfitModel.java, one texOffs block per box.

def sides(img, u, v, w, h, d, color, hi=None, lo=None, top=None, bottom=None):
    """Paints the four sides (and optionally top/bottom) of a box laid out by box_faces."""
    faces = box_faces(u, v, w, h, d)
    for name in ("right", "left", "front", "back"):
        x, y, ww, hh = faces[name]
        img.rect(x, y, ww, hh, color)
        if hi is not None:
            img.rect(x, y, ww, 1, hi)
        if lo is not None:
            img.rect(x, y + hh - 1, ww, 1, lo)
    if top is not None:
        img.rect(*faces["top"], top)
    if bottom is not None:
        img.rect(*faces["bottom"], bottom)


RED_HI, RED, RED_DK = rgb("E04B4B"), rgb("C93434"), rgb("992126")
WHITE, WHITE_SH = rgb("FFFDF8"), rgb("E8E2D8")
BLACK, BLACK_DK, BLACK_HI = rgb("29252B"), rgb("1B181E"), rgb("736B6C")
GREEN_HI, GREEN, GREEN_DK = rgb("45A864"), rgb("2F8A4E"), rgb("1F6638")
BROWN = rgb("5C3B24")
GOLD_HI, GOLD = rgb("FFE6B0"), rgb("F4BF69")


def outfit_santa_body():
    img = Img(64, 64)
    # torso: red coat, white fur down the front and around the hem, black belt with a gold buckle
    x, y, w, h = TORSO["front"]
    img.grid(x, y, ["RrwwRr", "rrwwrr", "rrwwrr", "kkggkk", "wwwwww"],
             {"R": RED_HI, "r": RED, "w": WHITE, "k": BLACK, "g": GOLD, "G": GOLD_HI})
    for side in ("right", "left"):
        x, y, w, h = TORSO[side]
        img.rect(x, y, w, 3, RED)
        img.rect(x, y, w, 1, RED_HI)
        img.rect(x, y + 3, w, 1, BLACK)
        img.rect(x, y + 4, w, 1, WHITE)
    x, y, w, h = TORSO["back"]
    img.rect(x, y, w, 3, RED)
    img.rect(x, y, w, 1, RED_HI)
    img.rect(x, y + 3, w, 1, BLACK)
    img.rect(x, y + 4, w, 1, WHITE)
    img.rect(*TORSO["top"], RED)
    img.rect(*TORSO["bottom"], WHITE)
    # arms: red sleeve, fluffy white cuff, hands left transparent (the Bubie's skin)
    for arm in (ARM_R, ARM_L):
        for side in ("right", "front", "left", "back"):
            x, y, w, h = arm[side]
            img.rect(x, y, w, 3, RED)
            img.rect(x, y, w, 1, RED_HI)
            img.rect(x, y + 3, w, 1, WHITE)
        img.rect(*arm["top"], RED_HI)
    # legs: red trousers and black boots with a shine and a sole
    for leg in (LEG_R, LEG_L):
        for side in ("right", "front", "left", "back"):
            x, y, w, h = leg[side]
            img.rect(x, y, w, 1, RED)
            img.rect(x, y + 1, w, 1, BLACK)
            img.rect(x, y + 2, w, 1, BLACK_DK)
            img.set(x, y + 1, BLACK_HI)
        img.rect(*leg["top"], RED)
        img.rect(*leg["bottom"], BLACK_DK)
    img.save("entity", "outfit", "santa_body.png")


def outfit_santa_3d():
    img = Img(64, 64)
    # white fur band around the top of the monitor
    sides(img, 0, 0, 13, 2, 9, WHITE, WHITE, WHITE_SH, WHITE, WHITE_SH)
    # red body of the hat, in steps that lean to the right
    sides(img, 0, 12, 9, 2, 7, RED, RED_HI, RED_DK, RED_HI, RED_DK)
    sides(img, 0, 22, 6, 2, 5, RED, RED_HI, RED_DK, RED_HI, RED_DK)
    sides(img, 0, 30, 4, 2, 4, RED, RED_HI, RED_DK, RED_HI, RED_DK)
    # pompom
    sides(img, 0, 37, 3, 3, 3, WHITE, WHITE, WHITE_SH, WHITE, WHITE_SH)
    img.save("entity", "outfit", "santa_3d.png")


def outfit_elf_body():
    img = Img(64, 64)
    # torso: pine tunic, red jagged collar with gold dots, brown belt, red/green zigzag hem
    x, y, w, h = TORSO["front"]
    img.grid(x, y, ["RgRRgR", "RGRGRG", "GGGGGG", "bbggbb", "RGRGRG"],
             {"R": RED, "r": RED, "G": GREEN, "g": GOLD, "b": BROWN})
    for side in ("right", "left"):
        x, y, w, h = TORSO[side]
        img.rect(x, y, w, h, GREEN)
        img.rect(x, y, w, 1, GREEN_HI)
        img.rect(x, y, w, 1, RED)
        img.rect(x, y + 3, w, 1, BROWN)
        img.rect(x, y + 4, w, 1, RED)
    x, y, w, h = TORSO["back"]
    img.rect(x, y, w, h, GREEN)
    img.rect(x, y, w, 1, RED)
    img.rect(x, y + 3, w, 1, BROWN)
    img.rect(x, y + 4, w, 1, RED)
    img.rect(*TORSO["top"], GREEN_HI)
    img.rect(*TORSO["bottom"], GREEN_DK)
    # arms: green sleeve, red cuff with a gold stitch, hands left transparent
    for arm in (ARM_R, ARM_L):
        for side in ("right", "front", "left", "back"):
            x, y, w, h = arm[side]
            img.rect(x, y, w, 3, GREEN)
            img.rect(x, y, w, 1, GREEN_HI)
            img.rect(x, y + 3, w, 1, RED)
            img.set(x + 1, y + 3, GOLD)
        img.rect(*arm["top"], GREEN_HI)
    # legs: striped socks and dark green shoes with a gold buckle
    for leg in (LEG_R, LEG_L):
        for side in ("right", "front", "left", "back"):
            x, y, w, h = leg[side]
            img.rect(x, y, w, 1, WHITE)
            img.set(x, y, RED)
            img.rect(x, y + 1, w, 1, RED)
            img.set(x + 1, y + 1, WHITE)
            img.rect(x, y + 2, w, 1, GREEN_DK)
            img.set(x, y + 2, GOLD)
        img.rect(*leg["top"], WHITE)
        img.rect(*leg["bottom"], GREEN_DK)
    img.save("entity", "outfit", "elf_body.png")


def outfit_elf_3d():
    img = Img(64, 64)
    # red band with a jagged (cut-out) lower edge
    sides(img, 0, 0, 13, 2, 9, RED, RED_HI, RED, RED, None)
    for name in ("right", "left", "front", "back"):
        x, y, w, h = box_faces(0, 0, 13, 2, 9)[name]
        for col in range(w):
            if col % 2 == 0:
                img.set(x + col, y + h - 1, CLEAR)
    for i in range(2, 11, 2):
        img.set(box_faces(0, 0, 13, 2, 9)["top"][0] + i, box_faces(0, 0, 13, 2, 9)["top"][1], GOLD_HI)
    # tall, thin, pointed hat
    sides(img, 0, 12, 9, 2, 7, GREEN, GREEN_HI, GREEN_DK, GREEN_HI, GREEN_DK)
    sides(img, 0, 22, 6, 3, 5, GREEN, GREEN_HI, GREEN_DK, GREEN_HI, GREEN_DK)
    sides(img, 0, 31, 3, 3, 3, GREEN, GREEN_HI, GREEN_DK, GREEN_HI, GREEN_DK)
    # golden bell
    sides(img, 0, 38, 2, 2, 2, GOLD, GOLD_HI, GOLD, GOLD_HI, GOLD)
    # collar on the torso: red rim with gold tips, green inside
    img.rect(*box_faces(0, 44, 7, 1, 5)["top"], RED)
    tx, ty, tw, th = box_faces(0, 44, 7, 1, 5)["top"]
    img.rect(tx + 1, ty + 1, 5, 3, GREEN_HI)
    for gx, gy in ((tx + 1, ty + 1), (tx + 5, ty + 1), (tx + 1, ty + 3), (tx + 5, ty + 3)):
        img.set(gx, gy, GOLD_HI)
    for name in ("right", "left", "front", "back"):
        x, y, w, h = box_faces(0, 44, 7, 1, 5)[name]
        img.rect(x, y, w, h, RED)
        img.set(x + w // 2, y, GOLD)
    img.rect(*box_faces(0, 44, 7, 1, 5)["bottom"], RED_DK)
    img.save("entity", "outfit", "elf_3d.png")

def outfit_maid_body():
    img = Img(64, 64)
    # torso: black dress, crisp white apron straps + bow at collar, lace-trimmed skirt hem
    x, y, w, h = TORSO["front"]
    img.grid(x, y, ["kWkkWk", "kWWWWk", "kWWWWk", "KWwwWK", "kWkWkW"],
             {"W": WHITE, "w": WHITE_SH, "k": BLACK, "K": BLACK_DK})
    # tiny dark ribbon accent centered on the collar
    img.set(x + 2, y, BLACK_DK)
    img.set(x + 3, y, BLACK_DK)
    for side in ("right", "left"):
        x, y, w, h = TORSO[side]
        img.rect(x, y, w, h, BLACK)
        img.rect(x, y, w, 1, BLACK_HI)
        img.rect(x, y + 2, w, 1, WHITE_SH)  # apron waist strap wrapping to the back bow
        img.rect(x, y + h - 1, w, 1, WHITE)
    x, y, w, h = TORSO["back"]
    img.rect(x, y, w, h, BLACK)
    img.rect(x, y, w, 1, BLACK_HI)
    img.rect(x, y + 2, w, 1, WHITE)  # waist tie meeting the 3D bow
    img.rect(x, y + h - 1, w, 1, WHITE)
    img.rect(*TORSO["top"], BLACK_HI)
    img.rect(*TORSO["bottom"], WHITE)
    # arms: black puff sleeve with subtle highlight, crisp white lace cuff, hands keep Bubie's own colour
    for arm in (ARM_R, ARM_L):
        for side in ("right", "front", "left", "back"):
            x, y, w, h = arm[side]
            img.rect(x, y, w, 3, BLACK)
            img.rect(x, y, w, 1, BLACK_HI)
            img.rect(x, y + 3, w, 1, WHITE)
            img.set(x, y + 3, WHITE_SH)
        img.rect(*arm["top"], BLACK_HI)
    # legs: white stockings and glossy black Mary Jane shoes
    for leg in (LEG_R, LEG_L):
        for side in ("right", "front", "left", "back"):
            x, y, w, h = leg[side]
            img.rect(x, y, w, 1, WHITE)
            img.rect(x, y + 1, w, 1, WHITE_SH)
            img.rect(x, y + 2, w, 1, BLACK)
            img.set(x, y + 2, BLACK_HI)
        img.rect(*leg["top"], WHITE)
        img.rect(*leg["bottom"], BLACK_DK)
    img.save("entity", "outfit", "maid_body.png")


def outfit_maid_3d():
    img = Img(64, 64)
    # slim black-and-white headband sitting cleanly over the top of the CRT
    sides(img, 0, 0, 13, 1, 3, BLACK, BLACK_HI, BLACK_DK, BLACK_HI, BLACK_DK)
    bx, by, bw, bh = box_faces(0, 0, 13, 1, 3)["front"]
    for i in range(0, bw, 2):
        img.set(bx + i, by, WHITE)  # delicate lace scallops along the front edge
    tx, ty, tw, th = box_faces(0, 0, 13, 1, 3)["top"]
    img.rect(tx, ty + 1, tw, 1, WHITE)
    # tiered central white lace frill crest (9x2x1 + 5x1x1)
    sides(img, 0, 6, 9, 2, 1, WHITE, WHITE, WHITE_SH, WHITE, WHITE_SH)
    for name in ("front", "back"):
        fx, fy, fw, fh = box_faces(0, 6, 9, 2, 1)[name]
        for i in range(1, fw, 2):
            img.set(fx + i, fy, WHITE_SH)  # pleated lace texture
            img.set(fx + i, fy + 1, BLACK)  # tiny black ribbon dots along base
    sides(img, 22, 6, 5, 1, 1, WHITE, WHITE, WHITE_SH, WHITE, WHITE_SH)
    fx, fy, fw, _ = box_faces(22, 6, 5, 1, 1)["front"]
    img.set(fx + 1, fy, WHITE_SH)
    img.set(fx + 3, fy, WHITE_SH)
    # hanging side ribbons on left & right of the CRT
    sides(img, 0, 12, 1, 3, 2, WHITE, WHITE, WHITE_SH, WHITE, WHITE_SH)
    sides(img, 8, 12, 1, 3, 2, WHITE, WHITE, WHITE_SH, WHITE, WHITE_SH)
    for u in (0, 8):
        for side in ("left", "right", "front", "back"):
            rx, ry, rw, rh = box_faces(u, 12, 1, 3, 2)[side]
            img.rect(rx, ry, rw, 1, BLACK)  # ribbon knot at the top
    # 3D pleated skirt hem around torso bottom (7x1x5): black skirt with alternating white lace frills
    sides(img, 0, 20, 7, 1, 5, BLACK, BLACK_HI, WHITE, BLACK, WHITE_SH)
    for side in ("front", "back", "left", "right"):
        sx, sy, sw, _ = box_faces(0, 20, 7, 1, 5)[side]
        for i in range(0, sw, 2):
            img.set(sx + i, sy, WHITE)
    # 3D white apron bow on the back (4x2x1) + hanging bow tails (2x2x1)
    sides(img, 0, 28, 4, 2, 1, WHITE, WHITE, WHITE_SH, WHITE, WHITE_SH)
    for side in ("front", "back"):
        kx, ky, kw, kh = box_faces(0, 28, 4, 2, 1)[side]
        img.rect(kx + 1, ky, 2, kh, WHITE_SH)  # knot center crease
    sides(img, 12, 28, 2, 2, 1, WHITE, WHITE_SH, WHITE_SH, WHITE, WHITE_SH)
    img.save("entity", "outfit", "maid_3d.png")


WIZ_HI, WIZ, WIZ_DK = rgb("41579E"), rgb("2B3B73"), rgb("1A2347")
ASTRO_HI, ASTRO, ASTRO_SH = rgb("FFFFFF"), rgb("ECEAE4"), rgb("C8C4BC")
ASTRO_ORG, ASTRO_BLU = rgb("E87A35"), rgb("3E6FA8")
CAT_HI, CAT, CAT_DK = rgb("5E5668"), rgb("443E4D"), rgb("2A2530")
CAT_PINK, CAT_PINK_LO = rgb("F7A8C4"), rgb("D982A2")


def outfit_wizard_body():
    img = Img(64, 64)
    x, y, w, h = TORSO["front"]
    img.grid(x, y, ["bGGGGb", "bbGGbb", "b*GGbb", "bbGG*b", "GGGGGG"],
             {"b": WIZ, "G": GOLD, "*": GOLD_HI})
    for side in ("right", "left", "back"):
        x, y, w, h = TORSO[side]
        img.rect(x, y, w, h, WIZ)
        img.rect(x, y, w, 1, WIZ_HI)
        img.rect(x, y + h - 1, w, 1, GOLD)
        if side == "back":
            img.set(x + 1, y + 2, GOLD_HI)
            img.set(x + 4, y + 1, GOLD_HI)
    img.rect(*TORSO["top"], WIZ_HI)
    img.rect(*TORSO["bottom"], WIZ_DK)
    for arm in (ARM_R, ARM_L):
        for side in ("right", "front", "left", "back"):
            x, y, w, h = arm[side]
            img.rect(x, y, w, 3, WIZ)
            img.rect(x, y, w, 1, WIZ_HI)
            img.rect(x, y + 3, w, 1, GOLD)
        img.rect(*arm["top"], WIZ_HI)
    for leg in (LEG_R, LEG_L):
        for side in ("right", "front", "left", "back"):
            x, y, w, h = leg[side]
            img.rect(x, y, w, 2, WIZ_DK)
            img.rect(x, y + 2, w, 1, BLACK)
        img.rect(*leg["top"], WIZ_DK)
        img.rect(*leg["bottom"], BLACK_DK)
    img.save("entity", "outfit", "wizard_body.png")


def outfit_wizard_3d():
    img = Img(64, 64)
    # wide brim with gold trim & stars
    sides(img, 0, 0, 16, 1, 12, WIZ, WIZ_HI, WIZ_DK, WIZ, WIZ_DK)
    tx, ty, tw, th = box_faces(0, 0, 16, 1, 12)["top"]
    for sx, sy in ((tx + 2, ty + 2), (tx + 13, ty + 3), (tx + 4, ty + 9), (tx + 12, ty + 9)):
        img.set(sx, sy, GOLD_HI)
    # cone base with gold band & buckle
    sides(img, 0, 14, 10, 3, 8, WIZ, WIZ_HI, WIZ_DK, WIZ_HI, WIZ_DK)
    for side in ("front", "back", "left", "right"):
        x, y, w, h = box_faces(0, 14, 10, 3, 8)[side]
        img.rect(x, y + h - 1, w, 1, GOLD)
    fx, fy, fw, fh = box_faces(0, 14, 10, 3, 8)["front"]
    img.rect(fx + 4, fy + fh - 1, 2, 1, GOLD_HI)
    # cone mid + tip with star flecks
    sides(img, 0, 26, 6, 3, 5, WIZ, WIZ_HI, WIZ_DK, WIZ_HI, WIZ_DK)
    fx, fy, _, _ = box_faces(0, 26, 6, 3, 5)["front"]
    img.set(fx + 2, fy + 1, GOLD_HI)
    sides(img, 24, 26, 3, 3, 3, WIZ, WIZ_HI, WIZ_DK, WIZ_HI, WIZ_DK)
    # starry capelet collar
    sides(img, 0, 36, 7, 1, 5, WIZ, WIZ_HI, GOLD, WIZ_HI, WIZ_DK)
    for side in ("front", "back", "left", "right"):
        x, y, w, _ = box_faces(0, 36, 7, 1, 5)[side]
        img.set(x + w // 2, y, GOLD_HI)
    img.save("entity", "outfit", "wizard_3d.png")


def outfit_astro_body():
    img = Img(64, 64)
    x, y, w, h = TORSO["front"]
    img.grid(x, y, ["wObbOw", "wWWWWw", "wWOBWw", "wWWWWw", "sSSSSs"],
             {"W": ASTRO_HI, "w": ASTRO, "s": ASTRO_SH, "S": BLACK, "O": ASTRO_ORG, "B": ASTRO_BLU, "b": ASTRO_BLU})
    for side in ("right", "left", "back"):
        x, y, w, h = TORSO[side]
        img.rect(x, y, w, h, ASTRO)
        img.rect(x, y, w, 1, ASTRO_ORG)
        img.rect(x, y + h - 1, w, 1, ASTRO_SH)
    img.rect(*TORSO["top"], ASTRO_HI)
    img.rect(*TORSO["bottom"], ASTRO_SH)
    for arm in (ARM_R, ARM_L):
        for side in ("right", "front", "left", "back"):
            x, y, w, h = arm[side]
            img.rect(x, y, w, 3, ASTRO)
            img.rect(x, y, w, 1, ASTRO_ORG)
            img.rect(x, y + 3, w, 1, ASTRO_BLU)
        img.rect(*arm["top"], ASTRO_ORG)
    for leg in (LEG_R, LEG_L):
        for side in ("right", "front", "left", "back"):
            x, y, w, h = leg[side]
            img.rect(x, y, w, 2, ASTRO)
            img.rect(x, y + 2, w, 1, BLACK)
            img.set(x, y + 2, ASTRO_ORG)
        img.rect(*leg["top"], ASTRO)
        img.rect(*leg["bottom"], BLACK_DK)
    img.save("entity", "outfit", "astro_body.png")


def outfit_astro_3d():
    img = Img(64, 64)
    # white helmet trim with mission orange & blue front accent
    sides(img, 0, 0, 13, 1, 9, ASTRO, ASTRO_HI, ASTRO_SH, ASTRO_HI, ASTRO_SH)
    fx, fy, fw, _ = box_faces(0, 0, 13, 1, 9)["front"]
    img.rect(fx + 3, fy, 7, 1, ASTRO_BLU)
    img.rect(fx + 5, fy, 3, 1, ASTRO_ORG)
    # comms antenna stem + orange beacon tip
    sides(img, 0, 12, 1, 4, 1, ASTRO_SH, ASTRO_HI, BLACK, ASTRO_HI, BLACK)
    sides(img, 6, 12, 2, 1, 2, ASTRO_ORG, GOLD_HI, ASTRO_ORG, GOLD_HI, ASTRO_ORG)
    # oxygen jetpack on the back
    sides(img, 0, 20, 5, 4, 2, ASTRO, ASTRO_HI, ASTRO_SH, ASTRO_HI, BLACK)
    bx, by, bw, bh = box_faces(0, 20, 5, 4, 2)["back"]
    img.rect(bx + 1, by + 1, 1, 2, ASTRO_ORG)
    img.rect(bx + 3, by + 1, 1, 2, ASTRO_BLU)
    img.rect(bx, by + 3, bw, 1, BLACK)
    img.save("entity", "outfit", "astro_3d.png")


def outfit_cat_body():
    img = Img(64, 64)
    x, y, w, h = TORSO["front"]
    img.grid(x, y, ["rRGGrr", "cccccc", "cPccPc", "cccccc", "dddddd"],
             {"c": CAT, "d": CAT_DK, "r": RED, "R": RED_HI, "G": GOLD_HI, "P": CAT_PINK})
    for side in ("right", "left", "back"):
        x, y, w, h = TORSO[side]
        img.rect(x, y, w, h, CAT)
        img.rect(x, y, w, 1, RED)
        img.rect(x, y + h - 1, w, 1, CAT_DK)
    img.rect(*TORSO["top"], CAT_HI)
    img.rect(*TORSO["bottom"], CAT_DK)
    for arm in (ARM_R, ARM_L):
        for side in ("right", "front", "left", "back"):
            x, y, w, h = arm[side]
            img.rect(x, y, w, 3, CAT)
            img.rect(x, y, w, 1, CAT_HI)
            img.rect(x, y + 3, w, 1, CAT_PINK)
        img.rect(*arm["top"], CAT_HI)
    for leg in (LEG_R, LEG_L):
        for side in ("right", "front", "left", "back"):
            x, y, w, h = leg[side]
            img.rect(x, y, w, 2, CAT)
            img.rect(x, y + 2, w, 1, WHITE)
        img.rect(*leg["top"], CAT)
        img.rect(*leg["bottom"], CAT_PINK_LO)
    img.save("entity", "outfit", "cat_body.png")


def outfit_cat_3d():
    img = Img(64, 64)
    # two cute cat ears with soft pink inner ear on the front face
    for u in (0, 12):
        sides(img, u, 0, 3, 3, 2, CAT, CAT_HI, CAT_DK, CAT_HI, CAT_DK)
        fx, fy, fw, fh = box_faces(u, 0, 3, 3, 2)["front"]
        img.set(fx + 1, fy + 1, CAT_PINK)
        img.set(fx + 1, fy + 2, CAT_PINK_LO)
    # curled cat tail with cream tip
    sides(img, 0, 8, 1, 1, 4, CAT, CAT_HI, CAT_DK, CAT_HI, CAT_DK)
    sides(img, 12, 8, 1, 2, 1, WHITE, WHITE, CAT, WHITE, CAT)
    img.save("entity", "outfit", "cat_3d.png")



# ------------------------------------------------------------------ profession hats
# client/BubieJobHatModel.java draws these boxes; HAT_BOXES is the one list of them, in the model's order. The head of
# the Bubie is the box x -6..6, y -8..0, z -4..4 (screen at z -4): every hat reaches 0.5 below y -8 so it sits on the
# CRT instead of floating over it. texOffs are packed here (pack_hats) and printed for the model: run with --java.
HAT_BOXES = [
    # name,           x,     y,     z,    w, h,  d
    ("straw_brim",   -9.0,  -8.5,  -7.0, 18, 1, 14),
    ("straw_crown",  -5.0, -11.5,  -4.0, 10, 3,  8),
    ("cowboy_brim",  -8.0,  -8.5,  -6.0, 16, 1, 12),
    ("cowboy_curl_r", -9.0, -9.5,  -6.0,  1, 1, 12),
    ("cowboy_curl_l",  8.0, -9.5,  -6.0,  1, 1, 12),
    ("cowboy_crown", -4.5, -12.5,  -3.5,  9, 4,  7),
    ("miner_shell",  -6.5, -10.5,  -4.5, 13, 3,  9),
    ("miner_top",    -5.0, -11.5,  -3.5, 10, 1,  7),
    ("miner_brim",   -6.5,  -8.5,  -6.5, 13, 1,  2),
    ("miner_lamp",   -1.5, -10.5,  -5.5,  3, 2,  1),
    ("hard_shell",   -6.5, -10.5,  -4.5, 13, 3,  9),
    ("hard_top",     -5.0, -11.5,  -3.5, 10, 1,  7),
    ("hard_ridge",   -0.5, -12.5,  -3.5,  1, 1,  7),
    ("hard_brim",    -6.5,  -8.5,  -6.5, 13, 1,  2),
    ("beanie_fold",  -7.0,  -8.5,  -5.0, 14, 1, 10),
    ("beanie_cap",   -6.5, -11.5,  -4.5, 13, 3,  9),
    ("beanie_pom",   -1.5, -13.5,  -1.5,  3, 2,  3),
    ("cap_crown",    -6.5, -10.5,  -4.5, 13, 3,  9),
    ("cap_button",   -1.0, -11.5,  -1.0,  2, 1,  2),
    ("cap_visor",    -5.0,  -8.5,  -7.5, 10, 1,  3),
    ("helm_shell",   -6.5, -10.5,  -4.5, 13, 3,  9),
    ("helm_top",     -5.0, -11.5,  -3.5, 10, 1,  7),
    ("helm_plume",   -0.5, -13.5,  -3.0,  1, 2,  7),
    ("bandana_band", -6.5,  -9.5,  -4.5, 13, 2,  9),
    ("bandana_knot", -1.0,  -9.5,   4.5,  2, 2,  1),
    ("bandana_tail", -1.5,  -7.5,   4.5,  3, 2,  1),
]


def pack_hats(size=128):
    """Shelf-packs the UV block of every box (2*(w+d) wide, d+h tall) into the atlas; fails if they do not fit."""
    out, x, y, row = {}, 0, 0, 0
    for name, _, _, _, w, h, d in HAT_BOXES:
        bw, bh = 2 * (w + d), d + h
        if x + bw > size:
            x, y, row = 0, y + row, 0
        assert y + bh <= size, "the hats do not fit the atlas"
        out[name] = (x, y)
        x, row = x + bw, max(row, bh)
    return out


def hat_box(img, uv, w, h, d, side, top=None, bottom=None, hi=None, lo=None):
    """Paints all six faces of one box: sides with a lit top row and a shaded bottom row."""
    u, v = uv
    faces = box_faces(u, v, w, h, d)
    for name in ("right", "left", "front", "back"):
        x, y, ww, hh = faces[name]
        img.rect(x, y, ww, hh, side)
        if hi is not None and hh > 1:
            img.rect(x, y, ww, 1, hi)
        if lo is not None and hh > 1:
            img.rect(x, y + hh - 1, ww, 1, lo)
    img.rect(*faces["top"], top or hi or side)
    img.rect(*faces["bottom"], bottom or lo or side)
    return faces


STRAW, STRAW_HI, STRAW_LO = rgb("D9BC7A"), rgb("EAD49A"), rgb("B99551")
HATBAND = rgb("8C3B2E")
COWBOY, COWBOY_HI, COWBOY_LO = rgb("8B6A45"), rgb("A8865C"), rgb("5F452C")
MINER_Y, MINER_YHI, MINER_YLO = rgb("E8C43C"), rgb("F6DE7A"), rgb("B08F22")
LAMP, LAMP_RIM = rgb("FFF6CC"), rgb("6B5A2A")
HARD_O, HARD_OHI, HARD_OLO = rgb("E8832E"), rgb("F5A860"), rgb("B05E1C")
PLAID_R, PLAID_D, PLAID_HI = rgb("C23B3B"), rgb("5A1E22"), rgb("E05A5A")
CAP_B, CAP_BHI, CAP_BLO = rgb("3F6FB5"), rgb("6A95D2"), rgb("2B4F85")
BADGE = rgb("F4BF69")
IRON, IRON_HI, IRON_LO = rgb("9AA0A8"), rgb("C6CCD2"), rgb("6E747C")
PLUME, PLUME_HI = rgb("B8302F"), rgb("D9534F")
BANDANA, BANDANA_HI, BANDANA_LO = rgb("2F7A8C"), rgb("4C9DB0"), rgb("1F5664")


def job_hats():
    """128x128 atlas of the profession hats (client/BubieJobHatModel.java), one UV block per box of HAT_BOXES."""
    uv = pack_hats()
    size = {name: (w, h, d) for name, _, _, _, w, h, d in HAT_BOXES}
    img = Img(128, 128)

    def box(name, *colors, **kw):
        return hat_box(img, uv[name], *size[name], *colors, **kw)

    # farmer: a wide straw hat, woven, with a red band round the crown
    f = box("straw_brim", STRAW, top=STRAW, bottom=STRAW_LO)
    x, y, w, h = f["top"]
    for yy in range(h):
        for xx in range(w):
            if (xx + yy) % 2 == 0:
                img.set(x + xx, y + yy, STRAW_HI)
    f = box("straw_crown", STRAW, top=STRAW_HI, hi=STRAW_HI)
    for name in ("right", "left", "front", "back"):
        x, y, w, h = f[name]
        img.rect(x, y + h - 1, w, 1, HATBAND)
    # rancher: a leather cowboy hat, curled brim and a dented crown with a dark band
    box("cowboy_brim", COWBOY, top=COWBOY, bottom=COWBOY_LO)
    box("cowboy_curl_r", COWBOY_HI, top=COWBOY_HI)
    box("cowboy_curl_l", COWBOY_HI, top=COWBOY_HI)
    f = box("cowboy_crown", COWBOY, top=COWBOY_HI, hi=COWBOY_HI)
    for name in ("right", "left", "front", "back"):
        x, y, w, h = f[name]
        img.rect(x, y + h - 1, w, 1, COWBOY_LO)
    x, y, w, h = f["top"]
    img.rect(x + w // 2, y + 1, 1, h - 2, COWBOY_LO)
    # miner: a yellow hard hat with a head lamp (the lens glows in the dark: see OutfitLayer)
    box("miner_shell", MINER_Y, hi=MINER_YHI, lo=MINER_YLO)
    box("miner_top", MINER_YHI, top=MINER_YHI)
    box("miner_brim", MINER_Y, top=MINER_Y, bottom=MINER_YLO)
    f = box("miner_lamp", LAMP_RIM, top=LAMP_RIM, bottom=LAMP_RIM)
    x, y, w, h = f["front"]
    img.rect(x, y, w, h, LAMP)
    # builder and quarry: an orange hard hat with a ridge and a white reflective stripe
    f = box("hard_shell", HARD_O, hi=HARD_OHI, lo=HARD_OLO)
    for name in ("right", "left", "front", "back"):
        x, y, w, h = f[name]
        img.rect(x, y + 1, w, 1, WHITE)
    box("hard_top", HARD_OHI, top=HARD_OHI)
    box("hard_ridge", HARD_O, top=HARD_OHI)
    box("hard_brim", HARD_O, top=HARD_O, bottom=HARD_OLO)
    # lumberjack: a red plaid beanie with a dark fold and a white pom
    f = box("beanie_cap", PLAID_R, top=PLAID_R)
    for name in ("right", "left", "front", "back", "top"):
        x, y, w, h = f[name]
        for yy in range(h):
            for xx in range(w):
                if xx % 3 == 1 or yy % 3 == 1:
                    img.set(x + xx, y + yy, PLAID_D if (xx % 3 == 1 and yy % 3 == 1) else PLAID_HI)
    box("beanie_fold", PLAID_D, top=PLAID_D)
    box("beanie_pom", WHITE, top=WHITE, lo=WHITE_SH)
    # courier: a blue cap with a gold badge, a button on top and a dark visor
    f = box("cap_crown", CAP_B, top=CAP_BHI, hi=CAP_BHI, lo=CAP_BLO)
    x, y, w, h = f["front"]
    img.rect(x + w // 2 - 1, y + 1, 2, 1, BADGE)
    box("cap_button", CAP_BHI, top=CAP_BHI)
    box("cap_visor", CAP_BLO, top=CAP_BLO)
    # guard: an iron helm, riveted, with a red plume
    f = box("helm_shell", IRON, hi=IRON_HI, lo=IRON_LO)
    for name in ("right", "left", "front", "back"):
        x, y, w, h = f[name]
        for xx in range(1, w, 3):
            img.set(x + xx, y + 1, IRON_LO)
    box("helm_top", IRON_HI, top=IRON_HI)
    box("helm_plume", PLUME, top=PLUME_HI, hi=PLUME_HI)
    # digger and collector: a teal bandana with white dots, knotted at the back
    f = box("bandana_band", BANDANA, top=BANDANA, hi=BANDANA_HI, lo=BANDANA_LO)
    for name in ("right", "left", "front", "back", "top"):
        x, y, w, h = f[name]
        for yy in range(h):
            for xx in range(w):
                if (xx + 2 * yy) % 4 == 0:
                    img.set(x + xx, y + yy, WHITE)
    box("bandana_knot", BANDANA_LO, top=BANDANA)
    box("bandana_tail", BANDANA, top=BANDANA, lo=BANDANA_LO)
    img.save("entity", "outfit", "job_hats.png")


def java_hats():
    """The addBox lines of BubieJobHatModel.createLayer, with the packed texOffs."""
    uv = pack_hats()
    for name, x, y, z, w, h, d in HAT_BOXES:
        u, v = uv[name]
        print('        box(hat, "%s", %d, %d, %.1fF, %.1fF, %.1fF, %d, %d, %d);' % (name, u, v, x, y, z, w, h, d))


def dj_headphones():
    """Chunky retro studio DJ headphones (64x64) with amber glowing ear-cup pads."""
    img = Img(64, 64)

    def paint_box(u, v, w, h, d, base, hi, lo, top=None):
        f = box_faces(u, v, w, h, d)
        for name, (x, y, fw, fh) in f.items():
            c = top if (name == "top" and top) else (lo if name == "bottom" else base)
            img.rect(x, y, fw, fh, c)
            if name in ("front", "back", "left", "right") and fh >= 2:
                img.rect(x, y, fw, 1, hi)
                img.rect(x, y + fh - 1, fw, 1, lo)

    # graphite headband with padded ivory/amber underside feel
    paint_box(0, 0, 14, 1, 3, C1, C0, C4, top=C0)
    # side stems connecting band to ear cups
    paint_box(0, 6, 1, 3, 2, C2, C1, C4, top=C1)
    paint_box(8, 6, 1, 3, 2, C2, C1, C4, top=C1)
    # plush studio ear cups hugging the CRT sides
    paint_box(0, 14, 2, 4, 4, C1, C0, C4, top=C0)
    paint_box(16, 14, 2, 4, 4, C1, C0, C4, top=C0)
    # amber glowing outer accent pads (drawn full-bright on the emissive pass)
    paint_box(0, 24, 1, 2, 2, G1, G0, G2, top=G0)
    paint_box(8, 24, 1, 2, 2, G1, G0, G2, top=G0)
    img.save("entity", "outfit", "dj_headphones.png")


if __name__ == "__main__":
    import sys
    if "--java" in sys.argv:
        java_hats()
        sys.exit()
    entity()
    item_bubie()
    item_clipboard()
    item_wireless_station()
    item_chips()
    station()
    outfit_santa_body()
    outfit_santa_3d()
    outfit_elf_body()
    outfit_elf_3d()
    outfit_maid_body()
    outfit_maid_3d()
    outfit_wizard_body()
    outfit_wizard_3d()
    outfit_astro_body()
    outfit_astro_3d()
    outfit_cat_body()
    outfit_cat_3d()
    job_hats()
    dj_headphones()
