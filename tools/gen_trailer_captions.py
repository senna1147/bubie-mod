#!/usr/bin/env python3
"""
Generates authentic Bubie-UI / Minecraft pixel-art caption overlays (1080px wide)
using the official Minecraft font (ascii.png), real Minecraft & Bubie item icons,
and BubieUi's signature cream CRT casing, dark recessed scanline screen, and amber LED.
"""
import os
import struct
import subprocess
import sys
import tempfile
import zipfile
import zlib

OUT_DIR = sys.argv[1] if len(sys.argv) > 1 else "runs/trailer-shaders/trailer/captions"
os.makedirs(OUT_DIR, exist_ok=True)

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
MC_JAR = os.path.join(ROOT, "build/moddev/artifacts/neoforge-21.1.265-client-extra-aka-minecraft-resources.jar")
BUBIE_TEX = os.path.join(ROOT, "src/main/resources/assets/bubie/textures")

# BubieUi.Theme.DEFAULT exact palette (R, G, B, A)
OUTLINE = (0x3B, 0x35, 0x37, 255)
CREAM_HI = (0xFF, 0xF9, 0xEE, 255)
CREAM = (0xF3, 0xE7, 0xD5, 255)
CREAM_SHADE = (0xDD, 0xCB, 0xB2, 255)
CREAM_DEEP = (0xBF, 0xA5, 0x86, 255)

SCREEN = (0x2A, 0x26, 0x29, 255)
SCREEN_DEEP = (0x1B, 0x18, 0x1E, 255)
SCREEN_SCAN = (0x22, 0x1E, 0x23, 255)

AMBER_LIGHT = (0xFF, 0xE6, 0xB0, 255)
AMBER = (0xF4, 0xBF, 0x69, 255)
AMBER_DARK = (0xC9, 0x8F, 0x3A, 255)
GREEN_LED = (0x8F, 0xD1, 0x8A, 255)
RED_LED = (0xE8, 0x6A, 0x5A, 255)

TEXT_SHADOW = (0x14, 0x11, 0x16, 255)
DROP_SHADOW = (0x08, 0x07, 0x0B, 140)

# Theme accents per caption: (title_color, led_color)
GOLD = ((0xFF, 0xD1, 0x66, 255), AMBER)
ROSE = ((0xFF, 0x8F, 0xA3, 255), RED_LED)
MINT = ((0x8F, 0xE3, 0x9B, 255), GREEN_LED)
CYAN = ((0x72, 0xEF, 0xDD, 255), (0x72, 0xEF, 0xDD, 255))
ICE = ((0xA9, 0xE5, 0xFF, 255), (0x72, 0xEF, 0xDD, 255))

# (filename, title, subtitle, icon_source, accent)
# icon_source: ("bubie", rel_path) or ("mc", jar_rel_path)
CAPTIONS = [
    ("cap_00.png", "MEET BUBIE", "Your Living CRT Companion", ("bubie", "item/bubie.png"), GOLD),
    ("cap_01.png", "PET & FEED", "Reacts to every touch", ("mc", "textures/item/redstone.png"), ROSE),
    ("cap_02.png", "OUTFITS & FIRMWARE", "Customize look, voice & perks", ("bubie", "item/chip_program.png"), MINT),
    ("cap_03.png", "AUTO LUMBERJACK", "Chops & replants trees", ("mc", "textures/item/diamond_axe.png"), GOLD),
    ("cap_04.png", "AUTO FARMER", "Harvests & replants crops", ("mc", "textures/item/wheat.png"), GOLD),
    ("cap_05.png", "3D WORLD VIEW", "Control work areas live", ("mc", "textures/item/ender_eye.png"), CYAN),
    ("cap_06.png", "QUARRY MINER", "Carves spiral staircases", ("mc", "textures/item/diamond_pickaxe.png"), CYAN),
    ("cap_07.png", "BUBIE CAM LIVE", "See through their CRT eyes", ("bubie", "item/wireless_station.png"), GOLD),
    ("cap_09.png", "CARRY YOUR BUBIE!", "Wearable backpack companion", ("bubie", "item/bubie.png"), GOLD),
    ("cap_10.png", "WEATHER STATIC", "CRT glitches during storms", ("mc", "textures/item/snowball.png"), ICE),
    ("cap_11.png", "COZY WINTER", "Warming hands & chatting", ("mc", "textures/item/campfire.png"), GOLD),
    ("cap_13.png", "BUBIE DJ PARTY", "Glowing 3D headphones!", ("mc", "textures/item/music_disc_pigstep.png"), CYAN),
    ("cap_14.png", "BUBIE 3.1.0", "Minecraft NeoForge", ("bubie", "item/solid_state_drive.png"), GOLD),
]


