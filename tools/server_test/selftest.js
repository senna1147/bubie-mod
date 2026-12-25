// Runs inside a real Bedrock Dedicated Server (never part of the add-on): the real scripts, the real game, every job.
// Bundled with scripts/main.js by build.sh. Results are lines starting with [TEST] in the server's log. The first start
// plays the scenes; the second one, on the same world, checks that everything is still there.
import { BlockPermutation, BlockVolume, ItemStack, system, world } from "@minecraft/server";
import { adopt, bubies } from "../../packs/Bubie_BP/scripts/bubie.js";
import { takenByOther } from "../../packs/Bubie_BP/scripts/claims.js";
import { cfg } from "../../packs/Bubie_BP/scripts/config.js";
import * as K from "../../packs/Bubie_BP/scripts/const.js";
import { inventoryOf } from "../../packs/Bubie_BP/scripts/items.js";
import { logTypes } from "../../packs/Bubie_BP/scripts/scan.js";
import { addFuel, ensureStation, stationAt } from "../../packs/Bubie_BP/scripts/station.js";

const Y = 150, SIDE = 48, SAVED = "selftest:saved";
const log = (s) => console.warn("[TEST] " + s);
const dim = () => world.getDimension("overworld");
const swallowed = new Map();
globalThis.__bubieTestHook = (err) => {
    const s = String(err?.message ?? err);
    if (!swallowed.has(s)) swallowed.set(s, { n: 0, at: String(err?.stack ?? "").split("\n").slice(0, 4).join(" < ") });
    swallowed.get(s).n++;
};

