// The film set of the trailer: a clearing with a cabin, a grove, a field, a rock face, a pit and a lawn, built into
// natural ground. Coordinates are local: x to the east, z to the south, y 0 is the first block above the grass.
import { BlockPermutation, BlockVolume, system, world } from "@minecraft/server";

export const dim = () => world.getDimension("overworld");
/** The middle of the set in the world, and where the set ends. */
export const at = { x: 0, y: 0, z: 0 };
export const W = 30, N = -26, S = 26;

export const p = (x, y, z) => ({ x: at.x + x, y: at.y + y, z: at.z + z });
export const arr = (x0, y0, z0, x1, y1, z1) => [at.x + x0, at.y + y0, at.z + z0, at.x + x1, at.y + y1, at.z + z1];
const perm = (type, states) => BlockPermutation.resolve(type.includes(":") ? type : "minecraft:" + type, states);
export function set(x, y, z, type, states) { dim().setBlockPermutation(p(x, y, z), perm(type, states)); }
export function fill(x0, y0, z0, x1, y1, z1, type, states) {
    for (let x = x0; x <= x1; x += 32) for (let z = z0; z <= z1; z += 32) for (let y = y0; y <= y1; y += 16) {
        dim().fillBlocks(new BlockVolume(p(x, y, z), p(Math.min(x1, x + 31), Math.min(y1, y + 15), Math.min(z1, z + 31))), perm(type, states));
    }
}
/** The same numbers every time, so every take looks alike. */
const rnd = (x, z, k = 0) => { const s = Math.sin(x * 127.1 + z * 311.7 + k * 74.7) * 43758.5453; return s - Math.floor(s); };

const top = (x, z) => {
    for (let y = 40; y > -30; y--) {
        const id = dim().getBlock(p(x, y, z))?.typeId ?? "minecraft:air";
        if (/grass_block|dirt|stone|sand|gravel|podzol|mycelium|clay|water|andesite|diorite|granite|_ore$/.test(id)) return y;
    }
    return -30;
};

/** Levels the clearing and lets its edge run into the hills around. */
export async function level() {
    const EDGE = 12;
    for (let x = -W - EDGE; x <= W + EDGE; x++) {
        for (let z = N - EDGE; z <= S + EDGE; z++) {
            const out = Math.max(Math.abs(x) - W, N - z, z - S, 0);
            const was = top(x, z);
            const f = out / EDGE, ease = f * f * (3 - 2 * f);
            const h = out === 0 ? -1 : Math.round(-1 + (was + 1) * ease);
            if (h > was) fill(x, was, z, x, h - 1, z, "dirt");
            if (was > h || out === 0) fill(x, h + 1, z, x, Math.max(h + 1, 34), z, "air");
            else if (out < EDGE) fill(x, h + 1, z, x, h + 14, z, "air");
            set(x, h, z, "grass_block");
            if (out === 0) fill(x, -3, z, x, -2, z, "dirt"), fill(x, -12, z, x, -4, z, "stone");
        }
        if (x % 3 === 0) await system.waitTicks(1);
    }
}

export function tree(x, z, h = 5, kind = "oak") {
    set(x, -1, z, "dirt");
    for (let y = h - 3; y <= h; y++) {
        const r = y >= h - 1 ? 1 : 2;
        for (let dx = -r; dx <= r; dx++) for (let dz = -r; dz <= r; dz++) {
            if (Math.abs(dx) === r && Math.abs(dz) === r && (r === 1 ? y === h : rnd(x + dx, z + dz, y) > 0.6)) continue;
            set(x + dx, y, z + dz, kind + "_leaves", { persistent_bit: false, update_bit: false });
        }
    }
    for (let y = 0; y < h; y++) set(x, y, z, kind + "_log");
}

function lamp(x, z) {
    set(x, 0, z, "spruce_fence"), set(x, 1, z, "spruce_fence"), set(x, 2, z, "lantern", { hanging: false });
}

