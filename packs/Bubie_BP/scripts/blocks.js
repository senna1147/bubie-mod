// What a block is to a Bubie: can it walk through it, stand on it, break it, with which tool and how fast.
// Bedrock scripts cannot read collision shapes, hardness or "requires the correct tool", so these are tables keyed by
// block id (with patterns, so blocks from other add-ons with ordinary names fall in the right group).
import { enumOf } from "./const.js";

/** How a block matters to walking. */
export const C = enumOf({
    SOLID: 0,    // a full block: stand on it, never inside it
    PASS: 1,     // air, grass, torches, crops: walk through
    WATER: 2,    // swim, at a cost
    DANGER: 3,   // lava, fire, berry bushes: never step in
    DOOR: 4,     // a door it can open
    TALL: 5,     // fences and walls: in the way, and too high to step onto
    HOT: 6,      // magma, campfires: solid, but not to stand on
    BLOCKED: 7,  // not loaded or outside the world
    GATE: 8,     // a fence gate: open or shut, read from its state
});

/** @param {string} typeId */
const id = (typeId) => (typeId.startsWith("minecraft:") ? typeId.slice(10) : typeId.slice(typeId.indexOf(":") + 1));

const PASS_EXACT = new Set(("air structure_void short_grass tall_grass fern large_fern deadbush poppy dandelion blue_orchid allium " +
    "azure_bluet oxeye_daisy cornflower lily_of_the_valley sunflower lilac rose_bush peony torchflower pitcher_plant " +
    "open_eyeblossom closed_eyeblossom redstone_wire lever vine ladder wheat carrots potatoes beetroot nether_wart melon_stem " +
    "pumpkin_stem reeds brown_mushroom red_mushroom crimson_fungus warped_fungus crimson_roots warped_roots " +
    "nether_sprouts trip_wire tripwire_hook glow_lichen sculk_vein pink_petals wildflowers leaf_litter spore_blossom " +
    "hanging_roots bamboo_sapling firefly_bush bush short_dry_grass tall_dry_grass cactus_flower frame glow_frame " +
    "snow_layer torchflower_crop pitcher_crop mangrove_propagule unpowered_repeater powered_repeater " +
    "unpowered_comparator powered_comparator twisting_vines weeping_vines cave_vines cave_vines_body_with_berries " +
    "cave_vines_head_with_berries pale_hanging_moss resin_clump small_dripleaf_block scaffolding").split(" "));
const PASS_RE = /(_sapling|_tulip|torch|_button|_pressure_plate|rail|carpet|_sign|_banner|^light_block|^standing_banner|^wall_banner)$|^light_block/;
const WATER_RE = /^(water|flowing_water|bubble_column|kelp|seagrass|sea_pickle)$/;
const DANGER_RE = /^(lava|flowing_lava|fire|soul_fire|sweet_berry_bush|powder_snow|wither_rose|cactus|web|end_portal|portal|end_gateway)$/;
const HOT_RE = /^(magma|campfire|soul_campfire)$/;
const TALL_RE = /(_fence|_wall|^fence|^cobblestone_wall|^nether_brick_fence)$/;
const GATE_RE = /fence_gate$/;
const DOOR_RE = /(^wooden_door|_door)$/;

/** @type {Map<string, number>} */
const classCache = new Map();

/** The walking class of a block type (gates still need their state: see classOf). @param {string} typeId */
export function classOfType(typeId) {
    let c = classCache.get(typeId);
    if (c !== undefined) return c;
    const n = id(typeId);
    if (PASS_EXACT.has(n) || PASS_RE.test(n)) c = C.PASS;
    else if (WATER_RE.test(n)) c = C.WATER;
    else if (DANGER_RE.test(n)) c = C.DANGER;
    else if (HOT_RE.test(n)) c = C.HOT;
    else if (GATE_RE.test(n)) c = C.GATE;
    else if (DOOR_RE.test(n)) c = n === "iron_door" ? C.SOLID : C.DOOR;
    else if (TALL_RE.test(n)) c = C.TALL;
    else c = C.SOLID;
    classCache.set(typeId, c);
    return c;
}

/** @param {import("@minecraft/server").Block | undefined} block */
export function classOf(block) {
    if (!block) return C.BLOCKED;
    const c = classOfType(block.typeId);
    if (c !== C.GATE) return c;
    try {
        return block.permutation.getState("open_bit") ? C.PASS : C.TALL;
    } catch {
        return C.TALL;
    }
}

