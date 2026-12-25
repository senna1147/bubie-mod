// Targets the Bubies have picked, so two of them don't walk to the same block (or the same tree). A claim lasts a
// few seconds and is renewed while its Bubie works on it, so one that unloads frees its target on its own.
import { key, now } from "./util.js";

const TTL = 200;
const TREE_HEIGHT = 24;
/** @type {Map<string, Map<string, {owner: string, until: number, x: number, y: number, z: number}>>} */
const byDim = new Map();

/** @param {string} dimId */
function of(dimId) {
    let m = byDim.get(dimId);
    if (!m) byDim.set(dimId, (m = new Map()));
    return m;
}

/** @param {string} dimId @param {import("@minecraft/server").Vector3} pos @param {string} owner */
export function claim(dimId, pos, owner) {
    of(dimId).set(key(pos), { owner, until: now() + TTL, x: pos.x, y: pos.y, z: pos.z });
}

/** @param {string} dimId @param {string} owner */
export function release(dimId, owner) {
    const m = of(dimId);
    for (const [k, c] of m) if (c.owner === owner) m.delete(k);
}

/**
 * Whether another Bubie claimed this spot; with a radius, a claim anywhere within it sideways, over a tree's height.
 * @param {string} dimId
 * @param {import("@minecraft/server").Vector3} pos
 * @param {string} owner
 */
export function takenByOther(dimId, pos, owner, radius = 0) {
    const m = of(dimId);
    if (m.size === 0) return false;
    const t = now();
    if (radius <= 0) {
        const c = m.get(key(pos));
        return !!c && c.owner !== owner && c.until > t;
    }
    for (const c of m.values()) {
        if (c.owner === owner || c.until <= t) continue;
        if (Math.abs(c.x - pos.x) <= radius && Math.abs(c.z - pos.z) <= radius && Math.abs(c.y - pos.y) <= TREE_HEIGHT) return true;
    }
    return false;
}

/** Drops the claims that ran out (called now and then). */
export function sweepClaims() {
    const t = now();
    for (const m of byDim.values()) for (const [k, c] of m) if (c.until <= t) m.delete(k);
}
