// World settings (the Java mod's serverconfig/bubie-server.toml), kept in a world dynamic property and edited with
// the /bubie:config command.
import { world } from "@minecraft/server";

/**
 * @typedef {{maxPerPlayer: number, requireEnergy: boolean, maxEnergy: number, redstoneEnergy: number,
 *     breakSpeed: number, areaSize: number, homeRadius: number, teleportWhenStuck: boolean,
 *     advancedJobsNeedChip: boolean, balloons: boolean, lookCamera: boolean, tickBudgetMs: number}} Config
 */

/** @type {Readonly<Config>} */
export const DEFAULTS = Object.freeze({
    /** How many Bubies each player can have switched on at once. */
    maxPerPlayer: 12,
    /** Bubies spend energy while working and stop when it runs out. Off: they work forever. */
    requireEnergy: true,
    /** Battery size, in ticks of work (20 ticks = 1 second). */
    maxEnergy: 48000,
    /** Energy from one redstone dust (a block gives 9 times this). 6000 = 5 minutes of work. */
    redstoneEnergy: 6000,
    /** Mining speed compared with a player using the same tool. */
    breakSpeed: 0.75,
    /** Largest work area side without Range Chips; each chip adds this much again. */
    areaSize: 32,
    /** Without a marked area, a new Bubie works this many blocks around its chest or Station. */
    homeRadius: 8,
    /** A Bubie that cannot walk back to its chest or Station teleports there. */
    teleportWhenStuck: true,
    /** The Miner, Courier and Guard jobs need a Program Chip. */
    advancedJobsNeedChip: false,
    /** A line of text over a Bubie that has a problem, for its owner. */
    balloons: true,
    /** "Edit my Bubie" moves the camera to show the Bubie beside the menu while it is being dressed. */
    lookCamera: true,
    /**
     * Milliseconds of script time per tick the Bubies may use together (pathfinding and area scans wait their turn).
     */
    tickBudgetMs: 4,
});

const KEY = "bubie:config";
/** @type {Config} */
export const cfg = { ...DEFAULTS };

/** @type {Record<string, number[]>} */
const LIMITS = {
    maxPerPlayer: [1, 64], maxEnergy: [1000, 10000000], redstoneEnergy: [1, 1000000], breakSpeed: [0.05, 10],
    areaSize: [4, 256], homeRadius: [2, 64], tickBudgetMs: [1, 20],
};

export function loadConfig() {
    /** @type {Record<string, unknown>} */
    let saved = {};
    try {
        const raw = world.getDynamicProperty(KEY);
        if (typeof raw === "string") saved = JSON.parse(raw);
    } catch {
        saved = {};
    }
    /** @type {Record<string, unknown>} */
    const target = cfg, defaults = /** @type {Record<string, unknown>} */ (DEFAULTS);
    for (const k of Object.keys(DEFAULTS)) {
        const v = saved[k];
        if (typeof v !== typeof defaults[k]) continue;
        target[k] = typeof v === "number" && LIMITS[k] ? Math.min(LIMITS[k][1], Math.max(LIMITS[k][0], v)) : v;
    }
}

export function saveConfig() {
    /** @type {Record<string, unknown>} */
    const diff = {}, now = /** @type {Record<string, unknown>} */ (cfg), defaults = /** @type {Record<string, unknown>} */ (DEFAULTS);
    for (const k of Object.keys(DEFAULTS)) if (now[k] !== defaults[k]) diff[k] = now[k];
    world.setDynamicProperty(KEY, JSON.stringify(diff));
}

/** @param {string} k */
export function configLimits(k) {
    return LIMITS[k];
}
