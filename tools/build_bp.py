#!/usr/bin/env python3
"""Writes the data-driven half of the Bubie behavior pack: manifests, entities, items, the Station block, recipes."""
import json
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RP = os.path.join(ROOT, "packs", "Bubie_RP")
BP = os.path.join(ROOT, "packs", "Bubie_BP")

VERSION = [1, 1, 8]
#: The scripts ask for script API versions a year old on purpose: every newer game still offers them, so the pack
#: also loads on a phone that has not updated in months. tools/check_api.sh type-checks the scripts against them.
SERVER_API = "2.4.0"
SERVER_UI_API = "2.0.0"
MIN_ENGINE = [1, 21, 130]
BP_UUID, BP_DATA, BP_SCRIPT = "d666660b-c844-431b-a11b-66b7179521f0", "3a7f0d7b-cfd2-44df-948a-404ec6afd927", "cf2f939d-d2f0-4e67-84c3-fe33c3c048f2"
RP_UUID, RP_RES = "9b9f8961-2e7f-4dc0-9a85-89c624ae4f50", "9760c010-630d-45ac-a550-c0abd4c18109"


def write_json(obj, base, *rel):
    path = os.path.join(base, *rel)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(obj, f, indent=2, ensure_ascii=False)
        f.write("\n")


def manifests():
    write_json({
        "format_version": 2,
        "header": {"name": "pack.name", "description": "pack.description", "uuid": BP_UUID, "version": VERSION,
                   "min_engine_version": MIN_ENGINE},
        "modules": [
            {"type": "data", "uuid": BP_DATA, "version": VERSION},
            {"type": "script", "language": "javascript", "uuid": BP_SCRIPT, "entry": "scripts/main.js", "version": VERSION},
        ],
        "dependencies": [
            {"uuid": RP_UUID, "version": VERSION},
            {"module_name": "@minecraft/server", "version": SERVER_API},
            {"module_name": "@minecraft/server-ui", "version": SERVER_UI_API},
        ],
        "metadata": {"authors": ["Senna"], "license": "MIT", "url": "https://github.com/senna1147/bubie-mod"},
    }, BP, "manifest.json")
    write_json({
        "format_version": 2,
        "header": {"name": "pack.name", "description": "pack.description", "uuid": RP_UUID, "version": VERSION,
                   "min_engine_version": MIN_ENGINE},
        "modules": [{"type": "resources", "uuid": RP_RES, "version": VERSION}],
        "dependencies": [{"uuid": BP_UUID, "version": VERSION}],
        "metadata": {"authors": ["Senna"], "license": "MIT", "url": "https://github.com/senna1147/bubie-mod"},
    }, RP, "manifest.json")


def int_prop(lo, hi, default=0):
    return {"type": "int", "range": [lo, hi], "default": default, "client_sync": True}


def bool_prop(default=False):
    return {"type": "bool", "default": default, "client_sync": True}


#: Everything the client needs to draw a Bubie. The scripts only write a property when its value changes.
PROPERTIES = {
    "bubie:shell": int_prop(0, 7), "bubie:cloth": int_prop(0, 11), "bubie:glow": int_prop(0, 7),
    "bubie:outfit": int_prop(0, 6), "bubie:hat": int_prop(0, 8),
    "bubie:face": int_prop(0, 11), "bubie:fe": int_prop(0, 18), "bubie:fm": int_prop(0, 10),
    "bubie:crt": int_prop(0, 8), "bubie:screen": int_prop(0, 4), "bubie:batt": int_prop(0, 5),
    "bubie:pose": int_prop(0, 1), "bubie:ambient": int_prop(0, 2), "bubie:swing": int_prop(0, 6),
    "bubie:seed": int_prop(0, 15),
    "bubie:off": bool_prop(), "bubie:dj": bool_prop(), "bubie:tool": bool_prop(),
}


