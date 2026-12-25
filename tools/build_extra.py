#!/usr/bin/env python3
"""Particles, their textures and the text files of the Bubie add-on.

    python3 tools/build_extra.py

The words are in lang/, one file per language (see lang/README.md).
"""
import json
import re
import subprocess
import sys
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
RP = ROOT / "packs" / "Bubie_RP"
BP = ROOT / "packs" / "Bubie_BP"
SCRIPTS = BP / "scripts"


def write_json(obj, *rel):
    path = Path(*rel)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2) + "\n", encoding="utf-8")


# ------------------------------------------------------------------------------------------------ particles
def particles():
    Image.new("RGBA", (8, 8), (255, 255, 255, 255)).save(RP / "textures" / "bubie" / "particle.png")
    billboard = lambda size, uv: {"size": size, "facing_camera_mode": "rotate_xyz", "uv": uv}
    square = {"texture_width": 8, "texture_height": 8, "uv": [0, 0], "uv_size": [8, 8]}
    tint = {"color": ["variable.color.r", "variable.color.g", "variable.color.b", 1]}

    # bits of a block flying off where a Bubie breaks it, in the block's colour
    write_json({
        "format_version": "1.10.0",
        "particle_effect": {
            "description": {"identifier": "bubie:debris",
                            "basic_render_parameters": {"material": "particles_alpha", "texture": "textures/bubie/particle"}},
            "components": {
                "minecraft:emitter_rate_instant": {"num_particles": 8},
                "minecraft:emitter_lifetime_once": {"active_time": 0.1},
                "minecraft:emitter_shape_box": {"half_dimensions": [0.3, 0.3, 0.3], "direction": "outwards"},
                "minecraft:particle_lifetime_expression": {"max_lifetime": "math.random(0.35, 0.7)"},
                "minecraft:particle_initial_speed": "math.random(0.8, 1.8)",
                "minecraft:particle_motion_dynamic": {"linear_acceleration": [0, -9.8, 0], "linear_drag_coefficient": 1.0},
                "minecraft:particle_appearance_billboard": billboard([0.045, 0.045], square),
                "minecraft:particle_appearance_tinting": tint,
                "minecraft:particle_appearance_lighting": {},
            },
        },
    }, RP, "particles", "debris.particle.json")

    # one still dot of a work area's outline
    write_json({
        "format_version": "1.10.0",
        "particle_effect": {
            "description": {"identifier": "bubie:outline",
                            "basic_render_parameters": {"material": "particles_alpha", "texture": "textures/bubie/particle"}},
            "components": {
                "minecraft:emitter_rate_instant": {"num_particles": 1},
                "minecraft:emitter_lifetime_once": {"active_time": 0.1},
                "minecraft:emitter_shape_point": {},
                "minecraft:particle_lifetime_expression": {"max_lifetime": 0.6},
                "minecraft:particle_appearance_billboard": billboard(["variable.size", "variable.size"], square),
                "minecraft:particle_appearance_tinting": tint,
            },
        },
    }, RP, "particles", "outline.particle.json")

    # the little balloon over a Bubie that needs something: one picture per kind of problem
    write_json({
        "format_version": "1.10.0",
        "particle_effect": {
            "description": {"identifier": "bubie:balloon",
                            "basic_render_parameters": {"material": "particles_alpha", "texture": "textures/bubie/balloons"}},
            "components": {
                "minecraft:emitter_rate_instant": {"num_particles": 1},
                "minecraft:emitter_lifetime_once": {"active_time": 0.1},
                "minecraft:emitter_shape_point": {},
                "minecraft:particle_lifetime_expression": {"max_lifetime": 1.05},
                "minecraft:particle_motion_parametric": {
                    "relative_position": [0, "math.sin(variable.particle_age * 360) * 0.03", 0]},
                "minecraft:particle_appearance_billboard": billboard(
                    [0.19, 0.19],
                    {"texture_width": 128, "texture_height": 16, "uv": ["variable.icon * 16", 0], "uv_size": [16, 16]}),
            },
        },
    }, RP, "particles", "balloon.particle.json")
    balloons()


