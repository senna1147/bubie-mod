// The Items tab: moving things between the Bubie and its owner by tapping. A script cannot open a chest screen, so the
// slots are drawn and the moves happen here: tap an item to pick it, tap a slot to put it there.
import { ItemStack } from "@minecraft/server";
import { Bubie } from "./bubie.js";
import { CHIP_SLOTS, CHIPS, DRIVE_ITEMS, FUEL_TANK_MAX, ITEM } from "./const.js";
import { BLOCK_IDS, ITEM_TEXTURES, PLAIN_TEXTURES } from "./icons.js";
import { giveTo, inventoryOf } from "./items.js";
import { safe, sound } from "./util.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Container} Container */
/**
 * What the player picked: the slot it is in, what it was then, and how many of it to move.
 * @typedef {{ref: string, typeId: string, amount: number}} Pick
 */

const OWN = "textures/bubie/", UNKNOWN = OWN + "ui2/unknown";

/** The picture of an item: a texture, or for a block the number the game draws it from. @param {string} typeId */
export function iconOf(typeId) {
    if (typeId.startsWith("bubie:")) {
        return typeId === ITEM.STATION ? OWN + "ui2/station" : OWN + "items/" + typeId.slice(6);
    }
    if (!typeId.startsWith("minecraft:")) return UNKNOWN;
    const name = typeId.slice(10);
    if (Object.hasOwn(ITEM_TEXTURES, name)) return "textures/items/" + ITEM_TEXTURES[name];
    if (PLAIN_TEXTURES.has(name)) return "textures/items/" + name;
    if (Object.hasOwn(BLOCK_IDS, name)) return String(BLOCK_IDS[name] * 65536);
    return UNKNOWN;
}

/**
 * The real container slot behind a drawn one, or null for the ones that are only drawn (fuel, drive, chips).
 * s0-s35 is the Bubie's storage, p0-p26 the player's inventory, p27-p35 the hotbar.
 * @param {Bubie} b @param {Player} player @param {string} ref
 * @returns {{box: Container, slot: number} | null}
 */
function place(b, player, ref) {
    const n = Number(ref.slice(1));
    if (ref === "tool") return b.inv ? { box: b.inv, slot: b.toolSlot } : null;
    if (/^s\d+$/.test(ref)) return b.inv && n < b.cap ? { box: b.inv, slot: n } : null;
    if (/^p\d+$/.test(ref)) {
        const box = inventoryOf(player);
        return box ? { box, slot: n < 27 ? n + 9 : n - 27 } : null;
    }
    return null;
}

/** What a drawn slot shows. @param {Bubie} b @param {Player} player @param {string} ref @returns {ItemStack | undefined} */
export function itemAt(b, player, ref) {
    if (ref === "fuel") return b.d.fuel > 0 ? new ItemStack("minecraft:redstone", Math.min(64, b.d.fuel)) : undefined;
    if (ref === "drive") return DRIVE_ITEMS[b.d.drive] ? new ItemStack(DRIVE_ITEMS[b.d.drive], 1) : undefined;
    if (/^c\d$/.test(ref)) {
        const chip = b.d.chips[Number(ref[1])];
        return chip ? new ItemStack("bubie:chip_" + chip, 1) : undefined;
    }
    const at = place(b, player, ref);
    return at ? safe(() => at.box.getItem(at.slot)) : undefined;
}

/** The number on a slot. @param {Bubie} b @param {string} ref @param {ItemStack | undefined} stack */
export function countAt(b, ref, stack) {
    if (!stack) return "";
    if (ref === "fuel") return String(b.d.fuel);
    return stack.amount > 1 ? String(stack.amount) : "";
}

/** The amounts tapping a picked item again goes through: all, half, one. @param {Pick} pick @param {number} all */
function nextAmount(pick, all) {
    const half = Math.ceil(all / 2);
    if (pick.amount >= all && half < all) return half;
    return pick.amount > 1 ? 1 : 0;
}

/**
 * A tap on a slot. Returns what is picked afterwards, or "no" when the item does not go there.
 * @param {Bubie} b @param {Player} player @param {Pick | null} pick @param {string} ref
 * @returns {Pick | null | "no" | "drive_busy"}
 */