def entities():
    bubie = {
        "format_version": "1.21.0",
        "minecraft:entity": {
            "description": {
                "identifier": "bubie:bubie", "is_spawnable": False, "is_summonable": True, "is_experimental": False,
                "properties": PROPERTIES,
            },
            "components": {
                "minecraft:type_family": {"family": ["bubie", "mob"]},
                "minecraft:collision_box": {"width": 0.6, "height": 0.9},
                # health never goes under 1: at 1 the scripts switch it off where it stands (it is never lost)
                # its own 20 and a reserve of 20 underneath that the scripts never let it use (HEALTH_RESERVE in
                # const.js): it powers down when the first 20 are gone. "min" is a second safety under that.
                "minecraft:health": {"value": 40, "max": 40, "min": 1},
                "minecraft:movement": {"value": 0.25},
                "minecraft:movement.basic": {},
                "minecraft:navigation.walk": {"can_path_over_water": True, "avoid_damage_blocks": True,
                                              "can_open_doors": True, "can_pass_doors": True},
                "minecraft:jump.static": {},
                "minecraft:physics": {},
                "minecraft:variable_max_auto_step": {"base_value": 1.0625, "controlled_value": 1.0625,
                                                     "jump_prevented_value": 0.5625},
                "minecraft:nameable": {"allow_name_tag_renaming": True, "always_show": False},
                "minecraft:persistent": {},
                "minecraft:breathable": {"total_supply": 15, "suffocate_time": 0, "breathes_water": True,
                                         "breathes_air": True, "generates_bubbles": False},
                # 18 or 26 cargo slots (Hard Drive / SSD); the last slot is the tool it holds
                # 36 slots for its storage (what an SSD opens) and the last one for its tool. The scripts draw it, so the
                # game's own chest screen never has to.
                "minecraft:inventory": {"container_type": "minecart_chest", "inventory_size": 37,
                                        "can_be_siphoned_from": False, "private": False, "restrict_to_owner": False},
                # the button phones show when a Bubie is in front of you (and the hint a controller gets)
                "minecraft:interact": {"interactions": [{
                    "interact_text": "bubie.m.open", "swing": False,
                    "on_interact": {"filters": {"test": "is_family", "subject": "other", "value": "player"}}}]},
                "minecraft:conditional_bandwidth_optimization": {},
                "minecraft:behavior.float": {"priority": 0},
            },
            # One of three states, set by the scripts (Bubie.syncMode): switched on, a training Dummy, switched off.
            "component_groups": {
                "bubie:on": {
                    # falls never hurt it, and nothing a player does: no more losing it by accident
                    "minecraft:damage_sensor": {"triggers": [
                        {"cause": "fall", "deals_damage": False},
                        {"on_damage": {"filters": {"test": "is_family", "subject": "other", "value": "player"}},
                         "deals_damage": False},
                    ]},
                    "minecraft:pushable": {"is_pushable": True, "is_pushable_by_piston": True},
                    "minecraft:behavior.look_at_player": {"priority": 7, "look_distance": 6.0, "probability": 0.02},
                    "minecraft:behavior.random_look_around": {"priority": 8},
                },
                "bubie:dummy": {
                    # a Dummy is there to be hit, by players most of all; the scripts log the hit and heal it
                    "minecraft:damage_sensor": {"triggers": [{"cause": "fall", "deals_damage": False}]},
                    "minecraft:pushable": {"is_pushable": False, "is_pushable_by_piston": True},
                    "minecraft:knockback_resistance": {"value": 1.0},
                },
                "bubie:off": {
                    "minecraft:damage_sensor": {"triggers": [{"cause": "all", "deals_damage": False}]},
                    "minecraft:pushable": {"is_pushable": False, "is_pushable_by_piston": True},
                    "minecraft:knockback_resistance": {"value": 1.0},
                },
            },
            "events": {
                "minecraft:entity_spawned": {"add": {"component_groups": ["bubie:on"]}},
                "bubie:mode_on": {"remove": {"component_groups": ["bubie:dummy", "bubie:off"]},
                                  "add": {"component_groups": ["bubie:on"]}},
                "bubie:mode_dummy": {"remove": {"component_groups": ["bubie:on", "bubie:off"]},
                                     "add": {"component_groups": ["bubie:dummy"]}},
                "bubie:mode_off": {"remove": {"component_groups": ["bubie:on", "bubie:dummy"]},
                                   "add": {"component_groups": ["bubie:off"]}},
            },
        },
    }
    write_json(bubie, BP, "entities", "bubie.json")
    core = {
        "format_version": "1.21.0",
        "minecraft:entity": {
            "description": {"identifier": "bubie:station_core", "is_spawnable": False, "is_summonable": True,
                            "is_experimental": False},
            "components": {
                "minecraft:type_family": {"family": ["bubie_station", "inanimate"]},
                # a hair wider than the block it sits in, so a tap on the Station reaches its storage
                "minecraft:collision_box": {"width": 1.04, "height": 1.04},
                "minecraft:health": {"value": 20, "max": 20, "min": 1},
                "minecraft:damage_sensor": {"triggers": [{"cause": "all", "deals_damage": False}]},
                "minecraft:knockback_resistance": {"value": 1.0},
                "minecraft:pushable": {"is_pushable": False, "is_pushable_by_piston": False},
                "minecraft:persistent": {},
                "minecraft:breathable": {"total_supply": 15, "suffocate_time": 0, "breathes_water": True,
                                         "breathes_air": True, "breathes_solids": True, "generates_bubbles": False},
                "minecraft:inventory": {"container_type": "minecart_chest", "inventory_size": 27,
                                        "can_be_siphoned_from": True, "private": False, "restrict_to_owner": False},
            },
        },
    }
    write_json(core, BP, "entities", "station_core.json")


