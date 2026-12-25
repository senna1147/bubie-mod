// The items: the Bubie itself (new, or one that was packed up), the Clipboard, the Wireless Station, and the things
// a Bubie takes from its owner's hand (chips, drives, discs, redstone, a feather).
import { ItemStack } from "@minecraft/server";
import { areaOf, describe, largestSide } from "./area.js";
import { C, classOf } from "./blocks.js";
import { adopt, bubies, Bubie } from "./bubie.js";
import { cfg } from "./config.js";
import { CHIPS, CHIP_SLOTS, DRIVE_ITEMS, DRIVE_SLOTS, ENTITY, Face, ITEM, Job, JOB_KEYS, Mode, discSound } from "./const.js";
import { containerAt } from "./inv.js";
import { pet, snack } from "./behavior.js";
import { release } from "./claims.js";
import { countOn, forget, report } from "./registry.js";
import { ensureStation, nearestStation } from "./station.js";
import { blockAt, rnd, safe, sound, tr, trRaw } from "./util.js";

const I_DATA = "bubie:d", I_ENERGY = "bubie:energy", I_UID = "bubie:uid", I_CLIP = "bubie:clip", I_LINK = "bubie:link";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

// ------------------------------------------------------------------------------------------------- hands
/** The player's inventory. @param {Player} player */
export function inventoryOf(player) {
    return safe(() => player.getComponent("minecraft:inventory")?.container);
}

/** The stack in the player's hand right now. @param {Player} player @returns {ItemStack | undefined} */
export function heldItem(player) {
    const inv = inventoryOf(player);
    return inv ? safe(() => inv.getItem(player.selectedSlotIndex)) : undefined;
}

/** Replaces the stack in the player's hand. @param {Player} player @param {ItemStack | undefined} stack */
export function setHeldItem(player, stack) {
    const inv = inventoryOf(player);
    if (inv) safe(() => inv.setItem(player.selectedSlotIndex, stack));
}

/** @param {import("@minecraft/server").Player} player */
export function isCreative(player) {
    return safe(() => player.getGameMode() === "Creative", false);
}

/**
 * Takes one item off the stack in the player's hand (not in creative).
 * @param {Player} player
 * @param {string} typeId
 */
export function consumeHeld(player, typeId) {
    if (isCreative(player)) return;
    const stack = heldItem(player);
    if (!stack || stack.typeId !== typeId) return;
    if (stack.amount <= 1) setHeldItem(player, undefined);
    else {
        stack.amount -= 1;
        setHeldItem(player, stack);
    }
}

/**
 * Gives a stack to a player; what does not fit drops at their feet.
 * @param {Player} player
 * @param {ItemStack} stack
 */
export function giveTo(player, stack) {
    const inv = inventoryOf(player);
    const rest = inv ? safe(() => inv.addItem(stack), stack) : stack;
    if (rest) safe(() => player.dimension.spawnItem(rest, player.location));
}

// ------------------------------------------------------------------------------------------------- the Bubie item
/** What a packed-up Bubie's item remembers, or null for a brand new one. @param {ItemStack} stack */
export function bubieItemData(stack) {
    const raw = safe(() => stack.getDynamicProperty(I_DATA));
    if (typeof raw !== "string") return null;
    try {
        return { d: JSON.parse(raw), energy: Number(stack.getDynamicProperty(I_ENERGY) ?? 0) || 0, uid: String(stack.getDynamicProperty(I_UID) ?? "") };
    } catch {
        return null;
    }
}

/** The item a Bubie folds into: its settings, chips, drive, disc, fuel and battery go with it. @param {Bubie} b */
export function makeBubieItem(b) {
    const stack = new ItemStack(ITEM.BUBIE, 1);
    const d = { ...b.d, off: false };
    stack.setDynamicProperty(I_DATA, JSON.stringify(d));
    stack.setDynamicProperty(I_ENERGY, b.energy);
    stack.setDynamicProperty(I_UID, b.uid);
    const name = safe(() => b.e.nameTag, "");
    if (name) stack.nameTag = name;
    const lines = ["§6⏻ §7" + Math.round(b.energyFraction * 100) + "%"];
    if (b.d.job !== Job.NONE) lines.push("§7" + JOB_KEYS[b.d.job]);
    if (b.d.chips.length) lines.push("§7chips x " + b.d.chips.length);
    safe(() => stack.setLore(lines));
    return stack;
}

