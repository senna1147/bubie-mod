#!/usr/bin/env python3
"""Writes packs/Bubie_BP/scripts/icons.js: which picture stands for each vanilla item in the Items tab.

    python3 tools/build_icons.py /path/to/bedrock-samples     (github.com/Mojang/bedrock-samples, full tree listing)

A form cannot take an item stack, only a texture path or a numeric item id. Block items keep the same id in every world
(below 256), so the game itself draws those, in 3D. The ids of all other items move when any add-on brings items of
its own, so those are drawn from the path of their texture instead.
"""
import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
S = Path(sys.argv[1])
names = subprocess.run(["git", "-C", str(S), "ls-tree", "-r", "--name-only", "HEAD", "resource_pack/textures/items"], check=True,
                       capture_output=True, text=True).stdout.split("\n")
TEX = {re.sub(r"\.(png|tga)$", "", n)[len("resource_pack/textures/items/"):] for n in names if re.search(r"\.(png|tga)$", n)}
ITEMS = {x["name"][10:]: x["raw_id"] for x in json.loads((S / "metadata/vanilladata_modules/mojang-items.json").read_text())["data_items"]
         if x["name"].startswith("minecraft:")}

SAME = {
    "baked_potato": "potato_baked", "banner": "banner_pattern", "bed": "bed_red", "beetroot_seeds": "seeds_beetroot", "beef": "beef_raw",
    "book": "book_normal", "bow": "bow_standby", "bone_meal": "dye_powder_white", "bucket": "bucket_empty", "chicken": "chicken_raw",
    "clock": "clock_item", "compass": "compass_item", "recovery_compass": "recovery_compass_item", "lodestone_compass": "lodestonecompass_item",
    "cocoa_beans": "dye_powder_brown", "cod": "fish_raw", "cooked_cod": "fish_cooked", "cooked_beef": "beef_cooked",
    "cooked_chicken": "chicken_cooked", "cooked_mutton": "mutton_cooked", "cooked_porkchop": "porkchop_cooked",
    "cooked_rabbit": "rabbit_cooked", "cooked_salmon": "fish_salmon_cooked", "salmon": "fish_salmon_raw", "mutton": "mutton_raw",
    "porkchop": "porkchop_raw", "rabbit": "rabbit_raw", "tropical_fish": "fish_clownfish_raw", "pufferfish": "fish_pufferfish_raw",
    "crossbow": "crossbow_standby", "dragon_breath": "dragons_breath", "empty_map": "map_empty", "filled_map": "map_filled",
    "enchanted_book": "book_enchanted", "enchanted_golden_apple": "apple_golden", "golden_apple": "apple_golden",
    "fermented_spider_eye": "spider_eye_fermented", "fire_charge": "fireball", "firework_rocket": "fireworks",
    "firework_star": "fireworks_charge", "fishing_rod": "fishing_rod_uncast", "frame": "item_frame", "glow_frame": "glow_item_frame",
    "glass_bottle": "potion_bottle_empty", "glistering_melon_slice": "melon_speckled", "glow_ink_sac": "dye_powder_glow",
    "golden_carrot": "carrot_golden", "heart_of_the_sea": "heartofthesea_closed", "ink_sac": "dye_powder_black", "iron_door": "door_iron",
    "wooden_door": "door_wood", "dark_oak_door": "door_dark_oak", "lapis_lazuli": "dye_powder_blue", "melon_slice": "melon",
    "melon_seeds": "seeds_melon", "pumpkin_seeds": "seeds_pumpkin", "wheat_seeds": "seeds_wheat", "minecart": "minecart_normal",
    "chest_minecart": "minecart_chest", "hopper_minecart": "minecart_hopper", "tnt_minecart": "minecart_tnt",
    "command_block_minecart": "minecart_command_block", "nautilus_shell": "nautilus", "poisonous_potato": "potato_poisonous",
    "popped_chorus_fruit": "chorus_fruit_popped", "potion": "potion_bottle_drinkable", "splash_potion": "potion_bottle_splash",
    "lingering_potion": "potion_bottle_lingering", "redstone": "redstone_dust", "slime_ball": "slimeball", "sugar_cane": "reeds",
    "totem_of_undying": "totem", "turtle_scute": "turtle_shell_piece", "writable_book": "book_writable", "written_book": "book_written",
    "oak_sign": "sign", "milk_bucket": "bucket_milk", "water_bucket": "bucket_water", "lava_bucket": "bucket_lava",
    "powder_snow_bucket": "bucket_powder_snow", "cod_bucket": "bucket_cod", "salmon_bucket": "bucket_salmon",
    "tropical_fish_bucket": "bucket_tropical", "pufferfish_bucket": "bucket_pufferfish", "axolotl_bucket": "bucket_axolotl",
    "tadpole_bucket": "bucket_tadpole", "shield": "empty_armor_slot_shield", "tropical_fish_spawn_egg": "spawn_eggs/spawn_egg_tropicalfish",
    "zombie_pigman_spawn_egg": "spawn_eggs/spawn_egg_zombified_piglin",
}
DYE = {"light_gray": "silver"}
METAL = {"golden": "gold", "wooden": "wood"}