ITEMS = {
    # id: (icon, stack size, extra components)
    "bubie": ("bubie", 1, {"minecraft:should_despawn": False}),
    "bubie_clipboard": ("bubie_clipboard", 1, {}),
    "chip_speed": ("bubie_chip_speed", 16, {"minecraft:tags": {"tags": ["bubie:chip"]}}),
    "chip_range": ("bubie_chip_range", 16, {"minecraft:tags": {"tags": ["bubie:chip"]}}),
    "chip_magnet": ("bubie_chip_magnet", 16, {"minecraft:tags": {"tags": ["bubie:chip"]}}),
    "chip_smelting": ("bubie_chip_smelting", 16, {"minecraft:tags": {"tags": ["bubie:chip"]}}),
    "chip_efficiency": ("bubie_chip_efficiency", 16, {"minecraft:tags": {"tags": ["bubie:chip"]}}),
    "chip_program": ("bubie_chip_program", 16, {"minecraft:tags": {"tags": ["bubie:chip"]}}),
    "hard_drive": ("bubie_hard_drive", 1, {"minecraft:tags": {"tags": ["bubie:drive"]}}),
    "solid_state_drive": ("bubie_solid_state_drive", 1, {"minecraft:tags": {"tags": ["bubie:drive"]}}),
    "wireless_station": ("bubie_wireless_station", 1, {}),
}


def items():
    for name, (icon, stack, extra) in ITEMS.items():
        comps = {"minecraft:icon": icon, "minecraft:max_stack_size": stack}
        comps.update(extra)
        write_json({
            "format_version": "1.21.40",
            "minecraft:item": {
                "description": {"identifier": f"bubie:{name}", "menu_category": {"category": "items"}},
                "components": comps,
            },
        }, BP, "items", f"{name}.json")