export function tapSlot(b, player, pick, ref) {
    const here = itemAt(b, player, ref);
    /** @returns {Pick | null} */
    const take = () => (here && here.lockMode === "none" ? { ref, typeId: here.typeId, amount: here.amount } : null);
    // the Bubie keeps working while its menu is open: what was picked may be gone by now
    const from = pick ? itemAt(b, player, pick.ref) : undefined;
    if (!pick || !from || from.typeId !== pick.typeId) return take();
    if (pick.ref === ref) {
        const amount = nextAmount(pick, from.amount);
        return amount > 0 ? { ...pick, amount } : null;
    }
    const amount = Math.min(pick.amount, from.amount);
    const done = move(b, player, pick.ref, from, amount, ref, here);
    if (done === true) {
        b.storageVersion++;
        b.refreshHand();
        b.save();
        return null;
    }
    if (done) return done;
    // it does not fit there: a tap on another item picks that one instead
    return here && !special(ref) ? take() : "no";
}

/** @param {string} ref */
const special = (ref) => ref === "tool" || ref === "fuel" || ref === "drive" || ref[0] === "c";

/**
 * @param {Bubie} b @param {Player} player @param {string} fromRef @param {ItemStack} from @param {number} amount
 * @param {string} toRef @param {ItemStack | undefined} there
 * @returns {boolean | "drive_busy"}
 */
function move(b, player, fromRef, from, amount, toRef, there) {
    const source = place(b, player, fromRef);
    /** Takes n of the item away from where it was. @param {number} n */
    const spend = (n) => {
        if (!source) return;
        if (n >= from.amount) source.box.setItem(source.slot, undefined);
        else {
            from.amount -= n;
            source.box.setItem(source.slot, from);
        }
    };
    /** Puts back what came out of a slot that got something new. @param {ItemStack} old */
    const putBack = (old) => {
        if (source && !source.box.getItem(source.slot)) source.box.setItem(source.slot, old);
        else giveTo(player, old);
    };

    // ---- into the slots that are only drawn
    if (toRef === "fuel") {
        const dust = Bubie.fuelDust(from.typeId);
        if (!source || !dust) return false;
        const n = Math.min(amount, Math.floor((FUEL_TANK_MAX - b.d.fuel) / dust));
        if (n <= 0) return false;
        spend(n);
        b.d.fuel += n * dust;
        b.voice("bubie.charge", 0.6);
        return true;
    }
    if (toRef === "drive") {
        const drive = Object.keys(DRIVE_ITEMS).find((k) => DRIVE_ITEMS[k] === from.typeId);
        if (!source || !drive || drive === b.d.drive) return false;
        spend(1);
        b.d.drive = drive;
        if (there) putBack(there);
        sound(b.e.dimension, "bubie.chip_install", b.e.location, 0.75, 0.9);
        return true;
    }
    if (/^c\d$/.test(toRef)) {
        const chip = from.typeId.startsWith("bubie:chip_") ? from.typeId.slice(11) : "";
        if (!source || !CHIPS.includes(chip)) return false;
        const at = Number(toRef[1]);
        spend(1);
        if (there) {
            b.d.chips[at] = chip;
            putBack(there);
        } else if (b.d.chips.length < CHIP_SLOTS) b.d.chips.push(chip);
        b.runner.reset();
        sound(b.e.dimension, "bubie.chip_install", b.e.location, 0.75, 1);
        return true;
    }

    // ---- into a real slot
    const dest = place(b, player, toRef);
    if (!dest) return false;
    if (toRef === "tool" && from.typeId.startsWith("bubie:")) return false;
    if (!source) {
        // out of the tank, the drive or a chip slot
        const room = !there ? from.maxAmount : there.isStackableWith(from) ? there.maxAmount - there.amount : 0;
        const n = Math.min(amount, room);
        if (n <= 0 || toRef === "tool") return false;
        if (fromRef === "drive") {
            // without a drive there is no storage: nothing may be left in it, and the drive cannot go into itself
            if (b.hasStoredItems || toRef[0] === "s") return "drive_busy";
            b.d.drive = "";
        } else if (fromRef === "fuel") b.d.fuel -= n;
        else {
            b.d.chips.splice(Number(fromRef[1]), 1);
            b.runner.reset();
        }
        from.amount = there ? there.amount + n : n;
        dest.box.setItem(dest.slot, from);
        return true;
    }
    if (there && there.lockMode !== "none") return false;
    if (there && there.isStackableWith(from)) {
        const n = Math.min(amount, there.maxAmount - there.amount);
        if (n > 0) {
            there.amount += n;
            dest.box.setItem(dest.slot, there);
            spend(n);
            return true;
        }
    }
    if (amount >= from.amount) {
        // all of it: the two slots change places
        if (there && fromRef === "tool" && there.typeId.startsWith("bubie:")) return false;
        source.box.swapItems(source.slot, dest.slot, dest.box);
        return true;
    }
    if (there) return false;
    const part = from.clone();
    part.amount = amount;
    dest.box.setItem(dest.slot, part);
    spend(amount);
    return true;
}