PALETTE = {
    "K": (43, 43, 51), "S": (138, 90, 43), "I": (154, 164, 177), "R": (216, 59, 59), "G": (232, 176, 48),
    "N": (76, 175, 80), "D": (96, 100, 110),
}
GLYPHS = [
    # 0 a tool
    [".IIIII....", "I...ISI...", "....S..I..", "...S...I..", "..S....I..", ".S........", "S.........", ".........."],
    # 1 energy
    ["....GGG...", "...GGG....", "..GGG.....", ".GGGGGG...", "....GGG...", "...GGG....", "..GG......", "..G......."],
    # 2 a chest
    [".KKKKKKKK.", ".KSSSSSSK.", ".KSSSSSSK.", ".KKKIIKKK.", ".KSSIISSK.", ".KSSSSSSK.", ".KKKKKKKK.", ".........."],
    # 3 a block of filler
    [".KKKKKKKK.", ".KIIKIIIK.", ".KIIKKKKK.", ".KKKKIIIK.", ".KIIIKIIK.", ".KIIIKKKK.", ".KKKKKKKK.", ".........."],
    # 4 seeds
    ["..........", "..N....N..", ".NN...NN..", "..N.N..N..", "....NN....", ".N...N..N.", ".NN....NN.", ".........."],
    # 5 an area
    [".KK.KK.KK.", ".K......K.", "..........", ".K......K.", ".K......K.", "..........", ".K......K.", ".KK.KK.KK."],
    # 6 a chip
    ["..K.K.K...", ".KKKKKKK..", "KKNNNNNKK.", ".KNNNNNK..", "KKNNNNNKK.", ".KNNNNNK..", ".KKKKKKK..", "..K.K.K..."],
    # 7 stuck
    ["...RRRR...", "..RR..RR..", "......RR..", ".....RR...", "....RR....", "....RR....", "..........", "....RR...."],
]


def balloons():
    """A row of 16x16 speech balloons, each with one small picture."""
    atlas = Image.new("RGBA", (16 * len(GLYPHS), 16), (0, 0, 0, 0))
    white, edge = (244, 241, 234, 255), (43, 43, 51, 255)
    for n, glyph in enumerate(GLYPHS):
        px = atlas.load()
        ox = n * 16
        for y in range(12):
            for x in range(16):
                corner = (x in (0, 15) and y in (0, 11))
                if corner:
                    continue
                border = x in (0, 15) or y in (0, 11) or (x in (1, 14) and y in (1, 10))
                px[ox + x, y] = edge if border else white
        # the tail
        for y, (x0, x1) in enumerate(((6, 9), (7, 8)), start=12):
            for x in range(x0, x1 + 1):
                px[ox + x, y] = white
            px[ox + x0 - 1, y] = edge
            px[ox + x1 + 1, y] = edge
        px[ox + 7, 14] = edge
        px[ox + 8, 14] = edge
        for gy, row in enumerate(glyph):
            for gx, ch in enumerate(row):
                if ch != ".":
                    px[ox + 3 + gx, 2 + gy] = PALETTE[ch] + (255,)
    atlas.save(RP / "textures" / "bubie" / "balloons.png")


KEY_RE = re.compile(r'"((?:bubie|item|tile|entity|advancements|pack)\.[A-Za-z0-9_.:]+)"')


#: The items, whose names the game asks for by itself.
ITEMS = ["bubie", "bubie_clipboard", "chip_speed", "chip_range", "chip_magnet", "chip_smelting", "chip_efficiency", "chip_program", "hard_drive",
         "solid_state_drive", "wireless_station"]