function cabin() {
    // x -4..4, z -18..-12, the door to the south
    fill(-5, -1, -19, 5, -1, -11, "cobblestone");
    fill(-4, 0, -18, 4, 3, -12, "spruce_planks");
    fill(-3, 0, -17, 3, 3, -13, "air");
    fill(-3, -1, -17, 3, -1, -13, "oak_planks");
    for (const [x, z] of [[-4, -18], [4, -18], [-4, -12], [4, -12]]) fill(x, 0, z, x, 3, z, "stripped_oak_log");
    for (const x of [-3, -2, 2, 3]) set(x, 1, -12, "glass"), set(x, 2, -12, "glass");
    for (const z of [-16, -15, -14]) for (const x of [-4, 4]) set(x, 1, z, "glass"), set(x, 2, z, "glass");
    fill(0, 0, -12, 0, 1, -12, "air");
    set(0, 0, -12, "wooden_door", { upper_block_bit: false }), set(0, 1, -12, "wooden_door", { upper_block_bit: true });
    // the roof: its ridge runs east to west
    for (let i = 0; i <= 4; i++) {
        fill(-5, 3 + i, -11 - i, 5, 3 + i, -11 - i, "dark_oak_stairs", { weirdo_direction: 3, upside_down_bit: false });
        fill(-5, 3 + i, -19 + i, 5, 3 + i, -19 + i, "dark_oak_stairs", { weirdo_direction: 2, upside_down_bit: false });
        if (i < 4) for (const x of [-4, 4]) fill(x, 4 + i, -17 + i, x, 4 + i, -13 - i, "spruce_planks");
    }
    fill(-5, 7, -15, 5, 7, -15, "dark_oak_planks");
    fill(3, 4, -17, 3, 9, -17, "cobblestone"), set(3, 10, -17, "campfire", { extinguished: false });
    for (const x of [-2, 2]) set(x, 3, -11, "lantern", { hanging: true }), set(x, 4, -11, "dark_oak_planks");
    for (const [x, f] of [[-3, "poppy"], [-2, "cornflower"], [2, "dandelion"], [3, "oxeye_daisy"]]) set(x, -1, -10, "grass_block"), set(x, 0, -10, f);
    set(0, 2, -14, "lantern", { hanging: false }), set(0, 1, -14, "air"), set(0, 2, -14, "glowstone");
}

export const TREES = [[-14, 0, 6], [-20, -3, 5], [-22, 4, 6], [-17, 6, 5], [-25, -1, 5]];
/** The grove, whole again. */
export function grove() {
    fill(-28, 0, -7, -11, 9, 10, "air");
    for (const [x, z, h] of TREES) tree(x, z, h);
}

/** The field, ripe again. */
export function field() {
    for (let x = 11; x <= 19; x++) for (let z = -8; z <= 0; z++) {
        if (z === -4) set(x, -1, z, "water"), set(x, 0, z, "air");
        else {
            set(x, 0, z, "air"), set(x, -1, z, "farmland", { moisturized_amount: 7 });
            set(x, 0, z, x > 16 ? "carrots" : "wheat", { growth: 7 });
        }
    }
    for (let x = 10; x <= 20; x++) set(x, 0, -9, "oak_fence");
    for (let z = -9; z <= 1; z++) set(20, 0, z, "oak_fence");
    set(9, 0, -2, "composter"), set(9, 0, -5, "hay_block"), set(9, 1, -5, "hay_block"), set(9, 0, -6, "hay_block");
}

