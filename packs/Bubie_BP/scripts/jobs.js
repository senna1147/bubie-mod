// The jobs (job/*.java). A job says what its targets are and does the work on one the runner has walked to; the
// runner (runner.js) owns the loop: seek, move, work, deposit.
import { boxSound } from "./boxsound.js";
import { BlockPermutation, ItemStack, world } from "@minecraft/server";
import { contains, sizeX, sizeY, sizeZ } from "./area.js";
import {
    CONTAINER_TYPES, isAirType, isBlockEntity, isDirt, isFiller, isLeaves, isLiquidType, isLog, isOre, isPlanksLike,
    isSand, isSapling, isStoneGround, isUnbreakable, saplingFor, C, classOf,
} from "./blocks.js";
import { takenByOther } from "./claims.js";
import { CourierMode, DigFilter, ENTITY, Face, ITEM, Job, MineMode, Status } from "./const.js";
import { breakBlock, containerAt, holdsType, isEmptyContainer, isWorn, roomFor, takeSlots, wearTool } from "./inv.js";
import { Scanner, logTypes, oreTypes } from "./scan.js";
import { blockAt, centerOf, distSq, key, now, safe, sameBlock, sound, DIRS4, DIRS6 } from "./util.js";

/** Returned by next() when there is no work right now (null means: still looking). */
export const NOTHING = "nothing";

/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("@minecraft/server").Block} Block */

const AIR = "minecraft:air";

export class JobBase {
    /** @param {import("./bubie.js").Bubie} b @param {import("./area.js").Area} area */
    constructor(b, area) {
        this.b = b;
        this.area = area;
        this.dim = b.e.dimension;
        this.scanner = new Scanner(area, this.layered);
        /** Blocks around a claimed target that other Bubies leave alone (a whole tree for the lumberjack). */
        this.claimRadius = 0;
    }

    /** Layered jobs clear the area from the top down, a layer at a time, and are DONE at the bottom. */
    get layered() { return false; }
    /** Whether the job walks to loose items in the area and picks them up between blocks. */
    get collectsItems() { return true; }
    /** Jobs that move items between containers or tend animals: no breaking, the work is done on arrival. */
    get instant() { return false; }
    /** Whether to plug water and lava next to a block before breaking it (not for farms and trees). */
    get plugsFluids() { return true; }
    /** Whether this job keeps usable tools in its cargo when unloading (so it can swap them itself). */
    get keepsTools() { return false; }

    /** Finished for good (the area dug out, the tunnel done). */
    isDone() { return this.layered && this.scanner.finished; }
    /**
     * How much longer than one block this target takes (a whole tree counts its logs).
     * @param {import("@minecraft/server").Vector3} _pos
     */
    effort(_pos) { return 1; }
    /** How many of this item to keep when unloading at the chest. @param {ItemStack} _stack */
    keep(_stack) { return 0; }
    /** Right-click instead of breaking (berry bushes): no tool, no fluid checks. @param {Block} _block */
    isHarvest(_block) { return false; }
    /**
     * Blocks this job must leave in place (the quarry's stairs).
     * @param {import("@minecraft/server").Vector3} _pos
     */
    isProtected(_pos) { return false; }
    /** @param {Block} _block @returns {boolean} */
    isTarget(_block) { return false; }
    /** @param {import("./runner.js").Runner} _runner @returns {Vector3 | null | "nothing"} */
    next(_runner) { return NOTHING; }

    /**
     * Does the work on a reached target: true done, false refused (the target is skipped for a while), "more" when
     * it wants another turn (a tree comes down a few logs at a time).
     * @param {Block} block @returns {boolean | "more"}
     */
    perform(block) {
        return breakBlock(this.b, block);
    }

    /**
     * Looks at the next tile of the area for blocks matching the filter and returns the best target among them.
     * @param {import("./runner.js").Runner} runner
     * @param {import("@minecraft/server").BlockFilter} filter
     * @param {number} count how many of the nearest matches to consider
     * @param {(pos: Vector3) => Vector3 | null} accept turns a match into a target (or rejects it)
     * @returns {Vector3 | null | "nothing"}
     */
    scanFor(runner, filter, count, accept, scanner = this.scanner) {
        if (scanner.finished) return NOTHING; // dug to the bottom: nothing more to look for
        const here = this.b.e.location;
        const t = now();
        let list = scanner.cache;
        let fresh = false;
        const tile = scanner.i;
        if (list.length === 0 || t - scanner.cacheAt > 200) {
            // nothing remembered (or it is old news): one native block search over the next piece of the area
            const found = scanner.scanTile(this.dim, filter, here, count);
            if (found === null) return null;
            list = scanner.cache = found;
            scanner.cacheAt = t;
            fresh = true;
        }
        /** @type {Vector3 | null} */
        let best = null;
        let bestD = Infinity, any = false;
        for (let i = list.length - 1; i >= 0; i--) {
            const target = accept(list[i]);
            if (!target) {
                list.splice(i, 1); // done already, or never was one
                continue;
            }
            any = true;
            if (runner.blacklisted(target) || takenByOther(this.dim.id, target, this.b.id, this.claimRadius)) continue;
            let d = distSq(centerOf(target), here);
            if (this.layered) d -= target.y * 4096; // finish the higher blocks first
            if (d < bestD) {
                bestD = d;
                best = target;
            }
        }
        if (any) scanner.sawAny = true;
        if (best) {
            scanner.emptyRun = 0;
            if (fresh) scanner.i = tile; // more where that came from: look at the same piece again next time
            return best;
        }
        scanner.cache = [];
        if (!fresh) return null; // what it remembered is gone: look again
        if (!scanner.passDone(false)) return null; // more pieces to look at
        const sawAny = scanner.sawAny;
        scanner.emptyRun = 0;
        scanner.sawAny = false;
        if (this.layered && !sawAny) return scanner.nextLayer() ? null : NOTHING;
        return NOTHING; // nothing it can take right now: the runner rests and asks again
    }
}

// ------------------------------------------------------------------------------------------------- Lumberjack
const MAX_LOGS = 256;

export class LumberJob extends JobBase {
    /** @param {import("./bubie.js").Bubie} b @param {import("./area.js").Area} area */
    constructor(b, area) {
        super(b, area);
        this.claimRadius = 2;
        /** @type {Map<string, {at: number, logs: Vector3[] | null}>} */ this.trees = new Map();
        /** @type {{base: string, logs: Vector3[], ground: Vector3[], sapling: string | undefined, any: boolean} | null} */ this.felling = null;
    }

