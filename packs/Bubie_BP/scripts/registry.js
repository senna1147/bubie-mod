// Where every Bubie of a player was last seen and what it was doing (the Java BubieRegistry), kept in the world so
// the tracker still knows about a Bubie in a chunk that is not loaded. Also what the per-player limit counts.
import { world } from "@minecraft/server";
import { Mode } from "./const.js";
import { now } from "./util.js";

/**
 * One sighting. `m` is the job when it works, or -1 - mode when it follows or stays (as in the Java mod).
 * @typedef {{n: string, dim: string, p: number[], hd: string, h: number[] | null, m: number, s: number, e: number,
 *     off: boolean, id: string, g: number}} Sighting
 */

const PREFIX = "bubie:reg:";
/** @type {Map<string, Map<string, Sighting>>} */
const byOwner = new Map();
/** @type {Set<string>} */
const dirty = new Set();
let flushAt = 0;

/** @param {string} owner @returns {Map<string, Sighting>} */
function of(owner) {
    let m = byOwner.get(owner);
    if (m) return m;
    m = new Map();
    try {
        const raw = world.getDynamicProperty(PREFIX + owner);
        if (typeof raw === "string") for (const [uid, s] of Object.entries(JSON.parse(raw))) m.set(uid, /** @type {Sighting} */ (s));
    } catch {
        // unreadable: start over, the Bubies report themselves again
    }
    byOwner.set(owner, m);
    return m;
}

/** A Bubie tells the registry where it is and what it is doing. @param {import("./bubie.js").Bubie} b */
export function report(b) {
    if (!b.owner || !b.e.isValid) return;
    const l = b.e.location;
    const home = b.d.home;
    /** @type {Sighting} */
    const s = {
        n: b.e.nameTag ?? "", dim: b.e.dimension.id, p: [Math.floor(l.x), Math.floor(l.y), Math.floor(l.z)],
        hd: home ? b.d.homeDim || b.e.dimension.id : "", h: home ? [home[0], home[1], home[2]] : null,
        m: b.d.mode === Mode.WORK ? b.d.job : -1 - b.d.mode, s: b.status, e: Math.round(b.energyFraction * 100),
        off: !!b.d.off, id: b.id, g: b.d.look.glow,
    };
    const m = of(b.owner);
    const old = m.get(b.uid);
    if (old && JSON.stringify(old) === JSON.stringify(s)) return;
    m.set(b.uid, s);
    dirty.add(b.owner);
}

/** @param {string} owner @param {string} uid */
export function forget(owner, uid) {
    if (!owner) return;
    if (of(owner).delete(uid)) {
        dirty.add(owner);
        flushRegistry(true);
    }
}

/** How many Bubies a player has switched on. @param {string} owner */
export function countOn(owner) {
    let n = 0;
    for (const s of of(owner).values()) if (!s.off) n++;
    return n;
}

/** @returns {[string, Sighting][]} @param {string} owner */
export function sightingsOf(owner) {
    return [...of(owner).entries()];
}

/**
 * Everyone's Bubies living at a Station (for the Station's own menu).
 * @returns {[string, Sighting][]}
 * @param {string} dimId
 * @param {import("@minecraft/server").Vector3} pos
 */
export function allLivingAt(dimId, pos) {
    /** @type {[string, Sighting][]} */
    const out = [];
    for (const m of byOwner.values()) {
        for (const [uid, s] of m) if (s.h && s.hd === dimId && s.h[0] === pos.x && s.h[1] === pos.y && s.h[2] === pos.z) out.push([uid, s]);
    }
    return out;
}

/** Writes what changed to the world, a few times a minute at most. */
export function flushRegistry(force = false) {
    const t = now();
    if (dirty.size === 0 || (!force && t < flushAt)) return;
    flushAt = t + 100;
    for (const owner of dirty) {
        const m = byOwner.get(owner);
        if (!m) continue;
        try {
            world.setDynamicProperty(PREFIX + owner, m.size ? JSON.stringify(Object.fromEntries(m)) : undefined);
        } catch {
            // too big to store (hundreds of Bubies): the tracker keeps working from memory for this session
        }
    }
    dirty.clear();
}
