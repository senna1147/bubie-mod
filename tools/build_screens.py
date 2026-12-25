#!/usr/bin/env python3
"""Builds the Bubie's own screens from design/ (the mockup drawn at one pixel per GUI pixel, and layout.json):

    ui/server_form.json      the menu (Status, Job, Items, Area, DJ) and the editor, drawn over the game's form
    ui/hud_screen.json       the "My Bubies" cards
    textures/bubie/ui2/      their pictures
    scripts/screens.js       which form entry is which part of a screen

    python3 tools/build_screens.py /path/to/bubie-mod

How a screen works. The scripts show an ordinary form whose title names the screen. Its "buttons" are not drawn as a
list: each is an *entry* that one part of the screen reads (a text, a picture, on/off) and, if that part can be
pressed, reports. Nothing here needs an experiment, and any other form in the game keeps its normal look.
"""
import json
import sys
from pathlib import Path

from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))
from menu_icons import ICONS  # noqa: E402
from statuses import PROBLEMS, STATUS  # noqa: E402
import build_assets as A  # noqa: E402  (reads the Java mod's path from the command line)

ROOT = Path(__file__).resolve().parent.parent
RP = ROOT / "packs" / "Bubie_RP"
BP = ROOT / "packs" / "Bubie_BP"
TEX = "textures/bubie/ui2/"
OUT = RP / "textures" / "bubie" / "ui2"
L = json.loads((ROOT / "design" / "layout.json").read_text())

P = {k: tuple(int(v[i:i + 2], 16) for i in (1, 3, 5)) for k, v in L["palette"].items()}
P.update(scan=(0x26, 0x22, 0x25), red_text=(0xB5, 0x46, 0x3A), white=(255, 255, 255))
#: A capital letter starts one dot under the top of its label.
CAP = 1


def shot(name):
    return Image.open(ROOT / "design" / f"{name}.png").convert("RGBA")


SHOTS = {n: shot(n) for n in ("hud", "status", "job", "items", "area", "editor")}


# ------------------------------------------------------------------------------------------------ pictures
class Art:
    """A picture in screen coordinates: (x, y) is where its top left corner is on the 480x216 canvas."""

    def __init__(self, x, y, w, h, fill=None):
        self.x, self.y, self.w, self.h = x, y, w, h
        self.img = Image.new("RGBA", (w, h), fill + (255,) if fill else (0, 0, 0, 0))

    def box(self, x, y, w, h, c):
        self.img.paste(P[c] + (255,), (x - self.x, y - self.y, x - self.x + w, y - self.y + h))

    def well(self, x, y, w, h, scan=True):
        """A dark screen set into the casing."""
        self.box(x - 1, y - 1, w + 2, h + 2, "casing_deep")
        self.box(x, y, w + 1, h + 1, "casing_hi")
        self.box(x, y, w, h, "screen_deep")
        self.box(x + 2, y + 2, w - 2, h - 2, "screen")
        if scan:
            for yy in range(y + 4, y + h - 1, 4):
                self.box(x + 2, yy, w - 3, 1, "scan")

    def slot(self, x, y):
        self.box(x - 1, y - 1, 20, 20, "casing_hi")
        self.box(x - 1, y - 1, 19, 19, "casing_deep")
        self.box(x, y, 18, 18, "slot")
        self.box(x - 1, y + 18, 1, 1, "casing_deep")
        self.box(x + 18, y - 1, 1, 1, "casing_deep")

    def crop(self, name, x, y, w, h, at=None):
        ax, ay = at or (x, y)
        self.img.paste(SHOTS[name].crop((x, y, x + w, y + h)), (ax - self.x, ay - self.y))

    def save(self, name):
        path = OUT / f"{name}.png"
        path.parent.mkdir(parents=True, exist_ok=True)
        self.img.save(path)


def casing(x, y, w, h):
    """The Bubie's casing as a window frame."""
    a = Art(x, y, w, h)
    a.box(x + 2, y, w - 4, h, "outline")
    a.box(x + 1, y + 1, w - 2, h - 2, "outline")
    a.box(x, y + 2, w, h - 4, "outline")
    a.box(x + 2, y + 1, w - 4, h - 2, "casing")
    a.box(x + 1, y + 2, w - 2, h - 4, "casing")
    a.box(x + 2, y + 2, w - 4, 1, "casing_hi")
    a.box(x + 2, y + 2, 1, h - 4, "casing_hi")
    a.box(x + 2, y + h - 3, w - 4, 1, "casing_shade")
    a.box(x + w - 3, y + 2, 1, h - 4, "casing_shade")
    return a


def nineslice(name, rows, sides):
    """A small picture that stretches: `sides` are the pixels kept at left, top, right and bottom."""
    img = Image.new("RGBA", (len(rows[0]), len(rows)))
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            img.putpixel((x, y), (0, 0, 0, 0) if c is None else c if len(c) == 4 else P[c] + (255,) if isinstance(c, str) else c)
    img.save(OUT / f"{name}.png")
    (OUT / f"{name}.json").write_text(json.dumps({"nineslice_size": sides, "base_size": [img.width, img.height]}) + "\n")


def button(name, top, mid, low):
    nineslice(name, [[top] * 3, [mid] * 3, [low] * 3, [low] * 3], [1, 1, 1, 2])


def cut(name, shotname, x, y, w, h, clear=()):
    """A piece of the mockup, with some of its colours made see-through."""
    img = SHOTS[shotname].crop((x, y, x + w, y + h))
    gone = {P[c] for c in clear}
    px = img.load()
    for j in range(h):
        for i in range(w):
            if px[i, j][:3] in gone:
                px[i, j] = (0, 0, 0, 0)
    img.save(OUT / f"{name}.png")
    return img


def recolor(img, table):
    img = img.copy()
    px = img.load()
    for j in range(img.height):
        for i in range(img.width):
            if px[i, j][3] and px[i, j][:3] in table:
                px[i, j] = table[px[i, j][:3]] + (255,)
    return img