    get plugsFluids() { return false; }
    get keepsTools() { return true; }
    /** @param {import("@minecraft/server").ItemStack} stack */
    keep(stack) { return isSapling(stack.typeId) ? 16 : 0; }

    /** @param {import("./runner.js").Runner} runner */
    next(runner) {
        return this.scanFor(runner, { includeTypes: logTypes() }, 24, (p) => {
            // any log of a tree leads to its foot
            let base = p;
            for (let i = 0; i < 40; i++) {
                const below = blockAt(this.dim, { x: base.x, y: base.y - 1, z: base.z });
                if (!below || !isLog(below.typeId)) break;
                base = { x: base.x, y: base.y - 1, z: base.z };
            }
            if (!contains(this.area, base)) return null;
            const block = blockAt(this.dim, base);
            return block && this.isTarget(block) ? base : null;
        });
    }

    /** @param {Block} block */
    isTarget(block) {
        if (!isLog(block.typeId)) return false;
        const below = block.below();
        if (!below || isLog(below.typeId)) return false;
        if (!isDirt(below.typeId) && !isStoneGround(below.typeId) && !isSand(below.typeId)) return false;
        return this.tree(block.location) !== null;
    }

    /** @param {import("@minecraft/server").Vector3} pos */
    effort(pos) {
        const logs = this.tree(pos);
        return logs ? Math.min(8, 1 + 0.2 * (logs.length - 1)) : 1;
    }

    /**
     * All logs of the natural tree standing on base, top first; null if it isn't one. Log cabins are safe: a "tree"
     * without natural leaves, or touching planks, glass, doors or a container, is left alone.
     * @returns {Vector3[] | null}
     * @param {import("@minecraft/server").Vector3} base
     */
    tree(base) {
        const k = key(base), t = now();
        const cached = this.trees.get(k);
        if (cached && t - cached.at < 100) return cached.logs;
        const logs = this.findTree(base);
        if (this.trees.size > 64) this.trees.clear();
        this.trees.set(k, { at: t, logs });
        return logs;
    }

    /** @param {import("@minecraft/server").Vector3} base */
    findTree(base) {
        const dim = this.dim;
        const seen = new Set([key(base)]);
        const queue = [base];
        /** @type {Vector3[]} */ const logs = [];
        let leaves = false;
        while (queue.length) {
            const pos = /** @type {Vector3} */ (queue.shift());
            logs.push(pos);
            if (logs.length > MAX_LOGS) return null;
            for (let dx = -1; dx <= 1; dx++) {
                for (let dy = 0; dy <= 1; dy++) {
                    for (let dz = -1; dz <= 1; dz++) {
                        if (dx === 0 && dy === 0 && dz === 0) continue;
                        const n = { x: pos.x + dx, y: pos.y + dy, z: pos.z + dz };
                        if (Math.abs(n.x - base.x) > 12 || Math.abs(n.z - base.z) > 12) continue;
                        const nk = key(n);
                        if (seen.has(nk)) continue;
                        seen.add(nk);
                        const block = blockAt(dim, n);
                        if (!block) continue;
                        const id = block.typeId;
                        if (isLog(id)) queue.push(n);
                        else if (!leaves && isLeaves(id) && !safe(() => block.permutation.getState("persistent_bit"), false)) leaves = true;
                    }
                }
            }
            for (const d of DIRS6) {
                const side = blockAt(dim, { x: pos.x + d.x, y: pos.y + d.y, z: pos.z + d.z });
                if (side && (isPlanksLike(side.typeId) || isBlockEntity(side.typeId))) return null; // built by someone
            }
        }
        if (!leaves) return null;
        logs.sort((a, b) => b.y - a.y);
        return logs;
    }

    /**
     * Fells the tree a few logs per turn, then plants a sapling of the same wood where the trunk stood.
     * @param {import("@minecraft/server").Block} block
     */
    perform(block) {
        const b = this.b;
        if (this.felling && this.felling.base !== key(block.location)) this.felling = null;
        if (!this.felling) {
            const base = block.location;
            const logs = this.findTree(base);
            if (!logs) return false;
            const ground = logs.filter((l) => l.y === base.y && isDirt(blockAt(this.dim, { x: l.x, y: l.y - 1, z: l.z })?.typeId ?? ""));
            this.felling = { base: key(base), logs, ground, sapling: saplingFor(block.typeId), any: false };
        }
        const f = this.felling;
        for (let n = 0; n < 6 && f.logs.length; n++) {
            const pos = /** @type {Vector3} */ (f.logs.shift());
            const log = blockAt(this.dim, pos);
            if (!log || !isLog(log.typeId)) continue;
            if (!breakBlock(b, log)) {
                f.logs.length = 0;
                break;
            }
            f.any = true;
        }
        if (f.logs.length) return "more";
        this.felling = null;
        this.trees.clear();
        if (!f.any) return false;
        // replant: big trees (2x2) get a sapling on every trunk spot
        for (const spot of f.ground) {
            const here = blockAt(this.dim, spot);
            if (!here || !here.isAir) continue;
            const one = b.takeOne((id) => id === f.sapling) ?? b.takeOne((id) => isSapling(id));
            if (!one) break;
            if (!safe(() => (here.setType(one.typeId), true), false)) b.give(one);
        }
        return true;
    }
}

// ------------------------------------------------------------------------------------------------- Farmer
/**
 * Crop block -> [the state that says it is ripe, its ripe value, the item that replants it].
 * @type {Record<string, [any, number, string]>}
 */
const CROPS = {
    "minecraft:wheat": ["growth", 7, "minecraft:wheat_seeds"],
    "minecraft:carrots": ["growth", 7, "minecraft:carrot"],
    "minecraft:potatoes": ["growth", 7, "minecraft:potato"],
    "minecraft:beetroot": ["growth", 7, "minecraft:beetroot_seeds"],
    "minecraft:nether_wart": ["age", 3, "minecraft:nether_wart"],
    "minecraft:cocoa": ["age", 2, "minecraft:cocoa_beans"],
};
const STACKED = ["minecraft:reeds", "minecraft:cactus", "minecraft:bamboo"];
/** @type {Record<string, string>} */
const GOURDS = { "minecraft:pumpkin": "minecraft:pumpkin_stem", "minecraft:melon_block": "minecraft:melon_stem" };
const BERRY = "minecraft:sweet_berry_bush";
const FARM_OTHERS = [...STACKED, ...Object.keys(GOURDS)];
const SEEDS = new Set(["minecraft:wheat_seeds", "minecraft:carrot", "minecraft:potato", "minecraft:beetroot_seeds",
    "minecraft:nether_wart", "minecraft:cocoa_beans", "minecraft:melon_seeds", "minecraft:pumpkin_seeds"]);