/** @param {string} typeId */
export const isLiquidType = (typeId) => /^minecraft:(flowing_)?(water|lava)$/.test(typeId);
/** @param {string} typeId */
export const isAirType = (typeId) => typeId === "minecraft:air";

// ----------------------------------------------------------------------------- groups the jobs look for
/** @param {string} typeId */
export const isLog = (typeId) => /(_log|_wood|_stem|_hyphae)$/.test(typeId) && !/mushroom_stem$/.test(typeId);
/** @param {string} typeId */
export const isLeaves = (typeId) => /(_leaves|^minecraft:leaves2?)$/.test(typeId);
/** @param {string} typeId */
export const isOre = (typeId) => /_ore$/.test(typeId) || typeId === "minecraft:ancient_debris";
/** @param {string} typeId */
export const isPlanksLike = (typeId) => /(_planks|glass|_door|_stairs|_slab|_fence|bricks)$/.test(typeId) || /glass/.test(typeId);
const DIRT_RE = /^minecraft:(dirt|grass_block|podzol|coarse_dirt|rooted_dirt|mycelium|moss_block|pale_moss_block|mud|muddy_mangrove_roots|farmland|grass_path|dirt_with_roots)$/;
/** @param {string} typeId */
export const isDirt = (typeId) => DIRT_RE.test(typeId);
/** @param {string} typeId */
export const isSand = (typeId) => typeId === "minecraft:sand" || typeId === "minecraft:red_sand";
/** @param {string} typeId */
export const isStoneGround = (typeId) => /^minecraft:(stone|granite|diorite|andesite|deepslate|tuff|calcite|netherrack|end_stone|blackstone|basalt)$/.test(typeId);

/** Blocks that hold items or data: the Quarry leaves them, and a "tree" touching one was built by someone. */
const BLOCK_ENTITY_RE = /(chest|barrel|hopper|furnace|smoker|shulker_box|dispenser|dropper|bed|_sign|banner|beacon|brewing_stand|enchanting_table|jukebox|lectern|spawner|vault|crafter|decorated_pot|bookshelf|command_block|structure_block|jigsaw|conduit|bell|campfire|skull|_head|noteblock|piston|flower_pot|cauldron|end_portal|bubie_station|lodestone|sculk_sensor|sculk_catalyst|sculk_shrieker|beehive|bee_nest|comparator|daylight_detector|item_frame|^minecraft:frame|^minecraft:glow_frame|loom_|shelf)/;
/** @param {string} typeId */
export const isBlockEntity = (typeId) => BLOCK_ENTITY_RE.test(typeId);
const UNBREAKABLE_RE = /^minecraft:(bedrock|barrier|allow|deny|border_block|.*command_block|structure_block|structure_void|jigsaw|end_portal_frame|end_portal|portal|end_gateway|light_block.*|reinforced_deepslate|moving_block|invisible_bedrock|unknown|info_update2?|reserved6|trial_spawner|vault|mob_spawner|budding_amethyst)$/;
/** @param {string} typeId */
export const isUnbreakable = (typeId) => UNBREAKABLE_RE.test(typeId);

export const CONTAINER_TYPES = ["minecraft:chest", "minecraft:trapped_chest", "minecraft:barrel", "minecraft:hopper",
    "minecraft:furnace", "minecraft:lit_furnace", "minecraft:blast_furnace", "minecraft:lit_blast_furnace",
    "minecraft:smoker", "minecraft:lit_smoker", "minecraft:dropper", "minecraft:dispenser",
    "minecraft:copper_chest", "minecraft:exposed_copper_chest", "minecraft:weathered_copper_chest",
    "minecraft:oxidized_copper_chest", "minecraft:waxed_copper_chest", "minecraft:waxed_exposed_copper_chest",
    "minecraft:waxed_weathered_copper_chest", "minecraft:waxed_oxidized_copper_chest"];
/** @param {string} typeId */
export const isFurnace = (typeId) => /(furnace|smoker)$/.test(typeId);
/** @param {string} typeId */
export const isLitWarmth = (typeId) => /^minecraft:(lit_furnace|lit_blast_furnace|lit_smoker|campfire|soul_campfire)$/.test(typeId);

/** Cobblestone and friends: what a Bubie plugs water and lava with. @param {string} typeId */
export const isFiller = (typeId) => /^minecraft:(cobblestone|cobbled_deepslate|dirt|netherrack|stone)$/.test(typeId);