let passed = 0, failed = 0;
function check(ok, what, more = "") {
    ok ? passed++ : failed++;
    log((ok ? "ok    " : "FAIL  ") + what + (more !== "" ? "  (" + more + ")" : ""));
    return ok;
}
const box = (c) => {
    const n = {};
    for (let i = 0; c && i < c.size; i++) {
        const s = c.getItem(i);
        if (s) n[s.typeId.replace("minecraft:", "")] = (n[s.typeId.replace("minecraft:", "")] ?? 0) + s.amount;
    }
    return n;
};
const add = (...all) => all.reduce((sum, n) => {
    for (const k in n) sum[k] = (sum[k] ?? 0) + n[k];
    return sum;
}, {});
const show = (n) => JSON.stringify(n).replace(/"/g, "");

/** A flat piece of ground of its own, high above the world, kept loaded. */
class Arena {
    constructor(i, name) {
        this.name = name;
        // far enough apart that no two loaded areas touch
        this.x = (i % 5) * 112;
        this.z = Math.floor(i / 5) * 112;
    }
    p(x, y, z) { return { x: this.x + x, y: Y + y, z: this.z + z }; }
    a(x, y, z) { const p = this.p(x, y, z); return [p.x, p.y, p.z]; }
    fill(x0, y0, z0, x1, y1, z1, type, states) {
        for (let x = x0; x <= x1; x += 32) for (let z = z0; z <= z1; z += 32) for (let y = y0; y <= y1; y += 16) {
            dim().fillBlocks(new BlockVolume(this.p(x, y, z), this.p(Math.min(x1, x + 31), Math.min(y1, y + 15), Math.min(z1, z + 31))),
                BlockPermutation.resolve("minecraft:" + type, states));
        }
    }
    set(x, y, z, type, states) {
        dim().setBlockPermutation(this.p(x, y, z), BlockPermutation.resolve(type.includes(":") ? type : "minecraft:" + type, states));
    }
    type(x, y, z) { return dim().getBlock(this.p(x, y, z))?.typeId.replace("minecraft:", ""); }
    chest(x, y, z) { return dim().getBlock(this.p(x, y, z))?.getComponent("minecraft:inventory")?.container; }
    async open() {
        // a chunk more on each side: nothing moves in the outermost chunks of a ticking area (not even a falling egg)
        dim().runCommand(`tickingarea add ${this.x - 16} 0 ${this.z - 16} ${this.x + SIDE + 15} 0 ${this.z + SIDE + 15} t_${this.name} true`);
        for (let i = 0; i < 200; i++) {
            await system.waitTicks(5);
            // every chunk of it, not just the corners
            if ([0, 16, 32, SIDE - 1].flatMap((x) => [0, 16, 32, SIDE - 1].map((z) => [x, z])).every(([x, z]) => {
                try { return !!dim().getBlock(this.p(x, 0, z)); } catch { return false; }
            })) break;
        }
        // a block can be read a little before its whole chunk can be filled
        for (let i = 0; ; i++) {
            try {
                this.fill(0, -10, 0, SIDE - 1, -2, SIDE - 1, "stone");
                this.fill(0, -1, 0, SIDE - 1, -1, SIDE - 1, "grass_block");
                this.fill(0, 0, 0, SIDE - 1, 30, SIDE - 1, "air");
                if (i) log(`${this.name}: the ground was there after ${i * 10} more ticks`);
                break;
            } catch (err) {
                if (i >= 200) throw err;
                await system.waitTicks(10);
            }
        }
        await system.waitTicks(2);
    }
    bubie(x, z, set = {}) {
        const p = this.p(x, 0, z);
        const b = adopt(dim().spawnEntity("bubie:bubie", { x: p.x + 0.5, y: p.y, z: p.z + 0.5 }));
        b.setOwner({ id: "test", name: "Tester" });
        b.setEnergy(b.maxEnergy);
        if (set.tool) b.setTool(new ItemStack("minecraft:" + set.tool, 1));
        for (const [id, n] of set.give ?? []) b.give(new ItemStack("minecraft:" + id, n));
        if (set.chest) b.setChest(this.a(...set.chest));
        if (set.area) b.setArea([...this.a(...set.area.slice(0, 3)), ...this.a(...set.area.slice(3))]);
        for (const [k, v] of Object.entries(set.opt ?? {})) b.setOption(k, v);
        if (set.job !== undefined) b.setJob(set.job);
        if (set.job !== undefined) b.setMode(K.Mode.WORK);
        return b;
    }
    close() { dim().runCommand("tickingarea remove t_" + this.name); }
}
/** Waits for something; returns the ticks it took, or -1. */
async function until(done, max, b, seen = new Set()) {
    const t0 = system.currentTick;
    while (system.currentTick - t0 < max) {
        if (b) seen.add(K.STATUS_KEYS[b.status]);
        if (done()) return system.currentTick - t0;
        await system.waitTicks(10);
    }
    return -1;
}
const where = (b, a) => (b.e.isValid ? `now ${K.STATUS_KEYS[b.status]} at ${[b.e.location.x - a.x, b.e.location.y - Y, b.e.location.z - a.z].map((v) => v.toFixed(1))}` : "gone");
const holds = (b) => box(b.inv);

const SCENES = {
    async lumberjack(a) {
        const tree = (x, z, h, t) => {
            for (let dx = -2; dx <= 2; dx++) for (let dz = -2; dz <= 2; dz++) for (let dy = h - 2; dy <= h; dy++) a.set(x + dx, dy, z + dz, t + "_leaves", { persistent_bit: false });
            for (let y = 0; y < h; y++) a.set(x, y, z, t + "_log");
            return h;
        };
        a.set(16, 0, 16, "chest");
        const logs = tree(22, 16, 5, "oak") + tree(20, 23, 6, "birch") + tree(11, 21, 4, "oak");
        for (let y = 0; y < 3; y++) (a.set(9, y, 12, "spruce_log"), a.set(9, y, 13, "spruce_planks"));
        const b = a.bubie(17, 16, { tool: "iron_axe", give: [["oak_sapling", 2], ["birch_sapling", 1]], chest: [16, 0, 16], job: K.Job.LUMBERJACK });
        const wood = () => { const n = box(a.chest(16, 0, 16)); return (n.oak_log ?? 0) + (n.birch_log ?? 0); };
        const seen = new Set(), t = await until(() => wood() >= logs, 6000, b, seen);
        check(t >= 0 && wood() === logs, "lumberjack: all the wood is in the chest, no more, no less", `${wood()} of ${logs}, ${t} ticks, ${[...seen]}, ${where(b, a)}`);
        await system.waitTicks(200);
        check(a.type(22, 0, 16) === "oak_sapling" && a.type(20, 0, 23) === "birch_sapling", "lumberjack: replanted", `${a.type(22, 0, 16)}, ${a.type(20, 0, 23)}`);
        check(a.type(9, 0, 12) === "spruce_log", "lumberjack: left the log cabin alone");
        check(b.tool?.typeId === "minecraft:iron_axe", "lumberjack: still has its axe");
    },
    async digger(a) {
        a.set(16, 0, 16, "chest");
        a.fill(19, -2, 17, 22, -1, 20, "sand");
        a.fill(19, -2, 21, 22, -1, 22, "gravel");
        const b = a.bubie(17, 16, { tool: "iron_shovel", chest: [16, 0, 16], area: [19, -2, 17, 22, -1, 22], opt: { filter: K.DigFilter.SAND }, job: K.Job.DIGGER });
        const t = await until(() => b.status === K.Status.DONE, 8000, b);
        const n = add(box(a.chest(16, 0, 16)), holds(b));
        check(t >= 0 && n.sand === 32, "digger: 32 sand dug, 32 sand kept", `${show(n)}, ${t} ticks, ${where(b, a)}`);
        check(a.type(20, -1, 21) === "gravel", "digger: gravel was not in its filters");
    },
    async quarry(a) {
        a.set(16, 0, 16, "chest");
        const b = a.bubie(17, 16, { tool: "iron_pickaxe", chest: [16, 0, 16], area: [19, -4, 17, 23, -1, 21], job: K.Job.QUARRY });
        const t = await until(() => b.status === K.Status.DONE, 12000, b);
        let left = 0;
        for (let x = 19; x <= 23; x++) for (let y = -4; y <= -1; y++) for (let z = 17; z <= 21; z++) if (a.type(x, y, z) !== "air") left++;
        const n = add(box(a.chest(16, 0, 16)), holds(b));
        check(t >= 0 && left <= 4, "quarry: dug out, but for its staircase", `${left} blocks left, ${t} ticks, ${where(b, a)}`);
        check((n.cobblestone ?? 0) + (n.dirt ?? 0) === 100 - left, "quarry: every block that went is an item that came", `${show(n)}, 100 - ${left}`);
    },
    async farmer(a) {
        a.set(16, 0, 16, "chest");
        a.fill(19, -1, 17, 23, -1, 21, "farmland", { moisturized_amount: 7 });
        a.fill(19, 0, 17, 23, 0, 20, "wheat", { growth: 7 });
        a.fill(19, 0, 21, 23, 0, 21, "wheat", { growth: 3 });
        a.set(12, -1, 20, "sand");
        a.set(11, -1, 20, "water");
        for (let y = 0; y < 3; y++) a.set(12, y, 20, "reeds");
        a.set(12, 0, 24, "pumpkin");
        a.set(20, 0, 24, "sweet_berry_bush", { growth: 7 });
        const b = a.bubie(17, 16, { chest: [16, 0, 16], job: K.Job.FARMER });
        const c = () => box(a.chest(16, 0, 16));
        const t = await until(() => c().wheat >= 20 && c().sugar_cane >= 2 && c().sweet_berries >= 1, 6000, b);
        check(t >= 0 && c().wheat === 20 && c().sugar_cane === 2, "farmer: wheat, cane and berries are in the chest", `${show(c())}, ${t} ticks, ${where(b, a)}`);
        let again = 0;
        for (let x = 19; x <= 23; x++) for (let z = 17; z <= 20; z++) if (a.type(x, 0, z) === "wheat") again++;
        check(again === 20, "farmer: replanted", `${again} of 20`);
        check(a.type(20, 0, 21) === "wheat" && a.type(12, 0, 20) === "reeds" && a.type(20, 0, 24) === "sweet_berry_bush", "farmer: left the unripe wheat, the foot of the cane and the bush");
    },
    async miner(a) {
        a.set(16, 0, 16, "chest");
        a.fill(21, 0, 14, 21, 2, 18, "stone");
        a.set(21, 0, 15, "coal_ore");
        a.set(21, 1, 16, "iron_ore");
        a.set(21, 0, 17, "diamond_ore");
        const b = a.bubie(17, 16, { tool: "stone_pickaxe", chest: [16, 0, 16], job: K.Job.MINER });
        const c = () => box(a.chest(16, 0, 16));
        let t = await until(() => c().coal >= 1 && c().raw_iron >= 1, 5000, b);
        check(t >= 0 && a.type(21, 0, 17) === "diamond_ore", "miner: coal and iron, and the diamond waits for a better pickaxe", `${show(c())}, ${t} ticks, ${where(b, a)}`);
        a.chest(16, 0, 16).addItem(new ItemStack("minecraft:iron_pickaxe", 1));
        t = await until(() => c().diamond >= 1, 6000, b);
        check(t >= 0 && b.tool?.typeId === "minecraft:iron_pickaxe" && c().stone_pickaxe === 1, "miner: fetched the iron pickaxe, left the stone one, mined the diamond", `${show(c())}, ${t} ticks, ${where(b, a)}`);
    },
    async tunnel(a) {
        a.fill(19, 0, 11, 37, 4, 23, "stone");
        a.set(23, 0, 18, "iron_ore");
        a.set(23, 0, 19, "iron_ore");
        a.set(16, 0, 16, "chest");
        const b = a.bubie(17, 16, { tool: "iron_pickaxe", give: [["torch", 16]], chest: [16, 0, 16], area: [19, 0, 13, 30, 1, 21],
            opt: { mineMode: K.MineMode.TUNNEL, tunnelDir: 5 }, job: K.Job.MINER });
        const t = await until(() => b.status === K.Status.DONE, 14000, b);
        let shut = 0, torches = 0;
        for (let x = 19; x <= 30; x++) {
            if (a.type(x, 1, 17) === "stone") shut++;
            if (a.type(x, 0, 17) === "torch") torches++;
        }
        check(t >= 0 && !shut, "tunnel: the corridor is open", `${shut} blocks in it, ${torches} torches, ${t} ticks, ${where(b, a)}`);
        check(a.type(23, 0, 19) === "air", "tunnel: took the vein beside it");
        check(torches >= 1, "tunnel: lit");
    },
    async collector(a) {
        a.set(16, 0, 16, "chest");
        const b = a.bubie(17, 16, { chest: [16, 0, 16], job: K.Job.COLLECTOR });
        for (const [x, z, id, n] of [[20, 18, "egg", 5], [13, 20, "feather", 3], [22, 13, "wheat", 20]]) dim().spawnItem(new ItemStack("minecraft:" + id, n), a.p(x + 0.5, 0.2, z + 0.5));
        const c = () => box(a.chest(16, 0, 16)), t = await until(() => c().egg && c().feather && c().wheat, 4000, b);
        check(t >= 0 && show(c()).length > 5 && c().egg === 5 && c().feather === 3 && c().wheat === 20, "collector: all three drops, exactly", `${show(c())}, ${t} ticks, ${where(b, a)}`);
    },
    async courier(a) {
        a.set(16, 0, 16, "chest");
        a.set(20, 0, 18, "barrel");
        a.set(13, 0, 20, "furnace");
        a.set(21, 0, 13, "chest");
        const put = (at, id, n, slot) => slot === undefined ? a.chest(...at).addItem(new ItemStack("minecraft:" + id, n)) : a.chest(...at).setItem(slot, new ItemStack("minecraft:" + id, n));
        put([20, 0, 18], "cobblestone", 64);
        put([20, 0, 18], "oak_log", 12);
        put([13, 0, 20], "iron_ingot", 6, 2);
        put([21, 0, 13], "oak_log", 1);
        const b = a.bubie(17, 16, { chest: [16, 0, 16], job: K.Job.COURIER });
        const own = () => box(a.chest(16, 0, 16));
        let t = await until(() => own().cobblestone === 64 && own().oak_log === 13 && own().iron_ingot === 6, 4000, b);
        check(t >= 0, "courier: gathered everything", `${show(own())}, ${t} ticks, ${where(b, a)}`);
        put([21, 0, 13], "oak_log", 1);
        b.setOption("courierMode", K.CourierMode.SORT);
        t = await until(() => box(a.chest(21, 0, 13)).oak_log === 14 && !own().cobblestone, 6000, b);
        const all = add(own(), box(a.chest(21, 0, 13)), box(a.chest(20, 0, 18)), holds(b));
        check(t >= 0, "courier: sorted the logs to the logs", `${show(box(a.chest(21, 0, 13)))}, ${t} ticks, ${where(b, a)}`);
        check(all.cobblestone === 64 && all.oak_log === 14, "courier: nothing lost, nothing doubled", show(all));
    },
    async rancher(a) {
        a.set(16, 0, 16, "chest");
        const f = (type, x, z) => { const e = dim().spawnEntity(type, a.p(x + 0.5, 0, z + 0.5)); e.nameTag = "t";
            // one in twenty is born a calf, which gives no milk and has no young
            if (e.hasComponent("minecraft:is_baby")) e.triggerEvent("minecraft:ageable_grow_up");
            return e; };
        a.fill(8, 0, 8, 28, 0, 8, "oak_fence");
        a.fill(8, 0, 28, 28, 0, 28, "oak_fence");
        a.fill(8, 0, 8, 8, 0, 28, "oak_fence");
        a.fill(28, 0, 8, 28, 0, 28, "oak_fence");
        f("minecraft:sheep", 20, 18);
        f("minecraft:cow", 19, 13);
        f("minecraft:cow", 14, 20);
        const b = a.bubie(17, 16, { tool: "shears", give: [["bucket", 1], ["wheat", 4]], chest: [16, 0, 16], job: K.Job.RANCHER });
        const c = () => box(a.chest(16, 0, 16)), wool = () => Object.keys(c()).filter((k) => /wool/.test(k)).length;
        const cows = () => dim().getEntities({ type: "minecraft:cow", location: a.p(18, 0, 18), maxDistance: 30 }).length;
        const t = await until(() => wool() && c().milk_bucket === 1 && cows() === 3, 5000, b);
        check(t >= 0, "rancher: wool, milk and a calf", `${show(c())}, ${cows()} cows, ${t} ticks, ${where(b, a)}`);
    },
    async guard(a) {
        a.set(16, 0, 16, "chest");
        const b = a.bubie(17, 16, { tool: "iron_sword", chest: [16, 0, 16], job: K.Job.GUARD });
        await system.waitTicks(100);
        check(b.status === K.Status.ON_GUARD, "guard: on guard", where(b, a));
        const z = dim().spawnEntity("minecraft:zombie", a.p(21.5, 0, 19.5));
        z.nameTag = "t";
        z.addEffect("fire_resistance", 20000);
        const t = await until(() => !z.isValid || (z.getComponent("minecraft:health")?.currentValue ?? 0) <= 0, 1200, b);
        check(t >= 0, "guard: dealt with a zombie", `${t} ticks, health ${b.health}, ${where(b, a)}`);
        const sword = b.tool; // held on to: a component is gone with the item it came from
        check((sword?.getComponent("minecraft:durability")?.damage ?? 0) > 0, "guard: the sword wore a little");
    },
    async dummy(a) {
        const b = a.bubie(17, 16, { job: K.Job.DUMMY });
        await system.waitTicks(40);
        const z = dim().spawnEntity("minecraft:cow", a.p(19.5, 0, 16.5));
        b.e.applyDamage(8, { cause: "entityAttack", damagingEntity: z });
        await system.waitTicks(20);
        check(b.e.isValid && b.health === 20 && b.status === K.Status.TRAINING, "dummy: keeps its health", `health ${b.health}, ${b.hits.length} hits, ${where(b, a)}`);
        b.setJob(K.Job.NONE);
        await system.waitTicks(20);
        for (let i = 0; i < 6; i++) (b.e.applyDamage(9, { cause: "entityAttack", damagingEntity: z }), await system.waitTicks(15));
        check(b.e.isValid && b.d.off, "at 0 health it switches off and is not lost", `off ${b.d.off}, health ${b.health}`);
        b.e.applyDamage(1000, { cause: "entityAttack", damagingEntity: z });
        await system.waitTicks(10);
        check(b.e.isValid, "and cannot be killed while off");
        const c = a.bubie(20, 20, { give: [["diamond", 7]] });
        c.e.kill();
        await system.waitTicks(60);
        const drops = add(...dim().getEntities({ type: "minecraft:item", location: a.p(20, 0, 20), maxDistance: 8 }).map((e) => {
            const s = e.getComponent("minecraft:item").itemStack;
            return { [s.typeId]: s.amount };
        }));
        check(drops["bubie:bubie"] === 1 && drops["minecraft:diamond"] === 7, "/kill: it drops as its item, with what it carried", show(drops));
    },
    async station(a) {
        a.set(16, 0, 16, "bubie:bubie_station");
        await system.waitTicks(10);
        ensureStation(dim(), a.p(16, 0, 16));
        await system.waitTicks(5);
        const s = stationAt(dim(), a.p(16, 0, 16));
        if (!check(!!s, "station: has its core")) return;
        addFuel(s, 28);
        a.fill(30, 0, 14, 30, 2, 18, "stone");
        for (let z = 14; z <= 18; z++) a.set(30, 1, z, "coal_ore");
        const b = a.bubie(26, 16, { tool: "iron_pickaxe", area: [25, 0, 12, 31, 3, 20] });
        b.setHome(a.a(16, 0, 16));
        b.setJob(K.Job.MINER);
        b.setMode(K.Mode.WORK);
        await system.waitTicks(60);
        b.setEnergy(Math.floor(cfg.maxEnergy * 0.03));
        const seen = new Set();
        let t = await until(() => b.energyFraction >= 0.95, 4000, b, seen);
        check(t >= 0 && s.fuel < 28, "station: it went home and charged from the tank", `fuel ${s.fuel}, ${t} ticks, ${[...seen]}, ${where(b, a)}`);
        t = await until(() => (box(inventoryOf(s.e)).coal ?? 0) >= 1, 4000, b);
        check(t >= 0, "station: and went back to work, storing at home", `${show(box(inventoryOf(s.e)))}, ${where(b, a)}`);
    },
    async pit(a) {
        // a deep hole with water in its wall
        a.set(16, 0, 16, "chest");
        a.fill(24, -5, 16, 26, -3, 18, "water");
        const b = a.bubie(17, 16, { tool: "diamond_pickaxe", chest: [16, 0, 16], area: [19, -9, 15, 23, -1, 19], give: [["cobblestone", 32]], job: K.Job.QUARRY });
        const t = await until(() => b.status === K.Status.DONE, 16000, b);
        const p = b.e.location;
        let wet = 0;
        for (let x = 19; x <= 23; x++) for (let y = -9; y <= -1; y++) for (let z = 15; z <= 19; z++) if (/water/.test(a.type(x, y, z))) wet++;
        check(t >= 0, "deep pit with water: finished", `${wet} wet blocks, ${t} ticks, ${where(b, a)}`);
        const back = await until(() => b.e.location.y > Y - 1.1, 600, b);
        check(back >= 0, "deep pit: climbed out again", `y ${(p.y - Y).toFixed(1)}`);
    },
};

/** How long the server takes for a tick, over a while: average and worst, in ms (50 is keeping up). */
async function pace(ticks) {
    let last = Date.now(), worst = 0;
    const t0 = last, c0 = system.currentTick;
    while (system.currentTick - c0 < ticks) {
        await system.waitTicks(1);
        const n = Date.now();
        worst = Math.max(worst, n - last);
        last = n;
    }
    return { avg: (last - t0) / ticks, worst };
}

/** @param {Arena} a */
async function crowd(a) {
    const calm = await pace(200);
    let logs = 0;
    for (let i = 0; i < 5; i++) for (let j = 0; j < 5; j++) {
        const x = 22 + i * 5, z = 6 + j * 5;
        for (let dx = -1; dx <= 1; dx++) for (let dz = -1; dz <= 1; dz++) for (let y = 4; y <= 5; y++) a.set(x + dx, y, z + dz, "oak_leaves", { persistent_bit: false });
        for (let y = 0; y < 5; y++, logs++) a.set(x, y, z, "oak_log");
    }
    a.set(18, 0, 14, "chest");
    a.set(18, 0, 18, "chest");
    a.set(12, 0, 34, "chest");
    const team = [];
    for (let i = 0; i < 20; i++) {
        team.push(i < 10 ? a.bubie(12 + (i % 5), 12 + Math.floor(i / 5), { tool: "iron_axe", give: [["oak_sapling", 4]], chest: i % 2 ? [18, 0, 14] : [18, 0, 18], area: [20, -2, 4, 44, 9, 28], job: K.Job.LUMBERJACK })
            : a.bubie(10 + (i % 5), 30 + Math.floor(i / 5), { tool: "iron_pickaxe", chest: [12, 0, 34], area: [16, -4, 34, 25, -1, 43], job: K.Job.QUARRY }));
    }
    const t0 = system.currentTick, w0 = Date.now();
    const wood = () => add(box(a.chest(18, 0, 14)), box(a.chest(18, 0, 18)), ...team.map(holds)).oak_log ?? 0;
    const quarry = () => team.slice(10).every((b) => b.status === K.Status.DONE);
    const trace = [];
    const feet = [];
    for (let i = 0; i < 5; i++) for (let j = 0; j < 5; j++) feet.push(a.p(22 + i * 5, 0, 6 + j * 5));
    const watch = system.runInterval(() => {
        const t = system.currentTick - t0;
        if (t > 260) return;
        const taken = feet.filter((f) => takenByOther(dim().id, f, "nobody", 2)).length;
        trace.push(`${t}: ${taken} taken; ` + team.slice(0, 10).map((b) => {
            const r = b.runner, l = b.e.location, g = r.target;
            return `[${K.STATUS_KEYS[b.status]} s${r.state} m${b.mover.state} ${(l.x - a.x).toFixed(1)},${(l.y - Y).toFixed(1)},${(l.z - a.z).toFixed(1)}`
                + (g ? ` >${g.x - a.x},${g.y - Y},${g.z - a.z}` : "") + ` f${r.moveFails} b${[...r.blacklist].map(([k, u]) => k + "+" + (u - system.currentTick)).join("/")}]`;
        }).join(" "));
    }, 10);
    const busy = await pace(600);
    system.clearRun(watch);
    const standing = () => {
        let n = 0;
        for (let i = 0; i < 5; i++) for (let j = 0; j < 5; j++) for (let y = 0; y < 5; y++) if (a.type(22 + i * 5, y, 6 + j * 5) === "oak_log") n++;
        return n;
    };
    const look = (when) => log(`${when}: ${standing()} logs standing; chests ${[[18, 0, 14], [18, 0, 18], [12, 0, 34]].map((p) => a.type(...p) + show(box(a.chest(...p))))}; `
        + team.map((b) => K.STATUS_KEYS[b.status] + (b.tool ? "" : "(no tool)") + show(holds(b))).join(" "));
    look("after 600 ticks");
    if (standing()) {
        for (const line of trace.slice(0, 3)) log(line);
        // is it the Bubies, or does nothing move here? A cow and an item in the air, beside them and further in
        for (const [x, z] of [[14, 10], [24, 24]]) {
            const cow = dim().spawnEntity("minecraft:cow", a.p(x + 0.5, 6, z + 0.5));
            const item = dim().spawnItem(new ItemStack("minecraft:egg", 1), a.p(x + 2.5, 6, z + 0.5));
            await system.waitTicks(40);
            log(`dropped from 6 blocks up at ${x},${z}: the cow is at ${cow.isValid ? (cow.location.y - Y).toFixed(1) : "?"}, the egg at ${item.isValid ? (item.location.y - Y).toFixed(1) : "?"}`);
            for (const e of [cow, item]) if (e.isValid) e.remove();
        }
        const stuck = team[0].e;
        const from = stuck.location;
        stuck.teleport(a.p(24.5, 0, 24.5));
        await system.waitTicks(100);
        log(`a Bubie moved further in: ${K.STATUS_KEYS[team[0].status]}, now ${(stuck.location.x - a.x).toFixed(1)},${(stuck.location.z - a.z).toFixed(1)}; it was at ${(from.x - a.x).toFixed(1)},${(from.z - a.z).toFixed(1)}`);
        // why is a tree not good enough?
        const b = team[0], job = b.runner.job, foot = dim().getBlock(a.p(22, 0, 6));
        let raw;
        try {
            raw = dim().getBlocks(new BlockVolume(a.p(20, -2, 4), a.p(44, 9, 28)), { includeTypes: logTypes() }, true).getBlockLocationIterator();
            raw = [...raw].length;
        } catch (err) {
            raw = String(err);
        }
        log(`why: ${logTypes().length} kinds of log; the search finds ${raw}; foot ${foot?.typeId} on ${foot?.below()?.typeId}; leaves ${a.type(21, 4, 6)} ${a.type(22, 5, 6)}; `
            + `target ${job?.isTarget?.(foot)}; tree ${job?.findTree?.(foot.location)?.length}; area ${JSON.stringify(b.workArea)}; tick ${system.currentTick}; `
            + `scanner ${JSON.stringify({ ...job?.scanner, tiles: job?.scanner?.tiles.length })}; blacklist ${b.runner.blacklist.size}; loose ${b.runner.nearestLooseItem(1e9)?.typeId}`);
    }
    const t = await until(() => wood() >= logs && quarry(), 5000);
    look("at the end");
    log(`pace: calm ${calm.avg.toFixed(1)} ms a tick (worst ${calm.worst}), 20 Bubies ${busy.avg.toFixed(1)} (worst ${busy.worst}), all of it ${((Date.now() - w0) / (system.currentTick - t0)).toFixed(1)}`);
    check(busy.avg < 52, "20 Bubies: the server keeps its 20 ticks a second");
    check(wood() === logs, "20 Bubies: every log once", `${wood()} of ${logs}, ${t} ticks`);
    let left = 0;
    for (let x = 16; x <= 25; x++) for (let y = -4; y <= -1; y++) for (let z = 34; z <= 43; z++) if (a.type(x, y, z) !== "air") left++;
    const n = add(box(a.chest(12, 0, 34)), ...team.slice(10).map(holds));
    check(quarry() && (n.cobblestone ?? 0) + (n.dirt ?? 0) === 400 - left, "20 Bubies: the shared quarry adds up", `${show(n)}, 400 - ${left}; ${team.slice(10).map((b) => K.STATUS_KEYS[b.status])}`);
    return a;
}

/** What has to be the same after the world was closed and opened again. */
function picture(a) {
    const list = [];
    for (const b of bubies.values()) {
        const l = b.e.location;
        if (l.x < a.x || l.x > a.x + SIDE || l.z < a.z || l.z > a.z + SIDE) continue;
        list.push([b.uid, b.name, b.d.job, b.d.mode, b.d.area, b.d.chest, b.tool?.typeId ?? "", holds(b)]);
    }
    list.sort((p, q) => (p[0] < q[0] ? -1 : 1));
    return { list, chests: [[18, 0, 14], [18, 0, 18], [12, 0, 34]].map((p) => box(a.chest(...p))) };
}

function finish(what) {
    for (const [s, e] of swallowed) log(`swallowed ${e.n}x: ${s} | ${e.at}`);
    log(`${what}: ${passed} ok, ${failed} failed`);
    log("END");
}

async function first() {
    for (const rule of ["domobspawning false", "dodaylightcycle false", "randomtickspeed 0", "domobloot true", "doweathercycle false"]) dim().runCommand("gamerule " + rule);
    dim().runCommand("time set 1000");
    dim().runCommand("difficulty normal");
    cfg.maxPerPlayer = 64;
    const only = typeof SELFTEST_ONLY === "string" && SELFTEST_ONLY ? SELFTEST_ONLY.split(",") : null;
    // the crowd's ground first: after a dozen areas came and went, the server no longer loads all of a new one
    const a = new Arena(19, "crowd");
    await a.open();
    const names = Object.keys(SCENES).filter((n) => !only || only.includes(n));
    for (let i = 0; i < names.length; i += 7) {
        await Promise.all(names.slice(i, i + 7).map(async (n, k) => {
            const a = new Arena(i + k, n);
            try {
                await a.open();
                await SCENES[n](a);
            } catch (err) {
                check(false, n + ": the scene itself broke", String(err) + " " + String(err?.stack).split("\n").slice(0, 3).join(" < "));
            }
            for (const b of [...bubies.values()]) {
                const l = b.e.isValid ? b.e.location : null;
                if (l && l.x >= a.x && l.x <= a.x + SIDE && l.z >= a.z && l.z <= a.z + SIDE) b.e.remove();
            }
            a.close();
        }));
    }
    await crowd(a);
    for (const b of bubies.values()) if (b.e.isValid) b.setMode(K.Mode.STAY);
    await system.waitTicks(60);
    world.setDynamicProperty(SAVED, JSON.stringify(picture(a)));
    finish("first start");
}

async function second(saved) {
    const a = new Arena(19, "crowd");
    await until(() => bubies.size >= 20, 600);
    await system.waitTicks(100);
    const was = JSON.parse(saved), now = picture(a);
    check(now.list.length === was.list.length, "after closing the world: all the Bubies are there", `${now.list.length} of ${was.list.length}`);
    check(JSON.stringify(now.list) === JSON.stringify(was.list), "with their jobs, areas, chests, tools and cargo", JSON.stringify(now.list) === JSON.stringify(was.list) ? "" : `${JSON.stringify(was.list[0])} / ${JSON.stringify(now.list[0])}`);
    check(JSON.stringify(now.chests) === JSON.stringify(was.chests), "and the chests hold what they held", show(now.chests));
    const b = [...bubies.values()].find((x) => x.d.job === K.Job.LUMBERJACK);
    b.setMode(K.Mode.WORK);
    const t = await until(() => b.status === K.Status.NOTHING_TO_DO || b.status === K.Status.WORKING, 400, b);
    check(t >= 0, "and one goes back to work", where(b, a));
    world.setDynamicProperty(SAVED, undefined);
    finish("second start");
}

world.afterEvents.worldLoad.subscribe(() => system.runTimeout(() => {
    const saved = world.getDynamicProperty(SAVED);
    log("START " + (saved ? "second" : "first"));
    (saved ? second(saved) : first()).catch((err) => {
        check(false, "the test broke", String(err) + "\n" + err?.stack);
        finish("broken");
    });
}, 40));
