// The Bubie's own screens: Status, Job, Items, Area, DJ, and "Edit my Bubie". They look like the mod's window on the PC,
// and every part is big enough for a thumb and can be reached with a controller.
// To the game each one is an ordinary form. Its title says which screen to draw, and its "buttons" are the parts of that
// screen (screens.js says which is which): what they say goes in as their text and picture, a tap comes back as a number.
import { ItemStack } from "@minecraft/server";
import { ActionFormData } from "@minecraft/server-ui";
import { describe, sameArea } from "./area.js";
import { bubies } from "./bubie.js";
import { code, short } from "./cards.js";
import { cfg } from "./config.js";
import {
    CLOTHS, CourierMode, DigFilter, EYES, Face, FACE_PARTS, GLOWS, HEALTH, Job, JOB_ICONS, JOB_KEYS, JOB_MENU, MineMode, Mode, MODE_KEYS,
    MOUTHS, OUTFITS, PERSONALITIES, SHELLS, Status, STATUS_KEYS, discSound,
} from "./const.js";
import { cargoUsed, clearViews, say, startStage, statusText, stopStage } from "./hud.js";
import { giveTo, inventoryOf } from "./items.js";
import { grant } from "./journal.js";
import { isPlain, plainForm, setPlain } from "./plain.js";
import { report } from "./registry.js";
import { SCREENS } from "./screens.js";
import { countAt, iconOf, itemAt, tapSlot } from "./slots.js";
import { blockOf, rnd, tr } from "./util.js";
import { changeZone, newArea, startZone, stopZone, zoneSizes } from "./zone.js";
import { areaMenu, deliver, itemName, moreMenu, offMenu, radiusForm, renameForm, show, usable, useNearestChest, useNearestStation } from "./ui.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").RawMessage} RawMessage */
/** @typedef {import("./bubie.js").Bubie} Bubie */
/** @typedef {{t?: RawMessage | string, i?: string, n?: RawMessage | string}} Part what a part of a screen says, its picture, and the name of the item in it */
/** @typedef {Record<string, Part | string | RawMessage>} Parts a plain text or line is short for {t: ...} */
/** @typedef {{pick: import("./slots.js").Pick | null, note: RawMessage | null}} Visit what this opening of the menu remembers */

const UI = "textures/bubie/ui2/", BLANK = "§r", GONE = "no";
const TABS = ["status", "job", "items", "area", "dj"];

/**
 * Shows a screen and waits for a tap. Returns the name of the part that was pressed, or null when it was closed.
 * @param {Player} player @param {string} name @param {Parts} parts
 * @param {string} [mark] a slot to draw a frame around (it travels in the title)
 */
export async function draw(player, name, parts, mark) {
    const screen = SCREENS[name];
    /** @type {Record<string, Part>} */
    const said = {};
    for (const [part, given] of Object.entries(parts)) {
        said[part] = typeof given === "object" && ("t" in given || "i" in given) ? given : { t: /** @type {RawMessage | string} */ (given) };
    }
    if (isPlain(player)) return drawPlain(player, name, said, mark);
    // the text and the last button are never seen on a drawn screen: they are the way out when it is not drawn
    const form = new ActionFormData().title(screen.title + (mark ? "[" + mark + "]" : "")).body(tr("bubie.m.plain.broken"));
    const names = Object.keys(screen.entries);
    for (const part of names) form.button(said[part]?.t ?? (screen.gated.includes(part) ? GONE : BLANK), said[part]?.i);
    form.button(tr("bubie.m.l.plain"));
    const r = await show(player, form);
    if (!r || r.selection === undefined) return null;
    if (r.selection === names.length) {
        setPlain(player, true);
        return drawPlain(player, name, said, mark);
    }
    return names[r.selection] ?? null;
}

/** @param {Player} player @param {string} name @param {Record<string, Part>} said @param {string} [mark] */
async function drawPlain(player, name, said, mark) {
    const { form, hits } = plainForm(name, said, mark);
    const r = await show(player, form);
    return r && r.selection !== undefined ? hits[r.selection] ?? null : null;
}

/** @param {unknown} on */
const onOff = (on) => (on ? "on" : "off");
/** @param {unknown} yes */
const there = (yes) => (yes ? "on" : GONE);