// ----------------------------------------------------------------------------- breaking
/** @type {[RegExp, number][]} */
const HARDNESS = [
    [/^(air)$/, 0], [/(_leaves|^leaves2?)$/, 0.2], [/(_log|_wood|_stem|_hyphae|_planks)$/, 2.0],
    [/^(wheat|carrots|potatoes|beetroot|nether_wart|reeds|sweet_berry_bush|melon_stem|pumpkin_stem|.*_sapling|short_grass|tall_grass|fern|large_fern|.*torch|deadbush)$/, 0],
    [/^(deepslate_.*_ore)$/, 4.5], [/_ore$/, 3.0], [/^ancient_debris$/, 30], [/^(obsidian|crying_obsidian)$/, 50],
    [/^(stone|granite|diorite|andesite|tuff|blackstone|dripstone_block|smooth_stone|amethyst_block)$/, 1.5],
    [/^(deepslate)$/, 3.0], [/^(cobbled_deepslate)$/, 3.5], [/^(cobblestone|mossy_cobblestone)$/, 2.0],
    [/^(netherrack)$/, 0.4], [/^(end_stone)$/, 3.0], [/^(basalt|smooth_basalt)$/, 1.25], [/^(calcite)$/, 0.75],
    [/^(dirt|coarse_dirt|rooted_dirt|podzol|mycelium|mud|farmland|dirt_with_roots)$/, 0.5], [/^(grass_block|grass_path|gravel|clay)$/, 0.6],
    [/^(sand|red_sand|soul_sand|soul_soil)$/, 0.5], [/(sandstone)$/, 0.8], [/^(snow)$/, 0.2], [/^(snow_layer)$/, 0.1],
    [/^(ice|packed_ice|frosted_ice)$/, 0.5], [/^(blue_ice)$/, 2.8], [/glass/, 0.3], [/_wool$/, 0.8],
    [/terracotta$/, 1.25], [/concrete$/, 1.8], [/concrete_powder$/, 0.5], [/bricks?$/, 2.0],
    [/^(cactus)$/, 0.4], [/^(bamboo|pumpkin|melon_block|carved_pumpkin)$/, 1.0], [/mushroom_block$|^mushroom_stem$/, 0.2],
    [/^(moss_block|pale_moss_block)$/, 0.1], [/^(magma)$/, 0.5], [/^(glowstone|sea_lantern)$/, 0.3],
    [/^(cocoa)$/, 0.2], [/^(web)$/, 4.0], [/^(raw_.*_block|iron_block|gold_block|diamond_block|emerald_block|redstone_block|lapis_block|coal_block)$/, 5.0],
    [/copper/, 3.0], [/^(nether_quartz_ore|nether_gold_ore)$/, 3.0], [/^(pointed_dripstone)$/, 1.5],
];
/** @type {Map<string, number>} */
const hardCache = new Map();

/** @param {string} typeId */
export function hardness(typeId) {
    const cached = hardCache.get(typeId);
    if (cached !== undefined) return cached;
    const n = id(typeId);
    let h = 1.5;
    for (const [re, v] of HARDNESS) {
        if (re.test(n)) {
            h = v;
            break;
        }
    }
    hardCache.set(typeId, h);
    return h;
}

const AXE_RE = /(_log|_wood|_stem|_hyphae|_planks|^planks|bookshelf|crafting_table|pumpkin|melon_block|^bamboo|_fence|_door|chest|barrel|ladder|mushroom_block|cocoa)/;
const SHOVEL_RE = /^(dirt|grass_block|podzol|coarse_dirt|rooted_dirt|mycelium|mud|farmland|grass_path|dirt_with_roots|sand|red_sand|gravel|clay|snow|snow_layer|soul_sand|soul_soil|.*concrete_powder|suspicious_sand|suspicious_gravel)$/;
const HOE_RE = /(_leaves|^leaves2?|moss_block|sculk|hay_block|sponge|nether_wart_block|warped_wart_block|shroomlight|dried_kelp_block|target)$/;
const NO_TOOL_RE = /^(wheat|carrots|potatoes|beetroot|nether_wart|reeds|cactus|sweet_berry_bush|melon_stem|pumpkin_stem|.*_sapling|short_grass|tall_grass|fern|large_fern|.*torch|deadbush|web|glass.*|.*_glass|.*_glass_pane|.*wool|.*carpet|tnt|slime|honey_block|sea_lantern|glowstone|.*_bed|bed)$/;

/**
 * The tool that breaks a block fastest: "pickaxe", "axe", "shovel", "hoe" or "" (any, or by hand).
 * @param {string} typeId
 */
