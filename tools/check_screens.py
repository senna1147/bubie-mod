#!/usr/bin/env python3
"""Checks the drawn screens without the game: a small reader of JSON UI that follows the game's rules as far as they are
known (tools/build_screens.py lists the sources), fed with what the real scripts send.

    node --import ./tests/sim/register.mjs tools/dump_screens.mjs scenes.json
    python3 tools/check_screens.py scenes.json out/ [--samples bedrock-samples] [--font minecraft.woff]

It draws every scene, compares the ones that have a mockup with it dot by dot (outside texts and the game's own item
pictures), and checks that every text fits its place in every language, that everything to press is big enough for a
thumb and apart from its neighbours, that a controller can reach all of it, and that every picture exists.
"""
import argparse
import json
import re
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
RP = ROOT / "packs" / "Bubie_RP"
W, H = 480, 216
problems = []


# ------------------------------------------------------------------------------------------------ expressions
TOKEN = re.compile(r"\s*(?:('(?:[^']*)')|(#[A-Za-z0-9_]+)|(\d+)|([()+\-*/%=<>])|(not|and|or)\b)")


def parse(src):
    toks, i = [], 0
    while i < len(src.rstrip()):
        m = TOKEN.match(src, i)
        if not m:
            raise ValueError(f"cannot read {src[i:]!r} in {src!r}")
        toks.append(m)
        i = m.end()
    pos = 0

    def peek():
        return next((g for g in toks[pos].groups() if g is not None), None) if pos < len(toks) else None

    def atom():
        nonlocal pos
        t = toks[pos]
        pos += 1
        if t[1] is not None:
            return ("lit", t[1][1:-1])
        if t[2]:
            return ("ref", t[2])
        if t[3]:
            return ("lit", int(t[3]))
        if t[5] == "not":
            return ("not", atom())
        if t[4] == "(":
            e = binary(0)
            if peek() != ")":
                raise ValueError(f"no closing bracket in {src!r}")
            pos += 1
            return e
        raise ValueError(f"unexpected {t[0]!r} in {src!r}")

    levels = [("or",), ("and",), ("=", "<", ">"), ("+", "-"), ("*", "/", "%")]

    def binary(level):
        nonlocal pos
        if level == len(levels):
            return atom()
        left = binary(level + 1)
        while peek() in levels[level]:
            op = peek()
            pos += 1
            left = (op, left, binary(level + 1))
        return left
    tree = binary(0)
    if pos != len(toks):
        raise ValueError(f"something left over in {src!r}")
    return tree


def number(v):
    return isinstance(v, int) and not isinstance(v, bool)


def as_number(v):
    m = re.match(r"-?\d+", v) if isinstance(v, str) else None
    return int(m[0]) if m else v


def text_of(v):
    return "" if v is None else str(v)


def calc(t, env):
    op = t[0]
    if op == "lit":
        return t[1]
    if op == "ref":
        return env.get(t[1], "")
    if op == "not":
        return not calc(t[1], env)
    a, b = calc(t[1], env), calc(t[2], env)
    if op == "and":
        return bool(a) and bool(b)
    if op == "or":
        return bool(a) or bool(b)
    if op == "=":
        return text_of(a) == text_of(b)
    if op == "*" and isinstance(a, str) and re.fullmatch(r"%\.\d+s", a):
        raw = text_of(b).encode()[:int(a[2:-1])]
        return raw.decode(errors="ignore")
    if op == "-" and isinstance(a, str):
        n = as_number(a)
        if isinstance(n, str) and isinstance(b, str):
            return a.replace(b, "")
        a = n
    if op == "+" and (isinstance(a, str) or isinstance(b, str)):
        return text_of(a) + text_of(b)
    a, b = as_number(a), as_number(b)
    if not number(a) or not number(b):
        return 0
    if op == "+":
        return a + b
    if op == "-":
        return a - b
    if op == "*":
        return a * b
    if b == 0:
        return 0
    if op == "%":
        return a - b * int(a / b)
    if op == "/":
        return int(a / b)
    return a < b if op == "<" else a > b


CACHE = {}