/** @type {Record<string, Vector3>} */
const FACE_STEP = {
    Up: { x: 0, y: 1, z: 0 }, Down: { x: 0, y: -1, z: 0 }, North: { x: 0, y: 0, z: -1 }, South: { x: 0, y: 0, z: 1 },
    East: { x: 1, y: 0, z: 0 }, West: { x: -1, y: 0, z: 0 },
};

/**
 * Switches a Bubie on where the player clicked. Returns a message for the player when it can't.
 * @param {Player} player @param {import("@minecraft/server").Block} block @param {string} face
 * @returns {import("@minecraft/server").RawMessage | null}
 */
export function placeBubie(player, block, face) {
    const stack = heldItem(player);
    if (!stack || stack.typeId !== ITEM.BUBIE) return null;
    const creative = isCreative(player);
    if (!creative && countOn(player.id) >= cfg.maxPerPlayer) return tr("bubie.message.limit", cfg.maxPerPlayer);
    const dim = block.dimension;
    let pos = block.location;
    if (classOf(block) !== C.PASS) {
        const step = FACE_STEP[face] ?? FACE_STEP.Up;
        pos = { x: pos.x + step.x, y: pos.y + step.y, z: pos.z + step.z };
    }
    const body = blockAt(dim, pos);
    if (!body || (classOf(body) !== C.PASS && classOf(body) !== C.WATER)) return tr("bubie.message.no_room");
    const at = { x: pos.x + 0.5, y: pos.y, z: pos.z + 0.5 };
    const entity = safe(() => dim.spawnEntity(ENTITY.BUBIE, at));
    if (!entity) return tr("bubie.message.no_room");
    safe(() => entity.setRotation({ x: 0, y: player.getRotation().y + 180 }));
    const data = bubieItemData(stack);
    const b = adopt(entity);
    if (data) {
        // the same Bubie as before it was packed up: its identity, settings and battery come back with it
        if (data.uid) {
            b.uid = data.uid;
            entity.setDynamicProperty("bubie:uid", data.uid);
        }
        b.applyData({ ...data.d, off: false });
        b.energy = Math.max(0, Math.min(b.maxEnergy, data.energy));
    } else {
        b.setEnergy(12000); // a new Bubie comes with two redstone's worth
        b.d.fw = rnd(4);
        b.save();
    }
    b.setOwner(player);
    if (stack.nameTag) entity.nameTag = stack.nameTag;
    b.saveEnergy();
    b.syncState();
    b.startBoot(); // the screen powers on like an old TV
    if (!b.d.home) {
        const station = block.typeId === ITEM.STATION ? block.location : nearestStation(dim, pos);
        if (station) b.setHome([station.x, station.y, station.z]);
    }
    b.showMood(Face.HAPPY, 60);
    report(b);
    if (!creative || data) setHeldItem(player, undefined);
    return null;
}

/**
 * Folds a Bubie into its item. Its cargo and tool go to the player (the item cannot carry them on Bedrock); what
 * does not fit drops at the Bubie's feet.
 * @param {Bubie} b @param {Player} player
 */
export function packUp(b, player) {
    const e = b.e;
    if (!e.isValid) return;
    const inv = b.inv;
    if (inv) {
        for (let i = 0; i < inv.size; i++) {
            const it = inv.getItem(i);
            if (!it) continue;
            inv.setItem(i, undefined);
            const mine = inventoryOf(player);
            const rest = mine ? safe(() => mine.addItem(it), it) : it;
            if (rest) safe(() => e.dimension.spawnItem(rest, e.location));
        }
    }
    b.stopDj();
    b.mover.stop();
    b.runner.reset();
    safe(() => release(e.dimension.id, b.id));
    giveTo(player, makeBubieItem(b));
    sound(e.dimension, "bubie.pack_up", e.location, 0.75, 1);
    forget(b.owner, b.uid);
    bubies.delete(b.id);
    safe(() => e.remove());
}

// ------------------------------------------------------------------------------------------------- from the hand
/**
 * What a Bubie does with the item its owner taps it with. Returns true when it took the tap (no menu then).
 * @param {Bubie} b @param {Player} player @param {ItemStack | undefined} held
 * @param {(player: Player, msg: import("@minecraft/server").RawMessage | string) => void} say
 * @param {(player: Player, id: string) => void} grant
 */