/** @type {BlockPermutation[] | null} */
let ripeCrops = null;

function ripePermutations() {
    if (ripeCrops) return ripeCrops;
    ripeCrops = [];
    for (const [id, [state, value]] of Object.entries(CROPS)) {
        if (id === "minecraft:cocoa") {
            for (let d = 0; d < 4; d++) {
                const p = safe(() => BlockPermutation.resolve(id, { age: 2, direction: d }));
                if (p) ripeCrops.push(p);
            }
        } else {
            const p = safe(() => BlockPermutation.resolve(id, { [state]: value }));
            if (p) ripeCrops.push(p);
        }
    }
    const berries = safe(() => BlockPermutation.resolve(BERRY, { growth: 7 }));
    if (berries) ripeCrops.push(berries);
    return ripeCrops;
}

/** @param {string | undefined} id */
const isFarmSoil = (id) => id === "minecraft:farmland" || id === "minecraft:soul_sand";

export class FarmJob extends JobBase {
    /** @param {import("./bubie.js").Bubie} b @param {import("./area.js").Area} area */
    constructor(b, area) {
        super(b, area);
        /**
         * Cane, cactus, bamboo and gourds are looked for apart from the crops: the game filters crops by ripeness.
         */
        this.others = new Scanner(area, false);
        this.turn = 0;
        this.none = 0;
        /** Spots it could not replant for want of a seed, with the crop that stood there. */
        /** @type {Map<string, {pos: Vector3, crop: string}>} */ this.bare = new Map();
    }

    /** A bare spot it has the seed for by now, or null. */
    nextBare() {
        for (const [k, spot] of this.bare) {
            const here = blockAt(this.dim, spot.pos);
            if (!here) continue;
            if (!here.isAir || !isFarmSoil(here.below()?.typeId)) this.bare.delete(k); // planted by someone, or trampled
            else if (this.b.count(CROPS[spot.crop][2]) > 0) return spot;
        }
        return null;
    }

    get plugsFluids() { return false; } // farms need their water
    /** @param {import("@minecraft/server").ItemStack} stack */
    keep(stack) { return SEEDS.has(stack.typeId) ? 16 : 0; }
    /** @param {import("@minecraft/server").Block} block */
    isHarvest(block) { return block.typeId === BERRY || block.isAir; }

    /** @param {import("./runner.js").Runner} runner */
    next(runner) {
        /** @param {import("@minecraft/server").Vector3} p */
        const accept = (p) => {
            const block = blockAt(this.dim, p);
            return block && this.isTarget(block) ? p : null;
        };
        const spot = this.bare.size ? this.nextBare() : null;
        if (spot && !runner.blacklisted(spot.pos) && !takenByOther(this.dim.id, spot.pos, this.b.id)) return spot.pos;
        this.turn ^= 1;
        const r = this.turn
            ? this.scanFor(runner, { includePermutations: ripePermutations() }, 16, accept, this.scanner)
            : this.scanFor(runner, { includeTypes: FARM_OTHERS }, 32, accept, this.others);
        if (r === null) return null;
        if (r !== NOTHING) {
            this.none = 0;
            return r;
        }
        this.none |= this.turn ? 1 : 2;
        if (this.none !== 3) return null; // the other kind may still have something
        this.none = 0;
        return NOTHING;
    }

    /** @param {Block} block */
    isTarget(block) {
        const id = block.typeId;
        if (block.isAir) {
            const spot = this.bare.get(key(block.location));
            return !!spot && this.b.count(CROPS[spot.crop][2]) > 0;
        }
        const crop = CROPS[id];
        if (crop) return Number(safe(() => block.permutation.getState(crop[0])) ?? 0) >= crop[1];
        if (id === BERRY) return Number(safe(() => block.permutation.getState(/** @type {any} */ ("growth"))) ?? 0) >= 7;
        if (STACKED.includes(id)) {
            // cut above the bottom block, which grows back
            const below = block.below(), below2 = block.below(2);
            return !!below && below.typeId === id && (!below2 || below2.typeId !== id);
        }
        const stem = GOURDS[id];
        if (stem) {
            for (const d of DIRS4) {
                const side = blockAt(this.dim, { x: block.x + d.x, y: block.y, z: block.z + d.z });
                if (side && side.typeId === stem) return true;
            }
        }
        return false;
    }

    /** @param {import("@minecraft/server").Block} block */
    perform(block) {
        const b = this.b;
        const id = block.typeId;
        const spot = block.isAir ? this.bare.get(key(block.location)) : undefined;
        if (spot) {
            this.bare.delete(key(spot.pos));
            const seed = b.takeOne((t) => t === CROPS[spot.crop][2]);
            if (!seed) return false;
            if (!safe(() => (block.setType(spot.crop), true), false)) {
                b.give(seed);
                return false;
            }
            return true;
        }
        if (id === BERRY) {
            // pick the berries without breaking the bush
            const picked = safe(() => (block.setPermutation(block.permutation.withState("growth", 3)), true), false);
            if (!picked) return false;
            b.give(new ItemStack("minecraft:sweet_berries", 2 + Math.floor(Math.random() * 2)));
            sound(this.dim, "block.sweet_berry_bush.pick", centerOf(block.location), 0.8, 1);
            return true;
        }
        if (STACKED.includes(id)) {
            // cane, cactus and bamboo: from the top down to the block above the root, straight into the cargo
            let top = block;
            for (let i = 0; i < 24; i++) {
                const up = top.above();
                if (!up || up.typeId !== id) break;
                top = up;
            }
            let any = false;
            for (let y = top.y; y >= block.y; y--) {
                const piece = blockAt(this.dim, { x: block.x, y, z: block.z });
                if (!piece || piece.typeId !== id || !breakBlock(b, piece, false)) break;
                any = true;
            }
            return any;
        }
        const crop = CROPS[id];
        const replant = crop ? safe(() => block.permutation.withState(/** @type {any} */ (crop[0]), 0)) : undefined;
        const pos = block.location;
        if (!breakBlock(b, block, false)) return false;
        if (!crop || !replant) return true;
        const here = blockAt(this.dim, pos);
        if (!here || !here.isAir) return true;
        const seed = b.takeOne((t) => t === crop[2]);
        if (!seed) {
            b.setStatus(Status.NO_SEEDS);
            if (this.bare.size < 256) this.bare.set(key(pos), { pos, crop: id }); // the next harvest may bring one
            return true;
        }
        if (!safe(() => (here.setPermutation(replant), true), false)) b.give(seed);
        return true;
    }
}