def ev(src, env):
    if src not in CACHE:
        CACHE[src] = parse(src)
    return calc(CACHE[src], env)


# ------------------------------------------------------------------------------------------------ drawing
class Look:
    def __init__(self, args, lang):
        self.lang = {}
        for line in (RP / "texts" / f"{lang}.lang").read_text(encoding="utf-8").splitlines():
            if "=" in line:
                k, v = line.split("=", 1)
                self.lang[k] = v
        self.samples = Path(args.samples) / "resource_pack" if args.samples else None
        self.font = ImageFont.truetype(args.font, 8) if args.font else ImageFont.load_default()
        self.spare = ImageFont.truetype(args.spare, 9) if args.spare else self.font
        try:
            from fontTools.ttLib import TTFont
            self.has = set(TTFont(args.font).getBestCmap()) if args.font else set()
        except ImportError:
            self.has = set(range(32, 127))
        self.cache = {}

    def translate(self, t):
        if isinstance(t, str):
            return t
        if "rawtext" in t:
            return "".join(self.translate(x) for x in t["rawtext"])
        if "text" in t:
            return t["text"]
        v = self.lang.get(t["translate"], t["translate"])
        args = t.get("with", [])
        for a in args if isinstance(args, list) else [self.translate(x) for x in args.get("rawtext", [])]:
            v = v.replace("%s", a, 1)
        return v

    def picture(self, path):
        if path not in self.cache:
            f = RP / (path + ".png")
            vanilla = False
            if not f.is_file():
                vanilla = True
                f = next((x for x in (self.samples / (path + e) for e in (".png", ".tga")) if x.is_file()), None) if self.samples else None
            if f is None:
                if path.startswith("textures/bubie") or self.samples:
                    problems.append(f"no such picture: {path}")
                self.cache[path] = (None, None, vanilla)
            else:
                meta = f.with_suffix(".json")
                self.cache[path] = (Image.open(f).convert("RGBA"), json.loads(meta.read_text()) if meta.is_file() and not vanilla else None, vanilla)
        return self.cache[path]


def stretch(img, meta, w, h):
    if not meta:
        return img.resize((w, h), Image.NEAREST)
    s = meta["nineslice_size"]
    l, t, r, b = s if isinstance(s, list) else [s] * 4
    iw, ih = img.size
    out = Image.new("RGBA", (w, h))
    xs = [(0, l, 0, l), (l, iw - r, l, w - r), (iw - r, iw, w - r, w)]
    ys = [(0, t, 0, t), (t, ih - b, t, h - b), (ih - b, ih, h - b, h)]
    for sx0, sx1, dx0, dx1 in xs:
        for sy0, sy1, dy0, dy1 in ys:
            if dx1 > dx0 and dy1 > dy0:
                out.paste(img.crop((sx0, sy0, sx1, sy1)).resize((dx1 - dx0, dy1 - dy0), Image.NEAREST), (dx0, dy0))
    return out


ANCHOR = {"top_left": (0, 0), "top_middle": (.5, 0), "top_right": (1, 0), "left_middle": (0, .5), "center": (.5, .5), "right_middle": (1, .5),
          "bottom_left": (0, 1), "bottom_middle": (.5, 1), "bottom_right": (1, 1)}
WIDTHS = json.loads((ROOT / "tools" / "font_widths.json").read_text())


def plain(s):
    return re.sub("§.", "", s)


def letter(c):
    """How wide a letter is. Measured for Latin ones; the rest are estimates, on the wide side."""
    if c in WIDTHS:
        return WIDTHS[c]
    if ord(c) >= 0x2E80:
        return 9
    return 7 if c in "жмшщюыфдцЖМШЩЮЫФДЦœ" else 6


def width(s):
    return max(0, sum(letter(c) for c in plain(s)) - 1)


