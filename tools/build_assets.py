#!/usr/bin/env python3
"""Builds the generated part of the Bubie Bedrock resource pack from the Java mod's assets.

Everything the Java client composes at runtime (LookTextures: recoloured bodies, the face put together from eye and
mouth pieces, CRT frames, the equalizer, the battery) is baked here, because Bedrock has no dynamic textures.

  python3 tools/build_assets.py <path-to-bubie-mod>

Outputs into packs/Bubie_RP (textures, geometry, render controller arrays, sounds, texts).
"""
import json
import os
import shutil
import sys

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RP = os.path.join(ROOT, "packs", "Bubie_RP")
BP = os.path.join(ROOT, "packs", "Bubie_BP")
JAVA = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(ROOT), "senna1147", "bubie-mod")
ASSETS = os.path.join(JAVA, "src", "main", "resources", "assets", "bubie")
TEX = os.path.join(ASSETS, "textures")


def hexrgb(h):
    h = h.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16))


# ----------------------------------------------------------------------------- palettes (entity/Look.java)
SHELLS = [
    ("ivory", ["#FFF9EE", "#F3E7D5", "#DDCBB2", "#BFA586"]),
    ("pink", ["#FFEFF4", "#F8CCDB", "#E6A7BF", "#C9849F"]),
    ("lavender", ["#F4EEFF", "#D9CBF5", "#B9A5E6", "#937CCB"]),
    ("baby_blue", ["#EEF7FF", "#C8E2F8", "#A2C6E8", "#7DA2C9"]),
    ("mint", ["#EEFCF8", "#C7EDE4", "#9ED9CF", "#73B5AA"]),
    ("peach", ["#FFF3EA", "#FBD6BF", "#EDB596", "#CC9172"]),
    ("lemon", ["#FFFCE8", "#FAEFAE", "#EBD97D", "#C9B55A"]),
    ("charcoal", ["#8A8590", "#6B6670", "#524E57", "#3C3940"]),
]
CLOTHS = [
    ("black", ["#4C4547", "#38333A", "#29252B", "#736B6C", "#1B181E"]),
    ("charcoal", ["#7A7582", "#5B5662", "#3F3B45", "#97919E", "#292630"]),
    ("midnight", ["#4B4359", "#352F42", "#231E2D", "#71647E", "#151220"]),
    ("white", ["#FFFFFF", "#ECE8E1", "#C9C2B6", "#FFFFFF", "#8D8278"]),
    ("purple", ["#7E4EB8", "#5D3591", "#3E2166", "#A169C8", "#1C0D47"]),
    ("red", ["#E86A6A", "#C94848", "#9C3236", "#ED9283", "#6D1426"]),
    ("olive", ["#76834F", "#596339", "#3E4626", "#989E6B", "#2F3115"]),
    ("mustard", ["#F4CF6B", "#E0B14A", "#B88A2E", "#F6E485", "#81470D"]),
    ("pink", ["#FBD3E0", "#F2AFC6", "#D888A6", "#FCDBE1", "#975177"]),
    ("lavender", ["#D9CBF5", "#B9A5E6", "#937CCB", "#E5D4F7", "#5A498E"]),
    ("sky", ["#BFE0F7", "#94C4E8", "#6C9FCB", "#CBECF9", "#3C5A8E"]),
    ("mint", ["#C7EDE4", "#9ED9CF", "#6FB2A6", "#D1F1E5", "#427D7C"]),
]
GLOWS = [
    ("amber", ["#FFE6B0", "#F4BF69", "#C98F3A"]),
    ("mint", ["#D6F3EE", "#9ED9CF", "#5FA79B"]),
    ("pink", ["#FFD9E6", "#F7A8C4", "#C46F92"]),
    ("cyan", ["#C8F6FB", "#6FE3F0", "#2FA6B5"]),
    ("ice", ["#E6F0FF", "#BFD9FF", "#7E9FD1"]),
    ("white", ["#FFFFFF", "#F4F1EA", "#B9B4AA"]),
    ("red", ["#FFC2C2", "#FF5D5D", "#B8333D"]),
    ("purple", ["#E9DBFF", "#C59BFF", "#8A5DD1"]),
]
EYES = ["dots", "happy", "sleepy", "angry", "sad", "closed", "heart", "wide", "stare", "uhoh", "serious", "uuu",
        "eee", "xx", "qp", "404", "meh", "tt", "question"]  # "question" is not pickable: the LOST face
MOUTHS = ["neutral", "smile", "grin", "frown", "angry", "open", "smirk", "cat", "dot", "wavy"]
OUTFITS = ["none", "santa", "elf", "maid", "wizard", "astro", "cat"]

SHELL_KEYS = [hexrgb(h) for h in ["FFF9EE", "F3E7D5", "DDCBB2", "BFA586"]]
LIMB_KEYS = [hexrgb(h) for h in ["F7EEE1", "E2D2BC"]]
CLOTH_KEYS = [hexrgb(h) for h in ["4C4547", "38333A", "29252B", "736B6C", "1B181E"]]
GLOW_KEYS = [hexrgb(h) for h in ["FFE6B0", "F4BF69", "C98F3A"]]

#: Alpha of a glowing texel under entity_emissive_alpha: the lower, the brighter, but never 0 (0 is cut out).
EMISSIVE_ALPHA = 8


