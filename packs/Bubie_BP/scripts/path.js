// A* over block positions for a walker one block tall (a Bubie is 0.6 x 0.9: it fits a 1x1 hole).
// Pure: the world is whatever `cls(x, y, z)` says, so the same code runs in tests on a grid of characters.
// A search is resumable (step(n)), so the scheduler can spread it over ticks and share a budget between Bubies.
import { C } from "./blocks.js";

const SQRT2 = Math.SQRT2;
/** How far from the start a search may wander, sideways and up or down. */
const RANGE_XZ = 63, RANGE_Y = 31;

/** Neighbours in the order: 4 straight, 4 diagonal. */
const NEIGHBOURS = [[1, 0], [-1, 0], [0, 1], [0, -1], [1, 1], [1, -1], [-1, 1], [-1, -1]];

class Heap {
    constructor() {
        /** @type {number[]} */ this.keys = [];
        /** @type {number[]} */ this.prio = [];
    }

    get size() {
        return this.keys.length;
    }

    /** @param {number} key @param {number} p */
    push(key, p) {
        const keys = this.keys, prio = this.prio;
        let i = keys.length;
        keys.push(key);
        prio.push(p);
        while (i > 0) {
            const parent = (i - 1) >> 1;
            if (prio[parent] <= p) break;
            keys[i] = keys[parent];
            prio[i] = prio[parent];
            i = parent;
        }
        keys[i] = key;
        prio[i] = p;
    }

    pop() {
        const keys = this.keys, prio = this.prio;
        const top = keys[0];
        const lastKey = /** @type {number} */ (keys.pop()), lastPrio = /** @type {number} */ (prio.pop());
        const n = keys.length;
        if (n > 0) {
            let i = 0;
            for (;;) {
                let child = 2 * i + 1;
                if (child >= n) break;
                if (child + 1 < n && prio[child + 1] < prio[child]) child++;
                if (prio[child] >= lastPrio) break;
                keys[i] = keys[child];
                prio[i] = prio[child];
                i = child;
            }
            keys[i] = lastKey;
            prio[i] = lastPrio;
        }
        return top;
    }
}

/**
 * @typedef {{x: number, y: number, z: number}} Pos
 * @typedef {object} PathOptions
 * @property {number} [accuracy] how close to the goal counts as there, in blocks (default 1)
 * @property {number} [maxNodes] positions to expand before settling for the closest one found (default 700)
 * @property {number} [maxFall] how far it may drop (default 3)
 * @property {boolean} [doors] whether doors can be walked through (default true)
 * @property {boolean} [avoidWater] water costs a lot (default true); false for a goal that is in the water
 */

export class PathSearch {
    /**
     * @param {(x: number, y: number, z: number) => number} cls the walking class (blocks.C) of a block
     * @param {Pos} start the block the walker's feet are in
     * @param {Pos} goal the block to get to (or next to: see accuracy)
     * @param {PathOptions} [opts]
     */
    constructor(cls, start, goal, opts = {}) {
        this.rawCls = cls;
        this.start = start;
        this.goal = goal;
        this.accuracy = opts.accuracy ?? 1;
        this.maxNodes = opts.maxNodes ?? 700;
        this.maxFall = opts.maxFall ?? 3;
        this.doors = opts.doors ?? true;
        this.waterCost = opts.avoidWater === false ? 1 : 4;
        this.ox = start.x - 64;
        this.oy = start.y - 32;
        this.oz = start.z - 64;
        /** @type {Map<number, number>} */ this.clsCache = new Map();
        /** @type {Map<number, number>} */ this.g = new Map();
        /** @type {Map<number, number>} */ this.from = new Map();
        /** @type {Set<number>} */ this.closed = new Set();
        this.open = new Heap();
        this.expanded = 0;
        this.done = false;
        this.reached = false;
        /** @type {Pos[]} */ this.path = [];
        this.bestKey = -1;
        this.bestH = Infinity;
        // feet that are sunk in a floor (a slab, farmland, a path) or in the air start from the block that works
        const s = this.settle(start);
        this.startKey = this.key(s.x, s.y, s.z);
        this.g.set(this.startKey, 0);
        this.open.push(this.startKey, this.h(s.x, s.y, s.z));
    }