def wrap(s, w):
    if any(ord(c) >= 0x2E80 for c in s) and "\n" not in s:  # Japanese and Chinese break between any two letters
        lines, cur = [], ""
        for c in plain(s):
            if cur and width(cur + c) > w:
                lines.append(cur)
                cur = ""
            cur += c
        return lines + [cur]
    if "\n" in s:
        return [x for part in s.split("\n") for x in wrap(part, w)]
    lines, cur = [], ""
    for word in plain(s).split(" "):
        test = (cur + " " + word) if cur else word
        if width(test) <= w or not cur:
            cur = test
        else:
            lines.append(cur)
            cur = word
    return lines + [cur]


class Drawer:
    def __init__(self, docs, look):
        self.docs, self.look = docs, look
        self.ops, self.masks, self.hits = [], [], []

    def resolve(self, name, body):
        if "@" not in name:
            return body
        ns, ctl = name.split("@", 1)[1].split(".")
        for key, val in self.docs.get(ns, {}).items():
            if key.split("@")[0] == ctl:
                merged = {**self.resolve(key, val), **body}
                merged["_is"] = key
                return merged
        if ns == "common":
            return {**body, "type": "button"}
        problems.append(f"{name} points at nothing")
        return body

    def size(self, c, parent, env, kids):
        out = []
        for i, v in enumerate(c.get("size", ["100%", "100%"])):
            if isinstance(v, (int, float)):
                out.append(v)
            elif v == "default":
                out.append(width(self.label_text(c, env)) + 1 if i == 0 else 10 * len(wrap(self.label_text(c, env), out[0])))
            else:
                m = re.fullmatch(r"(\d+)%(c?)(?: \+ (\d+)px)?", v)
                base = kids() if m[2] else parent[i]
                out.append(int(base * int(m[1]) / 100) + int(m[3] or 0))
        return out

    def label_text(self, c, env):
        t = c["text"]
        if t == "#form_button_text" and t not in env and env.get("#collection") is not None:
            t = self.form["buttons"][env["#collection"]]["text"]
        elif t.startswith("#"):
            t = env.get(t, "")
        if not isinstance(t, str):
            t = self.look.translate(t)
        if c.get("localize"):
            if t not in self.look.lang:
                problems.append(f"text without a translation: {t!r}")
            t = self.look.lang.get(t, t)
        return t

    def draw(self, name, c, box, env, coll, layer, cut):
        c = self.resolve(name, c)
        env = {k: v for k, v in env.items() if k in ("#title_text", "#hud_title_text_string", "#hud_subtitle_text_string", "#collection")}
        if c.get("type") == "collection_panel":
            coll = (c["collection_name"], None)
        if "collection_index" in c:
            if not coll:
                problems.append(f"{name}: an entry outside a collection")
            env["#collection"] = c["collection_index"]
        seen = True
        for b in c.get("bindings", []):
            if b.get("binding_type") == "collection_details":
                continue
            if b.get("binding_type") == "collection":
                i = env.get("#collection")
                if i is None or i >= len(self.form["buttons"]):
                    problems.append(f"{name}: reads entry {i} of {len(self.form['buttons'])}")
                    continue
                e = self.form["buttons"][i]
                v = {"#form_button_text": self.look.translate(e["text"]), "#form_button_texture": e.get("icon") or "", "#form_button_texture_file_system": "InPack"}[b["binding_name"]]
                env[b.get("binding_name_override", b["binding_name"])] = v
            elif b.get("binding_type") == "view":
                if "#" not in b["source_property_name"]:
                    problems.append(f"{name}: a view binding without a property: the game drops them all")
                v = ev(b["source_property_name"], env)
                if b["target_property_name"] == "#visible":
                    seen = seen and bool(v)
                else:
                    env[b["target_property_name"]] = v
            elif b["binding_name"] not in env:
                problems.append(f"{name}: unknown {b['binding_name']}")
        if not seen:
            return
        layer += c.get("layer", 0)
        kids = c.get("controls", [])

        def content():
            total = 0
            for k in kids:
                (kn, kv), = k.items()
                total += self.size(kv, (box[2], box[3]), env, lambda: 0)[0]
            return total if c.get("type") == "stack_panel" else max([self.size(kv, (0, 0), env, lambda: 0)[0] for k in kids for kv in k.values()] + [0])
        w, h = self.size(c, (box[2], box[3]), env, content)
        fx, fy = ANCHOR[c.get("anchor_from", "center")]
        tx, ty = ANCHOR[c.get("anchor_to", "center")]
        ox, oy = c.get("offset", [0, 0])
        x, y = int(box[0] + box[2] * fx - w * tx + ox), int(box[1] + box[3] * fy - h * ty + oy)
        kind = c.get("type")
        if kind == "image":
            path = env.get("#texture", c.get("texture", ""))
            if path:
                img, meta, vanilla = self.look.picture(path)
                if img and not meta and c.get("keep_ratio", True) and w * img.height != h * img.width:
                    problems.append(f"{name}: {path} is {img.width}x{img.height}, its place {w}x{h}: the game would shrink it")
                if img:
                    self.ops.append((layer, len(self.ops), "img", stretch(img, meta, w, h), x, y))
                if vanilla:
                    self.masks.append((x, y, w, h))
        elif kind == "custom":
            aux = env.get("#item_id_aux", c.get("property_bag", {}).get("#item_id_aux"))
            self.masks.append((x, y, w, h))
            self.ops.append((layer, len(self.ops), "block", aux, x, y, w))
        elif kind == "label":
            t = self.label_text(c, env)
            lines = wrap(t, w)
            step = 10 + c.get("line_padding", 0)
            y += c.get("line_padding", 0) // 2  # half above each line, half below
            most = h // step
            if c["size"][1] == "default" and h > box[3]:
                cut.append((name, t, w, box[3] // 10))
            if len(lines) > most and plain(t).strip():
                cut.append((name, t, w, most))
            for n, line in enumerate(lines[:most]):
                lx = x + (0 if c.get("text_alignment", "left") == "left" else (w - width(line)) // 2 if c["text_alignment"] == "center" else w - width(line))
                self.ops.append((layer, len(self.ops), "text", line, lx, y + step * n, c["color"], c.get("shadow")))
                if line.strip():
                    self.masks.append((lx - 1, y + step * n, width(line) + 3, 11))
        elif kind == "button":
            if not coll or "#collection" not in env:
                problems.append(f"{name}: a button that belongs to no entry would close the form")
            self.hits.append((env.get("#collection"), x, y, w, h, c.get("$button_focus_precedence", 0)))
            return
        cx = x
        for k in kids:
            (kn, kv), = k.items()
            if kind == "stack_panel":
                kw = self.size(kv, (w, h), env, lambda: 0)[0]
                self.draw(kn, kv, (cx, y, kw, h), env, coll, layer, cut)
                cx += kw
            else:
                self.draw(kn, kv, (x, y, w, h), env, coll, layer, cut)

    def picture(self, back, scale):
        img = back.resize((W * scale, H * scale), Image.NEAREST).convert("RGBA")
        for op in sorted(self.ops, key=lambda o: o[:2]):
            kind = op[2]
            if kind == "img":
                p = op[3].resize((op[3].width * scale, op[3].height * scale), Image.NEAREST)
                img.alpha_composite(p, (op[4] * scale, op[5] * scale))
            elif kind == "block":
                d = ImageDraw.Draw(img)
                x, y, w = op[4] * scale, op[5] * scale, op[6] * scale
                d.polygon([(x + w // 2, y), (x + w, y + w // 4), (x + w, y + w * 3 // 4), (x + w // 2, y + w), (x, y + w * 3 // 4), (x, y + w // 4)], fill=(150, 140, 130, 255), outline=(40, 40, 40, 255))
                d.line([(x, y + w // 4), (x + w // 2, y + w // 2), (x + w, y + w // 4)], fill=(40, 40, 40, 255))
                d.line([(x + w // 2, y + w // 2), (x + w // 2, y + w)], fill=(40, 40, 40, 255))
            else:
                _, _, _, line, x, y, color, shadow = op
                m = Image.new("L", (max(1, width(line) + 12), 12))
                md = ImageDraw.Draw(m)
                md.fontmode = "1"
                gx = 0
                for ch in line:
                    md.text((gx, 9), ch, fill=255, font=self.look.font if ord(ch) in self.look.has else self.look.spare, anchor="ls")
                    gx += letter(ch)
                m = m.resize((m.width * scale, m.height * scale), Image.NEAREST)
                rgb = tuple(int(v * 255) for v in color)
                if shadow:
                    img.paste(tuple(v // 4 for v in rgb) + (255,), ((x + 1) * scale, y * scale), m)
                    img.paste(tuple(v // 4 for v in rgb) + (255,), ((x + 1) * scale, (y + 1) * scale), m)
                img.paste(rgb + (255,), (x * scale, y * scale), m)
        return img


# ------------------------------------------------------------------------------------------------ checks
MOCKUP = {"status": "status", "job": "job", "items": "items", "area": "area", "editor": "editor", "hud": "hud"}


def compare(name, drawer, out):
    """Dot by dot against the mockup, inside what is ours, outside texts and the game's own item pictures."""
    want = Image.open(ROOT / "design" / f"{MOCKUP[name]}.png").convert("RGB")
    got = drawer.picture(Image.new("RGBA", (W, H), (255, 0, 255, 255)), 1).convert("RGB")
    skip = Image.new("1", (W, H))
    d = ImageDraw.Draw(skip)
    for x, y, w, h in drawer.masks:
        d.rectangle((x, y, x + w - 1, y + h - 1), fill=1)
    diff, total = [], 0
    for y in range(H):
        for x in range(W):
            if got.getpixel((x, y)) == (255, 0, 255) or skip.getpixel((x, y)):
                continue
            total += 1
            a, b = got.getpixel((x, y)), want.getpixel((x, y))
            if max(abs(i - j) for i, j in zip(a, b)) > 2:
                diff.append((x, y))
    if diff:
        m = want.copy().convert("L").convert("RGB")
        for p in diff:
            m.putpixel(p, (255, 0, 0))
        m.resize((W * 3, H * 3), Image.NEAREST).save(out / f"diff_{name}.png")
    return total, diff


def reachable(hits):
    """Which entries a controller gets to from where it starts, going to the nearest one in each direction."""
    start = max(range(len(hits)), key=lambda i: hits[i][5])
    seen, todo = {start}, [start]
    while todo:
        i = todo.pop()
        _, x, y, w, h, _ = hits[i]
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            best = None
            for j, (_, x2, y2, w2, h2, _) in enumerate(hits):
                if j == i:
                    continue
                ahead = (x2 - (x + w) if dx > 0 else x - (x2 + w2)) if dx else (y2 - (y + h) if dy > 0 else y - (y2 + h2))
                if ahead < -2:
                    continue
                aside = max(0, (max(y, y2) - min(y + h, y2 + h2)) if dx else (max(x, x2) - min(x + w, x2 + w2)))
                mid = abs((y + h / 2) - (y2 + h2 / 2)) if dx else abs((x + w / 2) - (x2 + w2 / 2))
                score = ahead + 3 * aside + .3 * mid
                if best is None or score < best[0]:
                    best = (score, j)
            if best and best[1] not in seen:
                seen.add(best[1])
                todo.append(best[1])
    return [hits[i][0] for i in range(len(hits)) if i not in seen]


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("scenes")
    ap.add_argument("out")
    ap.add_argument("--samples")
    ap.add_argument("--font")
    ap.add_argument("--spare", help="a font for the letters --font lacks (only for the pictures)")
    args = ap.parse_args()
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    scenes = json.loads(Path(args.scenes).read_text())
    docs = {n: json.loads((RP / "ui" / f).read_text()) for n, f in (("server_form", "server_form.json"), ("hud", "hud_screen.json"))}
    meta = json.loads((ROOT / "tools" / "screens.json").read_text())["screens"]
    names = {s["title"]: (n, {i: k for k, i in s["entries"].items()}) for n, s in meta.items()}
    back = Image.new("RGBA", (W, H), (92, 128, 72, 255))
    smallest = {}
    for lang in json.loads((RP / "texts" / "languages.json").read_text()):
        look = Look(args, lang)
        # ---- the fixed words
        for n, s in meta.items():
            for key, w, lines in s["texts"]:
                t = look.lang.get(key)
                if t is None:
                    problems.append(f"{lang}: no text for {key}")
                elif len(wrap(t, w)) > lines or max(width(x) for x in wrap(t, w)) > w:
                    problems.append(f"{lang}: {n}: {key} = {t!r} is {width(t)} dots wide; there is room for {lines} x {w}")
        # ---- the ones the scripts choose
        for key, t in look.lang.items():
            room = (82, 1) if key.startswith("bubie.h.") else (198, 2) if key.startswith("bubie.m.fix.") else (242, 2) if key.startswith("bubie.m.job.") \
                else (90, 1) if key.startswith("bubie.m.chip") else (120, 1) if key.startswith("bubie.m.dir.") else (106, 2) if key.startswith("bubie.ui.around") \
                else (256, 1) if key in ("bubie.m.z.max", "bubie.m.z.far", "bubie.m.z.covered") else (69, 1) if key.startswith(("bubie.look.eyes.", "bubie.look.mouth.")) else None
            if room and (len(wrap(t.replace("%s", "+50%"), room[0])) > room[1] or max(width(x) for x in wrap(t.replace("%s", "+50%"), room[0])) > room[0]):
                problems.append(f"{lang}: {key} = {t!r} ({width(t)}) does not fit {room[1]} x {room[0]}")
        for name, form in scenes.items():
            d = Drawer(docs, look)
            cut = []
            if name == "hud":
                d.form = {"buttons": []}
                d.draw("bubie_cards", docs["hud"]["bubie_cards"], (0, 0, W, H), {"#hud_title_text_string": form["hud"], "#hud_subtitle_text_string": form["names"]}, None, 0, cut)
            else:
                d.form = form
                if len(form["buttons"]) != len(meta[names[form["title"].split("[")[0]][0]]["entries"]) + 1:  # one more: the way out
                    problems.append(f"{name}: {len(form['buttons'])} entries sent")
                d.draw("bubie_root", docs["server_form"]["bubie_root"], (0, 0, W, H), {"#title_text": form["title"]}, None, 0, cut)
            for n, t, w, most in cut:
                problems.append(f"{lang}: {name}: {t!r} is cut ({most} x {w})")
            if lang not in ("pt_PT", "es_MX"):
                d.picture(back, 3).convert("RGB").save(out / f"{name}_{lang[:2]}.png")
            if lang != "en_US":
                continue
            if name in MOCKUP:
                total, diff = compare(name, d, out)
                print(f"{name:8} {total} dots compared with the mockup, {len(diff)} differ" + (f" (first: {diff[:4]})" if diff else ""))
            if d.hits:
                parts = names[form["title"].split("[")[0]][1]
                lost = reachable(d.hits)
                if lost:
                    problems.append(f"{name}: a controller cannot reach {[parts[i] for i in lost]}")
                if not any(h[5] for h in d.hits):
                    problems.append(f"{name}: a controller has no starting place")
                for i, x, y, w, h, _ in d.hits:
                    if min(w, h) < 18 or not (0 <= x and x + w <= W and 0 <= y and y + h <= H):
                        problems.append(f"{name}: {parts[i]} is {w}x{h} at {x},{y}")
                    smallest[parts[i]] = min(w, h)
                for a in range(len(d.hits)):
                    for b in range(a + 1, len(d.hits)):
                        _, x, y, w, h, _ = d.hits[a]
                        _, x2, y2, w2, h2, _ = d.hits[b]
                        ox, oy = min(x + w, x2 + w2) - max(x, x2), min(y + h, y2 + h2) - max(y, y2)
                        if ox > 0 and oy > 0:
                            problems.append(f"{name}: {parts[d.hits[a][0]]} and {parts[d.hits[b][0]]} overlap by {ox}x{oy}")
    small = sorted({v for v in smallest.values()})[0]
    print(f"{len(scenes)} scenes; smallest thing to press: {small} dots ({', '.join(sorted(k for k, v in smallest.items() if v == small))[:80]})")
    for p in sorted(set(problems)):
        print("PROBLEM", p)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