def code(k):
    """A number as two letters (aa, ab ... az, ba): a field that starts with a digit would be read as a number."""
    return chr(97 + k // 26) + chr(97 + k % 26)


TABS = ["status", "job", "items", "area", "dj"]


def pictures():
    if OUT.exists():
        for f in sorted(OUT.rglob("*"), reverse=True):
            f.unlink() if f.is_file() else f.rmdir()
    OUT.mkdir(parents=True, exist_ok=True)
    # ---- the frame every tab shares: casing, rail, right screen
    f = casing(*L["menu_frame"]["casing"])
    x, y, w, h = L["menu_frame"]["tab_rail"]
    f.well(x, y, w, h)
    x, y, w, h = L["menu_frame"]["right_screen"]
    f.well(x, y, w, h)
    x, y, w, h = L["menu_frame"]["face"]
    f.box(x - 3, y - 3, w + 6, h + 6, "screen_deep")
    f.box(x, y, w, h, "screen")
    f.save("frame")
    # ---- tabs, close, pencil
    for i, name in enumerate(TABS):
        tx, ty = 37, 16 + 37 * i
        off = SHOTS["job" if i == 0 else "status"].crop((tx, ty, tx + 36, ty + 36))
        if i < 4:
            on = SHOTS[name].crop((tx, ty, tx + 36, ty + 36))
        else:  # the DJ tab was not drawn selected: the same recolouring as the others
            on = recolor(off, {P["amber"]: P["screen_deep"], P["screen_line"]: P["amber"], P["screen_hover"]: P["amber_light"],
                               P["screen_deep"]: P["amber_dark"]})
        for img, fill, state in ((off, P["screen_line"], "off"), (on, P["amber"], "on")):
            img.paste(fill + (255,), (0, 21, 36, 34))  # the word is a text of the game
            img.save(OUT / f"tab_{name}_{state}.png")
    cut("close", "status", *L["menu_frame"]["close"])
    cut("pencil", "status", 371, 19, 9, 9, ["casing"])
    cut("pencil_dark", "status", 106, 178, 9, 10, ["amber"])
    cut("check", "job", 95, 184, 9, 8, ["amber"])
    cut("arrow_left", "editor", 197, 156, 8, 9, ["casing_shade"])
    cut("arrow_right", "editor", 295, 156, 8, 9, ["casing_shade"])
    amber = {P["ink"]: P["amber"], P["outline"]: P["amber"], P["screen_deep"]: P["amber"]}
    left = recolor(Image.open(OUT / "arrow_left.png"), amber)
    for d, turn in (("left", 0), ("up", 270), ("right", 180), ("down", 90)):
        left.rotate(turn, expand=True).save(OUT / f"go_{d}.png")
    cut("station", "area", 90, 129, 23, 23, ["screen", "scan"])
    # ---- buttons that stretch
    button("btn_amber", "amber_light", "amber", "amber_dark")
    button("btn_dark", "screen_hover", "screen_line", "screen_deep")
    button("btn_tan", "casing_hi", "casing_shade", "casing_deep")
    w1, n = (255, 255, 255, 255), None
    nineslice("focus", [[w1, w1, w1], [w1, n, w1], [w1, w1, w1]], 1)
    nineslice("press", [[(27, 24, 30, 90)] * 3] * 3, 1)
    a8 = P["amber"] + (255,)
    nineslice("picked", [[a8] * 5, [a8] * 5, [a8, a8, n, a8, a8], [a8] * 5, [a8] * 5], 2)
    # ---- what each tab has inside
    cx, cy, cw, ch = 82, 12, 253, 193
    s = Art(cx, cy, cw, ch, P["casing"])
    s.well(*L["status"]["job_card"])
    s.box(89, 34, 34, 34, "screen_deep")
    for i in (0, 1):
        s.well(83 + 127 * i, 126, 122, 30)
    s.save("bg_status")
    s = Art(cx, cy, cw, ch, P["casing"])
    s.well(*L["job"]["grid_panel"], scan=False)
    s.well(*L["job"]["description"])
    s.save("bg_job")
    s = Art(cx, cy, cw, ch, P["casing"])
    for r in range(4):
        for c in range(9):
            s.slot(84 + 20 * c, 28 + 20 * r)
            s.slot(84 + 20 * c, 124 + 20 * r)
    for yy in (28, 52, 76):
        s.slot(273, yy)
    for i in range(4):
        s.slot(273 + 20 * (i % 2), 114 + 20 * (i // 2))
    s.save("bg_items")
    s = Art(cx, cy, cw, ch, P["casing"])
    for k in ("area_card", "chest_card", "home_card"):
        s.well(*L["area"][k])
    s.save("bg_area")
    s = Art(cx, cy, cw, ch, P["casing"])
    s.well(83, 28, 250, 46)
    s.box(89, 34, 34, 34, "screen_deep")
    s.well(83, 81, 250, 37)
    for c in range(9):
        s.slot(84 + 20 * c, 137)
    s.save("bg_dj")
    # locked storage rows: the mockup's hatching, tile by tile (its caption is a text of the game)
    lock = locked()
    lock.save("locked")
    # ---- the editor
    e = casing(*L["editor"]["casing"])
    for row, y0, count in (("shell", 52, 8), ("cloth", 84, 12), ("glow", 116, 8)):
        for i in range(count):
            sx = 188 + 21 * i
            e.crop("editor", sx, y0, 19, 18)
            e.box(sx - 1, y0 - 1, 21, 1, "casing_deep")
            e.box(sx - 1, y0 + 18, 21, 1, "casing_deep")
            e.box(sx - 1, y0, 1, 18, "casing_deep")
            e.box(sx + 19, y0, 1, 18, "casing_deep")
    for k in ("eyes", "mouth"):
        x, y, w, h = L["editor"][k]
        e.well(x, y, w, h, scan=False)
    e.save("bg_look")
    casing(*L["editor"]["casing"]).save("bg_editor")
    ring = Art(186, 50, 23, 22)
    ring.box(186, 50, 23, 22, "amber")
    ring.box(187, 51, 21, 20, "outline")
    ring.img.paste((0, 0, 0, 0), (2, 2, 21, 20))
    ring.save("swatch_last")
    ring.box(208, 51, 1, 20, "casing_deep")  # the frame of the next one is in front of it
    ring.save("swatch_on")
    # ---- bars: one picture per length, so the fill is exact to the pixel
    for name, w, steps, fill, light, frame in (("r", 66, 66, "amber", "amber_light", "outline"), ("e", 156, 156, "amber", "amber_light", "outline"),
                                               ("h", 198, 20, "green", None, "outline"), ("c", 78, 78, "amber", "amber_light", "outline")):
        h = 3 if name == "c" else 6
        for k in range(steps + 1):
            b = Art(0, 0, w + 2, h + 2, P[frame])
            b.box(1, 1, w, h, "screen_deep")
            fw = round(w * k / steps)
            if fw:
                b.box(1, 1, fw, h, fill)
                if name == "h":
                    b.img.paste((0xC7, 0xE8, 0xC4, 255), (1, 1, 1 + fw, 2))
                elif name != "x":
                    b.box(1, 1, fw, 1, light)
            b.save(f"bar/{name}{code(k)}")
    # ---- faces: eyes and mouths in every screen light
    A.load_parts()
    for g, (_, hexes) in enumerate(A.GLOWS):
        rgb = [A.hexrgb(h) for h in hexes]
        for kind, names in (("eyes", A.EYES), ("mouth", A.MOUTHS)):
            for i, part in enumerate(names):
                img = Image.new("RGBA", (30, 15))
                for (px, py), key in A.PARTS[f"{kind}_{part}"].items():
                    if 0 <= px < 30 and 0 <= py < 15:
                        img.putpixel((px, py), (rgb[0] if key == A.GLOW_KEYS[0] else rgb[2] if key == A.GLOW_KEYS[2] else rgb[1]) + (255,))
                p = OUT / "face" / f"{kind[0]}{chr(97 + g)}{code(i)}.png"
                p.parent.mkdir(exist_ok=True)
                img.save(p)
        Image.new("RGBA", (30, 15)).save(OUT / "face" / f"m{chr(97 + g)}{code(10)}.png")
        q = Image.new("RGBA", (30, 15))
        for yy, row in enumerate(["..####..", ".##..##.", ".....##.", "....##..", "...##...", "........", "...##..."]):
            for xx, ch in enumerate(row):
                if ch == "#":
                    q.putpixel((11 + xx, 4 + yy), rgb[1] + (255,))
        q.save(OUT / "face" / f"e{chr(97 + g)}{code(18)}.png")
    Image.new("RGBA", (30, 15)).save(OUT / "none.png")
    # ---- lists: More, Station, journal...
    f = casing(*L["menu_frame"]["casing"])
    f.well(36, 45, 150, 157)
    f.save("bg_list")
    a = Art(0, 0, 96, 51)
    a.box(0, 0, 96, 51, "screen_deep")
    a.box(3, 3, 90, 45, "screen")
    a.save("face_frame")
    f = casing(*L["menu_frame"]["casing"])
    f.well(36, 45, 407, 88)
    f.save("bg_page")
    f = casing(*L["menu_frame"]["casing"])
    for i in range(6):
        f.well(36 + 205 * (i % 2), 45 + 53 * (i // 2), 202, 49)
        f.box(42 + 205 * (i % 2), 58 + 53 * (i // 2), 24, 24, "screen_deep")
    f.save("bg_journal")
    for name, rows in ICONS.items():
        for tone, line, soft in (("", "amber", "amber_dark"), ("_dark", "screen_deep", "amber_dark"), ("_dim", "dim", "screen_hover")):
            img = Image.new("RGBA", (16, 16))
            for yy, row in enumerate(rows.strip().split("\n")):
                for xx, ch in enumerate(row):
                    if ch != ".":
                        img.putpixel((xx, yy), P[line if ch == "#" else soft] + (255,))
            p = OUT / "icon" / f"{name}{tone}.png"
            p.parent.mkdir(exist_ok=True)
            img.save(p)
    # ---- a card of the HUD: its face is the screen's light seen through two masks (eyes above, mouth below), so that
    # a card needs one picture for each eye, mouth and light instead of one for each mix of them
    for g, (_, hexes) in enumerate(A.GLOWS):
        Image.new("RGBA", (2, 2), A.hexrgb(hexes[1]) + (255,)).save(OUT / "face" / f"g{code(g)}.png")
    for kind, y0, y1, n in (("e", 0, 11, 19), ("m", 11, 15, 11)):
        for i in range(n):
            part = Image.open(OUT / "face" / f"{kind}a{code(i)}.png")
            mask = Image.new("RGBA", (30, y1 - y0), P["screen"] + (255,))
            for yy in range(15):
                for xx in range(30):
                    if part.getpixel((xx, yy))[3]:
                        if not y0 <= yy < y1:
                            raise SystemExit(f"{kind}{i}: a dot outside its half of the face")
                        mask.putpixel((xx, yy - y0), (0, 0, 0, 0))
            mask.save(OUT / "face" / f"mask_{kind}{code(i)}.png")
    x, y, w, h = 34, 19, 128, 33
    c = casing(x, y, w, h)
    c.box(x + 5, y + 8, 32, 17, "screen_deep")
    c.box(x + 6, y + 9, 30, 15, "screen")
    c.save("card")
    q = Image.new("RGBA", (16, 16))
    for yy, row in enumerate(["..####..", ".##..##.", ".....##.", "....##..", "...##...", "...##...", "........", "...##..."]):
        for xx, ch in enumerate(row):
            if ch == "#":
                q.putpixel((4 + xx, 4 + yy), P["casing_deep"] + (255,))
    q.save(OUT / "unknown.png")


def locked():
    """Two rows of locked storage: the hatching of the mockup, rebuilt without its caption."""
    a = Art(83, 67, 180, 40, P["slot_locked"])
    for r in (0, 1):
        for c in range(9):
            x, y = 83 + 20 * c, 67 + 20 * r
            a.box(x, y, 20, 1, "casing_shade")
            a.box(x, y + 19, 20, 1, "casing_shade")
            a.box(x, y, 1, 20, "casing_shade")
            a.box(x + 19, y, 1, 20, "casing_shade")
            for dx, dy in ((14, 5), (10, 9), (6, 13), (2, 17)):
                a.box(x + dx, y + dy, 2, 1, "casing_deep")
    return a


# ------------------------------------------------------------------------------------------------ JSON UI
def rgb(c):
    return [round(v / 255, 3) for v in P[c]]


def at(x, y):
    return {"anchor_from": "top_left", "anchor_to": "top_left", "offset": [x, y]}


FORM = "form_buttons"


def bound(name, to=None):
    return {"binding_type": "collection", "binding_collection_name": FORM, "binding_name": name, **({"binding_name_override": to} if to else {})}


def view(expr, target="#visible"):
    return {"binding_type": "view", "source_property_name": expr, "target_property_name": target}


TEXT, ICON = "#form_button_text", "#form_button_texture"


#: The part a controller starts on. (The screen is drawn anew after each press, so this is also where it goes back to.)
FIRST = {"status": "edit", "job": "job_none", "items": "s0", "area": "show", "dj": "d0", "look": "shell0", "outfits": "outfit0", "firmware": "fw0",
         "zone": "go_up", "list": "b0", "page": "b0", "journal": "close"}


class Screen:
    def __init__(self, name, title):
        self.name, self.title = name, title
        self.static, self.live = [], []
        self.entries, self.hits = {}, {}
        self.gated = []  # parts that are not there at all until the scripts give them a state
        self.texts = []  # (key or None, width, lines): checked against every language
        self.n = 0

    def _key(self, kind):
        self.n += 1
        return f"{kind}{self.n}"

    def image(self, tex, x, y, w, h, layer=1):
        self.static.append({self._key("img"): {"type": "image", "texture": TEX + tex, "size": [w, h], "layer": layer, **at(x, y)}})

    def _label(self, text, color, w, align, lines, shadow, localize, layer=6):
        if localize:
            self.texts.append((text, w, lines))
        return {"type": "label", "text": text, "localize": localize, "color": rgb(color), "shadow": shadow, "layer": layer,
                "size": [w, 10 * lines], "text_alignment": align}

    def label(self, key, x, cap, w, color, align="left", lines=1, shadow=False):
        """A fixed text; `cap` is the row where its capitals start."""
        self.static.append({self._key("txt"): {**self._label(key, color, w, align, lines, shadow, True), **at(x, cap - CAP)}})

    def entry(self, name, x, y, w, h, controls, layer=4):
        """One form entry, as a panel at a place: everything inside reads it."""
        first = 10 if FIRST.get(self.name) == name else 1 if name == "close" else 0
        if first:
            controls = json.loads(json.dumps(controls).replace('"hit@server_form.bubie_hit": {}', f'"hit@server_form.bubie_hit": {{"$button_focus_precedence": {first}}}'))
        if self.name == "zone":
            controls = sticky(name, controls)
        i = self.entries.setdefault(name, len(self.entries))
        self.live.append({f"e{i}_{self._key('p')}": {"type": "panel", "size": [w, h], "layer": layer, "collection_index": i, **at(x, y), "controls": controls}})
        return i

    def text(self, name, x, cap, w, color, align="left", lines=1, shadow=False, layer=6):
        """A text the scripts send."""
        lab = {**self._label(TEXT, color, w, align, lines, shadow, False, layer), **at(0, 0), "bindings": [bound(TEXT)]}
        return self.entry(name, x, cap - CAP, w, 10 * lines, [{"t": lab}])

    def picture(self, name, x, y, w, h, extra=(), hit=False):
        """A picture the scripts send, by its path."""
        c = [{"p": path_image(w, h)}, *extra]
        if hit:
            c.append(HIT)
            self.hits[name] = [x, y, w, h]
        return self.entry(name, x, y, w, h, c)

    def button(self, name, x, y, w, h, looks, hidden=True):
        """A part that can be pressed. looks: {state: controls}; the entry's text is the state ("no" hides it all)."""
        self.hits[name] = [x, y, w, h]
        if hidden:
            self.gated.append(name)
        parts = [{f"is_{s}": gate(s, c)} for s, c in looks.items()] if len(looks) > 1 or hidden else [{"look": {"type": "panel", "size": ["100%", "100%"], "controls": c}} for c in looks.values()]
        hit = {"can": {"type": "panel", "size": ["100%", "100%"], "layer": 8, "bindings": [bound(TEXT), view(f"(not ({TEXT} = 'no'))")], "controls": [HIT]}} if hidden else HIT
        return self.entry(name, x, y, w, h, [*parts, hit])

    def plain(self, name, x, y, w, h, skins, key, colors, icon=None):
        """An ordinary button with a word on it: skins and colours by state."""
        cap = y + (h - 2) // 2 - 3 + (1 if h % 2 else 0)
        cap = {24: y + 7, 34: y + 11, 27: y + 9, 26: y + 8}.get(h, cap)
        looks = {}
        for s, skin in skins.items():
            c = [{"b": {"type": "image", "texture": TEX + skin, "size": ["100%", "100%"], "layer": 1}}]
            color = colors[s]
            if icon and icon.get(s):
                tex, iw, ih, gap, dy = icon[s]
                word = {"type": "label", "text": key, "localize": True, "color": rgb(color), "shadow": False, "size": ["default", 10], "layer": 2}
                self.texts.append((key, w - iw - gap - 4, 1))
                c.append({"row": {"type": "stack_panel", "orientation": "horizontal", "size": ["100%c", 12], "layer": 2,
                                  "anchor_from": "top_middle", "anchor_to": "top_middle", "offset": [0, cap - CAP - y], "controls": [
                                      {"i": {"type": "image", "texture": TEX + tex, "size": [iw, ih], "offset": [0, dy], "anchor_from": "top_left", "anchor_to": "top_left"}},
                                      {"g": {"type": "panel", "size": [gap, 1]}}, {"w": {**word, "anchor_from": "top_left", "anchor_to": "top_left"}}]}})
            else:
                c.append({"w": {**self._label(key, color, w - 4, "center", 1, False, True, 2), **at(2, cap - CAP - y)}})
            looks[s] = c
        return self.button(name, x, y, w, h, looks)


def gate(state, controls):
    return {"type": "panel", "size": ["100%", "100%"], "bindings": [bound(TEXT), view(f"({TEXT} = '{state}')")], "controls": controls}


HIT = {"hit@server_form.bubie_hit": {}}


def sticky(name, controls):
    """Where the same button is pressed many times, a controller starts on the one it pressed last ([name] in the title)."""
    there = f"((#title_text - '[{name}]') = #title_text)"

    def swap(o):
        if isinstance(o, list):
            return [swap(v) for v in o]
        if not isinstance(o, dict):
            return o
        k = "hit@server_form.bubie_hit"
        if k not in o:
            return {n: swap(v) for n, v in o.items()}
        full = {"type": "panel", "size": ["100%", "100%"]}
        title = {"binding_name": "#title_text"}
        return {"hits": {**full, "controls": [
            {"first": {**full, "bindings": [title, view(there)], "controls": [o]}},
            {"again": {**full, "bindings": [title, view(f"(not {there})")], "controls": [{k: {"$button_focus_precedence": 20}}]}}]}}
    return swap(controls)


def path_image(w, h, layer=3):
    """The game's own way to show an entry's picture (server_form.dynamic_button)."""
    return {"type": "image", "size": [w, h], "layer": layer, "bindings": [
        bound(ICON, "#texture"), bound(ICON + "_file_system", "#texture_file_system"),
        view("(not ((#texture = '') or (#texture = 'loading')))")]}


def item3d(aux, size, layer=3):
    """A block drawn by the game from its number, as its own pocket screens do (id * 65536)."""
    return {"type": "custom", "renderer": "inventory_item_renderer", "size": [size, size], "layer": layer, "property_bag": {"#item_id_aux": aux * 65536}}


def item_icon():
    """What a slot holds: a texture path, or a block's number for the game to draw."""
    return [
        {"p": {"type": "image", "size": [16, 16], "layer": 3, **at(1, 1), "bindings": [
            bound(ICON, "#texture"), bound(ICON + "_file_system", "#texture_file_system"), view("(('%.8s' * #texture) = 'textures')")]}},
        {"r": {"type": "custom", "renderer": "inventory_item_renderer", "size": [16, 16], "layer": 3, **at(1, 1), "bindings": [
            bound(ICON), view(f"(not (('%.8s' * {ICON}) = 'textures'))"),
            view(f"(({ICON} - ({ICON} % 65536)) / 65536)", "#item_id_aux")]}},
    ]


def slot(s, name, x, y):
    s.hits[name] = [x - 1, y - 1, 20, 20]
    s.entry(name, x, y, 18, 18, [
        {"full": {"type": "panel", "size": ["100%", "100%"], "bindings": [bound(ICON), view(f"(not ({ICON} = ''))")], "controls": item_icon()}},
        {"n": {**s._label(TEXT, "white", 18, "right", 1, True, False, 7), **at(0, 9), "bindings": [bound(TEXT)]}},
        {"on": {"type": "image", "texture": TEX + "picked", "size": [18, 18], "layer": 6,
                "bindings": [{"binding_name": "#title_text"}, view(f"(not ((#title_text - '[{name}]') = #title_text))")]}},
        {"can": {"type": "panel", "size": [20, 20], "layer": 8, **at(-1, -1), "controls": [HIT]}},
    ])


JOBS = [("none", "lead"), ("lumberjack", "iron_axe"), ("digger", "iron_shovel"), ("quarry", 46), ("farmer", "iron_hoe"), ("miner", "iron_pickaxe"),
        ("collector", "hopper"), ("courier", 54), ("guard", "iron_sword"), ("rancher", "shears"), ("dummy", -239)]
SKIN, INK = {"on": "btn_amber", "off": "btn_dark"}, {"on": "screen_deep", "off": "amber"}
SKIN2, INK2 = {"on": "btn_amber", "off": "btn_tan"}, {"on": "screen_deep", "off": "ink"}


def close_button(s, rect):
    x, y, w, h = rect
    s.button("close", x, y, w, h, {"x": [{"b": {"type": "image", "texture": TEX + "close", "size": [w, h]}}]}, hidden=False)


def tab_screen(name):
    """The parts all five tabs share, always as the first entries."""
    s = Screen(name, f"bubie.ui.{name}~")
    M = L["menu_frame"]
    s.image("frame", *M["casing"], layer=1)
    s.image("bg_" + name, 82, 12, 253, 193, layer=2)
    for i, t in enumerate(TABS):
        x, y = 37, 16 + 37 * i
        on = t == name
        s.button("tab_" + t, x, y, 36, 36, {"t": [
            {"b": {"type": "image", "texture": f"{TEX}tab_{t}_{'on' if on else 'off'}", "size": [36, 36], "layer": 1}},
            {"w": {**s._label("bubie.m.tab." + t, "screen_deep" if on else "amber", 38, "center", 1, False, True, 2), **at(-1, 23 - CAP)}}]}, hidden=False)
    close_button(s, M["close"])
    s.hits["name"] = [340, 13, 74, 24]
    s.entry("name", 340, 13, 74, 24, [
        {"row": {"type": "stack_panel", "orientation": "horizontal", "size": ["100%c", 10], "layer": 3, **at(2, 7 - CAP), "controls": [
            {"w": {"type": "label", "text": TEXT, "localize": False, "color": rgb("ink"), "shadow": False, "size": ["default", 10],
                   "anchor_from": "top_left", "anchor_to": "top_left", "bindings": [bound(TEXT)]}},
            {"g": {"type": "panel", "size": [3, 1]}},
            {"i": {"type": "image", "texture": TEX + "pencil", "size": [9, 9], "offset": [0, 0], "anchor_from": "top_left", "anchor_to": "top_left"}}]}}, HIT])
    s.picture("eyes", *M["face"], hit=True)
    s.picture("mouth", *M["face"])
    s.text("st", 347, 99, 96, "amber_light")
    s.text("st_bad", 347, 99, 96, "red")
    s.picture("batt", 347, 111, 68, 8)
    s.text("batt", 419, 111, 27, "amber")
    for i, m in enumerate(("follow", "stay", "work")):
        s.plain("mode_" + m, 346, 124 + 26 * i, 94, 24, SKIN, "bubie.mode." + m, INK)
    return s


def status_screen():
    s = tab_screen("status")
    S = L["status"]
    s.label("bubie.m.tab.status", 83, 16, 120, "ink")
    s.hits["job_card"] = S["job_card"]
    x, y, w, h = S["job_card"]
    s.entry("job_card", x, y, w, h, [
        {"p": {**path_image(32, 32), **at(7, 7)}},
        *[{f"is_{j}": {**gate(j, [{"r": item3d(a, 32)}]), "size": [32, 32], **at(7, 7)}} for j, a in JOBS if isinstance(a, int)], HIT])
    s.text("job_name", 131, 36, 198, "amber_light")
    s.text("job_l2", 131, 48, 198, "amber")
    s.text("job_l3", 131, 60, 198, "dim")
    s.text("job_help", 131, 48, 198, "dim", lines=2)
    s.label("bubie.m.health", 83, 83, 48, "ink_soft")
    s.label("bubie.m.energy", 83, 98, 48, "ink_soft")
    s.picture("health", 132, 83, 200, 8)
    s.picture("energy", 132, 98, 158, 8)
    s.text("energy", 299, 98, 36, "ink_soft")
    s.label("bubie.ui.chips", 83, 114, 120, "ink_soft")
    for i in (0, 1):
        x = 83 + 127 * i
        s.hits[f"chip{i}"] = [x, 126, 122, 30]
        s.entry(f"chip{i}", x, 126, 122, 30, [{"p": {**path_image(16, 16), **at(7, 7)}}, HIT])
        s.text(f"chip{i}_name", x + 30, 132, 90, "amber")
        s.text(f"chip{i}_desc", x + 30, 143, 90, "dim")
    s.plain("edit", *S["edit_my_bubie"], {"on": "btn_amber"}, "bubie.m.edit", {"on": "screen_deep"}, icon={"on": ("pencil_dark", 9, 10, 3, 0)})
    s.plain("deliver", *S["deliver_to_station"], {"on": "btn_tan"}, "bubie.m.deliver", {"on": "ink"})
    return s


def job_screen():
    s = tab_screen("job")
    s.label("bubie.m.tab.job", 83, 16, 120, "ink")
    for i, (j, icon) in enumerate(JOBS):
        x, y = 86 + 82 * (i % 3), 30 + 28 * (i // 3)
        pic = {"i": {**(item3d(icon, 16) if isinstance(icon, int) else {"type": "image", "texture": f"textures/items/{icon}", "size": [16, 16], "layer": 3}), **at(3, 4)}}
        s.button("job_" + j, x, y, 80, 26, {st: [
            {"b": {"type": "image", "texture": TEX + SKIN[st], "size": ["100%", "100%"], "layer": 1}}, pic,
            {"w": {**s._label("bubie.job." + j, INK[st], 60, "left", 1, False, True, 2), **at(20, 9 - CAP)}}] for st in ("on", "off")})
    s.text("desc", 88, 152, 242, "dim", lines=2)
    ticks = {"on": ("check", 9, 8, 3, 0)}
    for i, k in enumerate(("sand", "gravel", "dirt", "clay")):
        s.plain("opt_" + k, 83 + 63 * i, 179, 61, 24, SKIN2, "bubie.filter." + k, INK2, icon=ticks)
    for i, k in enumerate(("vein", "tunnel")):
        s.plain("opt_" + k, 83 + 63 * i, 179, 61, 24, SKIN2, "bubie.m." + k, INK2)
    for i, k in enumerate(("gather", "sort")):
        s.plain("opt_" + k, 83 + 63 * i, 179, 61, 24, SKIN2, "bubie.courier." + k, INK2)
    s.button("opt_dir", 83 + 126, 179, 124, 24, {"on": [{"b": {"type": "image", "texture": TEX + "btn_tan", "size": ["100%", "100%"]}}]})
    s.text("opt_dir_text", 211, 186, 120, "ink", align="center", layer=7)
    return s


def items_screen():
    s = tab_screen("items")
    s.label("bubie.m.storage", 83, 16, 138, "ink")
    s.text("count", 163, 16, 101, "casing_deep", align="right")
    for i in range(36):
        slot(s, f"s{i}", 84 + 20 * (i % 9), 28 + 20 * (i // 9))
    # the rows its drive does not open
    lock = {"type": "image", "texture": TEX + "locked", "size": [180, 40], "layer": 9}
    s.entry("locked", 83, 27, 180, 80, [
        {"half": {**gate("hdd", [{"a": {**lock, **at(0, 40)}}, {"m": {"type": "panel", "size": [180, 40], "layer": 10, **at(0, 40), "controls": [caption(s, "bubie.m.need_ssd")]}}]), "layer": 9}},
        {"all": {**gate("none", [{"a": {**lock, **at(0, 0)}}, {"b": {**lock, **at(0, 40)}}, {"m": {"type": "panel", "size": [180, 40], "layer": 10, **at(0, 20), "controls": [caption(s, "bubie.m.need_hdd")]}}]), "layer": 9}},
    ], layer=12)
    s.label("bubie.m.inventory", 83, 113, 120, "ink_soft")
    for i in range(36):
        slot(s, f"p{i}", 84 + 20 * (i % 9), 124 + 20 * (i // 9))
    for k, y in (("tool", 28), ("fuel", 52), ("drive", 76)):
        slot(s, k, 273, y)
        s.label("bubie.m." + k, 298, y + 6, 40, "ink_soft")
    s.label("bubie.ui.chips", 273, 102, 60, "ink_soft")
    for i in range(4):
        slot(s, f"c{i}", 273 + 20 * (i % 2), 114 + 20 * (i // 2))
    return s


def caption(s, key):
    s.texts.append((key, 170, 1))
    return {"cap": {"type": "image", "texture": TEX + "plate", "size": ["100%c + 8px", 14], "layer": 1, "controls": [
        {"w": {"type": "label", "text": key, "localize": True, "color": rgb("ink_soft"), "shadow": False, "size": ["default", 10], "layer": 1, "offset": [0, 0]}}]}}


def area_screen():
    s = tab_screen("area")
    R = L["area"]
    s.label("bubie.m.tab.area", 83, 16, 120, "ink")
    s.hits["more_area"] = [83, 28, 114, 42]
    s.entry("more_area", 83, 28, 114, 42, [HIT])
    s.label("bubie.m.area_caps", 91, 36, 100, "dim")
    s.text("area", 91, 50, 106, "amber", lines=2)
    dark = {"b": {"type": "image", "texture": TEX + "btn_dark", "size": ["100%", "100%"], "layer": 1}}

    def bar(x, y, w, h):
        return {"type": "image", "texture": TEX + "amber", "size": [w, h], "layer": 2, **at(x, y)}
    s.button("minus", *R["radius_minus"], {"on": [dark, {"m": bar(11, 14, 10, 2)}]})
    s.text("radius", 232, 45, 64, "amber_light", align="center")
    s.button("set_radius", 232, 33, 64, 32, {"on": []})
    s.button("plus", *R["radius_plus"], {"on": [dark, {"m": bar(11, 14, 10, 2)}, {"n": bar(15, 10, 2, 10)}]})
    s.plain("forget_area", 251, 36, 77, 27, {"on": "btn_dark"}, "bubie.m.forget", {"on": "amber"})
    s.static.append({"chest3d": {**item3d(54, 24, 5), **at(89, 84)}})
    s.image("station", 90, 129, 23, 23, layer=5)
    for k, y in (("chest", 77), ("home", 121)):
        s.label(f"bubie.m.{k}_caps", 121, y + 9, 120, "dim")
        s.text(k, 121, y + 21, 128, "amber")
        s.button("forget_" + k, *R["forget_" + k], {
            "forget": [dark, {"w": {**s._label("bubie.m.forget", "amber", 73, "center", 1, False, True, 2), **at(2, 9 - CAP)}}],
            "find": [dark, {"w": {**s._label("bubie.m.nearest", "amber", 73, "center", 1, False, True, 2), **at(2, 9 - CAP)}}]})
    s.plain("show", *R["show_in_world"], {"on": "btn_amber"}, "bubie.ui.show", {"on": "screen_deep"})
    return s


def dj_screen():
    """Not in the mockups: built from the parts of the other tabs."""
    s = tab_screen("dj")
    s.label("bubie.m.tab.dj", 83, 16, 120, "ink")
    s.picture("disc", 90, 35, 32, 32)
    s.text("disc_name", 131, 36, 198, "amber_light")
    s.text("disc_l2", 131, 48, 198, "amber")
    s.text("disc_help", 131, 48, 198, "dim", lines=2)
    dark = {"b": {"type": "image", "texture": TEX + "btn_dark", "size": ["100%", "100%"], "layer": 1}}

    def bar(x, y, w, h):
        return {"type": "image", "texture": TEX + "amber", "size": [w, h], "layer": 2, **at(x, y)}
    s.label("bubie.be.dj.volume", 91, 96, 100, "amber")
    s.button("vol_down", 199, 84, 32, 31, {"on": [dark, {"m": bar(11, 14, 10, 2)}]})
    s.text("vol", 232, 96, 64, "amber_light", align="center")
    s.button("vol_up", 297, 84, 32, 31, {"on": [dark, {"m": bar(11, 14, 10, 2)}, {"n": bar(15, 10, 2, 10)}]})
    s.label("bubie.m.discs", 83, 125, 200, "ink_soft")
    for i in range(9):
        slot(s, f"d{i}", 84 + 20 * i, 137)
    s.plain("play", 83, 167, 123, 34, {"on": "btn_amber"}, "bubie.be.dj.play", {"on": "screen_deep"})
    s.plain("stop", 83, 167, 123, 34, {"on": "btn_amber"}, "bubie.m.stop", {"on": "screen_deep"})
    s.plain("eject", 210, 167, 123, 34, {"on": "btn_tan"}, "bubie.m.eject", {"on": "ink"})
    return s


def editor_screen(name):
    s = Screen(name, f"bubie.ui.{name}~")
    E = L["editor"]
    s.image("bg_look" if name == "look" else "bg_editor", *E["casing"], layer=1)
    for t, k in (("look", "Appearance"), ("outfits", "Outfits"), ("firmware", "Firmware")):
        on = t == name
        st = "on" if on else "off"
        s.plain("tab_" + t, *E["tabs"][k], {"on": SKIN2[st]}, "bubie.m.ed." + t, {"on": INK2[st]})
    close_button(s, E["close"])
    s.plain("random", *E["random"], {"on": "btn_tan"}, "bubie.m.random", {"on": "ink"})
    s.plain("default", *E["default"], {"on": "btn_tan"}, "bubie.m.default", {"on": "ink"})
    s.plain("save", *E["save"], {"on": "btn_amber"}, "bubie.look.save", {"on": "screen_deep"})
    if name == "look":
        for part, y0, n, key in (("shell", 52, 8, "bubie.look.shell"), ("cloth", 84, 12, "bubie.look.cloth"), ("glow", 116, 8, "bubie.look.glow")):
            s.label(key, 187, y0 - 10, 200, "ink_soft")
            for i in range(n):
                x = 188 + 21 * i
                s.hits[f"{part}{i}"] = [x, y0, 19, 18]
                s.entry(f"{part}{i}", x - 2, y0 - 2, 23, 22, [
                    {"on": gate("on", [{"r": {"type": "image", "texture": TEX + ("swatch_on" if i < n - 1 else "swatch_last"), "size": [23, 22]}}])},
                    {"can": {"type": "panel", "size": [21, 22], "layer": 8, **at(1, 0), "controls": [HIT]}}])
        for part, key in (("eyes", "bubie.look.eyes"), ("mouth", "bubie.look.mouth")):
            x, y, w, h = E[part]
            s.label(key, x - 1, y - 10, 100, "ink_soft")
            s.text(part, x + 28, y + 9, w - 56, "amber", align="center")
            for d, dx, tex in (("prev", 2, "arrow_left"), ("next", w - 26, "arrow_right")):
                s.button(f"{part}_{d}", x + dx, y + 2, 24, 21, {"b": [
                    {"b": {"type": "image", "texture": TEX + "btn_tan", "size": ["100%", "100%"], "layer": 1}},
                    {"i": {"type": "image", "texture": TEX + tex, "size": [8, 9], "layer": 2, **at(7 if d == "prev" else 8, 6)}}]}, hidden=False)
    elif name == "outfits":
        for i, o in enumerate(["none", "santa", "elf", "maid", "wizard", "astro", "cat"]):
            x, y = 188 + 65 * (i % 4), 46 + 66 * (i // 4)
            s.button(f"outfit{i}", x, y, 61, 62, {st: [
                {"b": {"type": "image", "texture": TEX + SKIN2[st], "size": ["100%", "100%"], "layer": 1}},
                {"i": {"type": "image", "texture": f"textures/bubie/ui/outfit_{i}", "size": [32, 32], "layer": 2, **at(14, 7)}},
                {"w": {**s._label("bubie.m.outfit." + o, INK2[st], 61, "center", 1, False, True, 2), **at(0, 46 - CAP)}}] for st in ("on", "off")})
        x, y = 188 + 65 * 3, 46 + 66
        s.button("hat", x, y, 61, 62, {st: [
            {"b": {"type": "image", "texture": TEX + SKIN2[st], "size": ["100%", "100%"], "layer": 1}},
            {"i": {"type": "image", "texture": "textures/bubie/ui/hat", "size": [32, 32], "layer": 2, **at(14, 7)}},
            {"w": {**s._label("bubie.m.hat", INK2[st], 61, "center", 1, False, True, 2), **at(0, 46 - CAP)}}] for st in ("on", "off")})
    else:
        for i, f in enumerate(["curious", "cozy", "energetic", "shy"]):
            x, y = 188 + 130 * (i % 2), 46 + 66 * (i // 2)
            s.button(f"fw{i}", x, y, 126, 62, {st: [
                {"b": {"type": "image", "texture": TEX + SKIN2[st], "size": ["100%", "100%"], "layer": 1}},
                {"i": {"type": "image", "texture": f"textures/bubie/ui/fw_{i}", "size": [32, 32], "layer": 2, **at(5, 14)}},
                {"w": {**s._label("bubie.firmware." + f, INK2[st], 84, "left", 1, False, True, 2), **at(41, 12 - CAP)}},
                {"d": {**s._label("bubie.m.fw." + f, INK2[st], 84, "left", 2, False, True, 2), **at(41, 27 - CAP)}}] for st in ("on", "off")})
    return s


def zone_screen():
    """The work area: buttons on the right, the world on the left. Not in the mockups: made like the editor."""
    s = Screen("zone", "bubie.ui.zone~")
    E = L["editor"]
    s.image("bg_editor", *E["casing"], layer=1)
    s.label("bubie.m.tab.area", 188, 19, 60, "ink")
    s.text("size", 250, 19, 150, "ink_soft")
    close_button(s, E["close"])
    s.label("bubie.m.z.move", 188, 49, 96, "ink_soft", align="center")
    skin = {"b": {"type": "image", "texture": TEX + "btn_dark", "size": ["100%", "100%"], "layer": 1}}
    for d, c, r, w, h in (("up", 1, 0, 9, 8), ("left", 0, 1, 8, 9), ("right", 2, 1, 8, 9), ("down", 1, 2, 9, 8)):
        s.button("go_" + d, 188 + 33 * c, 62 + 33 * r, 31, 31, {"b": [
            skin, {"i": {"type": "image", "texture": f"{TEX}go_{d}", "size": [w, h], "layer": 2, **at((31 - w) // 2, (29 - h) // 2)}}]}, hidden=False)
    s.hits["step"] = [221, 95, 31, 31]
    s.entry("step", 221, 95, 31, 31, [
        {"b": {"type": "image", "texture": TEX + "btn_tan", "size": ["100%", "100%"], "layer": 1}},
        {"w": {**s._label(TEXT, "ink", 31, "center", 1, False, False, 2), **at(0, 11 - CAP), "bindings": [bound(TEXT)]}}, HIT])

    def bar(x, y, w, h):
        return {"type": "image", "texture": TEX + "amber", "size": [w, h], "layer": 2, **at(x, y)}
    for i, k in enumerate(("width", "length", "above", "below")):
        y = 43 + 30 * i
        s.label("bubie.m.z." + k, 292, y + 10, 62, "ink_soft")
        s.button(k + "_minus", 356, y, 29, 28, {"b": [skin, {"m": bar(9, 12, 10, 2)}]}, hidden=False)
        s.text(k, 385, y + 10, 30, "ink", align="center")
        s.button(k + "_plus", 415, y, 29, 28, {"b": [skin, {"m": bar(9, 12, 10, 2)}, {"n": bar(13, 8, 2, 10)}]}, hidden=False)
    s.text("note", 188, 167, 256, "red_text")
    s.plain("here", 188, 180, 150, 24, {"on": "btn_tan"}, "bubie.m.z.here", {"on": "ink"})
    s.plain("save", *E["save"], {"on": "btn_amber"}, "bubie.look.save", {"on": "screen_deep"})
    return s


def head(s, bg):
    """The frame of a list: a title, the way back and the X."""
    s.image(bg, *L["menu_frame"]["casing"], layer=1)
    s.button("back", 36, 11, 30, 28, {"on": [{"b": {"type": "image", "texture": TEX + "btn_tan", "size": ["100%", "100%"], "layer": 1}},
                                             {"i": {"type": "image", "texture": TEX + "arrow_left", "size": [8, 9], "layer": 2, **at(10, 9)}}]})
    s.text("title", 74, 22, 320, "ink")
    close_button(s, L["menu_frame"]["close"])


def choices(s, places, w, h):
    """The buttons of a list: a skin, a picture and up to two lines of text each. "tick" is a switch that is on."""
    for i, (x, y) in enumerate(places):
        s.hits[f"b{i}"] = [x, y, w, h]
        s.gated.append(f"b{i}")
        s.entry(f"b{i}", x, y, w, h, [
            *[{f"is_{st}": gate(st, [{"b": {"type": "image", "texture": TEX + skin, "size": ["100%", "100%"]}}])} for st, skin in SKIN.items()],
            {"p": {**path_image(16, 16), **at(7, (h - 2 - 16) // 2)}},
            {"can": {"type": "panel", "size": ["100%", "100%"], "layer": 8, "bindings": [bound(TEXT), view(f"(not ({TEXT} = 'no'))")], "controls": [HIT]}}])
        for name, color in ((f"t{i}", "amber"), (f"u{i}", "screen_deep")):
            s.entry(name, x + 28, y - 1, w - 31, h, [{"t": {
                "type": "label", "text": TEXT, "localize": False, "color": rgb(color), "shadow": False, "layer": 6, "size": ["100%", "default"],
                "text_alignment": "left", "anchor_from": "left_middle", "anchor_to": "left_middle", "bindings": [bound(TEXT)]}}])


def list_screen():
    """A Bubie's extras: its face and state on the left, up to ten buttons on the right."""
    s = Screen("list", "bubie.ui.list~")
    head(s, "bg_list")
    s.image("face_frame", 63, 49, 96, 51, layer=2)
    s.picture("eyes", 66, 52, 90, 45)
    s.picture("mouth", 66, 52, 90, 45)
    s.text("st", 42, 104, 140, "amber_light", align="center")
    s.text("st_bad", 42, 104, 140, "red", align="center")
    s.picture("batt", 62, 116, 68, 8)
    s.text("batt", 134, 116, 27, "amber")
    s.text("body", 43, 131, 138, "dim", lines=7)
    choices(s, [(192 + 126 * (i % 2), 45 + 32 * (i // 2)) for i in range(10)], 123, 29)
    return s


def page_screen():
    """A Station, a tracker, a Dummy's log: eight lines to read and up to six buttons."""
    s = Screen("page", "bubie.ui.page~")
    head(s, "bg_page")
    s.text("body", 44, 50, 392, "amber_light", lines=8)
    choices(s, [(36 + 137 * (i % 3), 139 + 33 * (i // 3)) for i in range(6)], 133, 30)
    return s


def journal_screen():
    s = Screen("journal", "bubie.ui.journal~")
    head(s, "bg_journal")
    for i in range(6):
        x, y = 36 + 205 * (i % 2), 45 + 53 * (i // 2)
        s.picture(f"i{i}", x + 10, y + 17, 16, 16)
        s.text(f"n{i}", x + 36, y + 6, 162, "amber_light")
        s.text(f"d{i}", x + 36, y + 17, 162, "dim", lines=3)
    return s


def panel(s):
    return {f"bubie_{s.name}": {
        "type": "panel", "size": [480, 216], "anchor_from": "center", "anchor_to": "center", "layer": 10,
        "bindings": [{"binding_name": "#title_text"}, view(f"(not ((#title_text - '{s.title}') = #title_text))")],
        "controls": [
            {"still": {"type": "panel", "size": [480, 216], "layer": 1, "controls": s.static}},
            {"live": {"type": "collection_panel", "collection_name": FORM, "size": [480, 216], "layer": 20, "controls": s.live}},
        ]}}


def form_ui(screens):
    hit = {
        "$pressed_button_name": "button.form_button_click", "size": ["100%", "100%"], "layer": 9,
        "bindings": [{"binding_type": "collection_details", "binding_collection_name": FORM}],
        "controls": [
            {"default": {"type": "panel", "size": ["100%", "100%"]}},
            {"hover": {"type": "image", "texture": TEX + "focus", "size": ["100%", "100%"]}},
            {"pressed": {"type": "image", "texture": TEX + "press", "size": ["100%", "100%"]}},
        ],
    }
    return {
        "namespace": "server_form",
        # the game's own form steps aside for ours, and only for ours
        "long_form": {"modifications": [{"array_name": "bindings", "operation": "insert_back", "value": [
            {"binding_name": "#title_text"}, view("((#title_text - 'bubie.ui.') = #title_text)")]}]},
        "bubie_hit@common.button": hit,
        "bubie_root": {"type": "panel", "size": ["100%", "100%"], "controls": [panel(s) for s in screens]},
        "main_screen_content": {"modifications": [{"array_name": "controls", "operation": "insert_back", "value": [
            {"bubie_factory": {"type": "panel", "size": ["100%", "100%"], "factory": {"name": "server_form_factory", "control_ids": {
                "long_form": "@server_form.bubie_root"}}}}]}]},
    }


# ------------------------------------------------------------------------------------------------ the HUD
# Scripts can only send texts to the HUD, so the values travel in the title: a marker, then one token for each thing
# that is showing, such as ~0sab~ (card 0, status ab). Every picture and every status is a control of its own that shows
# while its token is in the title. That is the one test known to work here: cutting fields out of the title did not
# (1.1.0, seen on a phone). For the same reason no control sits inside one that hides. Names travel in the subtitle.
TITLE, SUBTITLE = "#hud_title_text_string", "#hud_subtitle_text_string"
MARK, NAMES = "~bubiehud~", "~bubienames~"
CARDS = 3
PITCH = 35
BAR_STEP = 3


def has(token):
    return [{"binding_name": TITLE}, view(f"(not (({TITLE} - '{token}') = {TITLE}))")]


def hud_ui():
    parts = [{"heading": {"type": "label", "text": "bubie.m.my_bubies", "localize": True, "color": [1, 1, 1], "shadow": True, "size": [128, 10], "layer": 3,
                          **at(36, 8 - CAP), "bindings": has(MARK)}}]

    def pic(name, token, tex, x, y, w, h, layer):
        parts.append({name: {"type": "image", "texture": TEX + tex, "size": [w, h], "layer": layer, **at(x, y), "bindings": has(token)}})
    for i in range(CARDS):
        x, y = 34, 19 + PITCH * i
        pic(f"card{i}", f"~{i}on~", "card", x, y, 128, 33, 1)
        for g in range(len(A.GLOWS)):
            pic(f"glow{i}_{g}", f"~{i}g{code(g)}~", f"face/g{code(g)}", x + 6, y + 9, 30, 15, 2)
        for k in range(19):
            pic(f"eyes{i}_{k}", f"~{i}e{code(k)}~", f"face/mask_e{code(k)}", x + 6, y + 9, 30, 11, 3)
        for k in range(11):
            pic(f"mouth{i}_{k}", f"~{i}m{code(k)}~", f"face/mask_m{code(k)}", x + 6, y + 20, 30, 4, 3)
        for k in range(78 // BAR_STEP + 1):
            pic(f"bar{i}_{k}", f"~{i}b{code(k)}~", f"bar/c{code(k * BAR_STEP)}", x + 41, y + 25, 80, 5, 2)
        for k, key in [*enumerate(STATUS), (None, None)]:
            c = "zz" if k is None else code(k)
            parts.append({f"status{i}_{c}": {"type": "label", "text": f"bubie.h.{c}", "localize": True, "color": rgb("red_text" if k is None or key in PROBLEMS else "ink_soft"),
                                             "shadow": False, "size": [84, 10], "layer": 3, **at(x + 42, y + 15 - CAP), "bindings": has(f"~{i}s{c}~")}})
    # the names are one text with a name on each line, the lines as far apart as the cards. The game puts half of the
    # padding above a line and half below (measured on a phone: 12.4 dots lower with 25), so the text starts that much higher
    pad = PITCH - 10
    parts.append({"names": {
        "type": "label", "text": "#text", "localize": False, "color": rgb("ink"), "shadow": False, "size": [84, PITCH * CARDS], "layer": 3, **at(76, 19 + 5 - CAP - pad / 2),
        "line_padding": pad, "bindings": [*has(MARK), {"binding_name": SUBTITLE}, view(f"({SUBTITLE} - '{NAMES}')", "#text")]}})
    return {
        "namespace": "hud",
        "bubie_cards": {"type": "panel", "size": ["100%", "100%"], "anchor_from": "top_left", "anchor_to": "top_left", "layer": 5, "controls": parts},
        "root_panel": {"modifications": [{"array_name": "controls", "operation": "insert_front", "value": [{"bubie_cards@hud.bubie_cards": {}}]}]},
        # the text itself is not shown while it carries the cards; any other title is shown as always
        "hud_title_text": {"bindings": [{"binding_name": TITLE}, view(f"(({TITLE} - '{MARK}') = {TITLE})")]},
    }


def fit(o):
    """The game keeps a picture's proportions unless told not to: the plain colour ones have to fill their place."""
    if isinstance(o, dict):
        t = str(o.get("texture", ""))
        if o.get("type") == "image" and (t in (TEX + "amber", TEX + "plate") or t.startswith(TEX + "face/g")):
            o["keep_ratio"] = False
        for v in o.values():
            fit(v)
    elif isinstance(o, list):
        for v in o:
            fit(v)


def write(path, obj):
    fit(obj)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=1, ensure_ascii=False) + "\n", encoding="utf-8")


def count(o):
    if isinstance(o, dict):
        return sum((1 if isinstance(v, dict) and k not in ("factory", "property_bag", "control_ids") else 0) + count(v) for k, v in o.items() if k != "bindings")
    return sum(count(v) for v in o) if isinstance(o, list) else 0


def main():
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    pictures()
    Image.new("RGBA", (2, 2), P["amber"] + (255,)).save(OUT / "amber.png")
    Image.new("RGBA", (2, 2), P["slot_locked"] + (255,)).save(OUT / "plate.png")
    screens = [status_screen(), job_screen(), items_screen(), area_screen(), dj_screen(), editor_screen("look"), editor_screen("outfits"), editor_screen("firmware"), zone_screen(),
               list_screen(), page_screen(), journal_screen()]
    ui = form_ui(screens)
    write(RP / "ui" / "server_form.json", ui)
    write(RP / "ui" / "hud_screen.json", hud_ui())
    lines = ["// Generated by tools/build_screens.py from design/layout.json: the form entry of each part of a screen. Do not edit.", "",
             "/** @type {Record<string, {title: string, entries: Record<string, number>, gated: string[]}>} */", "export const SCREENS = {"]
    for s in screens:
        lines.append(f"    {s.name}: {{")
        lines.append(f"        title: {json.dumps(s.title)},")
        row, body = "       ", []
        for k, v in s.entries.items():
            piece = f" {k}: {v},"
            if len(row) + len(piece) > 130:
                body.append(row)
                row = "           "
            row += piece
        body.append(row)
        body[0] = "        entries: {" + body[0].lstrip()
        lines += body + ["        },", f"        gated: {json.dumps(s.gated)},", "    },"]
    lines += ["};", "", "/** What carries the HUD cards: the markers of the title and the subtitle, how many cards, dots per step of the bar. */",
              f"export const HUD = {{ mark: {json.dumps(MARK)}, names: {json.dumps(NAMES)}, cards: {CARDS}, bar: {78 // BAR_STEP} }};", ""]
    (BP / "scripts" / "screens.js").write_text("\n".join(lines), encoding="utf-8")
    json.dump({"screens": {s.name: {"title": s.title, "entries": s.entries, "hits": s.hits, "texts": s.texts} for s in screens}},
              open(ROOT / "tools" / "screens.json", "w"), indent=1)
    print(f"screens: {len(screens)}, {sum(len(s.entries) for s in screens)} entries, {sum(len(s.hits) for s in screens)} things to press, "
          f"{count(ui)} controls, {len(list(OUT.rglob('*.png')))} pictures")


if __name__ == "__main__":
    main()