def copy_file(src, dst):
    """Copies a file, making the folder it goes into."""
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    shutil.copy(src, dst)


def load(rel):
    return Image.open(os.path.join(TEX, rel)).convert("RGBA")


def save(img, *rel):
    path = os.path.join(RP, *rel)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)
    return path


def write_json(obj, *rel, base=RP):
    path = os.path.join(base, *rel)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(obj, f, indent=2, ensure_ascii=False)
        f.write("\n")


# ----------------------------------------------------------------------------- bodies (LookTextures.body)
def build_bodies():
    base = load("entity/bubie.png")
    overlays = {o: load(f"entity/outfit/{o}_body.png") for o in OUTFITS[1:]}
    # An outfit replaces the hoodie: check that no hoodie pixel shows through, so the hoodie colour does not matter
    # under an outfit and one texture per (casing, outfit) is exact.
    bpx = base.load()
    for name, ov in overlays.items():
        opx = ov.load()
        leaks = sum(1 for y in range(64) for x in range(64)
                    if bpx[x, y][3] and bpx[x, y][:3] in CLOTH_KEYS and opx[x, y][3] < 255)
        if leaks:
            print(f"  note: outfit {name} leaves {leaks} hoodie texels visible (painted with the default hoodie)")
    names = []
    for si, (_, shell) in enumerate(SHELLS):
        shell_rgb = [hexrgb(h) for h in shell]
        variants = [("c", ci, None) for ci in range(len(CLOTHS))] + [("o", oi, OUTFITS[oi]) for oi in range(1, len(OUTFITS))]
        for vi, (kind, idx, outfit) in enumerate(variants):
            cloth_rgb = [hexrgb(h) for h in CLOTHS[idx if kind == "c" else 0][1]]
            swap = {}
            for i, k in enumerate(SHELL_KEYS):
                swap[k] = shell_rgb[i]
            swap[LIMB_KEYS[0]] = shell_rgb[1]
            swap[LIMB_KEYS[1]] = shell_rgb[2]
            for i, k in enumerate(CLOTH_KEYS):
                swap[k] = cloth_rgb[i]
            img = base.copy()
            px = img.load()
            for y in range(img.height):
                for x in range(img.width):
                    r, g, b, a = px[x, y]
                    if a == 0:
                        px[x, y] = (0, 0, 0, 0)
                        continue
                    to = swap.get((r, g, b))
                    if to:
                        px[x, y] = (*to, a)
            if outfit:
                img.alpha_composite(overlays[outfit])
            name = f"b_{si}_{vi}"
            save(img, "textures", "bubie", "body", name + ".png")
            names.append(name)
    return names  # index = shell * 18 + variant


# ----------------------------------------------------------------------------- face atlas (LookTextures.face & co.)
SW, SH = 30, 15            # the screen, in face texels (3 per model pixel)
CELL_W, CELL_H = 32, 17    # one sprite cell: the screen plus a 1-texel gutter
COLS = 8
ATLAS_W, ATLAS_H = 256, 256
SITE_X, SITE_Y = 33, 41    # where the screen sits on the site's 96x96 piece canvas

EQ = [[2, 3, 4, 2, 1, 3, 4, 2, 1], [3, 4, 2, 1, 2, 4, 3, 1, 2], [4, 2, 1, 3, 4, 2, 1, 3, 3],
      [2, 1, 3, 4, 3, 1, 2, 4, 2], [1, 3, 4, 2, 2, 3, 4, 2, 1], [3, 4, 2, 1, 4, 2, 1, 3, 4],
      [4, 2, 1, 3, 3, 4, 2, 1, 3], [2, 3, 4, 4, 1, 2, 3, 4, 2]]

WHITE = (255, 255, 255)


def dim(rgb, k):
    return (int(rgb[0] * k), int(rgb[1] * k), int(rgb[2] * k))


def sprite_names():
    names = [f"eyes_{i}" for i in range(len(EYES))]
    names += [f"mouth_{i}" for i in range(len(MOUTHS))]
    names += [f"eyes_w_{i}" for i in range(len(EYES))]
    names += [f"mouth_w_{i}" for i in range(len(MOUTHS))]
    names += [f"eq_{i}" for i in range(8)]
    names += [f"glitch_{i}" for i in range(4)]
    names += ["crt_dot", "crt_line", "crt_full", "crt_band", "crt_mask", "crt_flash", "scan_crt", "scan_saver"]
    names += ["batt_frame"] + [f"batt_bars_{i}" for i in range(6)] + [f"batt_pulse_{i}" for i in range(5)]
    names += ["saver_a", "saver_b", "saver_c"]
    return names


