// Containers: a Bubie's chest, a Station's storage, and the moves between them and its cargo.
import { ItemStack, MolangVariableMap, world } from "@minecraft/server";
import { debrisColor, hardness, isFurnace, oreXp, soundGroup, toolInfo } from "./blocks.js";
import { ITEM } from "./const.js";
import { ensureStation } from "./station.js";
import { blockAt, centerOf, safe, sound } from "./util.js";

/**
 * The item container at a block: a chest, barrel, hopper, furnace... or a Bubie Station (whose storage lives in the
 * core entity inside the block). Undefined when there is none or the chunk is not loaded.
 * @param {import("@minecraft/server").Dimension} dim
 * @returns {import("@minecraft/server").Container | undefined}
 * @param {import("@minecraft/server").Vector3} pos
 */
export function containerAt(dim, pos) {
    const block = blockAt(dim, pos);
    if (!block) return undefined;
    if (block.typeId === ITEM.STATION) return safe(() => ensureStation(dim, pos)?.e.getComponent("minecraft:inventory")?.container);
    return safe(() => block.getComponent("minecraft:inventory")?.container);
}

/**
 * Slots of a container a Bubie may take from: a furnace gives its output only, like a hopper under it.
 * @param {string} typeId
 * @param {import("@minecraft/server").Container} container
 */
export function takeSlots(typeId, container) {
    if (isFurnace(typeId)) return [2];
    const out = [];
    for (let i = 0; i < container.size; i++) out.push(i);
    return out;
}

/** @param {ItemStack | undefined} stack */
export function isWorn(stack) {
    const d = safe(() => stack?.getComponent("minecraft:durability"));
    return !!d && d.maxDurability - d.damage <= 2;
}

/** @param {ItemStack | undefined} stack */
export function efficiencyOf(stack) {
    return safe(() => stack?.getComponent("minecraft:enchantable")?.getEnchantment("efficiency")?.level, 0) ?? 0;
}

/** @param {ItemStack | undefined} stack @param {string} id */
export function enchantLevel(stack, id) {
    return safe(() => stack?.getComponent("minecraft:enchantable")?.getEnchantment(id)?.level, 0) ?? 0;
}

/** A digging or mining tool with durability left. @param {ItemStack | undefined} stack */
export function isUsableTool(stack) {
    return !!stack && !!toolInfo(stack.typeId) && !isWorn(stack);
}

/**
 * Wears a tool by one use (Unbreaking gives it a chance to be spared). Returns the stack to put back, or undefined
 * when it broke. @param {ItemStack} stack
 */
export function wearTool(stack) {
    const d = safe(() => stack.getComponent("minecraft:durability"));
    if (!d) return stack;
    const unbreaking = enchantLevel(stack, "unbreaking");
    if (unbreaking > 0 && Math.random() >= 1 / (unbreaking + 1)) return stack;
    if (d.damage + 1 >= d.maxDurability) return undefined;
    d.damage += 1;
    return stack;
}

/** Made on first use: the game does not let scripts make one while they are still loading. */
/** @type {MolangVariableMap | undefined} */
let debrisVars;

/**
 * Breaks a block the way a player with this tool would: its drops go straight into the Bubie's cargo (no items
 * left lying about for the game to track), the tool wears, ores give their experience.
 * @param {import("./bubie.js").Bubie} b @param {import("@minecraft/server").Block} block
 * @param {boolean} useTool whether the tool in its tool slot does the breaking
 */
export function breakBlock(b, block, useTool = true) {
    const typeId = block.typeId;
    const dim = block.dimension;
    const at = centerOf(block.location);
    const inv = b.inv;
    let tool = useTool ? b.tool : undefined;
    if (tool && isWorn(tool)) tool = undefined;
    /** @type {ItemStack[] | undefined} */
    let drops;
    try {
        drops = world.getLootTableManager().generateLootFromBlock(block, tool);
    } catch {
        drops = undefined;
    }
    if (drops === undefined) {
        const self = safe(() => block.getItemStack(1));
        drops = self ? [self] : [];
    }
    try {
        block.setType("minecraft:air");
    } catch {
        return false;
    }
    if (b.watched) {
        sound(dim, "dig." + soundGroup(typeId), at, 0.8, 0.9);
        try {
            debrisVars ??= new MolangVariableMap();
            debrisVars.setColorRGB("variable.color", debrisColor(typeId));
            dim.spawnParticle("bubie:debris", at, debrisVars);
        } catch {
            // nothing to draw
        }
    }
    const silk = drops.some((d) => d.typeId === typeId);
    const xp = silk ? 0 : oreXp(typeId);
    if (xp > 0) b.d.xp = Math.min(100000, (b.d.xp ?? 0) + xp); // kept for its owner (see behavior.js)
    if (tool && inv && hardness(typeId) > 0) {
        const worn = wearTool(tool);
        inv.setItem(b.toolSlot, worn);
        if (!worn) {
            sound(dim, "random.break", at, 0.8, 1);
            b.refreshHand();
        }
    }
    for (const d of drops) b.give(b.processed(d));
    return true;
}

/**
 * Moves what a Bubie carries into a container, keeping back what its job needs (seeds, saplings, filler, tools).
 * @param {import("./bubie.js").Bubie} b @param {import("@minecraft/server").Container} target
 * @param {(stack: ItemStack) => number} keep how many of this item to keep
 * @returns {boolean} true when the container was too full to take the rest
 */
export function depositInto(b, target, keep) {
    const inv = b.inv;
    if (!inv) return false;
    /** @type {Map<string, number>} */
    const kept = new Map();
    let leftover = false;
    for (let i = 0; i < b.cap; i++) {
        const stack = inv.getItem(i);
        if (!stack) continue;
        const already = kept.get(stack.typeId) ?? 0;
        const keepHere = Math.max(0, Math.min(stack.amount, keep(stack) - already));
        kept.set(stack.typeId, already + keepHere);
        const move = stack.amount - keepHere;
        if (move <= 0) continue;
        const out = stack.clone();
        out.amount = move;
        const rest = safe(() => target.addItem(out), out);
        const moved = move - (rest ? rest.amount : 0);
        if (moved <= 0) {
            leftover = true;
            continue;
        }
        const remain = stack.amount - moved;
        if (remain <= 0) inv.setItem(i, undefined);
        else {
            stack.amount = remain;
            inv.setItem(i, stack);
        }
        if (rest) leftover = true;
        b.storageVersion++;
    }
    return leftover;
}

/** Whether a container has nothing in it. @param {import("@minecraft/server").Container} c */
export function isEmptyContainer(c) {
    return c.emptySlotsCount === c.size;
}

/**
 * How many more of this item a container could take.
 * @param {import("@minecraft/server").Container} c
 * @param {ItemStack} stack
 */
export function roomFor(c, stack) {
    let room = c.emptySlotsCount * stack.maxAmount;
    if (stack.maxAmount > 1) {
        for (let i = 0; i < c.size; i++) {
            const it = c.getItem(i);
            if (it && it.amount < it.maxAmount && it.isStackableWith(stack)) room += it.maxAmount - it.amount;
        }
    }
    return room;
}

/**
 * Whether a container already holds this kind of item.
 * @param {import("@minecraft/server").Container} c
 * @param {string} typeId
 */
export function holdsType(c, typeId) {
    for (let i = 0; i < c.size; i++) {
        const it = c.getItem(i);
        if (it && it.typeId === typeId) return true;
    }
    return false;
}
