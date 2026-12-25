#!/usr/bin/env python3
"""Checks the two packs as files: every JSON file parses, every texture, sound, model, animation, recipe ingredient
and line of text that something points at is really there, the manifests agree with each other, and the scripts only
import modules the manifest asks for. Run it after the build scripts and before packing."""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RP = ROOT / "packs" / "Bubie_RP"
BP = ROOT / "packs" / "Bubie_BP"
errors = []


def err(msg):
    errors.append(msg)


def load(path):
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except Exception as exc:  # noqa: BLE001
        err(f"{path.relative_to(ROOT)}: {exc}")
        return None


def texture_exists(ref):
    return any((RP / (ref + ext)).is_file() for ext in (".png", ".tga"))


def main():
    files = sorted(list(RP.rglob("*.json")) + list(BP.rglob("*.json")))
    data = {f: load(f) for f in files}

    # ---- manifests
    bp, rp = data[BP / "manifest.json"], data[RP / "manifest.json"]
    uuids = [bp["header"]["uuid"], rp["header"]["uuid"]] + [m["uuid"] for m in bp["modules"] + rp["modules"]]
    if len(set(uuids)) != len(uuids):
        err("manifest: a uuid is used twice")
    for u in uuids:
        if not re.fullmatch(r"[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}", u):
            err(f"manifest: {u} is not a version 4 uuid")
    if not any(d.get("uuid") == rp["header"]["uuid"] and d["version"] == rp["header"]["version"] for d in bp["dependencies"]):
        err("behavior pack does not depend on this resource pack version")
    if not any(d.get("uuid") == bp["header"]["uuid"] and d["version"] == bp["header"]["version"] for d in rp["dependencies"]):
        err("resource pack does not depend on this behavior pack version")
    script = next(m for m in bp["modules"] if m["type"] == "script")
    if not (BP / script["entry"]).is_file():
        err(f"script entry {script['entry']} is missing")
    modules = {d["module_name"]: d["version"] for d in bp["dependencies"] if "module_name" in d}
    for m, v in modules.items():
        if not re.fullmatch(r"\d+\.\d+\.\d+", v):
            err(f"{m} {v}: only stable script API versions (no -beta)")
    for f in sorted((BP / "scripts").rglob("*.js")):
        src = f.read_text(encoding="utf-8")
        for spec in re.findall(r'^import .*? from "([^"]+)";', src, re.M) + re.findall(r'import\("([^"]+)"\)', src):
            if spec.startswith("."):
                if not (f.parent / spec).is_file():
                    err(f"{f.name}: imports {spec}, which does not exist")
            elif spec not in modules:
                err(f"{f.name}: imports {spec}, which the manifest does not ask for")
        for bad in ("eval(", "new Function(", "setTimeout(", "setInterval(", "require("):
            if bad in src:
                err(f"{f.name}: uses {bad} which the game's script engine does not have")
    for pack in (BP, RP):
        if not (pack / "pack_icon.png").is_file():
            err(f"{pack.name}: no pack_icon.png")

    # ---- text
    langs = data[RP / "texts" / "languages.json"]
    tables = {}
    for lang in langs:
        table = {}
        for n, line in enumerate((RP / "texts" / f"{lang}.lang").read_text(encoding="utf-8").split("\n"), 1):
            if not line or line.startswith("##"):
                continue
            if "=" not in line:
                err(f"{lang}.lang:{n}: no '='")
                continue
            k, v = line.split("=", 1)
            if k in table:
                err(f"{lang}.lang:{n}: {k} twice")
            if not v.strip():
                err(f"{lang}.lang:{n}: {k} is empty")
            if re.search(r"%(?!s)", v):
                err(f"{lang}.lang:{n}: {k} has a percent sign the game would misread")
            table[k] = v
        tables[lang] = table
    base = tables[langs[0]]
    for lang, table in tables.items():
        if set(table) != set(base):
            err(f"{lang}.lang: keys differ from {langs[0]}: {sorted(set(table) ^ set(base))[:6]}")
        for k, v in table.items():
            if v.count("%s") != base[k].count("%s"):
                err(f"{lang}.lang: {k} takes {v.count('%s')} values, {langs[0]} takes {base[k].count('%s')}")
    for key in ("pack.name", "pack.description"):
        for pack in (BP, RP):
            if key not in (pack / "texts" / "en_US.lang").read_text(encoding="utf-8"):
                err(f"{pack.name}: {key} missing from its texts")

    # ---- items, blocks, entities, recipes
    items = {}
    for f in sorted((BP / "items").glob("*.json")):
        it = data[f]["minecraft:item"]
        items[it["description"]["identifier"]] = it
    atlas = data[RP / "textures" / "item_texture.json"]["texture_data"]
    for ident, it in items.items():
        icon = it["components"].get("minecraft:icon")
        icon = icon if isinstance(icon, str) else (icon or {}).get("textures", {}).get("default")
        if icon not in atlas:
            err(f"{ident}: icon {icon} is not in item_texture.json")
        if f"item.{ident}" not in base:
            err(f"{ident}: no name in the language files")
    for name, entry in atlas.items():
        if not texture_exists(entry["textures"]):
            err(f"item_texture.json: {name} -> {entry['textures']} is missing")
    terrain = data[RP / "textures" / "terrain_texture.json"]["texture_data"]
    for name, entry in terrain.items():
        if not texture_exists(entry["textures"]):
            err(f"terrain_texture.json: {name} -> {entry['textures']} is missing")
    blocks = {}
    for f in sorted((BP / "blocks").glob("*.json")):
        b = data[f]["minecraft:block"]
        ident = b["description"]["identifier"]
        blocks[ident] = b
        for face, inst in b["components"].get("minecraft:material_instances", {}).items():
            if inst["texture"] not in terrain:
                err(f"{ident}: face {face} uses {inst['texture']}, not in terrain_texture.json")
        for comp in b["components"]:
            if not comp.startswith("minecraft:"):
                err(f"{ident}: custom component {comp} needs a script to register it")
        if f"tile.{ident}.name" not in base:
            err(f"{ident}: no name in the language files")
    if set(data[RP / "blocks.json"]) - {"format_version"} != set(blocks):
        err("blocks.json does not list exactly the pack's blocks")
    vanilla = set()
    vd = ROOT / "node_modules" / "@minecraft" / "vanilla-data" / "lib"
    for name in ("mojang-item.d.ts", "mojang-block.d.ts"):
        vanilla |= set(re.findall(r'= "(minecraft:[a-z0-9_]+)"', (vd / name).read_text(encoding="utf-8")))
    known = vanilla | set(items) | set(blocks)
    for f in sorted((BP / "recipes").glob("*.json")):
        r = data[f]["minecraft:recipe_shaped"]
        used = set("".join(r["pattern"])) - {" "}
        if used != set(r["key"]):
            err(f"{f.name}: pattern letters {sorted(used)} and key {sorted(r['key'])} differ")
        if len({len(row) for row in r["pattern"]}) != 1:
            err(f"{f.name}: pattern rows differ in length")
        for ing in list(r["key"].values()) + [r["result"]] + r.get("unlock", []):
            if ing["item"] not in known:
                err(f"{f.name}: {ing['item']} is not an item")
    client = {}
    for f in sorted((RP / "entity").glob("*.json")):
        d = data[f]["minecraft:client_entity"]["description"]
        client[d["identifier"]] = d
    geos = set()
    for f in sorted((RP / "models").rglob("*.json")):
        for g in data[f]["minecraft:geometry"]:
            geos.add(g["description"]["identifier"])
    anims = set()
    for f in sorted((RP / "animations").glob("*.json")):
        anims |= set(data[f]["animations"])
    controllers = set()
    for f in sorted((RP / "render_controllers").glob("*.json")):
        controllers |= set(data[f]["render_controllers"])
    for f in sorted((BP / "entities").glob("*.json")):
        e = data[f]["minecraft:entity"]
        ident = e["description"]["identifier"]
        if ident not in client:
            err(f"{ident}: the resource pack does not draw it")
            continue
        if f"entity.{ident}.name" not in base:
            err(f"{ident}: no name in the language files")
        groups = set(e.get("component_groups", {}))
        for name, ev in e.get("events", {}).items():
            for part in ("add", "remove"):
                for g in ev.get(part, {}).get("component_groups", []):
                    if g not in groups:
                        err(f"{ident}: event {name} names unknown group {g}")
        d = client[ident]
        for key, ref in d.get("textures", {}).items():
            if not texture_exists(ref):
                err(f"{ident}: texture {key} -> {ref} is missing")
        for key, ref in d.get("geometry", {}).items():
            if ref not in geos:
                err(f"{ident}: geometry {key} -> {ref} is missing")
        for key, ref in d.get("animations", {}).items():
            if ref not in anims:
                err(f"{ident}: animation {key} -> {ref} is missing")
        for rc in d.get("render_controllers", []):
            name = rc if isinstance(rc, str) else next(iter(rc))
            if name not in controllers:
                err(f"{ident}: render controller {name} is missing")

    # ---- sounds, particles
    sounds = data[RP / "sounds" / "sound_definitions.json"]["sound_definitions"]
    for name, sd in sounds.items():
        for s in sd["sounds"]:
            ref = s if isinstance(s, str) else s["name"]
            if not (RP / (ref + ".ogg")).is_file():
                err(f"sound {name}: {ref}.ogg is missing")
    particles = set()
    for f in sorted((RP / "particles").glob("*.json")):
        d = data[f]["particle_effect"]["description"]
        particles.add(d["identifier"])
        if not texture_exists(d["basic_render_parameters"]["texture"]):
            err(f"particle {d['identifier']}: texture is missing")

    # ---- what the scripts name
    src = "\n".join(f.read_text(encoding="utf-8") for f in sorted((BP / "scripts").rglob("*.js")))
    for ref in set(re.findall(r'"(textures/bubie/[A-Za-z0-9_/]+)"', src)):
        if ref.endswith("/"):
            if not list((RP / ref).glob("*.png")):
                err(f"scripts: no texture in {ref}")
        elif ref.endswith("_"):
            if not list((RP / ref).parent.glob(Path(ref).name + "*.png")):
                err(f"scripts: no texture starts with {ref}")
        elif not texture_exists(ref):
            err(f"scripts: texture {ref} is missing")
    for ref in set(re.findall(r'"(bubie\.[a-z_]+)"', src)):
        if ref.count(".") == 1 and ref not in sounds and not any(k.startswith(ref) for k in base):
            err(f"scripts: sound {ref} is not defined")
    for ref in set(re.findall(r'"(bubie:[a-z_]+)"', src)):
        ok = ref in items or ref in blocks or ref in particles or ref in client or ref.startswith(("bubie:mode_", "bubie:chip_"))
        props = {p for f in (BP / "entities").glob("*.json") for p in data[f]["minecraft:entity"]["description"].get("properties", {})}
        dyn = {"bubie:d", "bubie:owner", "bubie:owner_name", "bubie:uid", "bubie:energy", "bubie:fuel", "bubie:buffer", "bubie:auto",
               "bubie:clip", "bubie:link", "bubie:config", "bubie:journal", "bubie:bred_at", "bubie:reg", "bubie:"}
        if not ok and ref not in props and ref not in dyn and ref not in ("bubie:config", "bubie:journal", "bubie:menu", "bubie:cards_off", "bubie:plain"):
            err(f"scripts: {ref} is not an item, block, entity, particle, property or saved value of the pack")
    # ---- the pictures the menus and the status line use
    m = re.search(r"String\.fromCharCode\(0x([0-9a-fA-F]{2})00 \+ n\)", src)
    if not m:
        err("scripts: cannot find the font page of the text pictures (GLYPH in const.js)")
    else:
        page = RP / "font" / f"glyph_{m.group(1).upper()}.png"
        used = [int(n) for n in re.findall(r"\bglyph\((\d+)\)", src)]
        if not page.is_file():
            err(f"scripts use text pictures from {page.relative_to(RP)}, which is not in the resource pack")
        else:
            from PIL import Image
            sheet = Image.open(page).convert("RGBA")
            if sheet.size != (256, 256):
                err(f"{page.name}: {sheet.size}, not 256x256")
            for n in used:
                cell = sheet.crop(((n % 16) * 16, (n // 16) * 16, (n % 16) * 16 + 16, (n // 16) * 16 + 16))
                if cell.getbbox() is None:
                    err(f"{page.name}: picture {n} is used by the scripts but its cell is empty")
        if sorted(used) != list(range(len(used))):
            err("scripts: the text pictures are not numbered 0, 1, 2... without gaps")
    ui = RP / "textures" / "bubie" / "ui"
    for prefix, count in re.findall(r'icon: "([a-z]+_)" \}', src) and [
            ("shell_", 8), ("cloth_", 12), ("glow_", 8), ("eyes_", 18), ("mouth_", 10), ("outfit_", 7), ("fw_", 4)]:
        for i in range(count):
            if not (ui / f"{prefix}{i}.png").is_file():
                err(f"menus: picture ui/{prefix}{i}.png is missing")
    for name in set(re.findall(r'UI_ICON \+ "([a-z_]+)"', src)) - {"fw_"}:
        if not (ui / f"{name}.png").is_file():
            err(f"menus: picture ui/{name}.png is missing")

    gestures = re.findall(r'\{ id: "([a-z_]+)", ticks:', src)
    for g in gestures:
        if f"animation.bubie.gesture.{g}" not in anims:
            err(f"scripts: gesture {g} has no animation")

    if errors:
        print("\n".join(errors))
        print(f"\n{len(errors)} problem(s)")
        return 1
    print(f"packs ok: {len(files)} JSON files, {len(base)} lines of text in {len(langs)} languages, {len(items)} items, "
          f"{len(sounds)} sounds, {len(particles)} particles, {len(anims)} animations, "
          f"{len(list(ui.glob('*.png')))} menu pictures")
    return 0


if __name__ == "__main__":
    sys.exit(main())
