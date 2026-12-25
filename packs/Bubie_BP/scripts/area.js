// Work areas: boxes of blocks, both corners inclusive (entity/WorkArea.java).
import { Job } from "./const.js";
import { blockAt } from "./util.js";

/** @typedef {{min: {x: number, y: number, z: number}, max: {x: number, y: number, z: number}}} Area */

/**
 * The box with these two corners.
 * @param {import("@minecraft/server").Vector3} a
 * @param {import("@minecraft/server").Vector3} b
 * @returns {Area}
 */
export function areaOf(a, b) {
    return {
        min: { x: Math.min(a.x, b.x), y: Math.min(a.y, b.y), z: Math.min(a.z, b.z) },
        max: { x: Math.max(a.x, b.x), y: Math.max(a.y, b.y), z: Math.max(a.z, b.z) },
    };
}

/** @param {import("@minecraft/server").Vector3} c @param {number} r @param {number} down @param {number} up */
export function around(c, r, down, up) {
    return areaOf({ x: c.x - r, y: c.y - down, z: c.z - r }, { x: c.x + r, y: c.y + up, z: c.z + r });
}

/** @param {Area} a */
export const sizeX = (a) => a.max.x - a.min.x + 1;
/** @param {Area} a */
export const sizeY = (a) => a.max.y - a.min.y + 1;
/** @param {Area} a */
export const sizeZ = (a) => a.max.z - a.min.z + 1;
/** @param {Area} a */
export const largestSide = (a) => Math.max(sizeX(a), sizeY(a), sizeZ(a));
/** @param {Area} a */
export const describe = (a) => `${sizeX(a)}x${sizeY(a)}x${sizeZ(a)}`;

/** @param {Area} a @param {import("@minecraft/server").Vector3} p */
export function contains(a, p) {
    return p.x >= a.min.x && p.x <= a.max.x && p.y >= a.min.y && p.y <= a.max.y && p.z >= a.min.z && p.z <= a.max.z;
}

/** @param {Area | null | undefined} a @param {Area | null | undefined} b */
export function sameArea(a, b) {
    if (!a || !b) return a === b;
    return a.min.x === b.min.x && a.min.y === b.min.y && a.min.z === b.min.z
        && a.max.x === b.max.x && a.max.y === b.max.y && a.max.z === b.max.z;
}

/** @param {number[] | null | undefined} arr @returns {Area | null} */
export function areaFromArr(arr) {
    return arr && arr.length === 6 ? areaOf({ x: arr[0], y: arr[1], z: arr[2] }, { x: arr[3], y: arr[4], z: arr[5] }) : null;
}

/**
 * Clamps an area to the world's height, so block queries never ask outside it.
 * @param {Area} a
 * @param {import("@minecraft/server").Dimension} dim
 */
export function clampToWorld(a, dim) {
    const h = dim.heightRange;
    // not areaOf(): an area wholly outside the world must come out empty (min above max), not turned round
    return { min: { x: a.min.x, y: Math.max(a.min.y, h.min), z: a.min.z }, max: { x: a.max.x, y: Math.min(a.max.y, h.max - 1), z: a.max.z } };
}

/** @type {Record<string, {x: number, z: number}>} */
const FACING = { north: { x: 0, z: -1 }, south: { x: 0, z: 1 }, west: { x: -1, z: 0 }, east: { x: 1, z: 0 } };

/**
 * The way a chest (or a Station) faces, north when it cannot be told.
 * @param {import("@minecraft/server").Dimension} dim
 * @param {import("@minecraft/server").Vector3} pos
 */
export function facingOf(dim, pos) {
    const block = blockAt(dim, pos);
    try {
        const dir = block?.permutation.getState("minecraft:cardinal_direction");
        if (typeof dir === "string" && FACING[dir]) return FACING[dir];
    } catch {
        // no such state
    }
    return FACING.north;
}