export function useItemOn(b, player, held, say, grant) {
    if (!held) return false;
    const id = held.typeId;
    if (id === ITEM.CLIPBOARD) {
        applyClipboard(b, player, held, say);
        return true;
    }
    if (b.d.off) return false;
    if (id.startsWith("bubie:chip_")) {
        const chip = id.slice("bubie:chip_".length);
        if (!CHIPS.includes(chip)) return false;
        if (!b.installChip(chip)) {
            say(player, tr("bubie.message.chips_full"));
            return true;
        }
        consumeHeld(player, id);
        b.showMood(Face.HAPPY, 40);
        sound(b.e.dimension, "bubie.chip_install", b.e.location, 0.75, 1);
        if (b.d.chips.length >= CHIP_SLOTS) grant(player, "overclocked");
        return true;
    }
    if (id === ITEM.HDD || id === ITEM.SSD) {
        const drive = id === ITEM.SSD ? "ssd" : "hdd";
        if (b.d.drive === drive) return true;
        const old = DRIVE_ITEMS[b.d.drive];
        consumeHeld(player, id);
        b.d.drive = drive;
        b.save();
        b.storageVersion++;
        if (old && !isCreative(player)) giveTo(player, new ItemStack(old, 1));
        b.showMood(Face.HAPPY, 40);
        sound(b.e.dimension, "bubie.chip_install", b.e.location, 0.75, 0.9);
        say(player, tr("item.bubie.drive.capacity", DRIVE_SLOTS[drive]));
        return true;
    }
    if (discSound(id)) {
        const old = b.d.disc;
        consumeHeld(player, id);
        b.stopDj();
        b.d.disc = id;
        b.save();
        if (old && !isCreative(player)) giveTo(player, new ItemStack(old, 1));
        if (b.playDj()) grant(player, "party_time");
        return true;
    }
    const dust = Bubie.fuelDust(id);
    if (dust > 0 && cfg.requireEnergy) {
        if (!snack(b, dust * cfg.redstoneEnergy)) {
            say(player, trRaw("bubie.message.battery_full", [b.name]));
            return true;
        }
        consumeHeld(player, id);
        const at = player.location;
        b.lookAt({ x: at.x, y: at.y + 1.2, z: at.z });
        say(player, trRaw("bubie.message.recharged", [b.name, Math.round(b.energyFraction * 100) + "%"]));
        grant(player, "first_snack");
        report(b);
        return true;
    }
    if (id === "minecraft:feather") {
        if (pet(b, player)) grant(player, "good_boy");
        return true;
    }
    return false;
}

// ------------------------------------------------------------------------------------------------- the Clipboard
/**
 * @typedef {{a: number[] | null, b: number[] | null, chest: number[] | null, home: number[] | null, dim: string}} Selection
 */

/** @param {ItemStack | undefined} stack @returns {Selection} */
export function readClipboard(stack) {
    const empty = { a: null, b: null, chest: null, home: null, dim: "" };
    const raw = stack ? safe(() => stack.getDynamicProperty(I_CLIP)) : undefined;
    if (typeof raw !== "string") return empty;
    try {
        return { ...empty, ...JSON.parse(raw) };
    } catch {
        return empty;
    }
}

/**
 * Writes the selection onto the Clipboard in the player's hand.
 * @param {Player} player
 * @param {Selection | null} s
 */
function writeClipboard(player, s) {
    const stack = heldItem(player);
    if (!stack || stack.typeId !== ITEM.CLIPBOARD) return;
    const nothing = !s || (!s.a && !s.b && !s.chest && !s.home);
    stack.setDynamicProperty(I_CLIP, nothing ? undefined : JSON.stringify(s));
    /** @type {string[]} */
    const lines = [];
    if (s && !nothing) {
        if (s.a && s.b) lines.push("§6▦ " + describe(areaOf(v(s.a), v(s.b))));
        else if (s.a) lines.push("§6▦ " + s.a.join(" ") + " ...");
        if (s.chest) lines.push("§7▣ " + s.chest.join(" "));
        if (s.home) lines.push("§7⌂ " + s.home.join(" "));
    }
    safe(() => stack.setLore(lines));
    setHeldItem(player, stack);
}

/** @param {number[]} a */
const v = (a) => ({ x: a[0], y: a[1], z: a[2] });

/**
 * The Clipboard was used on a block: a container is where the items go, a Station is home, anything else is a corner
 * of the work area (the first, then the second).
 * @param {Player} player @param {import("@minecraft/server").Block} block
 * @param {(player: Player, msg: import("@minecraft/server").RawMessage | string) => void} say
 */