export function toolFor(typeId) {
    const n = id(typeId);
    if (NO_TOOL_RE.test(n)) return "";
    if (SHOVEL_RE.test(n)) return "shovel";
    if (AXE_RE.test(n)) return "axe";
    if (HOE_RE.test(n)) return "hoe";
    return "pickaxe";
}

/**
 * Whether a block drops nothing without its tool (stone, ores), and the tier that tool must be (0 wood .. 3 diamond).
 * @param {string} typeId
 */
export function harvestTier(typeId) {
    if (toolFor(typeId) !== "pickaxe") return -1;
    const n = id(typeId);
    if (/^(obsidian|crying_obsidian|ancient_debris|netherite_block|respawn_anchor)$/.test(n)) return 3;
    if (/(diamond|emerald|gold|redstone)(_ore|_block)$/.test(n) && n !== "nether_gold_ore") return 2;
    if (/(iron|copper|lapis)(_ore|_block)$|^raw_(iron|copper|gold)_block$/.test(n)) return 1;
    return 0;
}

/** @type {Record<string, number[]>} */
const TIERS = { wooden: [2, 0], golden: [12, 0], stone: [4, 1], copper: [5, 1], iron: [6, 2], diamond: [8, 3], netherite: [9, 4] };

/**
 * What kind of tool an item is. @param {string | undefined} typeId
 * @returns {{kind: string, speed: number, tier: number} | undefined}
 */
export function toolInfo(typeId) {
    if (!typeId) return undefined;
    const m = /^minecraft:(wooden|golden|stone|copper|iron|diamond|netherite)_(pickaxe|axe|shovel|hoe|sword)$/.exec(typeId);
    if (m) return { kind: m[2], speed: TIERS[m[1]][0], tier: TIERS[m[1]][1] };
    if (typeId === "minecraft:shears") return { kind: "shears", speed: 2, tier: 0 };
    if (typeId === "minecraft:mace" || typeId === "minecraft:trident") return { kind: "sword", speed: 1, tier: 2 };
    return undefined;
}

/** @type {Record<string, number>} */
const WEAPON_BASE = { sword: 4, axe: 3, pickaxe: 2, shovel: 1, hoe: 1 };
/** @type {Record<string, number>} */
const WEAPON_TIER = { wooden: 0, golden: 0, stone: 1, copper: 1, iron: 2, diamond: 3, netherite: 4 };

/** Bedrock attack damage of a weapon (a Guard adds this to its own 2). @param {string | undefined} typeId */
export function weaponDamage(typeId) {
    const m = /^minecraft:(wooden|golden|stone|copper|iron|diamond|netherite)_(sword|axe|pickaxe|shovel|hoe)$/.exec(typeId || "");
    if (!m) return typeId === "minecraft:trident" ? 8 : typeId === "minecraft:mace" ? 5 : 0;
    return (WEAPON_BASE[m[2]] ?? 0) + (WEAPON_TIER[m[1]] ?? 0);
}

/**
 * How a tool does against a block: whether its drops come out, and the fraction of the block broken per tick
 * (the same arithmetic as a player: speed / hardness / 30, or / 100 without the tool the block asks for).
 * @param {string} blockType @param {string | undefined} toolType @param {number} efficiency Efficiency level
 */
export function breakProgress(blockType, toolType, efficiency = 0) {
    if (isUnbreakable(blockType)) return { perTick: 0, harvest: false, right: false };
    const h = hardness(blockType);
    const want = toolFor(blockType);
    const info = toolInfo(toolType);
    const need = harvestTier(blockType);
    const right = !!info && want !== "" && info.kind === want;
    const harvest = need < 0 || (right && /** @type {{tier: number}} */ (info).tier >= need);
    if (h <= 0) return { perTick: 1, harvest, right };
    let speed = right && info ? info.speed : 1;
    if (right && efficiency > 0) speed += efficiency * efficiency + 1;
    return { perTick: speed / h / (harvest ? 30 : 100), harvest, right };
}

/**
 * Score of a tool for a block (higher is better, below zero is useless): the right kind first, then the fastest.
 * @param {string} blockType
 * @param {string} toolType
 */
export function toolScore(blockType, toolType, efficiency = 0, wornOut = false) {
    const info = toolInfo(toolType);
    if (!info || wornOut) return -1;
    const p = breakProgress(blockType, toolType, efficiency);
    if (!p.right) return -1;
    if (!p.harvest) return -1;
    return 1000 + info.speed + (efficiency > 0 ? efficiency * efficiency + 1 : 0);
}

