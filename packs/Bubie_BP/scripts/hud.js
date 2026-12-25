// What the player sees outside the menus: a status line when looking at one of their Bubies, a little balloon over a
// Bubie that needs something, the outline of a work area, and the Bubie Cam.
import { EasingType, MolangVariableMap } from "@minecraft/server";
import { edgePoints } from "./area.js";
import { bubieOf, bubies } from "./bubie.js";
import { clearCards, forgetCards, updateCards } from "./cards.js";
import { cfg } from "./config.js";
import { GLOW_RGB, GLYPH, HEALTH, Job, JOB_KEYS, Mode, Status, STATUS_KEYS } from "./const.js";
import { formatDamage, streak } from "./damagelog.js";
import { actionbar, blockAt, distSq, now, safe, tr, trRaw } from "./util.js";
import { forgetZone, stopZone, tickZone } from "./zone.js";

export { edgePoints };

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").RawMessage} RawMessage */
/** @typedef {import("./bubie.js").Bubie} Bubie */

// ------------------------------------------------------------------------------------------------- messages
/** While a message is up, the status line waits. @type {Map<string, number>} */
const hold = new Map();

/** A short message over the hotbar. @param {Player} player @param {RawMessage | string} msg */
export function say(player, msg) {
    actionbar(player, msg);
    hold.set(player.id, now() + 50);
}

// ------------------------------------------------------------------------------------------------- status text
/** Where a Bubie works, for the "nothing to do" line. @param {Bubie} b @returns {RawMessage} */
function whereText(b) {
    if (b.d.area) return tr("bubie.status.where.area");
    return tr(b.chest ? "bubie.status.where.chest" : "bubie.status.where.home", b.workRadius);
}

/** What a Bubie is doing, in the player's language. @param {Bubie} b @returns {RawMessage} */
export function statusText(b) {
    if (b.d.off) return tr("bubie.be.status.off");
    const s = b.status;
    if (s === Status.NOTHING_TO_DO && b.d.mode === Mode.WORK) {
        const job = JOB_KEYS[b.d.job];
        if (b.d.job === Job.NONE) return tr("bubie.status.nothing_to_do.none");
        if (["lumberjack", "digger", "quarry", "farmer", "miner", "collector", "courier", "guard"].includes(job)) {
            return trRaw("bubie.status.nothing_to_do." + job, [whereText(b)]);
        }
    }
    return tr("bubie.status." + STATUS_KEYS[s]);
}

/** What to do about a problem, or null when there is none. @param {Bubie} b @returns {RawMessage | null} */
export function helpText(b) {
    return !b.d.off && b.problem ? tr("bubie.m.fix." + STATUS_KEYS[b.status]) : null;
}

/** Health, as "18/20". @param {Bubie} b */
export function healthText(b) {
    return Math.ceil(b.health) + "/" + HEALTH;
}

/**
 * A battery of ten cells: green, yellow under half, red under a fifth.
 * @param {number} fraction 0 to 1
 */
export function bar(fraction) {
    const f = Math.max(0, Math.min(1, fraction));
    const full = f > 0 ? Math.max(1, Math.round(f * 10)) : 0;
    const cell = f > 0.5 ? GLYPH.seg_good : f > 0.2 ? GLYPH.seg_mid : GLYPH.seg_low;
    return cell.repeat(full) + GLYPH.seg_none.repeat(10 - full);
}

/** How many of its cargo slots hold something. @param {Bubie} b */
export function cargoUsed(b) {
    const inv = b.inv;
    let n = 0;
    if (inv) for (let i = 0; i < b.cap; i++) if (inv.getItem(i)) n++;
    return n;
}

/** The little picture of what it is up to. @param {Bubie} b */
function moodGlyph(b) {
    if (b.d.off) return GLYPH.off;
    if (b.problem) return GLYPH.warn;
    if (b.djPlaying) return GLYPH.note;
    if (b.status === Status.CHARGING || b.status === Status.RESTING) return GLYPH.home;
    return b.d.mode === Mode.WORK ? GLYPH.work : b.d.mode === Mode.STAY ? GLYPH.stay : GLYPH.follow;
}

