// Shared enums and tables. Ordinals match the Java mod (entity/JobType, Status, Face...), so the two stay comparable.

/**
 * A frozen table of named numbers. The names are checked by the type checker; the values are plain numbers.
 * @template {Record<string, number>} T
 * @param {T} table
 * @returns {Readonly<{[K in keyof T]: number}>}
 */
export function enumOf(table) {
    return Object.freeze(table);
}

export const Mode = enumOf({ FOLLOW: 0, STAY: 1, WORK: 2 });
export const MODE_KEYS = ["follow", "stay", "work"];

export const Job = enumOf({
    LUMBERJACK: 0, DIGGER: 1, QUARRY: 2, FARMER: 3, MINER: 4, COLLECTOR: 5, BUILDER: 6, COURIER: 7, GUARD: 8,
    RANCHER: 9, DUMMY: 10, NONE: 11,
});
export const JOB_KEYS = ["lumberjack", "digger", "quarry", "farmer", "miner", "collector", "builder", "courier", "guard",
    "rancher", "dummy", "none"];
/** The menu's order: no job first. The Builder needs the Java-only Base Blueprint mod, so Bedrock leaves it out. */
export const JOB_MENU = [Job.NONE, Job.LUMBERJACK, Job.DIGGER, Job.QUARRY, Job.FARMER, Job.MINER, Job.COLLECTOR,
    Job.COURIER, Job.GUARD, Job.RANCHER, Job.DUMMY];
/** Jobs that need a Program Chip when the world turns on advancedJobsNeedChip. */
export const ADVANCED_JOBS = new Set([Job.MINER, Job.BUILDER, Job.COURIER, Job.GUARD]);
/** A plain vanilla item picture for each job, as in the Java menu. */
/** @type {Record<number, string>} */
export const JOB_ICONS = {
    [Job.NONE]: "textures/items/lead", [Job.LUMBERJACK]: "textures/items/iron_axe",
    [Job.DIGGER]: "textures/items/iron_shovel", [Job.QUARRY]: "textures/blocks/tnt_side",
    [Job.FARMER]: "textures/items/iron_hoe", [Job.MINER]: "textures/items/iron_pickaxe",
    [Job.COLLECTOR]: "textures/items/hopper", [Job.COURIER]: "textures/blocks/chest_front",
    [Job.GUARD]: "textures/items/iron_sword", [Job.RANCHER]: "textures/items/shears",
    [Job.DUMMY]: "textures/blocks/target_top",
};

export const MineMode = enumOf({ VEIN: 0, TUNNEL: 1 });
export const CourierMode = enumOf({ GATHER: 0, SORT: 1 });
export const DigFilter = enumOf({ SAND: 1, GRAVEL: 2, DIRT: 4, CLAY: 8, ALL: 15 });

const STATUS = [
    ["idle", false], ["following", false], ["staying", false], ["working", false], ["collecting", false],
    ["depositing", false], ["going_home", false], ["charging", false], ["resting", false], ["fleeing", false],
    ["done", false], ["nothing_to_do", false], ["no_area", true], ["area_too_big", true], ["no_chest", true],
    ["inventory_full", true], ["chest_full", true], ["no_tool", true], ["tool_low", true], ["no_energy", true],
    ["need_filler", true], ["no_seeds", true], ["fetching", false], ["no_blueprint", true], ["no_material", true],
    ["carrying", false], ["stuck", true], ["needs_program", true], ["guarding", false], ["on_guard", false],
    ["tool_no_energy", true], ["training", false],
];
export const STATUS_KEYS = STATUS.map((s) => s[0]);
export const STATUS_PROBLEM = STATUS.map((s) => s[1]);
export const Status = enumOf({
    IDLE: 0, FOLLOWING: 1, STAYING: 2, WORKING: 3, COLLECTING: 4, DEPOSITING: 5, GOING_HOME: 6, CHARGING: 7,
    RESTING: 8, FLEEING: 9, DONE: 10, NOTHING_TO_DO: 11, NO_AREA: 12, AREA_TOO_BIG: 13, NO_CHEST: 14,
    INVENTORY_FULL: 15, CHEST_FULL: 16, NO_TOOL: 17, TOOL_LOW: 18, NO_ENERGY: 19, NEED_FILLER: 20, NO_SEEDS: 21,
    FETCHING: 22, NO_BLUEPRINT: 23, NO_MATERIAL: 24, CARRYING: 25, STUCK: 26, NEEDS_PROGRAM: 27, GUARDING: 28,
    ON_GUARD: 29, TOOL_NO_ENERGY: 30, TRAINING: 31,
});