def picture(name):
    tries = [SAME.get(name), name]
    m = re.fullmatch(r"(golden|wooden)_(.+)", name)
    if m:
        tries.append(f"{METAL[m[1]]}_{m[2]}")
        name2 = f"{METAL[m[1]]}_{m[2]}"
        tries += [f"spear/{name2}", f"nautilus_armor/{name2}"]
    tries += [f"spear/{name}", f"nautilus_armor/{name}"]
    m = re.fullmatch(r"(.+)_(dye|bundle|harness)", name)
    if m:
        c = DYE.get(m[1], m[1])
        tries += [f"dye_powder_{c}", f"dye_powder_{c}_new", f"bundle_{m[1]}", f"harness_{m[1]}", f"{m[2]}_{c}"]
    m = re.fullmatch(r"(.+)_boat", name)
    if m:
        tries += [f"boat_{m[1]}", f"boat_{m[1].replace('_', '')}"]
    m = re.fullmatch(r"(.+)_(door|sign)", name)
    if m:
        tries += [f"{m[2]}_{m[1]}", f"{m[2]}_{m[1].replace('_', '')}", f"{m[1]}_{m[2]}", f"huge_fungus/{m[2]}_{m[1]}"]
    m = re.fullmatch(r"music_disc_(.+)", name)
    if m:
        tries += [f"record_{m[1]}"]
    m = re.fullmatch(r"(.+)_spawn_egg", name)
    if m:
        k = m[1]
        tries += [f"spawn_eggs/spawn_egg_{k}", f"egg_{k}", f"spawn_egg_{k}", f"spawn_eggs/{k}_spawn_egg", f"egg_{k.replace('_', '')}"]
    for t in tries:
        if t and t in TEX:
            return t
    return None


paths, blocks, missing = {}, {}, []
for name, raw in sorted(ITEMS.items()):
    if raw < 256:
        blocks[name] = raw
        continue
    p = picture(name)
    if p is None:
        missing.append(name)
    elif p != name:
        paths[name] = p
plain = [n for n, r in sorted(ITEMS.items()) if r >= 256 and picture(n) == n]

out = ['// Generated by tools/build_icons.py: the picture of each vanilla item. Do not edit.', '',
       '/** Block items: the numeric id the game draws them from (the same in every world). */',
       '/** @type {Record<string, number>} */', 'export const BLOCK_IDS = {']
line = "   "
for k, v in blocks.items():
    piece = f" {k}: {v},"
    if len(line) + len(piece) > 150:
        out.append(line)
        line = "   "
    line += piece
out += [line, "};", "", "/** Items whose texture has another name than the item (textures/items/...). */", "/** @type {Record<string, string>} */",
        "export const ITEM_TEXTURES = {"]
line = "   "
for k, v in paths.items():
    piece = f' {k}: "{v}",'
    if len(line) + len(piece) > 150:
        out.append(line)
        line = "   "
    line += piece
out += [line, "};", "", "/** Items whose texture has the item's own name. */", "export const PLAIN_TEXTURES = new Set(("]
line = '    "'
for k in plain:
    if len(line) + len(k) > 145:
        out.append(line + '"')
        line = '    + "'
    line += k + " "
out += [line.rstrip() + '"', ').split(" "));', ""]
(ROOT / "packs/Bubie_BP/scripts/icons.js").write_text("\n".join(out))
(ROOT / "tools/icon_names.json").write_text(json.dumps(sorted(ITEMS)) + "\n")  # for the tests
print(f"icons: {len(blocks)} blocks, {len(paths) + len(plain)} items by texture, {len(missing)} without a picture: {' '.join(missing)}")