    /** @param {number} x @param {number} y @param {number} z */
    key(x, y, z) {
        return (x - this.ox) | ((y - this.oy) << 8) | ((z - this.oz) << 14);
    }

    /** @param {number} k @returns {Pos} */
    unkey(k) {
        return { x: (k & 255) + this.ox, y: ((k >> 8) & 63) + this.oy, z: (k >> 14) + this.oz };
    }

    /** @param {number} x @param {number} y @param {number} z */
    inRange(x, y, z) {
        const dx = x - this.start.x, dy = y - this.start.y, dz = z - this.start.z;
        return dx >= -RANGE_XZ && dx <= RANGE_XZ && dz >= -RANGE_XZ && dz <= RANGE_XZ && dy >= -RANGE_Y && dy <= RANGE_Y;
    }

    /** @param {number} x @param {number} y @param {number} z */
    cls(x, y, z) {
        if (!this.inRange(x, y, z)) return C.BLOCKED;
        const k = this.key(x, y, z);
        let c = this.clsCache.get(k);
        if (c === undefined) {
            c = this.rawCls(x, y, z);
            this.clsCache.set(k, c);
        }
        return c;
    }

    /** Can the body be in this block? @param {number} c a walking class */
    open_(c) {
        return c === C.PASS || c === C.WATER || (c === C.DOOR && this.doors);
    }

    /**
     * Can it stand with its feet in this block? Returns the extra cost, or -1 for no.
     * @param {number} x
     * @param {number} y
     * @param {number} z
     */
    standCost(x, y, z) {
        const body = this.cls(x, y, z);
        if (!this.open_(body)) return -1;
        const floor = this.cls(x, y - 1, z);
        if (body === C.WATER) {
            // swimming: fine at the surface or on the bottom, expensive either way
            return floor === C.SOLID || floor === C.WATER || floor === C.HOT ? this.waterCost : -1;
        }
        if (floor !== C.SOLID) return -1;
        // right next to lava or fire is a place to avoid, not to refuse
        let cost = body === C.DOOR ? 1 : 0;
        if (this.cls(x + 1, y, z) === C.DANGER || this.cls(x - 1, y, z) === C.DANGER
            || this.cls(x, y, z + 1) === C.DANGER || this.cls(x, y, z - 1) === C.DANGER) cost += 6;
        return cost;
    }

    /** @param {Pos} p @returns {Pos} */
    settle(p) {
        if (this.standCost(p.x, p.y, p.z) >= 0) return p;
        if (this.standCost(p.x, p.y + 1, p.z) >= 0) return { x: p.x, y: p.y + 1, z: p.z };
        for (let d = 1; d <= 3; d++) {
            if (this.standCost(p.x, p.y - d, p.z) >= 0) return { x: p.x, y: p.y - d, z: p.z };
        }
        return p;
    }

    /** @param {number} x @param {number} y @param {number} z */
    h(x, y, z) {
        const dx = Math.abs(x - this.goal.x), dz = Math.abs(z - this.goal.z), dy = Math.abs(y - this.goal.y);
        return Math.max(dx, dz) + (SQRT2 - 1) * Math.min(dx, dz) + dy * 1.2;
    }

    /** @param {number} x @param {number} y @param {number} z */
    atGoal(x, y, z) {
        const dx = x - this.goal.x, dy = y - this.goal.y, dz = z - this.goal.z;
        const a = this.accuracy;
        if (a <= 0) return dx === 0 && dy === 0 && dz === 0;
        return dx * dx + dz * dz <= a * a + 0.01 && dy >= -a - 1 && dy <= a;
    }

    /** Runs up to `budget` expansions; returns how many it used. Check `done` afterwards. @param {number} budget */
    step(budget) {
        let used = 0;
        const open = this.open;
        while (!this.done && used < budget) {
            if (open.size === 0 || this.expanded >= this.maxNodes) {
                this.finish(this.bestKey);
                break;
            }
            const k = open.pop();
            if (this.closed.has(k)) continue;
            this.closed.add(k);
            this.expanded++;
            used++;
            const p = this.unkey(k);
            const hh = this.h(p.x, p.y, p.z);
            if (hh < this.bestH) {
                this.bestH = hh;
                this.bestKey = k;
            }
            if (this.atGoal(p.x, p.y, p.z)) {
                this.reached = true;
                this.finish(k);
                break;
            }
            this.expand(k, p);
        }
        return used;
    }