const ORES = { "3,1": "diamond_ore", "3,2": "diamond_ore", "4,1": "diamond_ore", "0,1": "gold_ore", "0,2": "gold_ore", "-1,2": "gold_ore", "2,0": "iron_ore", "1,0": "iron_ore", "-2,0": "emerald_ore", "-3,1": "redstone_ore", "-3,2": "redstone_ore" };
/** The rock face, looking west, with its ores back in place. */
export function rock() {
    for (let x = 15; x <= 24; x++) for (let z = 6; z <= 20; z++) {
        const d = Math.min(x - 14, z - 5, 21 - z), h = Math.min(7, Math.round(1.6 + d * 1.5 + rnd(x, z) * 1.4));
        fill(x, 0, z, x, 8, z, "air");
        if (x === 15 && (z < 8 || z > 18)) continue;
        for (let y = 0; y < (x === 15 ? Math.max(4, h) : h); y++) set(x, y, z, x === 15 || rnd(x, z, y) > 0.25 ? "stone" : rnd(z, x, y) > 0.5 ? "andesite" : "cobblestone");
        if (h > 3 && rnd(x, z, 9) > 0.6 && x > 15) set(x, h - 1, z, "mossy_cobblestone");
    }
    for (const [k, ore] of Object.entries(ORES)) {
        const [dz, y] = k.split(",").map(Number);
        set(15, y, 13 + dz, ore), set(16, y, 13 + dz, "stone");
    }
}

/** The pit, with its first layers gone. */
export function pit() {
    fill(-24, -10, 11, -16, -4, 19, "stone");
    fill(-24, -3, 11, -16, -2, 19, "dirt"), fill(-24, -1, 11, -16, -1, 19, "grass_block");
    fill(-24, 0, 11, -16, 4, 19, "air");
    fill(-23, -3, 12, -17, -1, 18, "air");
    for (const [x, y, z] of [[-22, -5, 14], [-19, -4, 16], [-18, -5, 13]]) set(x, y, z, "iron_ore");
    // what is left of the way down
    for (let i = 0; i < 3; i++) fill(-23 + i, -3, 12, -23 + i, -1 - i, 12, "cobblestone");
}

/** Where a camera stands or looks close to the ground: nothing grows there. */
const CLEAR = [[-7, -9, 9, 20], [-18, -4, -7, 8], [7, -9, 21, 8], [8, 8, 15, 20], [-25, 10, -14, 25]];
function garden() {
    for (let z = -10; z <= 24; z++) for (let x = -1; x <= 1; x++) if (x === 0 || rnd(x, z) > 0.25) set(x, -1, z, "grass_path");
    for (let x = 2; x <= 10; x++) set(x, -1, -2, "grass_path");
    for (let x = -10; x <= -2; x++) set(x, -1, 2, "grass_path");
    for (const [x, z] of [[-3, -7], [3, -4], [-5, 6], [4, 12], [-4, 17], [9, 3], [-10, 11]]) lamp(x, z);
    const plants = ["poppy", "dandelion", "cornflower", "oxeye_daisy", "short_grass", "short_grass", "short_grass", "short_grass"];
    for (let x = -W; x <= W; x++) for (let z = N; z <= S; z++) {
        if (rnd(x, z, 3) > 0.16 || CLEAR.some(([x0, z0, x1, z1]) => x >= x0 && x <= x1 && z >= z0 && z <= z1)) continue;
        const under = dim().getBlock(p(x, -1, z)), here = dim().getBlock(p(x, 0, z));
        if (under?.typeId === "minecraft:grass_block" && here?.isAir) set(x, 0, z, plants[Math.floor(rnd(z, x, 5) * plants.length)]);
    }
    for (const [x, z, h] of [[-11, -16, 6], [-16, -20, 5], [-23, -17, 6], [12, -17, 6], [18, -21, 5], [25, -15, 6], [26, -4, 5], [27, 3, 6], [-28, 22, 5], [10, 23, 5], [-9, 23, 6], [27, 24, 6]]) tree(x, z, h, h === 5 ? "birch" : "oak");
}

export async function build() {
    await level();
    cabin();
    grove();
    await system.waitTicks(2);
    field();
    rock();
    await system.waitTicks(2);
    pit();
    garden();
}