// ------------------------------------------------------------------------------------------------- Quarry, Digger
const NOT_DIGGABLE = [AIR, "minecraft:water", "minecraft:flowing_water", "minecraft:lava", "minecraft:flowing_lava", "minecraft:bedrock"];

export class QuarryJob extends JobBase {
    /** @param {import("./bubie.js").Bubie} b @param {import("./area.js").Area} area */
    constructor(b, area) {
        super(b, area);
        this.stairs = sizeX(area) >= 3 && sizeZ(area) >= 3 && sizeY(area) >= 2;
        this.perimeter = 2 * (sizeX(area) + sizeZ(area)) - 4;
    }

    get layered() { return true; }
    get keepsTools() { return true; }
    /** @param {import("@minecraft/server").ItemStack} stack */
    keep(stack) { return stack.typeId === "minecraft:torch" || isFiller(stack.typeId) ? 64 : 0; }

    /** @param {import("./runner.js").Runner} runner */
    next(runner) {
        return this.scanFor(runner, { excludeTypes: NOT_DIGGABLE }, 24, (p) => {
            if (this.isProtected(p)) return null;
            const block = blockAt(this.dim, p);
            if (!block || !this.isTarget(block)) return null;
            // never dig out the block a chest, a Station or the like sits on
            const above = block.above();
            return above && isBlockEntity(above.typeId) ? null : p;
        });
    }

    /** @param {Block} block */
    isTarget(block) {
        const id = block.typeId;
        if (isAirType(id) || isLiquidType(id) || isBlockEntity(id) || isUnbreakable(id)) return false;
        return contains(this.area, block.location) && !this.isProtected(block.location);
    }

    /**
     * One step per layer, each next to the one above it, walking round the edge of the area.
     * @param {import("@minecraft/server").Vector3} pos
     */
    isProtected(pos) {
        if (!this.stairs) return false;
        const layer = this.area.max.y - pos.y;
        const cell = this.perimeterCell(((layer % this.perimeter) + this.perimeter) % this.perimeter);
        return pos.x === this.area.min.x + cell[0] && pos.z === this.area.min.z + cell[1];
    }

    /** The p-th cell round the edge of the area, as [x, z] from its corner. @param {number} p */
    perimeterCell(p) {
        const w = sizeX(this.area), d = sizeZ(this.area);
        if (p < w) return [p, 0];
        p -= w;
        if (p < d - 1) return [w - 1, p + 1];
        p -= d - 1;
        if (p < w - 1) return [w - 2 - p, d - 1];
        p -= w - 1;
        return [0, d - 2 - p];
    }
}

const DIG_TYPES = {
    [DigFilter.SAND]: ["minecraft:sand", "minecraft:red_sand"],
    [DigFilter.GRAVEL]: ["minecraft:gravel"],
    [DigFilter.DIRT]: ["minecraft:dirt", "minecraft:grass_block", "minecraft:podzol", "minecraft:coarse_dirt",
        "minecraft:rooted_dirt", "minecraft:mycelium", "minecraft:grass_path", "minecraft:mud", "minecraft:moss_block",
        "minecraft:farmland"],
    [DigFilter.CLAY]: ["minecraft:clay"],
};

export class DigJob extends JobBase {
    /** @param {import("./bubie.js").Bubie} b @param {import("./area.js").Area} area @param {number} filter */
    constructor(b, area, filter) {
        super(b, area);
        /** @type {string[]} */ this.types = [];
        for (const bit of [DigFilter.SAND, DigFilter.GRAVEL, DigFilter.DIRT, DigFilter.CLAY]) {
            if (filter & bit) this.types.push(...DIG_TYPES[bit]);
        }
    }

    get layered() { return true; }
    get keepsTools() { return true; }
    /** @param {import("@minecraft/server").ItemStack} stack */
    keep(stack) { return isFiller(stack.typeId) ? 32 : 0; }

    /** @param {import("./runner.js").Runner} runner */
    next(runner) {
        if (!this.types.length) return NOTHING;
        return this.scanFor(runner, { includeTypes: this.types }, 24, (p) => {
            const block = blockAt(this.dim, p);
            if (!block || !this.isTarget(block)) return null;
            // never dig out the block a chest, a Station or the like sits on
            const above = block.above();
            return above && isBlockEntity(above.typeId) ? null : p;
        });
    }

    /** @param {Block} block */
    isTarget(block) {
        return this.types.includes(block.typeId) && contains(this.area, block.location);
    }
}

// ------------------------------------------------------------------------------------------------- Miner
const BRANCH_EVERY = 4, TORCH_EVERY = 8;
/** @type {Record<number, {x: number, z: number}>} */
const DIR_VEC = { 2: { x: 0, z: -1 }, 3: { x: 0, z: 1 }, 4: { x: -1, z: 0 }, 5: { x: 1, z: 0 } };

/**
 * The branch tunnel of an area (job/TunnelPlan.java): a 1x2 corridor at the bottom of it, along the long side (or
 * the way it was set), with side branches every 4 blocks and a torch every 8.
 * @param {import("./area.js").Area} area @param {number} dir 2 north, 3 south, 4 west, 5 east; anything else: auto
 */
export function tunnelPlan(area, dir) {
    const f = DIR_VEC[dir] ?? (sizeX(area) >= sizeZ(area) ? DIR_VEC[5] : DIR_VEC[3]);
    const alongX = f.x !== 0;
    const length = alongX ? sizeX(area) : sizeZ(area);
    const width = alongX ? sizeZ(area) : sizeX(area);
    const half = Math.floor((width - 1) / 2);
    const y = area.min.y;
    const positive = f.x + f.z > 0;
    const startAlong = positive ? (alongX ? area.min.x : area.min.z) : (alongX ? area.max.x : area.max.z);
    const start = alongX ? { x: startAlong, y, z: area.min.z + half } : { x: area.min.x + half, y, z: startAlong };
    const left = { x: f.z, z: -f.x }, right = { x: -f.z, z: f.x };
    /** @param {{x: number, z: number}} side */
    const reach = (side) => (side.x + side.z > 0 ? width - 1 - half : half);
    const leftLen = reach(left), rightLen = reach(right);
    /** @type {Vector3[]} */ const floors = [];
    /** @type {Set<string>} */ const torches = new Set();
    for (let i = 0; i < length; i++) {
        const main = { x: start.x + f.x * i, y, z: start.z + f.z * i };
        floors.push(main);
        if (i % TORCH_EVERY === BRANCH_EVERY) torches.add(key(main));
        if (i > 0 && i % BRANCH_EVERY === 0) {
            for (let j = 1; j <= leftLen; j++) floors.push({ x: main.x + left.x * j, y, z: main.z + left.z * j });
            for (let j = 1; j <= rightLen; j++) floors.push({ x: main.x + right.x * j, y, z: main.z + right.z * j });
        }
    }
    return { floors, torches, length, leftLen, rightLen, forward: f };
}