// ------------------------------------------------------------------------------------------------- shared by the tabs
/** The Bubie's face as two pictures. @param {Bubie} b */
export function facePictures(b) {
    const look = b.d.look, parts = b.d.off ? undefined : FACE_PARTS[b.face];
    const [eyes, mouth] = parts ?? [look.eyes, look.mouth];
    const glow = String.fromCharCode(97 + look.glow);
    return b.d.off ? { eyes: BLANK, mouth: BLANK } : { eyes: { i: UI + "face/e" + glow + code(eyes) }, mouth: { i: UI + "face/m" + glow + code(mouth) } };
}

/** @param {Bubie} b */
export const shortStatus = (b) => tr("bubie.h." + (b.d.off ? "zz" : code(b.status)));

/** The right side and the frame, the same on every tab. @param {Bubie} b @param {Visit} visit @returns {Parts} */
function common(b, visit) {
    const bad = b.problem || b.d.off;
    /** @type {Parts} */
    const parts = {
        ...facePictures(b), name: "§r" + short(b.name, 10),
        batt: { t: Math.round(b.energyFraction * 100) + "%", i: UI + "bar/r" + code(Math.round(b.energyFraction * 66)) },
    };
    if (visit.note) parts.st = visit.note;
    else parts[bad ? "st_bad" : "st"] = shortStatus(b);
    MODE_KEYS.forEach((key, m) => {
        parts["mode_" + key] = b.d.off ? GONE : onOff(b.d.mode === m);
    });
    return parts;
}

// ------------------------------------------------------------------------------------------------- Status
/** @param {Bubie} b @returns {Parts} */
function statusParts(b) {
    const job = b.d.job, key = JOB_KEYS[job], block = job === Job.QUARRY || job === Job.COURIER || job === Job.DUMMY;
    /** @type {Parts} */
    const parts = {
        job_card: block ? key : { i: JOB_ICONS[job] }, job_name: tr("bubie.job." + key),
        health: { i: UI + "bar/h" + code(Math.max(0, Math.min(HEALTH, Math.ceil(b.health)))) },
        energy: { t: cfg.requireEnergy ? Math.floor(b.energy / 1200) + " min" : BLANK, i: UI + "bar/e" + code(Math.round(b.energyFraction * 156)) },
        edit: there(!b.d.off), deliver: there(!b.d.off && b.homeHere && b.d.mode !== Mode.WORK),
    };
    if (!b.d.off && b.problem) parts.job_help = tr("bubie.m.fix." + STATUS_KEYS[b.status]);
    else if (!b.d.off && b.d.mode === Mode.WORK && b.status === Status.NOTHING_TO_DO) parts.job_help = statusText(b);
    else {
        const n = itemsCarried(b);
        parts.job_l2 = n > 0 ? tr("bubie.m.carrying", n) : tr("bubie.m.carrying_none");
        parts.job_l3 = tr("bubie.firmware." + b.personality.id);
    }
    b.d.chips.slice(0, 2).forEach((chip, i) => {
        parts["chip" + i] = { i: "textures/bubie/items/chip_" + chip };
        parts["chip" + i + "_name"] = tr("bubie.m.chip_name." + chip);
        parts["chip" + i + "_desc"] = chip === "speed" ? tr("bubie.m.chip.speed", "+50%")
            : chip === "efficiency" ? tr("bubie.m.chip.efficiency", "-40%") : tr("bubie.m.chip." + chip);
    });
    return parts;
}

/** @param {Bubie} b */
function itemsCarried(b) {
    let n = 0;
    if (b.inv && cargoUsed(b) > 0) for (let i = 0; i < b.cap; i++) n += b.inv.getItem(i)?.amount ?? 0;
    return n;
}

// ------------------------------------------------------------------------------------------------- Job
/** @type {[number, string][]} */
const FILTERS = [[DigFilter.SAND, "sand"], [DigFilter.GRAVEL, "gravel"], [DigFilter.DIRT, "dirt"], [DigFilter.CLAY, "clay"]];
/** @type {[number, string][]} */
const DIRS = [[-1, "auto"], [2, "north"], [3, "south"], [4, "west"], [5, "east"]];