export const Face = enumOf({
    IDLE: 0, HAPPY: 1, WORK: 2, ERROR: 3, SLEEP: 4, HURT: 5, MUSIC: 6, LOST: 7, ADORE: 8, WORRIED: 9, ALERT: 10, COZY: 11,
});

export const EYES = ["dots", "happy", "sleepy", "angry", "sad", "closed", "heart", "wide", "stare", "uhoh", "serious",
    "uuu", "eee", "xx", "qp", "404", "meh", "tt"];
export const MOUTHS = ["neutral", "smile", "grin", "frown", "angry", "open", "smirk", "cat", "dot", "wavy"];
/** @param {string} name */
const E = (name) => (name === "question" ? 18 : EYES.indexOf(name));
/** @param {string} name */
const M = (name) => (name === "none" ? 10 : MOUTHS.indexOf(name));
/** The eyes and mouth each expression shows (client/LookTextures.faceParts); IDLE is the owner's own choice. */
/** @type {Record<number, number[]>} */
export const FACE_PARTS = {
    [Face.HAPPY]: [E("happy"), M("smile")], [Face.WORK]: [E("angry"), M("neutral")],
    [Face.ERROR]: [E("404"), M("wavy")], [Face.SLEEP]: [E("closed"), M("dot")], [Face.HURT]: [E("xx"), M("open")],
    [Face.MUSIC]: [E("happy"), M("none")], [Face.LOST]: [E("question"), M("none")],
    [Face.ADORE]: [E("heart"), M("cat")], [Face.WORRIED]: [E("uhoh"), M("wavy")],
    [Face.ALERT]: [E("wide"), M("open")], [Face.COZY]: [E("happy"), M("cat")],
};

export const SHELLS = ["ivory", "pink", "lavender", "baby_blue", "mint", "peach", "lemon", "charcoal"];
export const CLOTHS = ["black", "charcoal", "midnight", "white", "purple", "red", "olive", "mustard", "pink",
    "lavender", "sky", "mint"];
export const GLOWS = ["amber", "mint", "pink", "cyan", "ice", "white", "red", "purple"];
export const OUTFITS = ["none", "santa", "elf", "maid", "wizard", "astro", "cat"];
/** The base colour of each screen light, for the locator bar and particles. */
export const GLOW_RGB = [[0.957, 0.749, 0.412], [0.62, 0.851, 0.812], [0.969, 0.659, 0.769], [0.435, 0.89, 0.941],
    [0.749, 0.851, 1.0], [0.957, 0.945, 0.918], [1.0, 0.365, 0.365], [0.773, 0.608, 1.0]];

/** Screen picture: 0 the face, 1 the DJ's equalizer, 2 the charging battery, 3 the screensaver, 4 static. */
export const Screen = enumOf({ FACE: 0, MUSIC: 1, CHARGING: 2, SAVER: 3, GLITCH: 4 });

/** The hat of each trade (index into the hat geometries: straw, cowboy, miner, hard, beanie, cap, helm, bandana). */
/** @type {Record<number, number>} */
export const JOB_HAT = {
    [Job.FARMER]: 1, [Job.RANCHER]: 2, [Job.MINER]: 3, [Job.QUARRY]: 4, [Job.BUILDER]: 4, [Job.LUMBERJACK]: 5,
    [Job.COURIER]: 6, [Job.GUARD]: 7, [Job.DIGGER]: 8, [Job.COLLECTOR]: 8,
};
/** The tool swing of each job (the swing_* animations, in order: lumber, pick, dig, farm, shear, any). */
/** @type {Record<number, number>} */
export const JOB_SWING = {
    [Job.LUMBERJACK]: 1, [Job.MINER]: 2, [Job.QUARRY]: 2, [Job.DIGGER]: 3, [Job.FARMER]: 4, [Job.RANCHER]: 5,
};