const MAX_VEIN_QUEUE = 128;

export class MinerJob extends JobBase {
    /** @param {import("./bubie.js").Bubie} b @param {import("./area.js").Area} area @param {number} mode */
    constructor(b, area, mode) {
        super(b, area);
        this.mode = mode;
        /** @type {Vector3[]} */ this.plan = [];
        /** @type {Set<string>} */ this.planned = new Set();
        /** @type {Set<string>} */ this.torchSpots = new Set();
        /** @type {Vector3[]} */ this.ores = [];
        this.planIndex = 0;
        if (mode === MineMode.TUNNEL) {
            const t = tunnelPlan(area, b.d.tunnelDir);
            for (const floor of t.floors) {
                // upper block first, so gravel above can't fall into the gap the Bubie stands in
                for (const pos of [{ x: floor.x, y: floor.y + 1, z: floor.z }, floor]) {
                    const k = key(pos);
                    if (this.planned.has(k)) continue;
                    this.planned.add(k);
                    this.plan.push(pos);
                }
            }
            this.torchSpots = t.torches;
        }
    }

    get keepsTools() { return true; }
    /** @param {import("@minecraft/server").ItemStack} stack */
    keep(stack) { return stack.typeId === "minecraft:torch" || isFiller(stack.typeId) ? 64 : 0; }
    isDone() { return this.mode === MineMode.TUNNEL && this.planIndex >= this.plan.length && this.ores.length === 0; }

    /** @param {import("@minecraft/server").Vector3} pos */
    exposed(pos) {
        for (const d of DIRS6) {
            const side = blockAt(this.dim, { x: pos.x + d.x, y: pos.y + d.y, z: pos.z + d.z });
            if (side && (side.isAir || side.isLiquid)) return true;
        }
        return false;
    }

    /** @param {Block} block */
    isTarget(block) {
        const id = block.typeId;
        if (isAirType(id) || isLiquidType(id) || isUnbreakable(id)) return false;
        if (isOre(id)) return this.mode === MineMode.TUNNEL || this.exposed(block.location);
        // tunnel blocks: anything in the way that is not a container (torches and grass can stay)
        return this.mode === MineMode.TUNNEL && this.planned.has(key(block.location)) && !isBlockEntity(id)
            && classOf(block) !== C.PASS;
    }

    /** @param {import("./runner.js").Runner} runner */
    next(runner) {
        if (this.mode === MineMode.VEIN) {
            return this.scanFor(runner, { includeTypes: oreTypes() }, 24, (p) => {
                const block = blockAt(this.dim, p);
                return block && this.isTarget(block) ? p : null;
            });
        }
        while (this.ores.length) {
            const ore = this.ores[0];
            const block = blockAt(this.dim, ore);
            if (block && isOre(block.typeId) && !runner.blacklisted(ore)) return ore;
            this.ores.shift();
        }
        while (this.planIndex < this.plan.length) {
            const pos = this.plan[this.planIndex];
            const block = blockAt(this.dim, pos);
            if (!block) return NOTHING; // not loaded: wait
            if (this.isTarget(block)) return runner.blacklisted(pos) ? NOTHING : pos; // waits (for a pickaxe, say)
            this.planIndex++;
            this.lightUp(pos);
        }
        return NOTHING;
    }

    /** @param {import("@minecraft/server").Block} block */
    perform(block) {
        const pos = block.location;
        const drop = () => {
            const i = this.ores.findIndex((o) => sameBlock(o, pos));
            if (i >= 0) this.ores.splice(i, 1);
        };
        if (!breakBlock(this.b, block)) {
            drop();
            return false;
        }
        if (this.mode === MineMode.TUNNEL) {
            drop();
            // ores uncovered around this block join the queue (whole veins, one block at a time)
            for (const d of DIRS6) {
                const side = { x: pos.x + d.x, y: pos.y + d.y, z: pos.z + d.z };
                if (this.ores.length >= MAX_VEIN_QUEUE || this.ores.some((o) => sameBlock(o, side))) continue;
                const sb = blockAt(this.dim, side);
                if (sb && isOre(sb.typeId)) this.ores.push(side);
            }
            this.lightUp(pos);
        }
        return true;
    }

    /** @param {import("@minecraft/server").Vector3} pos */
    lightUp(pos) {
        const k = key(pos);
        if (!this.torchSpots.has(k)) return;
        const here = blockAt(this.dim, pos);
        const above = here?.above();
        if (!here || !here.isAir || !above || !above.isAir) return;
        const below = here.below();
        if (!below || classOf(below) !== C.SOLID) return;
        this.torchSpots.delete(k);
        const torch = this.b.takeOne((id) => id === "minecraft:torch");
        if (!torch) return;
        if (!placeTorch(here)) this.b.give(torch);
    }
}

/** Stands a torch on the floor of a block. @param {Block} block */
export function placeTorch(block) {
    return safe(() => {
        block.setPermutation(BlockPermutation.resolve("minecraft:torch", { torch_facing_direction: "top" }));
        return true;
    }, false) === true;
}

// ------------------------------------------------------------------------------------------------- Collector, Dummy
/** Collector: picks up every item lying in the area; the runner walks to loose items before asking for blocks. */
export class CollectJob extends JobBase {
}

/** Never works: a Dummy stands still before any job is made, and no job never works. */
export class IdleJob extends JobBase {
    get collectsItems() { return false; }
}

// ------------------------------------------------------------------------------------------------- Guard
const GUARD_MARGIN = 4;

export class GuardJob extends JobBase {
    get plugsFluids() { return false; }

    /** @param {import("@minecraft/server").Entity} e */
    isEnemy(e) {
        if (!e.isValid || e.typeId === "minecraft:creeper") return false;
        const l = e.location, a = this.area;
        return l.x >= a.min.x - GUARD_MARGIN && l.x <= a.max.x + 1 + GUARD_MARGIN && l.z >= a.min.z - GUARD_MARGIN
            && l.z <= a.max.z + 1 + GUARD_MARGIN && l.y >= a.min.y - GUARD_MARGIN && l.y <= a.max.y + 1 + GUARD_MARGIN;
    }

