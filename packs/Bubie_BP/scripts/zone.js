// "Adjust in the world": the work area seen from above while big buttons move and size it. On the PC the area is drawn
// with the mouse; a thumb or a stick has no such thing, so here every change is a tap and the outline follows it.
import { EasingType, MolangVariableMap } from "@minecraft/server";
import { areaBox, edgePoints } from "./area.js";
import { GLOW_RGB, Job } from "./const.js";
import { blockAt, blockOf, now, safe } from "./util.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("./bubie.js").Bubie} Bubie */
/** @typedef {import("./area.js").Area} Area */
/** @typedef {{x: number, z: number}} Flat */
/**
 * @typedef {object} Zone
 * @property {Area} area what is being drawn
 * @property {number} ref the level that "above" and "below" count from
 * @property {Flat} ahead the way that is up on the screen
 * @property {number} max the longest a side may be
 * @property {number} step blocks per tap
 * @property {number} until
 * @property {string} dim
 * @property {number} dot how big the dots of the outline are
 * @property {Vector3[]} ring the edge of the area on top of the ground, for an area that lies below it
 * @property {"seen" | "far" | "covered"} view
 * @property {number[]} rgb
 * @property {Vector3[]} marks the chest and the home
 */

const TICKS = 20 * 60 * 5, PITCH = 55, FAR = 56, COVER = 12;
/**
 * What the camera sees at one block of distance, half its height and half its width (60 degrees, on a 16:9 screen; a
 * wider one sees more), and the part of the picture the area must fit in: left of the buttons.
 */
const TALL = Math.tan(Math.PI / 6), WIDE = (TALL * 16) / 9, LEFT = -0.96, RIGHT = -0.28, EDGE = 0.92;
/** @type {Map<string, Zone>} */
const zones = new Map();
/** @type {MolangVariableMap | undefined} */
let vars;

/** To the right of a direction. @param {Flat} f @returns {Flat} */
const rightOf = (f) => ({ x: -f.z, z: f.x });

/** The compass direction nearest to where someone looks. @param {number} yaw @returns {Flat} */
export function facing(yaw) {
    return [{ x: 0, z: 1 }, { x: -1, z: 0 }, { x: 0, z: -1 }, { x: 1, z: 0 }][((Math.round(yaw / 90) % 4) + 4) % 4];
}

/** A new area around a block, of a size that suits the job. @param {Vector3} c @param {number} job @param {number} max */
export function newArea(c, job, max) {
    const deep = job === Job.QUARRY || job === Job.DIGGER || job === Job.MINER;
    const [x0, y0, z0, x1, y1, z1] = areaBox(c, 9, 9, deep ? 1 : 4, deep ? 6 : 1, max);
    return { min: { x: x0, y: y0, z: z0 }, max: { x: x1, y: y1, z: z1 } };
}

/**
 * Starts drawing an area for a player. @param {Player} player @param {Bubie} b @param {Area} area
 */
export function startZone(player, b, area) {
    /** @type {Zone} */
    const z = {
        area: { min: { ...area.min }, max: { ...area.max } }, ref: blockOf(b.e.location).y, ahead: facing(player.getRotation().y), max: b.maxAreaSide, step: 1,
        until: now() + TICKS, dim: player.dimension.id, dot: 0.08, ring: [], view: "seen", rgb: GLOW_RGB[b.d.look.glow] ?? GLOW_RGB[0],
        marks: [b.chest, b.homeHere ? b.home : null].filter((p) => p !== null),
    };
    zones.set(player.id, z);
    aim(player, z);
    return z;
}

/** @param {string} playerId */
export const zoneOf = (playerId) => zones.get(playerId);

/** Gives the player their own eyes back. @param {Player} player */
export function stopZone(player) {
    if (!zones.delete(player.id)) return false;
    safe(() => player.camera.clear());
    return true;
}

/** @param {string} playerId */
export function forgetZone(playerId) {
    zones.delete(playerId);
}

/** The numbers beside the buttons. @param {Zone} z */
export function zoneSizes(z) {
    const { min, max } = z.area, x = max.x - min.x + 1, len = max.z - min.z + 1;
    return { width: z.ahead.x ? len : x, length: z.ahead.x ? x : len, above: max.y - z.ref, below: z.ref - min.y };
}