def block():
    rot = {"north": 0, "west": 90, "south": 180, "east": -90}
    write_json({
        "format_version": "1.21.90",
        "minecraft:block": {
            "description": {
                "identifier": "bubie:bubie_station",
                "menu_category": {"category": "items"},
                "traits": {"minecraft:placement_direction": {"enabled_states": ["minecraft:cardinal_direction"],
                                                             "y_rotation_offset": 180}},
            },
            "components": {
                "minecraft:destructible_by_mining": {"seconds_to_destroy": 2.5},
                "minecraft:destructible_by_explosion": False,
                "minecraft:geometry": "minecraft:geometry.full_block",
                "minecraft:material_instances": {
                    "*": {"texture": "bubie_station_side"},
                    "up": {"texture": "bubie_station_top"},
                    "down": {"texture": "bubie_station_bottom"},
                    "north": {"texture": "bubie_station_front"},
                    "south": {"texture": "bubie_station_back"},
                },
                "minecraft:map_color": "#DDCBB2",
            },
            "permutations": [
                {"condition": f"q.block_state('minecraft:cardinal_direction') == '{d}'",
                 "components": {"minecraft:transformation": {"rotation": [0, r, 0]}}} for d, r in rot.items()
            ],
        },
    }, BP, "blocks", "bubie_station.json")
    write_json({"format_version": "1.21.40", "bubie:bubie_station": {"sound": "metal"}}, RP, "blocks.json")


def shaped(name, pattern, key, result, unlock):
    write_json({
        "format_version": "1.21.40",
        "minecraft:recipe_shaped": {
            "description": {"identifier": f"bubie:{name}"},
            "tags": ["crafting_table"],
            "pattern": pattern,
            "key": {k: {"item": v} for k, v in key.items()},
            "unlock": [{"item": u} for u in unlock],
            "result": {"item": result, "count": 1},
        },
    }, BP, "recipes", f"{name}.json")


def recipes():
    mc = "minecraft:"
    shaped("bubie", ["CGC", "CHC", "RWR"],
           {"C": mc + "copper_ingot", "G": mc + "glass_pane", "R": mc + "redstone", "W": mc + "black_wool",
            "H": "bubie:hard_drive"}, "bubie:bubie", ["bubie:hard_drive"])
    shaped("bubie_clipboard", [" R ", "PSP", "PPP"], {"R": mc + "redstone", "P": mc + "paper", "S": mc + "stick"},
           "bubie:bubie_clipboard", [mc + "paper"])
    shaped("bubie_station", ["CGC", "RHR", "III"],
           {"C": mc + "copper_ingot", "G": mc + "glass_pane", "R": mc + "redstone", "H": mc + "chest",
            "I": mc + "iron_ingot"}, "bubie:bubie_station", [mc + "copper_ingot"])
    for chip, core in (("efficiency", "copper_block"), ("magnet", "hopper"), ("program", "diamond"),
                       ("range", "compass"), ("smelting", "blast_furnace"), ("speed", "sugar")):
        shaped(f"chip_{chip}", ["NRN", "RXR", "NRN"], {"N": mc + "gold_nugget", "R": mc + "redstone", "X": mc + core},
               f"bubie:chip_{chip}", [mc + "redstone"])
    shaped("hard_drive", ["IRI", "RGR", "IRI"], {"I": mc + "iron_ingot", "R": mc + "redstone", "G": mc + "gold_ingot"},
           "bubie:hard_drive", [mc + "redstone"])
    shaped("solid_state_drive", ["QGQ", "RDR", "QGQ"],
           {"Q": mc + "quartz", "G": mc + "gold_ingot", "R": mc + "redstone", "D": mc + "diamond"},
           "bubie:solid_state_drive", [mc + "diamond"])
    shaped("wireless_station", [" T ", "CGC", "CKC"],
           {"T": mc + "redstone_torch", "C": mc + "copper_ingot", "G": mc + "glass_pane", "K": mc + "compass"},
           "bubie:wireless_station", [mc + "compass"])


def main():
    manifests()
    entities()
    items()
    block()
    recipes()
    print("behavior pack data written")


if __name__ == "__main__":
    main()