    /** The nearest monster in (or near) the area. Creepers are left alone: hitting one only makes it blow up. */
    findEnemy() {
        const a = this.area;
        const centre = { x: (a.min.x + a.max.x + 1) / 2, y: (a.min.y + a.max.y + 1) / 2, z: (a.min.z + a.max.z + 1) / 2 };
        const radius = Math.hypot(sizeX(a), sizeY(a), sizeZ(a)) / 2 + GUARD_MARGIN + 1;
        const found = safe(() => this.dim.getEntities({ families: ["monster"], excludeTypes: ["minecraft:creeper"], location: centre, maxDistance: radius }), []) ?? [];
        const here = this.b.e.location;
        let best, bestD = Infinity;
        for (const e of found) {
            if (!this.isEnemy(e)) continue;
            const d = distSq(e.location, here);
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        return best;
    }
}

// ------------------------------------------------------------------------------------------------- Rancher
const MILK_COOLDOWN = 1200, FAIL_COOLDOWN = 200, HERD_LIMIT = 12, BREED_COOLDOWN = 6000;
/** @type {Record<string, string[]>} */
const FEED = {
    "minecraft:cow": ["minecraft:wheat"], "minecraft:mooshroom": ["minecraft:wheat"], "minecraft:sheep": ["minecraft:wheat"],
    "minecraft:pig": ["minecraft:carrot", "minecraft:potato", "minecraft:beetroot"],
    "minecraft:chicken": ["minecraft:wheat_seeds", "minecraft:melon_seeds", "minecraft:pumpkin_seeds", "minecraft:beetroot_seeds",
        "minecraft:torchflower_seeds", "minecraft:pitcher_pod"],
    "minecraft:rabbit": ["minecraft:carrot", "minecraft:dandelion"],
};
const RANCH_KEEP = new Set(["minecraft:shears", "minecraft:bucket", "minecraft:bowl", ...Object.values(FEED).flat()]);
const WOOL = ["white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple",
    "blue", "brown", "green", "red", "black"];
const BRED_AT = "bubie:bred_at";

/**
 * Rancher: shears sheep, milks cows and mooshrooms, feeds pairs so they breed (no more than 12 animals in the area)
 * and brings the wool, eggs and milk to the chest. Keeps shears, buckets, bowls and feed.
 */
export class RancherJob extends JobBase {
    /** @param {import("./bubie.js").Bubie} b @param {import("./area.js").Area} area */
    constructor(b, area) {
        super(b, area);
        /** @type {Map<string, number>} */ this.milked = new Map();
        /** @type {Map<string, number>} */ this.failed = new Map();
        /** @type {{id: string, pos: Vector3, kind: string, food?: string, mate?: string} | null} */
        this.pending = null;
        this.scannedAt = -100;
    }

    get instant() { return true; }
    get plugsFluids() { return false; }
    /** @param {import("@minecraft/server").ItemStack} stack */
    keep(stack) { return RANCH_KEEP.has(stack.typeId) ? 64 : 0; }
    /** @param {import("@minecraft/server").Block} block */
    isTarget(block) { return !!this.pending && sameBlock(this.pending.pos, block.location); }

    /** @param {import("./runner.js").Runner} _runner */
    next(_runner) {
        const t = now();
        if (!this.pending && t - this.scannedAt < 20) return null; // waiting to look again
        if (t - this.scannedAt >= 20) {
            this.scannedAt = t;
            this.pending = this.scan(t);
        }
        return this.pending ? this.pending.pos : NOTHING;
    }

    animals() {
        const a = this.area;
        const centre = { x: (a.min.x + a.max.x + 1) / 2, y: (a.min.y + a.max.y + 1) / 2, z: (a.min.z + a.max.z + 1) / 2 };
        const radius = Math.hypot(sizeX(a), sizeY(a), sizeZ(a)) / 2 + 1;
        const all = safe(() => this.dim.getEntities({ location: centre, maxDistance: radius, excludeTypes: ["minecraft:item", ENTITY.BUBIE, "minecraft:player"] }), []) ?? [];
        return all.filter((e) => FEED[e.typeId] && contains(a, { x: Math.floor(e.location.x), y: Math.floor(e.location.y), z: Math.floor(e.location.z) }));
    }

    /** @param {number} t */
    scan(t) {
        for (const [k, until] of this.milked) if (until <= t) this.milked.delete(k);
        for (const [k, until] of this.failed) if (until <= t) this.failed.delete(k);
        const b = this.b;
        const animals = this.animals();
        /** @param {import("@minecraft/server").Entity} e */
        const adult = (e) => !e.hasComponent("minecraft:is_baby");
        /** @param {import("@minecraft/server").Entity} e */
        const at = (e) => ({ x: Math.floor(e.location.x), y: Math.floor(e.location.y), z: Math.floor(e.location.z) });
        for (const e of animals) {
            if (e.typeId !== "minecraft:sheep" || !adult(e) || e.hasComponent("minecraft:is_sheared") || this.failed.has(e.id)) continue;
            if (!this.readyShears()) break;
            return { id: e.id, pos: at(e), kind: "shear" };
        }
        for (const e of animals) {
            if ((e.typeId !== "minecraft:cow" && e.typeId !== "minecraft:mooshroom") || !adult(e)) continue;
            if (this.failed.has(e.id) || this.milked.has(e.id)) continue;
            if (e.typeId === "minecraft:mooshroom" && b.count("minecraft:bowl") > 0) return { id: e.id, pos: at(e), kind: "bowl" };
            if (b.count("minecraft:bucket") > 0) return { id: e.id, pos: at(e), kind: "milk" };
        }
        // a full farm is left alone: no endless herd
        if (animals.length < HERD_LIMIT) {
            const time = world.getAbsoluteTime();
            /** @param {import("@minecraft/server").Entity} e */
            const ready = (e) => adult(e) && !this.failed.has(e.id) && time - Number(e.getDynamicProperty(BRED_AT) ?? -BREED_COOLDOWN) >= BREED_COOLDOWN;
            for (let i = 0; i < animals.length; i++) {
                const a = animals[i];
                if (!ready(a)) continue;
                for (let j = i + 1; j < animals.length; j++) {
                    const m = animals[j];
                    if (m.typeId !== a.typeId || !ready(m)) continue;
                    const food = FEED[a.typeId].find((f) => b.count(f) >= 2);
                    if (food) return { id: a.id, pos: at(a), kind: "feed", food, mate: m.id };
                }
            }
        }
        return null;
    }