/** Sets a side of the area to a length, around its middle. @param {Area} a @param {"x" | "z"} axis @param {number} size */
function stretch(a, axis, size) {
    const was = a.max[axis] - a.min[axis] + 1;
    const middle = a.min[axis] + Math.floor((was - 1) / 2);
    a.min[axis] = middle - Math.floor((size - 1) / 2);
    a.max[axis] = a.min[axis] + size - 1;
}

/**
 * Carries out one tap. Returns false when it changed nothing because the side is as long as it may be.
 * @param {Player} player @param {Zone} z @param {string} hit
 */
export function changeZone(player, z, hit) {
    const a = z.area, f = z.ahead, r = rightOf(f);
    const world = safe(() => player.dimension.heightRange, { min: -64, max: 320 });
    const [part, sign] = hit.split("_"), by = sign === "plus" ? z.step : -z.step;
    /** @param {number} was how long the side is @param {number} limit */
    const resized = (was, limit) => (by > 0 ? Math.max(was, Math.min(limit, was + by)) : Math.max(1, was + by));
    let fits = true;
    if (hit === "step") z.step = z.step === 1 ? 5 : 1;
    else if (hit === "here") {
        const p = blockOf(player.location), dy = p.y - z.ref;
        stretchTo(a, "x", p.x);
        stretchTo(a, "z", p.z);
        const tall = a.max.y - a.min.y;
        a.min.y = Math.max(world.min, Math.min(world.max - 1 - tall, a.min.y + dy));
        a.max.y = a.min.y + tall;
        z.ref = p.y;
    } else if (part === "go") {
        const d = sign === "up" ? f : sign === "down" ? { x: -f.x, z: -f.z } : sign === "right" ? r : { x: -r.x, z: -r.z };
        for (const c of [a.min, a.max]) {
            c.x += d.x * z.step;
            c.z += d.z * z.step;
        }
    } else if (part === "width" || part === "length") {
        const axis = (part === "width") === (f.x !== 0) ? "z" : "x";
        const was = a.max[axis] - a.min[axis] + 1, is = resized(was, z.max);
        fits = is !== was || by < 0;
        stretch(a, axis, is);
    } else if (part === "above" || part === "below") {
        const was = a.max.y - a.min.y + 1;
        const is = resized(was, Math.min(z.max, part === "above" ? world.max - a.min.y : a.max.y - world.min + 1));
        fits = is !== was || by < 0;
        if (part === "above") a.max.y = a.min.y + is - 1;
        else a.min.y = a.max.y - is + 1;
    }
    z.until = now() + TICKS;
    aim(player, z);
    return fits;
}

/** Moves the middle of a side to a block. @param {Area} a @param {"x" | "z"} axis @param {number} to */
function stretchTo(a, axis, to) {
    const by = to - (a.min[axis] + Math.floor((a.max[axis] - a.min[axis]) / 2));
    a.min[axis] += by;
    a.max[axis] += by;
}

/** The level of the ground (or the leaves) at a place, or undefined where nothing is loaded. @param {Player} player @param {number} x @param {number} z */
const groundAt = (player, x, z) => safe(() => player.dimension.getTopmostBlock({ x: Math.floor(x), z: Math.floor(z) })?.y, undefined);

/** Points the camera at the area from above, and redraws the outline. @param {Player} player @param {Zone} z */
function aim(player, z) {
    const { min, max } = z.area, me = player.location;
    const x = (min.x + max.x + 1) / 2, mz = (min.z + max.z + 1) / 2;
    const roof = groundAt(player, me.x, me.z);
    // deep under the ground, or in the Nether, a camera above the area would only see rock: the player's own view stays
    z.view = Math.hypot(x - me.x, mz - me.z) > FAR ? "far" : roof !== undefined && roof - me.y > COVER ? "covered" : "seen";
    z.ring = z.view === "seen" ? ring(player, z.area) : [];
    z.dot = 0.08;
    if (z.view === "seen") {
        const y = Math.min(me.y + 24, Math.max(Math.floor(me.y), (groundAt(player, x, mz) ?? me.y - 1) + 1));
        const spot = place(player, z, y);
        const shown = !!spot && safe(() => {
            player.camera.setCamera("minecraft:free", { location: spot.location, rotation: spot.rotation, easeOptions: { easeTime: 0.25, easeType: EasingType.OutCubic } });
            return true;
        }, false);
        if (shown && spot) z.dot = Math.min(0.35, spot.far * 0.005);
        else z.view = "covered";
    }
    if (z.view !== "seen") safe(() => player.camera.clear());
    drawZone(player, z);
}