/** @param {Bubie} b @returns {Parts} */
function jobParts(b) {
    const job = b.d.job, key = JOB_KEYS[job];
    /** @type {Parts} */
    const parts = {};
    for (const j of JOB_MENU) parts["job_" + JOB_KEYS[j]] = onOff(j === job);
    let desc = key;
    if (job === Job.DIGGER) for (const [bit, name] of FILTERS) parts["opt_" + name] = onOff(b.d.filter & bit);
    else if (job === Job.MINER) {
        const tunnel = b.d.mineMode === MineMode.TUNNEL;
        parts.opt_vein = onOff(!tunnel);
        parts.opt_tunnel = onOff(tunnel);
        if (tunnel) {
            parts.opt_dir = "on";
            parts.opt_dir_text = tr("bubie.m.dir." + (DIRS.find((d) => d[0] === b.d.tunnelDir) ?? DIRS[0])[1]);
        }
        desc += tunnel ? ".tunnel" : ".vein";
    } else if (job === Job.COURIER) {
        const sort = b.d.courierMode === CourierMode.SORT;
        parts.opt_gather = onOff(!sort);
        parts.opt_sort = onOff(sort);
        desc += sort ? ".sort" : ".gather";
    }
    parts.desc = b.jobLocked ? tr("bubie.m.fix.needs_program") : tr("bubie.m.job." + desc);
    return parts;
}

/** Gives it a job, and puts it to work. @param {Player} player @param {Bubie} b @param {number} job */
function chooseJob(player, b, job) {
    const fresh = b.d.job !== job;
    b.setJob(job);
    if (job !== Job.NONE && fresh) b.setMode(Mode.WORK);
    if (fresh) {
        b.showMood(Face.HAPPY, 30);
        b.voice("bubie.chirp_happy", 0.6);
    }
    report(b);
}

/** @param {Bubie} b @param {string} opt */
function chooseOption(b, opt) {
    const filter = FILTERS.find((f) => f[1] === opt);
    if (filter) b.setOption("filter", b.d.filter ^ filter[0]);
    else if (opt === "vein") b.setOption("mineMode", MineMode.VEIN);
    else if (opt === "tunnel") b.setOption("mineMode", MineMode.TUNNEL);
    else if (opt === "gather") b.setOption("courierMode", CourierMode.GATHER);
    else if (opt === "sort") b.setOption("courierMode", CourierMode.SORT);
    else if (opt === "dir") {
        const at = Math.max(0, DIRS.findIndex((d) => d[0] === b.d.tunnelDir));
        b.setOption("tunnelDir", DIRS[(at + 1) % DIRS.length][0]);
    }
}

// ------------------------------------------------------------------------------------------------- Items
/** @param {string} ref */
const isSlot = (ref) => /^[sp]\d+$|^c\d$|^(tool|fuel|drive)$/.test(ref);

/** @param {Player} player @param {Bubie} b @param {Visit} visit @returns {Parts} */
function itemParts(player, b, visit) {
    /** @type {Parts} */
    const parts = { count: b.cap + " / 36", locked: b.cap <= 0 ? "none" : b.cap < 36 ? "hdd" : BLANK };
    for (const ref of Object.keys(SCREENS.items.entries)) {
        if (!isSlot(ref)) continue;
        const stack = itemAt(b, player, ref);
        const picked = visit.pick?.ref === ref;
        if (!stack) continue;
        const count = picked && visit.pick && visit.pick.amount < stack.amount ? String(visit.pick.amount) : countAt(b, ref, stack);
        parts[ref] = { t: (picked ? "§e" : "§r") + count, i: iconOf(stack.typeId), n: itemName(stack) };
    }
    return parts;
}

/** @param {Player} player @param {Bubie} b @param {Visit} visit @param {string} ref */
function useSlot(player, b, visit, ref) {
    const r = tapSlot(b, player, visit.pick, ref);
    if (r === "no" || r === "drive_busy") {
        visit.pick = null;
        say(player, tr(r === "no" ? "bubie.m.not_here" : "bubie.m.drive_busy"));
        visit.note = r === "no" ? tr("bubie.m.not_here") : null;
        return;
    }
    visit.pick = r;
    if (r) visit.note = itemName(itemAt(b, player, r.ref));
}

// ------------------------------------------------------------------------------------------------- Area
/** @param {import("@minecraft/server").Vector3 | null} p @returns {RawMessage | string} */
const spot = (p) => (p ? "§r" + p.x + " " + p.y + " " + p.z : tr("bubie.m.not_set"));

/** @param {Bubie} b @returns {Parts} */
function areaParts(b) {
    const marked = b.markedArea, centre = b.workCenter;
    /** @type {Parts} */
    const parts = {
        area: marked ? "§r" + describe(marked) : tr(!centre ? "bubie.m.no_area" : b.chest ? "bubie.ui.around_chest" : "bubie.ui.around_home"),
        chest: spot(b.chest), home: spot(b.home), forget_chest: b.chest ? "forget" : "find", forget_home: b.home ? "forget" : "find", show: "on",
    };
    if (marked) parts.forget_area = "on";
    else if (centre) {
        parts.minus = parts.plus = parts.set_radius = "on";
        parts.radius = tr("bubie.ui.radius", b.workRadius);
    }
    return parts;
}