/** @type {[RegExp, string][]} */
const SOUND_GROUPS = [
    [/(_log|_wood|_stem|_hyphae|_planks|bookshelf|chest|barrel|pumpkin|melon_block|bamboo|cocoa|ladder)/, "wood"],
    [/^(dirt|grass_block|podzol|coarse_dirt|rooted_dirt|mycelium|farmland|grass_path|moss_block|wheat|carrots|potatoes|beetroot|nether_wart|reeds|.*_leaves|leaves2?|.*_sapling|sweet_berry_bush|cactus|.*mushroom.*|mud)$/, "grass"],
    [/^(gravel|clay|soul_soil)$/, "gravel"], [/^(sand|red_sand|soul_sand|.*concrete_powder)$/, "sand"],
    [/^(snow|snow_layer)$/, "snow"], [/(wool|carpet)$/, "cloth"],
];

/**
 * The sound group of a block: "stone", "wood", "grass", "gravel", "sand", "snow" or "cloth".
 * @param {string} typeId
 */
export function soundGroup(typeId) {
    const n = id(typeId);
    for (const [re, g] of SOUND_GROUPS) if (re.test(n)) return g;
    return "stone";
}

/** A colour for the debris a broken block throws. @param {string} typeId */
export function debrisColor(typeId) {
    const g = soundGroup(typeId);
    if (isOre(typeId)) return { red: 0.55, green: 0.55, blue: 0.58 };
    if (isLeaves(typeId)) return { red: 0.3, green: 0.55, blue: 0.22 };
    if (g === "wood") return { red: 0.55, green: 0.4, blue: 0.24 };
    if (g === "grass") return { red: 0.42, green: 0.32, blue: 0.2 };
    if (g === "gravel") return { red: 0.52, green: 0.5, blue: 0.48 };
    if (g === "sand") return { red: 0.86, green: 0.8, blue: 0.6 };
    if (g === "snow") return { red: 0.95, green: 0.97, blue: 1.0 };
    return { red: 0.5, green: 0.5, blue: 0.5 };
}

/**
 * Experience an ore gives when it is mined (not smelted ones: iron, gold and copper give theirs in the furnace).
 * @param {string} typeId
 */
export function oreXp(typeId) {
    const n = id(typeId);
    if (/coal_ore$/.test(n)) return Math.floor(Math.random() * 3);
    if (/(diamond|emerald)_ore$/.test(n)) return 3 + Math.floor(Math.random() * 5);
    if (/(lapis|quartz)_ore$/.test(n)) return 2 + Math.floor(Math.random() * 4);
    if (/redstone_ore$/.test(n)) return 1 + Math.floor(Math.random() * 5);
    if (n === "nether_gold_ore") return Math.floor(Math.random() * 2);
    return 0;
}

/** What a raw ore or ore block smelts into (the Smelting Chip). */
/** @type {Record<string, string>} */
export const SMELTS = {
    "minecraft:raw_iron": "minecraft:iron_ingot", "minecraft:raw_gold": "minecraft:gold_ingot",
    "minecraft:raw_copper": "minecraft:copper_ingot", "minecraft:iron_ore": "minecraft:iron_ingot",
    "minecraft:deepslate_iron_ore": "minecraft:iron_ingot", "minecraft:gold_ore": "minecraft:gold_ingot",
    "minecraft:deepslate_gold_ore": "minecraft:gold_ingot", "minecraft:copper_ore": "minecraft:copper_ingot",
    "minecraft:deepslate_copper_ore": "minecraft:copper_ingot", "minecraft:nether_gold_ore": "minecraft:gold_ingot",
    "minecraft:ancient_debris": "minecraft:netherite_scrap",
};

/** oak_log -> oak_sapling, crimson_stem -> crimson_fungus, mangrove -> its propagule. @param {string} logType */
export function saplingFor(logType) {
    const m = /^minecraft:(?:stripped_)?(.+?)_(log|wood|stem|hyphae)$/.exec(logType);
    if (!m) return undefined;
    if (m[1] === "mangrove") return "minecraft:mangrove_propagule";
    return m[2] === "stem" || m[2] === "hyphae" ? `minecraft:${m[1]}_fungus` : `minecraft:${m[1]}_sapling`;
}
/** @param {string} typeId */
export const isSapling = (typeId) => /(_sapling|_fungus|mangrove_propagule)$/.test(typeId);