def load_rgba_via_ffmpeg(png_bytes: bytes, w: int, h: int) -> list[list[tuple[int, int, int, int]]]:
    raw = subprocess.check_output(
        ["ffmpeg", "-v", "error", "-f", "image2pipe", "-vcodec", "png", "-i", "-", "-f", "rawvideo", "-pix_fmt", "rgba", "-"],
        input=png_bytes,
    )
    grid = []
    idx = 0
    for _ in range(h):
        row = []
        for _ in range(w):
            row.append((raw[idx], raw[idx + 1], raw[idx + 2], raw[idx + 3]))
            idx += 4
        grid.append(row)
    return grid


def write_png(path: str, w: int, h: int, buf: bytearray) -> None:
    def chunk(tag: bytes, data: bytes) -> bytes:
        return struct.pack("!I", len(data)) + tag + data + struct.pack("!I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    raw_rows = bytearray()
    stride = w * 4
    for y in range(h):
        raw_rows.append(0)
        raw_rows.extend(buf[y * stride : (y + 1) * stride])

    ihdr = struct.pack("!IIBBBBB", w, h, 8, 6, 0, 0, 0)
    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", zlib.compress(bytes(raw_rows), 6)) + chunk(b"IEND", b"")
    with open(path, "wb") as f:
        f.write(png)


class Canvas:
    def __init__(self, w: int, h: int):
        self.w = w
        self.h = h
        self.buf = bytearray(w * h * 4)

    def blend_px(self, x: int, y: int, col: tuple[int, int, int, int]) -> None:
        if x < 0 or y < 0 or x >= self.w or y >= self.h:
            return
        a = col[3]
        if a == 0:
            return
        i = (y * self.w + x) * 4
        if a == 255 or self.buf[i + 3] == 0:
            self.buf[i] = col[0]
            self.buf[i + 1] = col[1]
            self.buf[i + 2] = col[2]
            self.buf[i + 3] = a
            return
        fa = a / 255.0
        inv = 1.0 - fa
        self.buf[i] = int(col[0] * fa + self.buf[i] * inv)
        self.buf[i + 1] = int(col[1] * fa + self.buf[i + 1] * inv)
        self.buf[i + 2] = int(col[2] * fa + self.buf[i + 2] * inv)
        self.buf[i + 3] = min(255, int(a + self.buf[i + 3] * inv))

    def fill(self, x0: int, y0: int, x1: int, y1: int, col: tuple[int, int, int, int]) -> None:
        for y in range(max(0, y0), min(self.h, y1)):
            for x in range(max(0, x0), min(self.w, x1)):
                self.blend_px(x, y, col)

    def blit_grid(self, x0: int, y0: int, grid: list[list[tuple[int, int, int, int]]], scale: int = 1) -> None:
        for gy, row in enumerate(grid):
            for gx, col in enumerate(row):
                if col[3] > 0:
                    self.fill(x0 + gx * scale, y0 + gy * scale, x0 + (gx + 1) * scale, y0 + (gy + 1) * scale, col)


class MinecraftFont:
    def __init__(self, ascii_grid: list[list[tuple[int, int, int, int]]]):
        self.glyphs: dict[str, tuple[int, list[tuple[int, int]]]] = {}
        for code in range(32, 127):
            cx = (code % 16) * 8
            cy = (code // 16) * 8
            pts = []
            max_x = -1
            for py in range(8):
                for px in range(8):
                    if ascii_grid[cy + py][cx + px][3] > 128:
                        pts.append((px, py))
                        if px > max_x:
                            max_x = px
            w = 3 if code == 32 else (max_x + 1 if max_x >= 0 else 4)
            self.glyphs[chr(code)] = (w, pts)

    def width(self, text: str) -> int:
        if not text:
            return 0
        total = 0
        for i, ch in enumerate(text):
            w, _ = self.glyphs.get(ch, self.glyphs[" "])
            total += w + (1 if i < len(text) - 1 else 0)
        return total

    def draw(self, canvas: Canvas, x: int, y: int, text: str, scale: int, col: tuple[int, int, int, int], shadow: bool = True) -> None:
        cur_x = x
        for ch in text:
            w, pts = self.glyphs.get(ch, self.glyphs[" "])
            if shadow:
                for px, py in pts:
                    sx = cur_x + px * scale + scale
                    sy = y + py * scale + scale
                    canvas.fill(sx, sy, sx + scale, sy + scale, TEXT_SHADOW)
            for px, py in pts:
                dx = cur_x + px * scale
                dy = y + py * scale
                canvas.fill(dx, dy, dx + scale, dy + scale, col)
            cur_x += (w + 1) * scale


def load_assets() -> tuple[MinecraftFont, dict[tuple[str, str], list[list[tuple[int, int, int, int]]]]]:
    icons: dict[tuple[str, str], list[list[tuple[int, int, int, int]]]] = {}
    with zipfile.ZipFile(MC_JAR, "r") as zf:
        ascii_bytes = zf.read("assets/minecraft/textures/font/ascii.png")
        font = MinecraftFont(load_rgba_via_ffmpeg(ascii_bytes, 128, 128))
        for _, _, _, (kind, rel), _ in CAPTIONS:
            if (kind, rel) in icons:
                continue
            if kind == "mc":
                data = zf.read("assets/minecraft/" + rel)
            else:
                with open(os.path.join(BUBIE_TEX, rel), "rb") as f:
                    data = f.read()
            icons[(kind, rel)] = load_rgba_via_ffmpeg(data, 16, 16)
    return font, icons


def render_caption(font: MinecraftFont, icons: dict, out_path: str, title: str, sub: str, icon_key: tuple[str, str], accent: tuple) -> None:
    title_col, led_col = accent
    ui = 3  # 1 Bubie UI pixel = 3x3 screen pixels (sharp nearest-neighbor)
    t_scale = 2 * ui  # 6x screen px -> 48px tall
    s_scale = 1 * ui  # 3x screen px -> 24px tall
    ico_scale = 1 * ui  # 16 ui-px * 3 = 48px tall (matches title height!)

    t_w_ui = font.width(title) * 2
    s_w_ui = font.width(sub)
    ico_w_ui = 16
    ico_gap_ui = 6

    row1_w_ui = ico_w_ui + ico_gap_ui + t_w_ui
    content_w_ui = max(row1_w_ui, s_w_ui)

    pad_x_ui = 10
    pad_top_ui = 8
    gap_lines_ui = 5
    pad_bot_ui = 8

    scr_w_ui = content_w_ui + pad_x_ui * 2
    # Minimum aesthetic width so short titles still feel balanced
    scr_w_ui = max(scr_w_ui, 168)
    scr_h_ui = pad_top_ui + 16 + gap_lines_ui + 8 + pad_bot_ui

    bezel_x_ui = 6
    bezel_y_ui = 6
    box_w_ui = scr_w_ui + bezel_x_ui * 2
    box_h_ui = scr_h_ui + bezel_y_ui * 2

    # Final canvas is 1080px wide so ffmpeg overlay can center at x=0
    cw = 1080
    ch = box_h_ui * ui + 16
    canvas = Canvas(cw, ch)

    bx = (cw - box_w_ui * ui) // 2
    by = 4

    # Soft pixel drop shadow behind the CRT casing
    canvas.fill(bx + 2 * ui, by + 2 * ui, bx + (box_w_ui + 2) * ui - ui, by + (box_h_ui + 2) * ui - ui, DROP_SHADOW)

    # BubieUi.casing() exact stepped corners & bevel
    def uf(ux0: int, uy0: int, ux1: int, uy1: int, col: tuple[int, int, int, int]) -> None:
        canvas.fill(bx + ux0 * ui, by + uy0 * ui, bx + ux1 * ui, by + uy1 * ui, col)

    uf(2, 0, box_w_ui - 2, box_h_ui, OUTLINE)
    uf(0, 2, box_w_ui, box_h_ui - 2, OUTLINE)
    uf(1, 1, box_w_ui - 1, box_h_ui - 1, OUTLINE)
    uf(2, 1, box_w_ui - 2, box_h_ui - 1, CREAM)
    uf(1, 2, box_w_ui - 1, box_h_ui - 2, CREAM)
    uf(2, 2, box_w_ui - 2, 3, CREAM_HI)
    uf(2, 2, 3, box_h_ui - 2, CREAM_HI)
    uf(2, box_h_ui - 3, box_w_ui - 2, box_h_ui - 2, CREAM_SHADE)
    uf(box_w_ui - 3, 2, box_w_ui - 2, box_h_ui - 2, CREAM_SHADE)

    # Signature Bubie CRT corner rivets & glowing power LED (bottom-right bezel)
    uf(3, 3, 4, 4, CREAM_DEEP)
    uf(box_w_ui - 4, 3, box_w_ui - 3, 4, CREAM_DEEP)
    uf(3, box_h_ui - 4, 4, box_h_ui - 3, CREAM_DEEP)
    uf(box_w_ui - 4, box_h_ui - 4, box_w_ui - 3, box_h_ui - 3, CREAM_DEEP)
    uf(box_w_ui - 11, box_h_ui - 4, box_w_ui - 6, box_h_ui - 2, OUTLINE)
    uf(box_w_ui - 10, box_h_ui - 3, box_w_ui - 7, box_h_ui - 2, led_col)

    # BubieUi.screen() recessed CRT display
    sx = bezel_x_ui
    sy = bezel_y_ui
    uf(sx - 1, sy - 1, sx + scr_w_ui + 1, sy + scr_h_ui + 1, CREAM_DEEP)
    uf(sx, sy, sx + scr_w_ui + 1, sy + scr_h_ui + 1, CREAM_HI)
    uf(sx, sy, sx + scr_w_ui, sy + scr_h_ui, SCREEN)
    uf(sx, sy, sx + scr_w_ui, sy + 2, SCREEN_DEEP)
    uf(sx, sy, sx + 2, sy + scr_h_ui, SCREEN_DEEP)

    # Subtle CRT scanlines inside the dark screen
    for l_y in range(sy + 3, sy + scr_h_ui - 1, 2):
        uf(sx + 2, l_y, sx + scr_w_ui - 1, l_y + 1, SCREEN_SCAN)

    # Centered Row 1: [Minecraft/Bubie 16x16 Icon] + [TITLE]
    row1_x_ui = sx + (scr_w_ui - row1_w_ui) // 2
    row1_y_ui = sy + pad_top_ui
    canvas.blit_grid(bx + row1_x_ui * ui, by + row1_y_ui * ui, icons[icon_key], scale=ico_scale)

    title_x_px = bx + (row1_x_ui + ico_w_ui + ico_gap_ui) * ui
    title_y_px = by + (row1_y_ui + 1) * ui
    font.draw(canvas, title_x_px, title_y_px, title, t_scale, title_col, shadow=True)

    # Centered Row 2: [Subtitle]
    sub_x_px = bx + (sx + (scr_w_ui - s_w_ui) // 2) * ui
    sub_y_px = by + (row1_y_ui + 16 + gap_lines_ui) * ui
    font.draw(canvas, sub_x_px, sub_y_px, sub, s_scale, CREAM, shadow=True)

    write_png(out_path, cw, ch, canvas.buf)


font, icons = load_assets()
for fname, title, sub, icon_key, accent in CAPTIONS:
    render_caption(font, icons, os.path.join(OUT_DIR, fname), title, sub, icon_key, accent)

print(f"Generated {len(CAPTIONS)} Bubie CRT Minecraft captions in {OUT_DIR}")