// ------------------------------------------------------------------------------------------------- DJ
/** The slots of the player's first nine music discs. @param {Player} player */
function discSlots(player) {
    const inv = inventoryOf(player);
    const out = [];
    if (inv) for (let i = 0; i < inv.size && out.length < 9; i++) if (discSound(inv.getItem(i)?.typeId ?? "")) out.push(i);
    return out;
}

/** @param {Player} player @param {Bubie} b @returns {Parts} */
function djParts(player, b) {
    const disc = b.d.disc ? new ItemStack(b.d.disc, 1) : undefined;
    /** @type {Parts} */
    const parts = {
        disc: disc ? { i: iconOf(disc.typeId) } : BLANK, disc_name: disc ? itemName(disc) : tr("bubie.m.no_disc"),
        vol: b.d.djVol + "%", vol_down: "on", vol_up: "on",
    };
    if (disc) {
        parts.disc_l2 = tr(b.djPlaying ? "bubie.ui.dj.now" : "bubie.ui.dj.stopped");
        parts[b.djPlaying ? "stop" : "play"] = "on";
        parts.eject = "on";
    } else parts.disc_help = tr("bubie.m.dj_help");
    const inv = inventoryOf(player);
    discSlots(player).forEach((slot, i) => {
        const it = inv?.getItem(slot);
        if (it) parts["d" + i] = { t: BLANK, i: iconOf(it.typeId), n: itemName(it) };
    });
    return parts;
}

/** @param {Player} player @param {Bubie} b @param {number} i */
function insertDisc(player, b, i) {
    const inv = inventoryOf(player), slot = discSlots(player)[i];
    const it = inv && slot !== undefined ? inv.getItem(slot) : undefined;
    if (!inv || !it) return;
    const old = b.d.disc;
    b.stopDj();
    b.d.disc = it.typeId;
    b.save();
    // discs do not stack: the slot gets the old one, if there was one
    inv.setItem(slot, old ? new ItemStack(old, 1) : undefined);
    if (b.playDj()) grant(player, "party_time");
}

/** @param {Player} player @param {Bubie} b @param {string} hit */
function djTap(player, b, hit) {
    if (hit === "play") {
        if (b.playDj()) grant(player, "party_time");
    } else if (hit === "stop") b.stopDj();
    else if (hit === "eject" && b.d.disc) {
        b.stopDj();
        giveTo(player, new ItemStack(b.d.disc, 1));
        b.d.disc = "";
        b.save();
    } else if (hit === "vol_down" || hit === "vol_up") {
        const vol = Math.max(0, Math.min(100, b.d.djVol + (hit === "vol_up" ? 10 : -10)));
        if (vol === b.d.djVol) return;
        b.d.djVol = vol;
        b.save();
        if (b.djPlaying) b.playDj(); // from the top, at the new volume
    } else if (/^d\d$/.test(hit)) insertDisc(player, b, Number(hit[1]));
}

// ------------------------------------------------------------------------------------------------- the menu
/** @param {Player} player @param {Bubie} b @param {string} tab @param {Visit} visit @returns {Parts} */
function partsOf(player, b, tab, visit) {
    const own = tab === "status" ? statusParts(b) : tab === "job" ? jobParts(b) : tab === "items" ? itemParts(player, b, visit)
        : tab === "area" ? areaParts(b) : djParts(player, b);
    return { ...common(b, visit), ...own };
}

/**
 * The Bubie's menu. Every tap is carried out and the screen is drawn again with what changed, until it is closed.
 * @param {Player} player @param {Bubie} b @param {string} tab "status", "job", "items", "area" or "dj"
 */
export async function openBubieMenu(player, b, tab = "status") {
    if (!usable(b, player)) return;
    if (b.d.off && tab !== "items") return offMenu(player, b);
    /** @type {Visit} */
    const visit = { pick: null, note: null };
    /** @type {string | null} */
    let next = tab;
    while (next) {
        /** @type {string} */
        const here = next;
        /** @type {string | null} */
        const hit = await draw(player, here, partsOf(player, b, here, visit), visit.pick?.ref);
        if (!hit || hit === "close" || !usable(b, player)) return;
        visit.note = null;
        next = await tap(player, b, here, hit, visit);
        if (next && !usable(b, player)) return;
        if (next && b.d.off && next !== "items") return offMenu(player, b);
        if (next !== here) visit.pick = null;
    }
}