/**
 * Where the camera stands: above and behind the area as the player looks at it, as near as the whole of it fits beside
 * the buttons, and steeper when a hill is in the way.
 * @param {Player} player @param {Zone} z @param {number} ground
 */
function place(player, z, ground) {
    const f = z.ahead, r = rightOf(f), { min, max } = z.area;
    // what lies in the ground is not seen: only the part above it has to fit
    const low = Math.max(min.y, ground), high = Math.max(max.y + 1, ground + 1);
    const o = { x: (min.x + max.x + 1) / 2, y: Math.min(low, high), z: (min.z + max.z + 1) / 2 };
    for (const pitch of [PITCH, 72, 85]) {
        const cos = Math.cos((pitch * Math.PI) / 180), sin = Math.sin((pitch * Math.PI) / 180);
        /** Each corner as seen from the camera: to the right, up and away. @type {number[][]} */
        const corners = [];
        for (const x of [min.x, max.x + 1]) for (const y of [o.y, high]) for (const zz of [min.z, max.z + 1]) {
            const dx = x - o.x, dy = y - o.y, dz = zz - o.z, along = dx * f.x + dz * f.z;
            corners.push([dx * r.x + dz * r.z, along * sin + dy * cos, along * cos - dy * sin]);
        }
        for (let far = 14; far <= 140; far += 2) {
            // how far the camera may move aside and up with every corner in its part of the picture
            let a0 = -Infinity, a1 = Infinity, u0 = -Infinity, u1 = Infinity, front = true;
            for (const [right, up, away] of corners) {
                const d = far + away;
                if (d < 2) front = false;
                a0 = Math.max(a0, right - RIGHT * WIDE * d);
                a1 = Math.min(a1, right - LEFT * WIDE * d);
                u0 = Math.max(u0, up - EDGE * TALL * d);
                u1 = Math.min(u1, up + EDGE * TALL * d);
            }
            if (!front || a0 > a1 || u0 > u1) continue;
            const aside = (a0 + a1) / 2, up = (u0 + u1) / 2;
            const back = up * sin - far * cos;
            const location = { x: o.x + r.x * aside + f.x * back, y: o.y + far * sin + up * cos, z: o.z + r.z * aside + f.z * back };
            const cell = blockAt(player.dimension, blockOf(location));
            if (cell && !cell.isAir) break;
            return { location, rotation: { x: pitch, y: (Math.atan2(-f.x, f.z) * 180) / Math.PI }, far };
        }
    }
    return null;
}

/** The edge of an area laid over the ground. @param {Player} player @param {Area} a */
function ring(player, a) {
    /** @type {Vector3[]} */
    const out = [];
    const box = { min: { x: a.min.x, y: 0, z: a.min.z }, max: { x: a.max.x + 1, y: 0, z: a.max.z + 1 } };
    for (const p of edgePoints(box, 17, true)) {
        const y = groundAt(player, Math.min(p.x, a.max.x), Math.min(p.z, a.max.z));
        if (y !== undefined) out.push({ x: p.x, y: y + 1.15, z: p.z });
    }
    return out;
}

/** @param {Player} player @param {Zone} z */
function drawZone(player, z) {
    const { min, max } = z.area;
    /** @param {Vector3[]} points @param {number[]} rgb */
    const dots = (points, rgb) => {
        vars ??= new MolangVariableMap();
        vars.setColorRGB("variable.color", { red: rgb[0], green: rgb[1], blue: rgb[2] });
        vars.setFloat("variable.size", z.dot);
        for (const p of points) player.spawnParticle("bubie:outline", p, vars);
    };
    safe(() => dots(edgePoints({ min, max: { x: max.x + 1, y: max.y + 1, z: max.z + 1 } }), z.rgb));
    safe(() => dots(z.ring, [1, 1, 1]));
    for (const m of z.marks) safe(() => dots(edgePoints({ min: m, max: { x: m.x + 1, y: m.y + 1, z: m.z + 1 } }), [1, 0.8, 0.2]));
}

/** Twice a second: keeps the outline up, and never outlives its reason. @param {Player} player */
export function tickZone(player) {
    const z = zones.get(player.id);
    if (!z) return false;
    if (now() > z.until || player.dimension.id !== z.dim) {
        stopZone(player);
        return false;
    }
    drawZone(player, z);
    return true;
}