    /** @param {number} k @param {Pos} p */
    expand(k, p) {
        const g0 = /** @type {number} */ (this.g.get(k));
        const headroom = this.open_(this.cls(p.x, p.y + 1, p.z));
        for (let i = 0; i < 8; i++) {
            const dx = NEIGHBOURS[i][0], dz = NEIGHBOURS[i][1];
            const nx = p.x + dx, nz = p.z + dz;
            const diagonal = i >= 4;
            if (diagonal) {
                // no cutting corners: both straight neighbours must be open at this height
                if (!this.open_(this.cls(p.x + dx, p.y, p.z)) || !this.open_(this.cls(p.x, p.y, p.z + dz))) continue;
            }
            const base = diagonal ? SQRT2 : 1;
            // same height
            let extra = this.standCost(nx, p.y, nz);
            if (extra >= 0) {
                this.relax(k, g0 + base + extra, nx, p.y, nz);
                continue;
            }
            const body = this.cls(nx, p.y, nz);
            if (diagonal) continue; // steps and drops only straight on
            if (!this.open_(body)) {
                // a block in the way: step up onto it (not onto a fence)
                if (body === C.TALL || body === C.BLOCKED || body === C.DANGER || !headroom) continue;
                extra = this.standCost(nx, p.y + 1, nz);
                if (extra >= 0) this.relax(k, g0 + 1.6 + extra, nx, p.y + 1, nz);
                continue;
            }
            // open but nothing to stand on: drop down, if there is a floor within reach
            for (let d = 1; d <= this.maxFall; d++) {
                const below = this.cls(nx, p.y - d, nz);
                if (!this.open_(below)) break;
                extra = this.standCost(nx, p.y - d, nz);
                if (extra >= 0) {
                    this.relax(k, g0 + 1 + d * 0.6 + extra, nx, p.y - d, nz);
                    break;
                }
            }
        }
    }

    /** @param {number} fromKey @param {number} g @param {number} x @param {number} y @param {number} z */
    relax(fromKey, g, x, y, z) {
        if (!this.inRange(x, y, z)) return;
        const k = this.key(x, y, z);
        if (this.closed.has(k)) return;
        const old = this.g.get(k);
        if (old !== undefined && old <= g) return;
        this.g.set(k, g);
        this.from.set(k, fromKey);
        this.open.push(k, g + this.h(x, y, z));
    }

    /** @param {number} endKey */
    finish(endKey) {
        this.done = true;
        const out = [];
        let k = endKey;
        while (k !== undefined && k >= 0) {
            out.push(this.unkey(k));
            if (k === this.startKey) break;
            k = /** @type {number} */ (this.from.get(k));
        }
        out.reverse();
        this.path = out;
        // free the big maps right away: many searches may be waiting
        this.clsCache.clear();
        this.g.clear();
        this.from.clear();
        this.closed.clear();
    }

    /** Distance (squared) from where the path ends to the goal. */
    endDistSq() {
        const e = this.path[this.path.length - 1] ?? this.start;
        const dx = e.x - this.goal.x, dy = e.y - this.goal.y, dz = e.z - this.goal.z;
        return dx * dx + dy * dy + dz * dz;
    }
}

/**
 * Runs a search to the end in one go (tests and short hops).
 * @param {(x: number, y: number, z: number) => number} cls
 * @param {Pos} start
 * @param {Pos} goal
 * @param {PathOptions} [opts]
 */
export function findPath(cls, start, goal, opts) {
    const s = new PathSearch(cls, start, goal, opts);
    while (!s.done) s.step(1000);
    return s;
}

/**
 * A free spot to stand on next to a block (rings of radius 1 then 2, same height then one down).
 * @param {(x: number, y: number, z: number) => number} cls
 * @param {Pos} target
 */
export function standNear(cls, target) {
    for (let r = 1; r <= 2; r++) {
        for (let dy = 0; dy >= -1; dy--) {
            for (let dx = -r; dx <= r; dx++) {
                for (let dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) !== r) continue;
                    const x = target.x + dx, y = target.y + dy, z = target.z + dz;
                    const body = cls(x, y, z);
                    if (body !== C.PASS) continue;
                    if (cls(x, y - 1, z) !== C.SOLID) continue;
                    return { x, y, z };
                }
            }
        }
    }
    return null;
}