/**
 * Carries out one tap. Returns the tab to show next, or null to leave the menu.
 * @param {Player} player @param {Bubie} b @param {string} tab @param {string} hit @param {Visit} visit
 * @returns {Promise<string | null>}
 */
async function tap(player, b, tab, hit, visit) {
    if (hit.startsWith("tab_")) return TABS.includes(hit.slice(4)) ? hit.slice(4) : tab;
    if (hit === "name") {
        await renameForm(player, b);
        return tab;
    }
    if (hit === "eyes") {
        await moreMenu(player, b);
        return null; // its "Back" opens this menu again
    }
    if (b.d.off && !isSlot(hit)) return tab;
    if (hit.startsWith("mode_")) {
        const mode = MODE_KEYS.indexOf(hit.slice(5));
        if (mode === Mode.WORK && b.d.job === Job.NONE) {
            say(player, tr("bubie.ui.no_job"));
            return "job";
        }
        b.setMode(mode);
        report(b);
        return tab;
    }
    switch (tab) {
        case "status":
            if (hit === "job_card") return "job";
            if (hit === "chip0" || hit === "chip1") return "items";
            if (hit === "edit") return (await editLook(player, b)) ? tab : null;
            if (hit === "deliver") deliver(player, b);
            return tab;
        case "job":
            if (hit.startsWith("job_")) chooseJob(player, b, JOB_KEYS.indexOf(hit.slice(4)));
            else if (hit.startsWith("opt_")) chooseOption(b, hit.slice(4));
            return tab;
        case "items":
            if (isSlot(hit)) useSlot(player, b, visit, hit);
            return tab;
        case "area":
            return areaTap(player, b, hit);
        default:
            djTap(player, b, hit);
            return tab;
    }
}

/** @param {Player} player @param {Bubie} b @param {string} hit @returns {Promise<string | null>} */
async function areaTap(player, b, hit) {
    if (hit === "minus" || hit === "plus") b.setWorkRadius(b.workRadius + (hit === "plus" ? 1 : -1));
    else if (hit === "set_radius") {
        if (!b.markedArea && b.workCenter) await radiusForm(player, b);
    } else if (hit === "more_area") {
        if (!(await areaMenu(player, b))) return null;
    }
    else if (hit === "forget_area") b.setArea(null);
    else if (hit === "forget_chest") b.chest ? b.setChest(null) : useNearestChest(player, b);
    else if (hit === "forget_home") {
        if (b.home) b.setHome(null);
        else useNearestStation(player, b);
        report(b);
    } else if (hit === "show") {
        if (!(await editArea(player, b))) return null;
    }
    return "area";
}

// ------------------------------------------------------------------------------------------------- adjusting the area
/**
 * The work area seen from above, with buttons to move and size it. Save keeps it; the X, or leaving in any other way,
 * changes nothing. Returns whether to show the Area tab again.
 * @param {Player} player @param {Bubie} b @param {boolean} [fresh] start from a new area around the Bubie
 */
export async function editArea(player, b, fresh = false) {
    if (!usable(b, player)) return false;
    const was = fresh ? null : b.workArea;
    clearViews(player);
    const z = startZone(player, b, was ?? newArea(blockOf(b.e.location), b.d.job, b.maxAreaSide));
    /** @type {string | null} */
    let hit = null;
    let fits = true;
    try {
        while (usable(b, player) && !b.d.off) {
            const size = zoneSizes(z);
            /** @type {Parts} */
            const parts = { size: "§r" + describe(z.area), step: "x" + z.step, here: "on", save: "on" };
            for (const [part, n] of Object.entries(size)) parts[part] = "§r" + n;
            if (!fits) parts.note = tr("bubie.m.z.max", z.max);
            else if (z.view !== "seen") parts.note = tr(z.view === "far" ? "bubie.m.z.far" : "bubie.m.z.covered");
            hit = await draw(player, "zone", parts, hit ?? undefined); // a controller goes on from the button it pressed
            if (!hit || hit === "close" || hit === "save") break;
            fits = changeZone(player, z, hit);
        }
    } finally {
        stopZone(player);
    }
    if (hit === "save" && usable(b, player)) {
        // work around a chest stays that, unless something was changed
        if (!was || !sameArea(was, z.area)) {
            const { min, max } = z.area;
            b.setArea([min.x, min.y, min.z, max.x, max.y, max.z]);
        }
        report(b);
    }
    return hit === "save" || hit === "close";
}