/** Short body animations; ticks is how long each plays. */
export const Gesture = Object.freeze({
    BOOT: { id: "boot", ticks: 34 }, CELEBRATE: { id: "celebrate", ticks: 26 }, SHRUG: { id: "shrug", ticks: 22 },
    STRETCH: { id: "stretch", ticks: 34 }, LOOK_AROUND: { id: "look_around", ticks: 42 },
    WAVE_BACK: { id: "wave_back", ticks: 26 }, SNACK: { id: "snack", ticks: 22 }, PETTED: { id: "petted", ticks: 28 },
    STARTLE: { id: "startle", ticks: 18 }, CHAT_NOD: { id: "chat_nod", ticks: 22 },
});

/** "Firmware": voice pitch, how soon the screensaver starts (ticks), health a pet gives back. */
export const PERSONALITIES = [
    { id: "curious", pitch: 1.0, saverTicks: 180, petHeal: 2 },
    { id: "cozy", pitch: 0.9, saverTicks: 120, petHeal: 2 },
    { id: "energetic", pitch: 1.12, saverTicks: 240, petHeal: 2 },
    { id: "shy", pitch: 1.05, saverTicks: 160, petHeal: 3 },
];

export const CHIPS = ["speed", "range", "magnet", "smelting", "efficiency", "program"];
/** @param {number} n */
const glyph = (n) => String.fromCharCode(0xeb00 + n);
/**
 * Small pictures to put in text: characters of the resource pack's own font page (font/glyph_EB.png, drawn by
 * tools/build_ui.py in this same order).
 */
export const GLYPH = {
    bolt: glyph(0), heart: glyph(1), chest: glyph(2), warn: glyph(3), follow: glyph(4), stay: glyph(5), work: glyph(6),
    off: glyph(7), note: glyph(8), bubie: glyph(9), home: glyph(10), check: glyph(11), seg_good: glyph(12),
    seg_mid: glyph(13), seg_low: glyph(14), seg_none: glyph(15), on: glyph(16), not: glyph(17), next: glyph(18),
    prev: glyph(19), live: glyph(20),
};

export const CHIP_SLOTS = 4;
/**
 * A Bubie has 20 health of its own, and the entity holds this much more underneath that is never shown. It powers
 * down when its own 20 are gone, with the reserve still there, so a hit never has to stop exactly on the last point.
 */
export const HEALTH = 20, HEALTH_RESERVE = 20;
/** Cargo slots each drive opens. The container has one more, its last, for the tool (Bubie.toolSlot). */
/** @type {Record<string, number>} */
export const DRIVE_SLOTS = { "": 0, hdd: 18, ssd: 36 };
/** @type {Record<string, string>} */
export const DRIVE_ITEMS = { hdd: "bubie:hard_drive", ssd: "bubie:solid_state_drive" };
/** Most redstone (in dust) the fuel tank of a Bubie or a Station holds: a stack of blocks. */
export const FUEL_TANK_MAX = 576;

export const ITEM = Object.freeze({
    BUBIE: "bubie:bubie", CLIPBOARD: "bubie:bubie_clipboard", TRACKER: "bubie:wireless_station",
    STATION: "bubie:bubie_station", HDD: "bubie:hard_drive", SSD: "bubie:solid_state_drive",
});
export const ENTITY = Object.freeze({ BUBIE: "bubie:bubie", CORE: "bubie:station_core" });

/**
 * The sound a music disc plays ("minecraft:music_disc_cat" -> "record.cat"), or undefined for anything else.
 * @param {string} typeId
 */
export function discSound(typeId) {
    const prefix = "minecraft:music_disc_";
    return typeId && typeId.startsWith(prefix) ? "record." + typeId.slice(prefix.length) : undefined;
}

/** How long each disc plays, in seconds (the game does not say); anything else gets three minutes. */
/** @type {Record<string, number>} */
const DISC_SECONDS = {
    13: 178, cat: 185, blocks: 345, chirp: 185, far: 174, mall: 197, mellohi: 96, stal: 150, strad: 188, ward: 251,
    11: 71, wait: 238, otherside: 195, 5: 178, pigstep: 148, relic: 218, creator: 176, creator_music_box: 73,
    precipice: 299, tears: 175, lava_chicken: 134,
};

/** The length of a disc in ticks. @param {string} typeId */
export function discTicks(typeId) {
    const name = String(typeId ?? "").replace("minecraft:music_disc_", "");
    return (DISC_SECONDS[name] ?? 180) * 20;
}