def used_keys():
    """Every text key the scripts can ask for: the ones written out, and the families built from lists."""
    c = json.loads(subprocess.run(["node", "--import", "./tests/sim/register.mjs", "tools/dump_const.mjs"], cwd=ROOT,
                                  check=True, capture_output=True, text=True).stdout)
    keys, prefixes = set(), set()
    for path in sorted(SCRIPTS.glob("*.js")):
        for key in KEY_RE.findall(path.read_text(encoding="utf-8")):
            if key.startswith("bubie.") and key.count(".") == 0:
                continue
            (prefixes if key.endswith((".", "_", ":")) else keys).add(key)
    # item ids and sound ids look like keys too
    keys = {k for k in keys if not k.startswith("item.") or k.startswith(("item.bubie.", "item.bubie:"))}
    keys = {k for k in keys if not re.fullmatch(r"bubie\.(boot|shutdown|chirp_happy|chirp_idle|error|hurt|charge|chip_install|pack_up|step|purr|alert|startle|chat)", k)}
    fam = set()
    fam |= {f"bubie.job.{j}" for j in c["jobs"]}
    fam |= {f"bubie.mode.{m}" for m in c["modes"]}
    fam |= {f"bubie.status.{s}" for s in c["status"]}
    fam |= {f"bubie.status.nothing_to_do.{j}" for j in
            ("lumberjack", "digger", "quarry", "farmer", "miner", "collector", "courier", "guard")}
    fam |= {f"bubie.look.eyes.{x}" for x in c["eyes"]} | {f"bubie.look.mouth.{x}" for x in c["mouths"]}
    fam |= {f"bubie.firmware.{x}" for x in c["firmware"]}
    fam |= {f"bubie.filter.{x}" for x in ("sand", "gravel", "dirt", "clay")}
    fam |= {f"advancements.bubie.{a}.{part}" for a in c["advancements"] for part in ("title", "desc")}
    fam |= {f"item.bubie:chip_{x}" for x in c["chips"]}
    fam |= {f"bubie.be.cfg.{k}" for k in c["config"]}
    # the words of the drawn screens, and the ones they share with the Java menus
    drawn = json.loads((ROOT / "tools" / "screens.json").read_text())["screens"]
    fam |= {t[0] for s in drawn.values() for t in s["texts"]}
    known_prefixes = {"bubie.job.", "bubie.mode.", "bubie.status.", "bubie.status.nothing_to_do.", "bubie.color.",
                      "bubie.look.eyes.", "bubie.look.mouth.", "bubie.outfit.", "bubie.firmware.", "bubie.be.fw.", "bubie.filter.",
                      "advancements.bubie.", "item.bubie:chip_", "item.", "bubie:chip_", "bubie.be.cfg.", "bubie.h.",
                      "bubie.look.", "bubie.m.outfit.", "bubie.m.z.", "bubie.m.fix.", "bubie.m.job.", "bubie.m.chip.", "bubie.m.chip_name.", "bubie.m.dir."}
    unknown = prefixes - known_prefixes
    if unknown:
        raise SystemExit(f"text keys built from pieces the builder does not know: {sorted(unknown)}")
    return keys | fam | {f"item.bubie:{i}" for i in ITEMS} | {"tile.bubie:bubie_station.name", "pack.name", "pack.description", "entity.bubie:bubie.name", "entity.bubie:station_core.name"}


#: Languages that are close enough to share a file until someone writes their own.
SAME_AS = {"pt_PT": "pt_BR", "es_MX": "es_ES"}


def read_lang(path):
    """One language of lang/, checked: a line per key, no key twice, and only %s in it (the scripts pass "80%")."""
    out = {}
    for n, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        if not line.strip() or line.startswith("##"):
            continue
        key, eq, value = line.partition("=")
        if not eq or not value.strip() or key in out:
            raise SystemExit(f"{path.name}:{n}: {'said twice' if key in out else 'no text'}: {line!r}")
        if re.search(r"%(?!s)", value):
            raise SystemExit(f"{path.name}:{n}: a percent sign Bedrock would misread: {value!r}")
        out[key] = value
    return out


def texts():
    """Writes the packs' languages from lang/. English has every line; what another language lacks is said in English."""
    found = {path.stem: read_lang(path) for path in sorted((ROOT / "lang").glob("*.lang"))}
    english = found["en_US"]
    used = used_keys()
    if used - set(english):
        raise SystemExit(f"lang/en_US.lang has no text for {sorted(used - set(english))}")
    spare = {k for k in english if k not in used and not k.startswith(("bubie.m.", "bubie.h."))}
    if spare:
        raise SystemExit(f"nothing uses these lines of lang/en_US.lang: {sorted(spare)}")
    for locale, lines in found.items():
        if set(lines) - set(english):
            raise SystemExit(f"lang/{locale}.lang has lines English does not: {sorted(set(lines) - set(english))}")
        for key, value in lines.items():
            if value.count("%s") != english[key].count("%s"):
                raise SystemExit(f"lang/{locale}.lang: {key} needs {english[key].count('%s')} x %s")
        lacking = sorted(set(english) - set(lines))
        if lacking:
            print(f"lang/{locale}.lang: {len(lacking)} lines are still in English: {', '.join(lacking[:8])}")
    locales = ["en_US", *sorted({*found, *SAME_AS} - {"en_US"})]
    for pack in (RP, BP):
        folder = pack / "texts"
        folder.mkdir(parents=True, exist_ok=True)
        for old in folder.glob("*.lang"):
            old.unlink()
        for locale in locales:
            lines = {**english, **found.get(locale, found.get(SAME_AS.get(locale), {}))}
            (folder / f"{locale}.lang").write_text("".join(f"{k}={lines[k]}\n" for k in sorted(english)), encoding="utf-8")
        write_json(locales, pack, "texts", "languages.json")
    print(f"text: {len(english)} lines in {len(locales)} languages")


def main():
    particles()
    texts()
    print("particles and text written")


if __name__ == "__main__":
    main()