/**
 * What the owner reads over the hotbar while looking at a Bubie: its name, battery, cargo (and health, when it is
 * hurt) on one line, what it is doing on the next.
 * @param {Bubie} b @returns {RawMessage}
 */
function hudLine(b) {
    const energy = b.energyFraction;
    let top = "§e" + b.name + "§r  " + bar(energy) + (energy > 0.2 ? " §7" : " §c") + Math.round(energy * 100) + "%§r";
    top += "  " + GLYPH.chest + " §7" + cargoUsed(b) + "/" + b.cap + "§r";
    if (b.health < HEALTH) top += "  " + GLYPH.heart + " §7" + Math.ceil(b.health) + "§r";
    /** @type {(RawMessage)[]} */
    const parts = [{ text: top + "\n" }];
    if (b.isDummy && b.hits.length) {
        const st = streak(b.hits, now());
        if (st.hits > 0) {
            parts.push(tr("bubie.ui.dummy.total", formatDamage(st.total), st.hits), { text: " - " }, tr("bubie.ui.dummy.dps", formatDamage(st.dps), formatDamage(st.biggest)));
            return { rawtext: parts };
        }
    }
    parts.push({ text: moodGlyph(b) + (b.problem ? " §c" : " §f") }, statusText(b));
    return { rawtext: parts };
}

// ------------------------------------------------------------------------------------------------- balloons
/** Made on first use: the game does not let scripts make one while they are still loading. */
/** @type {MolangVariableMap | undefined} */
let balloonVars;
const BALLOON = {
    [Status.NO_TOOL]: 0, [Status.TOOL_LOW]: 0, [Status.TOOL_NO_ENERGY]: 0, [Status.NO_ENERGY]: 1, [Status.NO_CHEST]: 2,
    [Status.CHEST_FULL]: 2, [Status.INVENTORY_FULL]: 2, [Status.NEED_FILLER]: 3, [Status.NO_MATERIAL]: 3,
    [Status.NO_SEEDS]: 4, [Status.NO_AREA]: 5, [Status.AREA_TOO_BIG]: 5, [Status.NO_BLUEPRINT]: 5,
    [Status.NEEDS_PROGRAM]: 6, [Status.STUCK]: 7,
};

/**
 * A small picture over a Bubie of what it is missing; called once a second for the ones in trouble.
 * @param {Bubie} b
 */
export function balloon(b) {
    if (!cfg.balloons || !b.problem || !b.watched || b.d.off) return;
    const icon = BALLOON[b.status];
    if (icon === undefined) return;
    const l = b.e.location;
    try {
        balloonVars ??= new MolangVariableMap();
        balloonVars.setFloat("variable.icon", icon);
        b.e.dimension.spawnParticle("bubie:balloon", { x: l.x, y: l.y + 1.55, z: l.z }, balloonVars);
    } catch {
        // nothing to draw
    }
}

// ------------------------------------------------------------------------------------------------- area outline
/**
 * @typedef {{min: import("@minecraft/server").Vector3, max: import("@minecraft/server").Vector3, rgb: number[]}} Box
 */
/** @type {Map<string, {boxes: Box[], until: number, dim: string}>} */
const outlines = new Map();
/** @type {MolangVariableMap | undefined} */
let outlineVars;

/**
 * Outlines a Bubie's work area (in the colour of its screen), its chest (gold) and its home (green) for ten seconds,
 * for one player. @param {Player} player @param {Bubie} b
 */