    /** Shears in its hand: the ones it holds, or a pair from its cargo swapped in. */
    readyShears() {
        const b = this.b;
        /** @param {import("@minecraft/server").ItemStack | undefined} s */
        const usable = (s) => !!s && s.typeId === "minecraft:shears" && !isWorn(s);
        if (usable(b.tool)) return true;
        const fresh = b.takeOne((id, s) => id === "minecraft:shears" && !isWorn(s));
        if (!fresh) return false;
        const old = b.tool;
        b.setTool(fresh);
        if (old) b.give(old);
        return true;
    }

    /** @param {import("@minecraft/server").Block} _block */
    perform(_block) {
        const task = this.pending;
        this.pending = null;
        if (!task) return false;
        const b = this.b;
        const animal = safe(() => world.getEntity(task.id));
        if (!animal || !animal.isValid) return false;
        const t = now();
        if (distSq(animal.location, b.e.location) > 4.5 * 4.5) {
            this.failed.set(task.id, t + FAIL_COOLDOWN);
            return false;
        }
        const at = animal.location;
        switch (task.kind) {
            case "shear": {
                const shears = b.tool;
                if (!shears || shears.typeId !== "minecraft:shears" || animal.hasComponent("minecraft:is_sheared")) return false;
                const colour = safe(() => animal.getComponent("minecraft:color")?.value, 0) ?? 0;
                animal.triggerEvent("minecraft:on_sheared");
                b.give(new ItemStack(`minecraft:${WOOL[colour] ?? "white"}_wool`, 1 + Math.floor(Math.random() * 3)));
                sound(this.dim, "mob.sheep.shear", at, 0.8, 1);
                b.inv?.setItem(b.toolSlot, wearTool(shears));
                b.refreshHand();
                b.spendEnergy(15);
                b.showMood(Face.HAPPY, 25);
                return true;
            }
            case "milk":
            case "bowl": {
                const empty = task.kind === "milk" ? "minecraft:bucket" : "minecraft:bowl";
                if (!b.takeOne((id) => id === empty)) return false;
                b.give(new ItemStack(task.kind === "milk" ? "minecraft:milk_bucket" : "minecraft:mushroom_stew", 1));
                sound(this.dim, "mob.cow.milk", at, 0.8, 1);
                this.milked.set(task.id, t + MILK_COOLDOWN);
                b.showMood(Face.HAPPY, 20);
                return true;
            }
            case "feed": {
                const mate = safe(() => world.getEntity(task.mate ?? ""));
                if (!mate || !mate.isValid || !task.food || b.count(task.food) < 2) return false;
                b.takeOne((id) => id === task.food);
                b.takeOne((id) => id === task.food);
                const time = world.getAbsoluteTime();
                animal.setDynamicProperty(BRED_AT, time);
                mate.setDynamicProperty(BRED_AT, time);
                // the two are fed and a young one is born beside them
                const born = safe(() => this.dim.spawnEntity(animal.typeId, at, { spawnEvent: "minecraft:entity_born" }));
                if (!born) safe(() => this.dim.spawnEntity(animal.typeId, at));
                sound(this.dim, "random.eat", at, 0.8, 1);
                safe(() => this.dim.spawnParticle("minecraft:heart_particle", { x: at.x, y: at.y + 1, z: at.z }));
                safe(() => this.dim.spawnParticle("minecraft:heart_particle", { x: mate.location.x, y: mate.location.y + 1, z: mate.location.z }));
                b.showMood(Face.HAPPY, 30);
                return true;
            }
            default:
                return false;
        }
    }
}

// ------------------------------------------------------------------------------------------------- Courier
const SORT_TRIP = 64, FULL_COOLDOWN = 200;

/**
 * Courier: moves items between the containers of its area and its own chest.
 * GATHER empties the containers of its area (another Bubie's chest, a farm's hopper, a furnace's output) into its
 * own chest. SORT turns that around: it takes from its own chest and files each item into a container of the area
 * that already holds that item, else into an empty one.
 */
export class CourierJob extends JobBase {
    /** @param {import("./bubie.js").Bubie} b @param {import("./area.js").Area} area */
    constructor(b, area) {
        super(b, area);
        /** @type {Map<string, number>} */ this.full = new Map();
        /** @type {Vector3[]} */ this.known = [];
        this.knownAt = -1000;
        this.listing = false;
        /** @type {Vector3[]} */ this.listed = [];
    }

    get instant() { return true; }
    get plugsFluids() { return false; }
    get collectsItems() { return false; }
    get sorting() { return this.b.d.courierMode === CourierMode.SORT; }

    /** Where a Sorter takes from: its own chest, or its Station when it has no chest. */
    get source() {
        return this.b.chest ?? (this.b.homeHere ? this.b.home : null);
    }

    /**
     * Its own chest (both halves of a double one) and its Station are where things go, never where they come from.
     * @param {import("@minecraft/server").Vector3} pos
     */
    isOwn(pos) {
        const b = this.b;
        if (sameBlock(pos, b.chest) || sameBlock(pos, b.home)) return true;
        const chest = b.chest;
        if (!chest || Math.abs(pos.x - chest.x) + Math.abs(pos.z - chest.z) !== 1 || pos.y !== chest.y) return false;
        const mine = blockAt(this.dim, chest), other = blockAt(this.dim, pos);
        if (!mine || !other || mine.typeId !== other.typeId || !/chest$/.test(mine.typeId)) return false;
        return (containerAt(this.dim, chest)?.size ?? 0) > 27; // the two are one double chest
    }

    /** Lists the containers of the area, a tile at a time (and again every few seconds). */
    listContainers() {
        const t = now();
        if (!this.listing && t - this.knownAt < 100) return true;
        if (!this.listing) {
            this.listing = true;
            this.listed = [];
            this.scanner.restart();
        }
        const found = this.scanner.scanTile(this.dim, { includeTypes: [...CONTAINER_TYPES, ITEM.STATION] }, this.b.e.location, 64);
        if (found === null) return false;
        for (const p of found) if (!this.isOwn(p)) this.listed.push(p);
        if (this.scanner.i !== 0) return false; // more tiles
        this.listing = false;
        this.known = this.listed;
        this.knownAt = t;
        return true;
    }

    /** @param {import("@minecraft/server").Block} block */
    isTarget(block) {
        return !!containerAt(this.dim, block.location);
    }