SPRITES = sprite_names()
assert len(SPRITES) <= COLS * (ATLAS_H // CELL_H), len(SPRITES)


def cell_origin(name):
    i = SPRITES.index(name)
    return (i % COLS) * CELL_W + 1, (i // COLS) * CELL_H + 1


class Sprite:
    """A 30x15 screen picture. Colours are (r, g, b, lit): lit texels glow, unlit ones are plain black."""

    def __init__(self):
        self.px = {}

    def set(self, x, y, rgb, lit=True):
        if 0 <= x < SW and 0 <= y < SH:
            self.px[(x, y)] = (rgb, lit)

    def fill(self, x0, y0, x1, y1, rgb, lit=True):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                self.set(x, y, rgb, lit)

    def stamp(self, part, glow, dx=0, dy=0):
        src = PARTS[part]
        for (x, y), key in src.items():
            tx, ty = x + dx, y + dy
            to = glow[0] if key == GLOW_KEYS[0] else glow[2] if key == GLOW_KEYS[2] else glow[1]
            self.set(tx, ty, to)

    def paste(self, atlas, name):
        ox, oy = cell_origin(name)
        apx = atlas.load()
        for (x, y), (rgb, lit) in self.px.items():
            apx[ox + x, oy + y] = (*rgb, EMISSIVE_ALPHA if lit else 255)


PARTS = {}


def load_parts():
    for kind, names in (("eyes", EYES), ("mouth", MOUTHS)):
        for n in names:
            img = load(f"face_parts/{kind}_{n}.png")
            px = img.load()
            cells = {}
            for y in range(SH):
                for x in range(SW):
                    r, g, b, a = px[SITE_X + x, SITE_Y + y]
                    if a:
                        cells[(x, y)] = (r, g, b)
            PARTS[f"{kind}_{n}"] = cells


def build_face_atlas(glow_hex):
    glow = [hexrgb(h) for h in glow_hex]
    atlas = Image.new("RGBA", (ATLAS_W, ATLAS_H), (0, 0, 0, 0))
    cx, cy = SW // 2, SH // 2
    for i, n in enumerate(EYES):
        s = Sprite(); s.stamp(f"eyes_{n}", glow); s.paste(atlas, f"eyes_{i}")
        s = Sprite(); s.stamp(f"eyes_{n}", [WHITE] * 3); s.paste(atlas, f"eyes_w_{i}")
    for i, n in enumerate(MOUTHS):
        s = Sprite(); s.stamp(f"mouth_{n}", glow); s.paste(atlas, f"mouth_{i}")
        s = Sprite(); s.stamp(f"mouth_{n}", [WHITE] * 3); s.paste(atlas, f"mouth_w_{i}")
    # the DJ's equalizer: 9 bars on the 4 free rows under the eyes
    for f in range(8):
        s = Sprite()
        for bar, h in enumerate(EQ[f]):
            x = 7 + bar * 2
            for k in range(h):
                s.set(x, 13 - k, glow[0] if k == h - 1 else glow[1])
        s.paste(atlas, f"eq_{f}")
    # static when hurt or startled: interference bars and speckles (drawn over the shifted X X face)
    for f in range(4):
        s = Sprite()
        bar_y = (f * 4 + 2) % SH
        s.fill(0, bar_y, SW - 1, bar_y, WHITE)
        dim_y = (f * 5 + 9) % SH
        s.fill(0, dim_y, SW - 1, dim_y, dim(glow[0], 0.55))
        seed = (0x51F3 * (f + 1)) & 0xFFFFFFFF
        for i in range(18):
            seed = (seed * 1103515245 + 12345) & 0xFFFFFFFF
            sx = (seed >> 16) % SW
            seed = (seed * 1103515245 + 12345) & 0xFFFFFFFF
            sy = (seed >> 16) % SH
            s.set(sx, sy, WHITE if i % 3 == 0 else glow[0])
        s.paste(atlas, f"glitch_{f}")
    # an old TV powering on: a dot, a line, the whole width, a glowing band, a letterbox, a flash, scanlines
    s = Sprite(); s.fill(cx - 1, cy, cx + 1, cy, WHITE); s.paste(atlas, "crt_dot")
    s = Sprite(); s.fill(cx - 7, cy, cx + 6, cy, WHITE); s.paste(atlas, "crt_line")
    s = Sprite(); s.fill(0, cy, SW - 1, cy, WHITE); s.paste(atlas, "crt_full")
    s = Sprite(); s.fill(0, cy - 1, SW - 1, cy + 1, glow[0]); s.fill(0, cy, SW - 1, cy, WHITE); s.paste(atlas, "crt_band")
    s = Sprite()
    half = 4
    for y in range(SH):
        if abs(y - cy) > half:
            s.fill(0, y, SW - 1, y, (0, 0, 0), lit=False)
    s.fill(0, cy - half, SW - 1, cy - half, WHITE)
    s.fill(0, cy + half, SW - 1, cy + half, WHITE)
    s.paste(atlas, "crt_mask")
    s = Sprite(); s.fill(0, 0, SW - 1, SH - 1, dim(glow[1], 0.45)); s.paste(atlas, "crt_flash")
    s = Sprite()
    for y in range(0, SH, 2):
        s.fill(0, y, SW - 1, y, dim(glow[2], 0.35))
    s.paste(atlas, "scan_crt")
    s = Sprite()
    for y in range(1, SH, 3):
        s.fill(0, y, SW - 1, y, dim(glow[2], 0.22))
    s.paste(atlas, "scan_saver")
    # charging: an 18x9 battery with a terminal nub and 5 bars
    bx, by, bw, bh = 6, 3, 18, 9
    s = Sprite()
    s.fill(bx, by, bx + bw - 1, by, glow[1]); s.fill(bx, by + bh - 1, bx + bw - 1, by + bh - 1, glow[1])
    s.fill(bx, by, bx, by + bh - 1, glow[1]); s.fill(bx + bw - 1, by, bx + bw - 1, by + bh - 1, glow[1])
    s.fill(bx + bw, by + 2, bx + bw + 1, by + bh - 3, glow[1])
    s.paste(atlas, "batt_frame")
    for filled in range(6):
        s = Sprite()
        for i in range(filled):
            sx = bx + 2 + i * 3
            s.fill(sx, by + 2, sx + 1, by + bh - 3, glow[0])
        s.paste(atlas, f"batt_bars_{filled}")
    for i in range(5):
        s = Sprite()
        sx = bx + 2 + i * 3
        s.fill(sx, by + 2, sx + 1, by + bh - 3, dim(glow[0], 0.55))
        s.paste(atlas, f"batt_pulse_{i}")
    # the screensaver: a tiny CRT icon (and its two fading trails), moved around the screen by an animation
    for name, bright, mid in (("saver_a", glow[0], glow[1]), ("saver_b", dim(glow[1], 0.55), dim(glow[2], 0.35)),
                              ("saver_c", dim(glow[2], 0.30), dim(glow[2], 0.18))):
        s = Sprite()
        s.fill(0, 0, 3, 3, mid)
        for x, y in ((1, 1), (2, 1), (0, 0), (3, 0)):
            s.set(x, y, bright)
        s.paste(atlas, name)
    return atlas


# ----------------------------------------------------------------------------- gear atlas (outfit 3D, hats, headphones)
GEAR_TILES = {"job_hats": (0, 0), "santa": (128, 0), "elf": (192, 0), "maid": (128, 64), "wizard": (192, 64),
              "astro": (0, 128), "cat": (64, 128), "headphones": (128, 128)}
GEAR_SIZE = 256


def box_uv_rect(u, v, w, h, d):
    """Texture rectangle a box-UV cube covers."""
    return (u, v, u + 2 * (d + w), v + d + h)


def build_gear_atlas(emissive_boxes):
    atlas = Image.new("RGBA", (GEAR_SIZE, GEAR_SIZE), (0, 0, 0, 0))
    src = {"job_hats": "entity/outfit/job_hats.png", "headphones": "entity/outfit/dj_headphones.png"}
    for o in OUTFITS[1:]:
        src[o] = f"entity/outfit/{o}_3d.png"
    for tile, (tx, ty) in GEAR_TILES.items():
        img = load(src[tile])
        px = img.load()
        for y in range(img.height):
            for x in range(img.width):
                r, g, b, a = px[x, y]
                px[x, y] = (r, g, b, 255) if a >= 128 else (0, 0, 0, 0)
        atlas.paste(img, (tx, ty))
    apx = atlas.load()
    for (u0, v0, u1, v1) in emissive_boxes:
        for y in range(v0, v1):
            for x in range(u0, u1):
                r, g, b, a = apx[x, y]
                if a:
                    apx[x, y] = (r, g, b, EMISSIVE_ALPHA)
    return atlas


# ----------------------------------------------------------------------------- geometry
def cube(pivot, box, uv, inflate=None):
    """A Java ModelPart box (relative to its part's pivot, y down) as a Bedrock cube (absolute, y up)."""
    px, py, pz = pivot
    x, y, z, w, h, d = box
    c = {"origin": [px + x, 24 - (py + y + h), pz + z], "size": [w, h, d], "uv": list(uv)}
    if inflate:
        c["inflate"] = inflate
    return c


def bpivot(p):
    return [p[0], 24 - p[1], p[2]]


def deg(rad):
    return round(rad * 57.29577951308232, 3)


def bone(name, parent, pivot, cubes=None, rotation=None):
    b = {"name": name, "pivot": bpivot(pivot)}
    if parent:
        b["parent"] = parent
    if rotation and any(rotation):
        b["rotation"] = [deg(r) for r in rotation]
    if cubes:
        b["cubes"] = cubes
    return b


HEAD = (0.0, 16.0, 0.0)
TORSO = (0.0, 21.0, 0.0)


def body_geometry():
    r_arm, l_arm = (-4.0, 17.0, 0.0), (4.0, 17.0, 0.0)
    r_leg, l_leg = (-1.5, 21.0, 0.0), (1.5, 21.0, 0.0)
    bones = [
        {"name": "root", "pivot": [0, 0, 0]},
        bone("head", "root", HEAD, [cube(HEAD, (-6, -8, -4, 12, 8, 8), (0, 0)),
                                    cube(HEAD, (-4, -7, 4, 8, 6, 3), (0, 16))]),
        bone("torso", "root", TORSO, [cube(TORSO, (-3, -5, -2, 6, 5, 4), (0, 26))]),
        bone("hood", "torso", TORSO, [cube(TORSO, (-2.5, -5, 2, 5, 2, 2), (24, 26))]),
        bone("right_arm", "root", r_arm, [cube(r_arm, (-1, -1, -1, 2, 5, 2), (42, 0))]),
        bone("left_arm", "root", l_arm, [cube(l_arm, (-1, -1, -1, 2, 5, 2), (42, 8))]),
        bone("right_leg", "root", r_leg, [cube(r_leg, (-1, 0, -1, 2, 3, 2), (52, 0))]),
        bone("left_leg", "root", l_leg, [cube(l_leg, (-1, 0, -1, 2, 3, 2), (52, 6))]),
        # the tool sits in the right hand; the engine draws the main-hand item at this bone
        {"name": "rightItem", "parent": "right_arm", "pivot": [-4, 3.5, -0.5]},
    ]
    return geo("geometry.bubie", 64, 64, bones)


def geo(identifier, tw, th, bones):
    return {
        "description": {"identifier": identifier, "texture_width": tw, "texture_height": th,
                        "visible_bounds_width": 3, "visible_bounds_height": 2.5, "visible_bounds_offset": [0, 0.75, 0]},
        "bones": bones,
    }


def plane(name, z, x=-5.0, y=10.0, w=10.0, h=5.0, tw=SW, th=SH):
    """A flat picture on the screen, facing forward: only its north face is drawn."""
    u, v = cell_origin(name)
    return {"origin": [x, y, z], "size": [w, h, 0],
            "uv": {"north": {"uv": [u, v], "uv_size": [tw, th]}}}


def face_geometry():
    z_back, z_face, z_front = -4.02, -4.04, -4.06
    centre = (0.0, 11.5, 0.0)  # java coords of the middle of the screen (bedrock y 12.5)
    bones = [{"name": "root", "pivot": [0, 0, 0]},
             {"name": "head", "parent": "root", "pivot": bpivot(HEAD)},
             {"name": "screen", "parent": "head", "pivot": bpivot(centre)},
             {"name": "eyes", "parent": "screen", "pivot": bpivot(centre)},
             {"name": "mouth", "parent": "screen", "pivot": bpivot(centre)}]

    def leaf(name, parent, z, **kw):
        bones.append({"name": name, "parent": parent, "pivot": bpivot(centre), "cubes": [plane(name, z, **kw)]})

    for n in ("scan_crt", "scan_saver", "crt_flash"):
        leaf(n, "screen", z_back)
    for i in range(len(EYES)):
        leaf(f"eyes_{i}", "eyes", z_face)
        leaf(f"eyes_w_{i}", "eyes", z_face)
    for i in range(len(MOUTHS)):
        leaf(f"mouth_{i}", "mouth", z_face)
        leaf(f"mouth_w_{i}", "mouth", z_face)
    for i in range(8):
        leaf(f"eq_{i}", "screen", z_face)
    leaf("batt_frame", "screen", z_face)
    for i in range(6):
        leaf(f"batt_bars_{i}", "screen", z_face)
    for i in range(5):
        leaf(f"batt_pulse_{i}", "screen", z_face)
    for n in ("crt_dot", "crt_line", "crt_full", "crt_band", "crt_mask"):
        leaf(n, "screen", z_front)
    for i in range(4):
        leaf(f"glitch_{i}", "screen", z_front)
    # the screensaver icon: 4x4 texels, its pivot on the screen's top-left corner so an animation moves it in texels
    corner = [-5.0, 15.0, 0.0]
    for n in ("saver_c", "saver_b", "saver_a"):
        u, v = cell_origin(n)
        bones.append({"name": n, "parent": "screen", "pivot": corner,
                      "cubes": [{"origin": [-5.0, 15.0 - 4 / 3, z_face], "size": [4 / 3, 4 / 3, 0],
                                 "uv": {"north": {"uv": [u, v], "uv_size": [4, 4]}}}]})
    return geo("geometry.bubie.face", ATLAS_W, ATLAS_H, bones), [b["name"] for b in bones]


JOB_HATS = {
    "hat_straw": ["straw_brim", "straw_crown"],
    "hat_cowboy": ["cowboy_brim", "cowboy_curl_r", "cowboy_curl_l", "cowboy_crown"],
    "hat_miner": ["miner_shell", "miner_top", "miner_brim", "miner_lamp"],
    "hat_hard": ["hard_shell", "hard_top", "hard_ridge", "hard_brim"],
    "hat_beanie": ["beanie_fold", "beanie_cap", "beanie_pom"],
    "hat_cap": ["cap_crown", "cap_button", "cap_visor"],
    "hat_helm": ["helm_shell", "helm_top", "helm_plume"],
    "hat_bandana": ["bandana_band", "bandana_knot", "bandana_tail"],
}
HAT_BOXES = {  # client/BubieJobHatModel.java (texOffs u, v, then the box)
    "straw_brim": (0, 0, -9.0, -8.5, -7.0, 18, 1, 14), "straw_crown": (64, 0, -5.0, -11.5, -4.0, 10, 3, 8),
    "cowboy_brim": (0, 15, -8.0, -8.5, -6.0, 16, 1, 12), "cowboy_curl_r": (56, 15, -9.0, -9.5, -6.0, 1, 1, 12),
    "cowboy_curl_l": (82, 15, 8.0, -9.5, -6.0, 1, 1, 12), "cowboy_crown": (0, 28, -4.5, -12.5, -3.5, 9, 4, 7),
    "miner_shell": (32, 28, -6.5, -10.5, -4.5, 13, 3, 9), "miner_top": (76, 28, -5.0, -11.5, -3.5, 10, 1, 7),
    "miner_brim": (0, 40, -6.5, -8.5, -6.5, 13, 1, 2), "miner_lamp": (30, 40, -1.5, -10.5, -5.5, 3, 2, 1),
    "hard_shell": (38, 40, -6.5, -10.5, -4.5, 13, 3, 9), "hard_top": (82, 40, -5.0, -11.5, -3.5, 10, 1, 7),
    "hard_ridge": (0, 52, -0.5, -12.5, -3.5, 1, 1, 7), "hard_brim": (16, 52, -6.5, -8.5, -6.5, 13, 1, 2),
    "beanie_fold": (46, 52, -7.0, -8.5, -5.0, 14, 1, 10), "beanie_cap": (0, 63, -6.5, -11.5, -4.5, 13, 3, 9),
    "beanie_pom": (44, 63, -1.5, -13.5, -1.5, 3, 2, 3), "cap_crown": (56, 63, -6.5, -10.5, -4.5, 13, 3, 9),
    "cap_button": (100, 63, -1.0, -11.5, -1.0, 2, 1, 2), "cap_visor": (0, 75, -5.0, -8.5, -7.5, 10, 1, 3),
    "helm_shell": (26, 75, -6.5, -10.5, -4.5, 13, 3, 9), "helm_top": (70, 75, -5.0, -11.5, -3.5, 10, 1, 7),
    "helm_plume": (104, 75, -0.5, -13.5, -3.0, 1, 2, 7), "bandana_band": (0, 87, -6.5, -9.5, -4.5, 13, 2, 9),
    "bandana_knot": (44, 87, -1.0, -9.5, 4.5, 2, 2, 1), "bandana_tail": (50, 87, -1.5, -7.5, 4.5, 3, 2, 1),
}


def gear_geometry():
    """Outfit pieces (client/BubieOutfitModel.java), job hats and DJ headphones, all on one atlas."""
    bones = [{"name": "root", "pivot": [0, 0, 0]},
             {"name": "head", "parent": "root", "pivot": bpivot(HEAD)},
             {"name": "torso", "parent": "root", "pivot": bpivot(TORSO)}]
    emissive = []

    def add(name, parent, tile, tex, box, offset=(0, 0, 0), rot=None, base=HEAD, glow=False):
        """offset/rot: the part's PartPose relative to its parent's pivot (base = that parent's absolute pivot)."""
        pivot = (base[0] + offset[0], base[1] + offset[1], base[2] + offset[2])
        cubes = None
        if box:
            tx, ty = GEAR_TILES[tile]
            u, v = tex[0] + tx, tex[1] + ty
            cubes = [cube(pivot, box, (u, v))]
            if glow:
                emissive.append(box_uv_rect(u, v, box[3], box[4], box[5]))
        bones.append(bone(name, parent, pivot, cubes, rot))
        return pivot

    def offs(a, b):
        return (a[0] + b[0], a[1] + b[1], a[2] + b[2])

    # --- Santa
    add("santa_hat", "head", None, None, None)
    add("santa_brim", "santa_hat", "santa", (0, 0), (-6.5, -9.5, -4.5, 13, 2, 9))
    add("santa_base", "santa_hat", "santa", (0, 12), (-4.5, -11.5, -3.5, 9, 2, 7))
    add("santa_middle", "santa_hat", "santa", (0, 22), (-3.0, -2.0, -2.5, 6, 2, 5), (0, -11.5, 0), (0, 0, 0.18))
    tip = add("santa_tip", "santa_hat", "santa", (0, 30), (-2.0, -2.0, -2.0, 4, 2, 4), (1.0, -13.0, 0), (0, 0, 0.55))
    add("santa_pompom", "santa_tip", "santa", (0, 37), (-1.5, -1.5, -1.5, 3, 3, 3), (3.0, -2.0, 0), base=tip)
    # --- Elf
    add("elf_hat", "head", None, None, None)
    add("elf_brim", "elf_hat", "elf", (0, 0), (-6.5, -9.5, -4.5, 13, 2, 9))
    add("elf_base", "elf_hat", "elf", (0, 12), (-4.5, -11.5, -3.5, 9, 2, 7))
    add("elf_middle", "elf_hat", "elf", (0, 22), (-3.0, -3.0, -2.5, 6, 3, 5), (0, -11.5, 0), (0, 0, -0.12))
    tip = add("elf_tip", "elf_hat", "elf", (0, 31), (-1.5, -3.0, -1.5, 3, 3, 3), (0, -14.5, -0.5), (-0.12, 0, -0.30))
    add("elf_bell", "elf_tip", "elf", (0, 38), (-1.0, -1.0, -1.0, 2, 2, 2), (0, -3.0, 0), base=tip)
    add("elf_collar", "torso", "elf", (0, 44), (-3.5, -4.5, -2.5, 7, 1, 5), base=TORSO)
    # --- Maid
    add("maid_band", "head", None, None, None)
    add("maid_band_strip", "maid_band", "maid", (0, 0), (-6.5, -8.8, -2.0, 13, 1, 3))
    add("maid_frill_center", "maid_band", "maid", (0, 6), (-4.5, -10.8, -1.0, 9, 2, 1))
    add("maid_frill_top", "maid_band", "maid", (22, 6), (-2.5, -11.8, -1.0, 5, 1, 1))
    add("maid_ribbon_left", "maid_band", "maid", (0, 12), (-1.0, 0.0, -1.0, 1, 3, 2), (-6.0, -8.3, -0.5))
    add("maid_ribbon_right", "maid_band", "maid", (8, 12), (0.0, 0.0, -1.0, 1, 3, 2), (6.0, -8.3, -0.5))
    add("maid_skirt", "torso", "maid", (0, 20), (-3.5, -1.0, -2.5, 7, 1, 5), base=TORSO)
    add("maid_bow", "torso", "maid", (0, 28), (-2.0, -3.5, 2.0, 4, 2, 1), base=TORSO)
    add("maid_bow_tails", "maid_bow", "maid", (12, 28), (-1.0, 0.0, -0.5, 2, 2, 1), (0, -1.6, 2.5), base=TORSO)
    # --- Wizard
    add("wizard_hat", "head", None, None, None)
    add("wizard_brim", "wizard_hat", "wizard", (0, 0), (-8.0, -9.0, -6.0, 16, 1, 12))
    add("wizard_cone_base", "wizard_hat", "wizard", (0, 14), (-5.0, -12.0, -4.0, 10, 3, 8))
    add("wizard_cone_mid", "wizard_hat", "wizard", (0, 26), (-3.0, -3.0, -2.5, 6, 3, 5), (0, -12.0, 0), (0, 0, -0.14))
    add("wizard_cone_tip", "wizard_hat", "wizard", (24, 26), (-1.5, -3.0, -1.5, 3, 3, 3), (-0.4, -14.8, 0), (0, 0, -0.36))
    add("wizard_collar", "torso", "wizard", (0, 36), (-3.5, -4.8, -2.5, 7, 1, 5), base=TORSO)
    # --- Astronaut
    add("astro_gear", "head", None, None, None)
    add("astro_band", "astro_gear", "astro", (0, 0), (-6.5, -9.0, -4.5, 13, 1, 9))
    ant = add("astro_antenna", "astro_gear", "astro", (0, 12), (-0.5, -3.5, -0.5, 1, 4, 1), (4.5, -9.0, 0))
    add("astro_antenna_tip", "astro_antenna", "astro", (6, 12), (-1.0, -4.5, -1.0, 2, 1, 2), base=ant)
    add("astro_pack", "torso", "astro", (0, 20), (-2.5, -4.5, 2.0, 5, 4, 2), base=TORSO)
    # --- Kitty
    add("cat_ears", "head", None, None, None)
    add("cat_ear_left", "cat_ears", "cat", (0, 0), (-1.5, -3.0, -1.0, 3, 3, 2), (-4.0, -8.0, -1.0))
    add("cat_ear_right", "cat_ears", "cat", (12, 0), (-1.5, -3.0, -1.0, 3, 3, 2), (4.0, -8.0, -1.0))
    tail = add("cat_tail", "torso", "cat", (0, 8), (-0.5, -0.5, 0.0, 1, 1, 4), (0, -1.2, 2.0), (0.35, 0, 0), base=TORSO)
    add("cat_tail_tip", "cat_tail", "cat", (12, 8), (-0.5, -2.0, 3.0, 1, 2, 1), base=tail)
    # --- profession hats
    for group, parts in JOB_HATS.items():
        add(group, "head", None, None, None)
        for p in parts:
            u, v, x, y, z, w, h, d = HAT_BOXES[p]
            add(p, group, "job_hats", (u, v), (x, y, z, w, h, d), glow=(p == "miner_lamp"))
    # --- DJ headphones
    add("headphones", "head", None, None, None)
    for name, tex, box, glow in (
            ("hp_band_top", (0, 0), (-7.0, -9.5, -1.5, 14, 1, 3), False),
            ("hp_band_r", (0, 6), (-7.5, -8.5, -1.0, 1, 3, 2), False),
            ("hp_band_l", (8, 6), (6.5, -8.5, -1.0, 1, 3, 2), False),
            ("hp_cup_r", (0, 14), (-8.0, -6.0, -2.0, 2, 4, 4), False),
            ("hp_cup_l", (16, 14), (6.0, -6.0, -2.0, 2, 4, 4), False),
            ("hp_glow_r", (0, 24), (-8.5, -5.0, -1.0, 1, 2, 2), True),
            ("hp_glow_l", (8, 24), (7.5, -5.0, -1.0, 1, 2, 2), True)):
        add(name, "headphones", "headphones", tex, box, glow=glow)
    return bones, emissive


def subtree(bones, roots):
    """The bones under any of the given roots, with the head/torso/root bones they hang from."""
    parents = {b["name"]: b.get("parent") for b in bones}

    def under(n):
        while n:
            if n in roots:
                return True
            n = parents.get(n)
        return False

    keep = [b for b in bones if b["name"] in ("root", "head", "torso") or under(b["name"])]
    return keep


OUTFIT_HEAD = {1: ["santa_hat"], 2: ["elf_hat"], 3: ["maid_band"], 4: ["wizard_hat"], 5: ["astro_gear"], 6: ["cat_ears"]}
OUTFIT_BODY = {1: [], 2: ["elf_collar"], 3: ["maid_skirt", "maid_bow"], 4: ["wizard_collar"], 5: ["astro_pack"], 6: ["cat_tail"]}
HAT_ORDER = ["hat_straw", "hat_cowboy", "hat_miner", "hat_hard", "hat_beanie", "hat_cap", "hat_helm", "hat_bandana"]


def gear_geometries(bones):
    geos = [geo("geometry.bubie.gear.none", GEAR_SIZE, GEAR_SIZE, subtree(bones, []))]
    for k in range(1, 7):
        geos.append(geo(f"geometry.bubie.gear.head_{k}", GEAR_SIZE, GEAR_SIZE, subtree(bones, OUTFIT_HEAD[k])))
        geos.append(geo(f"geometry.bubie.gear.body_{k}", GEAR_SIZE, GEAR_SIZE, subtree(bones, OUTFIT_BODY[k])))
    for i, h in enumerate(HAT_ORDER, 1):
        geos.append(geo(f"geometry.bubie.gear.hat_{i}", GEAR_SIZE, GEAR_SIZE, subtree(bones, [h])))
    geos.append(geo("geometry.bubie.gear.dj", GEAR_SIZE, GEAR_SIZE, subtree(bones, ["headphones"])))
    return geos


def station_geometry():
    """The Station's core is an invisible entity; it needs a geometry all the same."""
    return geo("geometry.bubie.empty", 16, 16, [{"name": "root", "pivot": [0, 0, 0]}])


# ----------------------------------------------------------------------------- items, block, icon
ITEMS = ["bubie", "bubie_clipboard", "chip_efficiency", "chip_magnet", "chip_program", "chip_range", "chip_smelting",
         "chip_speed", "hard_drive", "solid_state_drive", "wireless_station"]


def build_items_and_block():
    data = {}
    for n in ITEMS:
        copy_file(os.path.join(TEX, "item", n + ".png"), os.path.join(RP, "textures", "bubie", "items", n + ".png"))
        data["bubie_" + n if not n.startswith("bubie") else n] = {"textures": "textures/bubie/items/" + n}
    write_json({"resource_pack_name": "bubie", "texture_name": "atlas.items", "texture_data": data},
               "textures", "item_texture.json")
    faces = {}
    for f in ("back", "bottom", "front", "side", "top"):
        copy_file(os.path.join(TEX, "block", f"bubie_station_{f}.png"),
                    os.path.join(RP, "textures", "bubie", "blocks", f"bubie_station_{f}.png"))
        faces[f"bubie_station_{f}"] = {"textures": f"textures/bubie/blocks/bubie_station_{f}"}
    write_json({"resource_pack_name": "bubie", "texture_name": "atlas.terrain", "padding": 8, "num_mip_levels": 4,
                "texture_data": faces}, "textures", "terrain_texture.json")
    for pack in (RP, BP):
        icon = Image.open(os.path.join(JAVA, "docs", "logos", "bubie-pack-512.png")).convert("RGBA").resize((256, 256), Image.LANCZOS)
        icon.save(os.path.join(pack, "pack_icon.png"))
    # an invisible 1x1 texture for the Station core
    save(Image.new("RGBA", (16, 16), (0, 0, 0, 0)), "textures", "bubie", "empty.png")
    return data


# ----------------------------------------------------------------------------- sounds
def build_sounds():
    with open(os.path.join(ASSETS, "sounds.json"), encoding="utf-8") as f:
        java = json.load(f)
    defs = {}
    for event, spec in java.items():
        files = []
        for s in spec["sounds"]:
            name = s.split(":")[1]
            copy_file(os.path.join(ASSETS, "sounds", name + ".ogg"), os.path.join(RP, "sounds", "bubie", name + ".ogg"))
            files.append({"name": "sounds/bubie/" + name, "volume": 1.0})
        defs[event] = {"category": "neutral", "sounds": files}
    write_json({"format_version": "1.14.0", "sound_definitions": defs}, "sounds", "sound_definitions.json")
    return sorted(defs)


# ----------------------------------------------------------------------------- main
def main():
    load_parts()
    bodies = build_bodies()
    for gi, (_, ramp) in enumerate(GLOWS):
        save(build_face_atlas(ramp), "textures", "bubie", f"face_{gi}.png")
    gear_bones, emissive = gear_geometry()
    save(build_gear_atlas(emissive), "textures", "bubie", "gear.png")
    face_geo, face_bones = face_geometry()
    write_json({"format_version": "1.12.0", "minecraft:geometry": [body_geometry()]}, "models", "entity", "bubie.geo.json")
    write_json({"format_version": "1.12.0", "minecraft:geometry": [face_geo]}, "models", "entity", "bubie_face.geo.json")
    write_json({"format_version": "1.12.0", "minecraft:geometry": gear_geometries(gear_bones)}, "models", "entity", "bubie_gear.geo.json")
    write_json({"format_version": "1.12.0", "minecraft:geometry": [station_geometry()]}, "models", "entity", "bubie_empty.geo.json")
    build_items_and_block()
    sounds = build_sounds()
    manifest = {
        "bodies": bodies, "glows": len(GLOWS), "eyes": len(EYES), "mouths": len(MOUTHS),
        "face_bones": face_bones, "gear_bones": [b["name"] for b in gear_bones],
        "sounds": sounds, "sprites": SPRITES,
    }
    with open(os.path.join(ROOT, "tools", "generated.json"), "w") as f:
        json.dump(manifest, f, indent=1)
    print(f"bodies: {len(bodies)}  face atlases: {len(GLOWS)}  sprites: {len(SPRITES)}  sounds: {len(sounds)}")


if __name__ == "__main__":
    main()
