// Small helpers: vectors, block keys, safe wrappers around calls that throw on unloaded chunks.
import { system, world } from "@minecraft/server";

/** @typedef {import("@minecraft/server").Vector3} Vector3 */

export const now = () => system.currentTick;

/** @param {number} v @param {number} lo @param {number} hi */
export function clamp(v, lo, hi) {
    return v < lo ? lo : v > hi ? hi : v;
}

/** @returns {Vector3} @param {number} x @param {number} y @param {number} z */
export function vec(x, y, z) {
    return { x, y, z };
}

/** The block a position is in. @param {Vector3} p @returns {Vector3} */
export function blockOf(p) {
    return { x: Math.floor(p.x), y: Math.floor(p.y), z: Math.floor(p.z) };
}

/** The middle of a block. @param {Vector3} b @returns {Vector3} */
export function centerOf(b) {
    return { x: b.x + 0.5, y: b.y + 0.5, z: b.z + 0.5 };
}

/** @param {Vector3} a @param {Vector3} b */
export function distSq(a, b) {
    const dx = a.x - b.x, dy = a.y - b.y, dz = a.z - b.z;
    return dx * dx + dy * dy + dz * dz;
}

/** @param {Vector3 | null | undefined} a @param {Vector3 | null | undefined} b */
export function sameBlock(a, b) {
    return !!a && !!b && a.x === b.x && a.y === b.y && a.z === b.z;
}

/** A string key for a block position. @param {import("@minecraft/server").Vector3} p */
export function key(p) {
    return p.x + "," + p.y + "," + p.z;
}

/** @param {number[] | null | undefined} a @returns {Vector3 | null} */
export function fromArr(a) {
    return a && a.length >= 3 ? { x: a[0], y: a[1], z: a[2] } : null;
}

/** @param {number} n */
export function rnd(n) {
    return Math.floor(Math.random() * n);
}

/** @param {number} n */
export function chance(n) {
    return Math.random() * n < 1;
}

/**
 * Yaw (degrees) that faces from one point to another, in Minecraft's convention (0 = south, +90 = west).
 * @param {{x: number, z: number}} from
 * @param {{x: number, z: number}} to
 */
export function yawTo(from, to) {
    return (Math.atan2(-(to.x - from.x), to.z - from.z) * 180) / Math.PI;
}

/** @param {number} d */
export function wrapDeg(d) {
    d = d % 360;
    if (d >= 180) d -= 360;
    if (d < -180) d += 360;
    return d;
}

/**
 * Runs fn and returns its value, or undefined when it throws (unloaded chunk, entity gone...).
 * @template T
 * @overload
 * @param {() => T} fn
 * @returns {T | undefined}
 */
/**
 * Runs fn and returns its value, or fallback when it throws.
 * @template T
 * @overload
 * @param {() => T} fn
 * @param {T} fallback
 * @returns {T}
 */
/** @param {() => any} fn @param {any} [fallback] */
export function safe(fn, fallback) {
    try {
        return fn();
    } catch (err) {
        if (typeof __bubieTestHook === "function") __bubieTestHook(err); // lets the tests see what was swallowed
        return fallback;
    }
}

/**
 * The block at a position, or undefined when its chunk is not loaded or it is outside the world.
 * @param {import("@minecraft/server").Dimension} dim @param {Vector3} p
 * @returns {import("@minecraft/server").Block | undefined}
 */
export function blockAt(dim, p) {
    try {
        return dim.getBlock(p);
    } catch {
        return undefined;
    }
}

/**
 * @param {import("@minecraft/server").Dimension} dim
 * @param {string} id
 * @param {import("@minecraft/server").Vector3} p
 */
export function particle(dim, id, p) {
    try {
        dim.spawnParticle(id, p);
    } catch {
        // the chunk went away: nothing to draw
    }
}

/**
 * @param {import("@minecraft/server").Dimension} dim
 * @param {string} id
 * @param {import("@minecraft/server").Vector3} p
 */
export function sound(dim, id, p, volume = 1, pitch = 1) {
    try {
        dim.playSound(id, p, { volume, pitch });
    } catch {
        // the chunk went away: nothing to hear
    }
}

/** @param {string} id @returns {import("@minecraft/server").Player | undefined} */
export function playerById(id) {
    if (!id) return undefined;
    const e = safe(() => world.getEntity(id));
    return e && e.typeId === "minecraft:player" ? /** @type {import("@minecraft/server").Player} */ (e) : undefined;
}

/**
 * A translated line: tr("bubie.status.no_tool") or tr("bubie.message.recharged", name, 80).
 * @param {string} k @param {(string | number)[]} args
 * @returns {import("@minecraft/server").RawMessage}
 */
export function tr(k, ...args) {
    return args.length ? { translate: k, with: args.map((a) => String(a)) } : { translate: k };
}

/**
 * A translated line whose arguments are themselves translated lines or text.
 * @param {string} k @param {(import("@minecraft/server").RawMessage | string | number)[]} parts
 * @returns {import("@minecraft/server").RawMessage}
 */
export function trRaw(k, parts) {
    return { translate: k, with: { rawtext: parts.map((p) => (typeof p === "object" ? p : { text: String(p) })) } };
}

/**
 * Several pieces in a row: text("§6", tr("key"), " 80%").
 * @param {(import("@minecraft/server").RawMessage | string | number)[]} parts
 * @returns {import("@minecraft/server").RawMessage}
 */
export function text(...parts) {
    return { rawtext: parts.map((p) => (typeof p === "object" ? p : { text: String(p) })) };
}

/** @param {import("@minecraft/server").Player} player @param {import("@minecraft/server").RawMessage | string} msg */
export function actionbar(player, msg) {
    try {
        player.onScreenDisplay.setActionBar(msg);
    } catch {
        // the player left
    }
}

/** @param {import("@minecraft/server").Player} player @param {import("@minecraft/server").RawMessage | string} msg */
export function tell(player, msg) {
    try {
        player.sendMessage(msg);
    } catch {
        // the player left
    }
}

export const DIRS4 = [{ x: 1, z: 0 }, { x: -1, z: 0 }, { x: 0, z: 1 }, { x: 0, z: -1 }];
export const DIRS6 = [vec(1, 0, 0), vec(-1, 0, 0), vec(0, 1, 0), vec(0, -1, 0), vec(0, 0, 1), vec(0, 0, -1)];