    /** @param {import("./runner.js").Runner} runner */
    next(runner) {
        if (!this.listContainers()) return null;
        const b = this.b;
        const here = b.e.location;
        const t = now();
        /** @param {import("@minecraft/server").Vector3} p */
        const usable = (p) => !runner.blacklisted(p) && !((this.full.get(key(p)) ?? 0) > t);
        if (!this.sorting) {
            /** @type {Vector3 | null} */ let best = null;
            let bestD = Infinity;
            for (const p of this.known) {
                if (!usable(p) || !this.hasItems(p)) continue;
                const d = distSq(centerOf(p), here);
                if (d < bestD) {
                    bestD = d;
                    best = p;
                }
            }
            return best ?? NOTHING;
        }
        const src = this.source;
        if (!src) return NOTHING;
        if (b.hasStoredItems) return this.pickDestination(usable) ?? NOTHING;
        return this.sourceHasSomething(usable) ? src : NOTHING;
    }

    /** @param {import("@minecraft/server").Vector3} pos */
    hasItems(pos) {
        const c = containerAt(this.dim, pos);
        const block = blockAt(this.dim, pos);
        if (!c || !block) return false;
        for (const i of takeSlots(block.typeId, c)) if (c.getItem(i)) return true;
        return false;
    }

    /** Cargo stacks, one per kind of item. */
    carried() {
        /** @type {ItemStack[]} */ const out = [];
        const inv = this.b.inv;
        if (!inv) return out;
        for (let i = 0; i < this.b.cap; i++) {
            const s = inv.getItem(i);
            if (s && !out.some((o) => o.typeId === s.typeId)) out.push(s);
        }
        return out;
    }

    /**
     * How well a container suits an item: 2 when it already holds it, 3 when it is empty, -1 when it does not fit.
     * @param {import("@minecraft/server").Container} c
     * @param {import("@minecraft/server").ItemStack} stack
     */
    rank(c, stack) {
        if (roomFor(c, stack) <= 0) return -1;
        if (holdsType(c, stack.typeId)) return 2;
        return isEmptyContainer(c) ? 3 : -1;
    }

    /**
     * Where the carried items should go: best rule first, then nearest.
     * @param {(pos: import("@minecraft/server").Vector3) => boolean} usable
     */
    pickDestination(usable) {
        const load = this.carried();
        const here = this.b.e.location;
        /** @type {Vector3 | null} */ let best = null;
        let bestRank = 99, bestD = Infinity;
        for (const p of this.known) {
            if (!usable(p)) continue;
            const c = containerAt(this.dim, p);
            if (!c) continue;
            let r = 99;
            for (const s of load) {
                const rr = this.rank(c, s);
                if (rr > 0 && rr < r) r = rr;
            }
            if (r === 99) continue;
            const d = distSq(centerOf(p), here);
            if (r < bestRank || (r === bestRank && d < bestD)) {
                bestRank = r;
                bestD = d;
                best = p;
            }
        }
        return best;
    }

    /**
     * Whether any container of the area has a place for this item.
     * @param {import("@minecraft/server").ItemStack} stack
     * @param {(pos: import("@minecraft/server").Vector3) => boolean} usable
     */
    hasHome(stack, usable) {
        for (const p of this.known) {
            if (!usable(p)) continue;
            const c = containerAt(this.dim, p);
            if (c && this.rank(c, stack) > 0) return true;
        }
        return false;
    }

    /** @param {(pos: import("@minecraft/server").Vector3) => boolean} usable */
    sourceHasSomething(usable) {
        const src = this.source;
        const c = src ? containerAt(this.dim, src) : undefined;
        if (!c) return false;
        for (let i = 0; i < c.size; i++) {
            const s = c.getItem(i);
            if (s && this.hasHome(s, usable)) return true;
        }
        return false;
    }

    /** @param {import("@minecraft/server").Block} block */
    perform(block) {
        const pos = block.location;
        const done = this.carry(block);
        if (done && this.b.watched) boxSound(this.dim, pos);
        return done;
    }

    /** @param {import("@minecraft/server").Block} block */
    carry(block) {
        const pos = block.location;
        const b = this.b;
        const c = containerAt(this.dim, pos);
        if (!c) return false;
        /** @param {import("@minecraft/server").Vector3} p */
        const usable = (p) => !((this.full.get(key(p)) ?? 0) > now());
        if (this.sorting) {
            if (sameBlock(pos, this.source)) {
                // take one kind of item its area can take, an armful at a time
                for (let i = 0; i < c.size; i++) {
                    const s = c.getItem(i);
                    if (!s || !this.hasHome(s, usable)) continue;
                    const take = s.clone();
                    take.amount = Math.min(s.amount, SORT_TRIP);
                    const rest = b.insert(take);
                    const taken = take.amount - (rest ? rest.amount : 0);
                    if (taken <= 0) return false;
                    if (taken >= s.amount) c.setItem(i, undefined);
                    else {
                        s.amount -= taken;
                        c.setItem(i, s);
                    }
                    return true;
                }
                return false;
            }
            // file the load into this container
            const inv = b.inv;
            if (!inv) return false;
            let moved = false, leftover = false;
            for (let i = 0; i < b.cap; i++) {
                const s = inv.getItem(i);
                if (!s || this.rank(c, s) < 0) continue;
                const rest = safe(() => c.addItem(s), s);
                inv.setItem(i, rest);
                if (!rest || rest.amount < s.amount) moved = true;
                if (rest) leftover = true;
                b.storageVersion++;
            }
            if (leftover || !moved) this.full.set(key(pos), now() + FULL_COOLDOWN);
            return moved;
        }
        // gather: take as much as it can carry
        let took = false;
        for (const i of takeSlots(block.typeId, c)) {
            const s = c.getItem(i);
            if (!s) continue;
            const rest = b.insert(s);
            if (rest && rest.amount >= s.amount) break; // full
            c.setItem(i, rest);
            took = true;
            if (rest) break;
        }
        return took;
    }
}

/**
 * The job a Bubie is set to, ready to work an area.
 * @param {import("./bubie.js").Bubie} b
 * @param {import("./area.js").Area} area
 */
export function makeJob(b, area) {
    switch (b.d.job) {
        case Job.LUMBERJACK: return new LumberJob(b, area);
        case Job.DIGGER: return new DigJob(b, area, b.d.filter);
        case Job.QUARRY: return new QuarryJob(b, area);
        case Job.FARMER: return new FarmJob(b, area);
        case Job.MINER: return new MinerJob(b, area, b.d.mineMode);
        case Job.COLLECTOR: return new CollectJob(b, area);
        case Job.COURIER: return new CourierJob(b, area);
        case Job.GUARD: return new GuardJob(b, area);
        case Job.RANCHER: return new RancherJob(b, area);
        default: return new IdleJob(b, area);
    }
}