export function showArea(player, b) {
    /** @type {Box[]} */
    const boxes = [];
    const area = b.workArea;
    if (area) boxes.push({ min: area.min, max: { x: area.max.x + 1, y: area.max.y + 1, z: area.max.z + 1 }, rgb: GLOW_RGB[b.d.look.glow] ?? GLOW_RGB[0] });
    const chest = b.chest;
    if (chest) boxes.push({ min: chest, max: { x: chest.x + 1, y: chest.y + 1, z: chest.z + 1 }, rgb: [1, 0.8, 0.2] });
    const home = b.homeHere ? b.home : null;
    if (home) boxes.push({ min: home, max: { x: home.x + 1, y: home.y + 1, z: home.z + 1 }, rgb: [0.4, 1, 0.5] });
    if (!boxes.length) return false;
    outlines.set(player.id, { boxes, until: now() + 200, dim: b.e.dimension.id });
    drawOutline(player);
    return true;
}

/** @param {Player} player */
function drawOutline(player) {
    const o = outlines.get(player.id);
    if (!o) return;
    if (now() > o.until || player.dimension.id !== o.dim) {
        outlines.delete(player.id);
        return;
    }
    const eye = player.location;
    for (const box of o.boxes) {
        try {
            outlineVars ??= new MolangVariableMap();
            outlineVars.setColorRGB("variable.color", { red: box.rgb[0], green: box.rgb[1], blue: box.rgb[2] });
            outlineVars.setFloat("variable.size", 0.08);
            for (const p of edgePoints(box)) {
                if (distSq(p, eye) > 72 * 72) continue;
                player.spawnParticle("bubie:outline", p, outlineVars);
            }
        } catch {
            // out of the loaded world: skip this box
        }
    }
}

// ------------------------------------------------------------------------------------------------- Bubie Cam
const CAM_TICKS = 20 * 30, CAM_GRACE = 12;
/**
 * @typedef {object} Cam
 * @property {string} id the Bubie
 * @property {number} since
 * @property {number} until
 * @property {import("@minecraft/server").Vector3 | null} from where the player stood when it settled
 * @property {import("@minecraft/server").Vector2 | null} rot where they were looking
 */
/** @type {Map<string, Cam>} */
const cams = new Map();

/**
 * Sees through a Bubie's eyes, live. It ends by itself after half a minute, and sooner when the player does
 * anything at all: walks, looks around, jumps or sneaks. (A touch screen has no key to press, so every way out
 * that exists is a way out.)
 * @param {Player} player @param {Bubie} b
 */
export function startCam(player, b) {
    if (!b.e.isValid || b.e.dimension.id !== player.dimension.id || distSq(b.e.location, player.location) > 96 * 96) {
        say(player, trRaw("bubie.ui.cam.no_signal", [b.name]));
        return false;
    }
    stopStage(player);
    const t = now();
    cams.set(player.id, { id: b.id, since: t, until: t + CAM_TICKS, from: null, rot: null });
    camStep(player, true);
    return true;
}

/** @param {Player} player */
export function stopCam(player) {
    if (!cams.delete(player.id)) return false;
    safe(() => player.camera.clear());
    hold.delete(player.id);
    return true;
}

/** @param {import("@minecraft/server").Player} player */
export function camActive(player) {
    return cams.has(player.id);
}

/** How far two angles are apart, in degrees. @param {number} a @param {number} b */
function turned(a, b) {
    return Math.abs(((a - b + 540) % 360) - 180);
}