// ------------------------------------------------------------------------------------------------- Edit my Bubie
const DEFAULT_LOOK = { shell: 0, cloth: 0, glow: 0, eyes: 0, mouth: 0, outfit: 0, hideHat: false, hatOver: false };

/** Whether the hat of its job shows: on by default with the hoodie, off by default over an outfit's own. @param {typeof DEFAULT_LOOK} look */
const hatShown = (look) => (look.outfit === 0 ? !look.hideHat : look.hatOver);

/** @param {Bubie} b @param {string} page @returns {Parts} */
function lookParts(b, page) {
    const look = b.d.look;
    /** @type {Parts} */
    const parts = { tab_look: "on", tab_outfits: "on", tab_firmware: "on", random: "on", default: "on", save: "on" };
    if (page === "look") {
        parts["shell" + look.shell] = "on";
        parts["cloth" + look.cloth] = "on";
        parts["glow" + look.glow] = "on";
        parts.eyes = tr("bubie.look.eyes." + EYES[look.eyes]);
        parts.mouth = tr("bubie.look.mouth." + MOUTHS[look.mouth]);
    } else if (page === "outfits") {
        OUTFITS.forEach((_, i) => {
            parts["outfit" + i] = onOff(look.outfit === i);
        });
        parts.hat = onOff(hatShown(look));
    } else {
        PERSONALITIES.forEach((_, i) => {
            parts["fw" + i] = onOff(b.d.fw === i);
        });
    }
    return parts;
}

/**
 * "Edit my Bubie": the camera puts the Bubie beside the screen and it wears every pick at once. Save keeps it; the X,
 * or leaving in any other way, brings back the look it came in with. Returns whether to show its menu again.
 * @param {Player} player @param {Bubie} b
 */
async function editLook(player, b) {
    const before = { look: { ...b.d.look }, fw: b.d.fw };
    /** @param {Partial<typeof DEFAULT_LOOK>} look */
    const wear = (look) => {
        b.d.look = { ...b.d.look, ...look };
        b.save();
        b.syncLook();
    };
    let page = "look", saved = false;
    /** @type {string | null} */
    let hit = null;
    try {
        while (usable(b, player) && !b.d.off) {
            startStage(player, b);
            hit = await draw(player, page, lookParts(b, page));
            if (!hit || hit === "close" || !usable(b, player)) break;
            if (hit === "save") {
                saved = true;
                break;
            }
            if (hit.startsWith("tab_")) page = hit.slice(4);
            else lookTap(player, b, hit, wear);
        }
    } finally {
        stopStage(player);
        if (!saved && b.e.isValid && bubies.get(b.id) === b) {
            b.d.fw = before.fw;
            wear(before.look);
        }
    }
    if (saved) {
        b.showMood(Face.HAPPY, 40);
        b.voice("bubie.chirp_happy", 0.6);
        report(b);
    }
    return hit === "save" || hit === "close";
}

/** @param {Player} player @param {Bubie} b @param {string} hit @param {(look: Partial<typeof DEFAULT_LOOK>) => void} wear */
function lookTap(player, b, hit, wear) {
    const look = b.d.look;
    const swatch = /^(shell|cloth|glow|outfit)(\d+)$/.exec(hit);
    const step = /^(eyes|mouth)_(prev|next)$/.exec(hit);
    if (swatch) wear({ [swatch[1]]: Number(swatch[2]) });
    else if (step) {
        const n = step[1] === "eyes" ? EYES.length : MOUTHS.length, was = step[1] === "eyes" ? look.eyes : look.mouth;
        wear({ [step[1]]: (was + (step[2] === "next" ? 1 : n - 1)) % n });
    } else if (/^fw\d$/.test(hit)) {
        b.d.fw = Number(hit[2]);
        b.save();
        b.voice("bubie.chirp_idle", 0.6);
    } else if (hit === "hat") wear(look.outfit === 0 ? { hideHat: !look.hideHat } : { hatOver: !look.hatOver });
    else if (hit === "random") wear({ shell: rnd(SHELLS.length), cloth: rnd(CLOTHS.length), glow: rnd(GLOWS.length), eyes: rnd(EYES.length), mouth: rnd(MOUTHS.length) });
    else if (hit === "default") wear(DEFAULT_LOOK);
}