/**
 * The area a job covers around a centre (entity/BubieEntity.areaAround). Jobs that only take what is theirs work all
 * around it; the Quarry and the Digger take everything, so they open a pit in front of the chest, from 2 blocks
 * away, and never touch the ground the base stands on.
 * @param {import("@minecraft/server").Dimension} dim
 * @param {import("@minecraft/server").Vector3} c
 * @param {number} r
 * @param {number} job
 */
export function areaAround(dim, c, r, job) {
    switch (job) {
        case Job.LUMBERJACK: return around(c, r, 3, 24);
        case Job.MINER: return around(c, r, 24, 4);
        case Job.QUARRY: return pitInFront(dim, c, r, 16, 1);
        case Job.DIGGER: return pitInFront(dim, c, r, 6, 4);
        default: return around(c, r, 3, 5);
    }
}

/**
 * @param {import("@minecraft/server").Dimension} dim
 * @param {import("@minecraft/server").Vector3} c
 * @param {number} r
 * @param {number} down
 * @param {number} up
 */
function pitInFront(dim, c, r, down, up) {
    const f = facingOf(dim, c);
    const side = { x: -f.z, z: f.x }; // clockwise of the front
    const near = { x: c.x + f.x * 2 - side.x * r, y: c.y - down, z: c.z + f.z * 2 - side.z * r };
    const far = { x: c.x + f.x * (1 + 2 * r) + side.x * r, y: c.y + up, z: c.z + f.z * (1 + 2 * r) + side.z * r };
    return areaOf(near, far);
}

/**
 * The area of a given size around a block, as the six numbers a Bubie keeps: `w` blocks along X and `l` along Z
 * centred on it, `up` blocks above and `down` below, no side longer than `max`.
 * @param {import("@minecraft/server").Vector3} c
 * @param {number} w
 * @param {number} l
 * @param {number} up
 * @param {number} down
 * @param {number} max
 */
export function areaBox(c, w, l, up, down, max) {
    w = Math.max(1, Math.min(max, w));
    l = Math.max(1, Math.min(max, l));
    up = Math.max(0, up);
    down = Math.max(0, down);
    if (up + down + 1 > max) {
        down = Math.min(down, max - 1);
        up = max - 1 - down;
    }
    const x0 = c.x - Math.floor((w - 1) / 2), z0 = c.z - Math.floor((l - 1) / 2);
    return [x0, c.y - down, z0, x0 + w - 1, c.y + up, z0 + l - 1];
}

/**
 * Points along the twelve edges of a box, at most `perEdge` to an edge; `flat` leaves out all but its floor.
 * @param {Area} box */
export function edgePoints(box, perEdge = 17, flat = false) {
    const { min, max } = box;
    /** @type {import("@minecraft/server").Vector3[]} */
    const out = [];
    /** @param {number} len */
    const axis = (len) => Math.max(2, Math.min(perEdge, Math.round(len) + 1));
    /**
     * @param {number} ax
     * @param {number} ay
     * @param {number} az
     * @param {number} bx
     * @param {number} by
     * @param {number} bz
     */
    const line = (ax, ay, az, bx, by, bz) => {
        const len = Math.abs(bx - ax) + Math.abs(by - ay) + Math.abs(bz - az);
        const n = axis(len);
        for (let i = 0; i < n; i++) {
            const f = i / (n - 1);
            out.push({ x: ax + (bx - ax) * f, y: ay + (by - ay) * f, z: az + (bz - az) * f });
        }
    };
    for (const y of flat ? [min.y] : [min.y, max.y]) {
        line(min.x, y, min.z, max.x, y, min.z);
        line(min.x, y, max.z, max.x, y, max.z);
        line(min.x, y, min.z, min.x, y, max.z);
        line(max.x, y, min.z, max.x, y, max.z);
    }
    if (!flat) for (const x of [min.x, max.x]) for (const z of [min.z, max.z]) line(x, min.y, z, x, max.y, z);
    return out;
}