/** @param {Player} player */
function camStep(player, first = false) {
    const cam = cams.get(player.id);
    if (!cam) return;
    const b = bubies.get(cam.id);
    const t = now();
    if (!b || !b.e.isValid || b.d.off || t > cam.until || b.e.dimension.id !== player.dimension.id
        || distSq(b.e.location, player.location) > 96 * 96) {
        stopCam(player);
        if (b && t <= cam.until) say(player, trRaw("bubie.ui.cam.no_signal", [b.name]));
        return;
    }
    // any sign of life from the player ends it (after a moment for the menu to close and them to settle)
    if (t - cam.since >= CAM_GRACE) {
        const here = player.location, look = player.getRotation();
        if (!cam.from || !cam.rot) {
            cam.from = here;
            cam.rot = look;
        } else if (distSq(here, cam.from) > 0.35 * 0.35 || turned(look.y, cam.rot.y) > 10 || Math.abs(look.x - cam.rot.x) > 10) {
            stopCam(player);
            return;
        }
    }
    const l = b.e.location;
    const rot = b.e.getRotation();
    const yaw = (rot.y * Math.PI) / 180;
    // just in front of its screen, looking where it looks
    const at = { x: l.x - Math.sin(yaw) * 0.32, y: l.y + 0.68, z: l.z + Math.cos(yaw) * 0.32 };
    try {
        player.camera.setCamera("minecraft:free", first
            ? { location: at, rotation: { x: 8, y: rot.y } }
            : { location: at, rotation: { x: 8, y: rot.y }, easeOptions: { easeTime: 0.12, easeType: EasingType.Linear } });
    } catch {
        stopCam(player);
        return;
    }
    const left = Math.max(1, Math.ceil((cam.until - t) / 20));
    actionbar(player, { rawtext: [{ text: GLYPH.live + " §c" }, tr("bubie.ui.cam.live"), { text: " §f" + b.name + "§r\n§7" },
        tr("bubie.be.cam.hint", left)] });
    hold.set(player.id, t + 10);
}

// ------------------------------------------------------------------------------------------------- the stage
// "Edit my Bubie" on the PC shows the Bubie next to the choices, wearing what is being tried on. A form has no
// place for that, so the game's camera does it: it moves to one side of the Bubie, so that the Bubie stands at
// the left of the screen, beside the form, while it is being dressed.
const STAGE_DIST = 3.4, STAGE_SIDE = 38, STAGE_TICKS = 20 * 60 * 5;
/** @type {Map<string, {id: string, until: number, from: import("@minecraft/server").Vector3}>} */
const stages = new Map();

/**
 * A free place for the camera. It stands off to one side of the line between the player and the Bubie, so the
 * player's own body is not between the camera and the Bubie, and on the side that leaves the player to the right
 * of the Bubie in the picture (behind the menu) and not in front of it.
 * @param {Player} player @param {Bubie} b
 * @returns {{location: import("@minecraft/server").Vector3, rotation: import("@minecraft/server").Vector2} | null}
 */
function stageSpot(player, b) {
    const l = b.e.location, p = player.location, dim = b.e.dimension;
    const toPlayer = Math.atan2(p.x - l.x, p.z - l.z);
    for (const dist of [STAGE_DIST, 2.4]) {
        for (const turn of [-55, -80, -35, 55, 80, 35, -120, 120, 180, 0]) {
            const a = toPlayer + (turn * Math.PI) / 180;
            const dx = Math.sin(a), dz = Math.cos(a);
            let clear = true;
            // nothing solid between the camera and the Bubie, at the height of its screen
            for (let d = 0.8; d <= dist + 0.01 && clear; d += 0.65) {
                const cell = blockAt(dim, { x: Math.floor(l.x + dx * d), y: Math.floor(l.y + 0.9), z: Math.floor(l.z + dz * d) });
                clear = !!cell && (cell.isAir || cell.isLiquid);
            }
            if (!clear) continue;
            const location = { x: l.x + dx * dist, y: l.y + 0.95, z: l.z + dz * dist };
            // looking at the Bubie, then turned to the right: the Bubie ends up on the left of the screen
            const yaw = (Math.atan2(-(l.x - location.x), l.z - location.z) * 180) / Math.PI + STAGE_SIDE;
            return { location, rotation: { x: 7, y: ((yaw + 540) % 360) - 180 } };
        }
    }
    return null;
}

/**
 * Puts the Bubie on stage for one player; false when there is no room for the camera (the editor works without).
 * Calling it again for the same Bubie only keeps it going.
 * @param {Player} player @param {Bubie} b
 */