export function clipboardOnBlock(player, block, say) {
    const dim = block.dimension;
    const pos = block.location;
    const p = [pos.x, pos.y, pos.z];
    let s = readClipboard(heldItem(player));
    if (s.dim !== dim.id) s = { a: null, b: null, chest: null, home: null, dim: dim.id };
    if (block.typeId === ITEM.STATION) {
        ensureStation(dim, pos);
        s.home = p;
        say(player, tr("bubie.clipboard.home", pos.x, pos.y, pos.z));
    } else if (containerAt(dim, pos)) {
        s.chest = p;
        say(player, tr("bubie.clipboard.chest", pos.x, pos.y, pos.z));
    } else if (!s.a || s.b) {
        s.a = p;
        s.b = null;
        say(player, tr("bubie.clipboard.corner_a", pos.x, pos.y, pos.z));
    } else {
        s.b = p;
        say(player, tr("bubie.clipboard.corner_b", describe(areaOf(v(s.a), v(s.b)))));
    }
    writeClipboard(player, s);
    safe(() => player.playSound("item.book.page_turn", { volume: 0.6, pitch: 1.2 }));
}

/**
 * @param {Player} player
 * @param {(player: import("@minecraft/server").Player, msg: import("@minecraft/server").RawMessage | string) => void} say
 */
export function clearClipboard(player, say) {
    writeClipboard(player, null);
    say(player, tr("bubie.clipboard.cleared"));
}

/**
 * The Clipboard was used on a Bubie: it takes the area, chest and home written on it (and starts working).
 * @param {Bubie} b @param {Player} player @param {ItemStack} stack
 * @param {(player: import("@minecraft/server").Player, msg: import("@minecraft/server").RawMessage | string) => void} say
 */
export function applyClipboard(b, player, stack, say) {
    const s = readClipboard(stack);
    const area = s.a && s.b ? areaOf(v(s.a), v(s.b)) : null;
    if (s.dim !== b.e.dimension.id || (!area && !s.chest && !s.home)) {
        say(player, tr("bubie.clipboard.empty"));
        return;
    }
    if (area && largestSide(area) > b.maxAreaSide) {
        say(player, tr("bubie.clipboard.too_big", describe(area), b.maxAreaSide));
        return;
    }
    if (area) b.setArea([area.min.x, area.min.y, area.min.z, area.max.x, area.max.y, area.max.z]);
    if (s.chest) b.setChest(s.chest);
    if (s.home) b.setHome(s.home);
    // a Bubie without a job keeps following or staying: the area waits for the job chosen in its menu
    if ((area || s.home) && b.d.job !== Job.NONE && !b.d.off) b.setMode(Mode.WORK);
    b.showMood(Face.HAPPY, 40);
    b.voice("bubie.chirp_happy", 0.7);
    say(player, trRaw("bubie.clipboard.applied", [b.name, { translate: "bubie.job." + JOB_KEYS[b.d.job] }]));
    report(b);
}

// ------------------------------------------------------------------------------------------------- Wireless Station
/**
 * The Station a handheld is linked to.
 * @param {ItemStack | undefined} stack
 * @returns {{dim: string, pos: Vector3} | null}
 */
export function readLink(stack) {
    const raw = stack ? safe(() => stack.getDynamicProperty(I_LINK)) : undefined;
    if (typeof raw !== "string") return null;
    try {
        const o = JSON.parse(raw);
        return typeof o.dim === "string" && Array.isArray(o.p) ? { dim: o.dim, pos: v(o.p) } : null;
    } catch {
        return null;
    }
}

/**
 * Links the Wireless Station in the player's hand to a Station.
 * @param {Player} player
 * @param {string} dimId
 * @param {import("@minecraft/server").Vector3} pos
 * @param {(player: import("@minecraft/server").Player, msg: import("@minecraft/server").RawMessage | string) => void} say
 */
export function linkTracker(player, dimId, pos, say) {
    const stack = heldItem(player);
    if (!stack || stack.typeId !== ITEM.TRACKER) return;
    stack.setDynamicProperty(I_LINK, JSON.stringify({ dim: dimId, p: [pos.x, pos.y, pos.z] }));
    safe(() => stack.setLore(["§6⌂ " + pos.x + " " + pos.y + " " + pos.z]));
    setHeldItem(player, stack);
    say(player, tr("bubie.wireless.linked", pos.x, pos.y, pos.z));
    safe(() => player.playSound("bubie.chip_install", { volume: 0.65, pitch: 1.05 }));
}