export function startStage(player, b) {
    const t = now();
    const on = stages.get(player.id);
    if (on && on.id === b.id && b.pose) {
        on.until = t + STAGE_TICKS;
        b.pose.until = on.until;
        return true;
    }
    stopCam(player);
    stopStage(player);
    if (!cfg.lookCamera || !b.e.isValid || b.d.off || b.e.dimension.id !== player.dimension.id) return false;
    const spot = safe(() => stageSpot(player, b), null);
    if (!spot) return false;
    try {
        player.camera.setCamera("minecraft:free", { ...spot, easeOptions: { easeTime: 0.35, easeType: EasingType.OutCubic } });
    } catch {
        return false;
    }
    stages.set(player.id, { id: b.id, until: t + STAGE_TICKS, from: player.location });
    b.mover.stop();
    b.pose = { until: t + STAGE_TICKS, at: { x: spot.location.x, y: spot.location.y - 0.25, z: spot.location.z } };
    b.lookAt(b.pose.at);
    b.syncFace(true);
    return true;
}

/** @param {Player} player */
export function stopStage(player) {
    const on = stages.get(player.id);
    if (!on) return false;
    stages.delete(player.id);
    safe(() => player.camera.clear());
    const b = bubies.get(on.id);
    if (b && b.pose) {
        b.pose = null;
        safe(() => b.syncFace(true));
    }
    return true;
}

/** @param {Player} player */
export function stageActive(player) {
    return stages.has(player.id);
}

/** A stage never outlives its reason: the Bubie is gone, time is up, or the player has walked off. @param {Player} player */
function stageWatch(player) {
    const on = stages.get(player.id);
    if (!on) return;
    const b = bubies.get(on.id);
    if (!b || !b.e.isValid || b.d.off || now() > on.until || b.e.dimension.id !== player.dimension.id
        || distSq(player.location, on.from) > 1.5 * 1.5) stopStage(player);
}

/**
 * Gives a player their own eyes back, whatever was showing. Called when they join or respawn too, so nobody is
 * ever left looking through a camera that nothing is running any more.
 * @param {Player} player
 */
export function clearViews(player) {
    stopCam(player);
    stopStage(player);
    stopZone(player);
    safe(() => player.camera.clear());
}

// ------------------------------------------------------------------------------------------------- tick
/**
 * Called every tick with the players online; each part runs at its own pace.
 * @param {Player[]} players
 */
export function tickHud(players) {
    const t = now();
    for (const player of players) {
        if (!player.isValid) continue;
        if (cams.has(player.id) && t % 2 === 0) camStep(player);
        if (t % 10 !== 0) continue;
        if (stages.has(player.id)) stageWatch(player);
        if (outlines.has(player.id)) drawOutline(player);
        if (tickZone(player) || cams.has(player.id) || stages.has(player.id)) {
            clearCards(player);
            continue;
        }
        const hit = safe(() => player.getEntitiesFromViewDirection({ maxDistance: 7, families: ["bubie"] }), [])[0];
        const b = hit ? bubieOf(hit.entity) : undefined;
        const mine = b && b.owner === player.id && !b.seq ? b : undefined;
        const cards = updateCards(player, mine);
        // the line over the hotbar says what the cards don't: the blows a Dummy is taking, or everything without cards
        if (mine && t >= (hold.get(player.id) ?? 0) && (!cards || (mine.isDummy && mine.hits.length))) actionbar(player, hudLine(mine));
    }
}

/** @param {string} playerId */
export function forgetPlayer(playerId) {
    forgetCards(playerId);
    hold.delete(playerId);
    outlines.delete(playerId);
    forgetZone(playerId);
    const on = stages.get(playerId);
    if (on) {
        // they left in the middle of dressing a Bubie: it stops posing
        stages.delete(playerId);
        const b = bubies.get(on.id);
        if (b) b.pose = null;
    }
    cams.delete(playerId);
}
