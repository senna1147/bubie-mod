// Many Bubies at once: a dozen Lumberjacks in one grove, a dozen Quarries in one pit, half a dozen following their
// owner. They must share the work without tripping over each other, and the scripts must stay cheap per tick.
import assert from "node:assert/strict";
import { test } from "node:test";
import { K, ItemStack, assertClean, bubies, cfg, giveTool, newBubie, newPlayer, sim } from "./helpers.mjs";

const player = newPlayer("Senna", 100.5, 64, 100.5);
cfg.maxPerPlayer = 64;

function tree(x, z, height) {
    for (let y = 64; y < 64 + height; y++) sim.setBlock(x, y, z, "minecraft:oak_log");
    for (let dx = -1; dx <= 1; dx++) for (let dz = -1; dz <= 1; dz++) {
        if (dx || dz) sim.setBlock(x + dx, 64 + height - 1, z + dz, "minecraft:oak_leaves", { persistent_bit: false });
        sim.setBlock(x + dx, 64 + height, z + dz, "minecraft:oak_leaves", { persistent_bit: false });
    }
}

test("thirty Bubies", async () => {
    // the grove: 36 trees, two chests
    let logs = 0;
    for (let i = 0; i < 6; i++) for (let j = 0; j < 6; j++) {
        const h = 4 + ((i * 7 + j * 3) % 3);
        tree(108 + i * 4, 92 + j * 4, h);
        logs += h;
    }
    sim.setBlock(104, 64, 100, "minecraft:chest");
    sim.setBlock(104, 64, 104, "minecraft:chest");
    // the pit: 12 x 4 x 12
    sim.setBlock(70, 64, 100, "minecraft:chest");
    sim.setBlock(70, 64, 101, "minecraft:chest");
    const team = { lumber: [], quarry: [], follow: [] };
    for (let n = 0; n < 30; n++) {
        const b = await newBubie(player, 96 + (n % 6), 63, 96 + Math.floor(n / 6));
        if (n < 12) {
            giveTool(b, "minecraft:iron_axe");
            b.give(new ItemStack("minecraft:oak_sapling", 4));
            b.setChest(n % 2 ? [104, 64, 100] : [104, 64, 104]);
            b.setArea([106, 62, 90, 132, 75, 116]);
            b.setJob(K.Job.LUMBERJACK);
            b.setMode(K.Mode.WORK);
            team.lumber.push(b);
        } else if (n < 24) {
            giveTool(b, "minecraft:iron_pickaxe");
            b.setChest(n % 2 ? [70, 64, 100] : [70, 64, 101]);
            b.setArea([74, 60, 96, 85, 63, 107]);
            b.setJob(K.Job.QUARRY);
            b.setMode(K.Mode.WORK);
            team.quarry.push(b);
        } else {
            team.follow.push(b);
        }
    }
    assert.equal(bubies.size, 30);
    const stats = sim.stats;
    Object.assign(stats, { getBlocks: 0, getBlock: 0, getEntities: 0, apiMs: 0, scriptMs: 0 });
    const wood = () => sim.container(104, 64, 100).count("minecraft:oak_log") + sim.container(104, 64, 104).count("minecraft:oak_log")
        + team.lumber.reduce((n, b) => n + b.count("minecraft:oak_log"), 0);
    let ticks = 0, worst = 0;
    const quarryDone = () => team.quarry.every((b) => b.status === K.Status.DONE);
    while (ticks < 12000 && !(wood() >= logs && quarryDone())) {
        // the owner wanders, so the followers have somewhere to go
        if (ticks % 200 === 0) player._loc = { x: 96 + ((ticks / 200) % 5) * 3, y: 64, z: 86 + ((ticks / 200) % 3) * 2 };
        for (let i = 0; i < 20; i++) {
            const before = stats.scriptMs - stats.apiMs;
            await sim.run(1);
            worst = Math.max(worst, stats.scriptMs - stats.apiMs - before);
        }
        ticks += 20;
    }
    const perTick = (stats.scriptMs - stats.apiMs) / ticks;
    console.log(`thirty Bubies: ${ticks} ticks; scripts ${perTick.toFixed(3)} ms a tick on average, ${worst.toFixed(2)} ms at worst (Node); per tick: `
        + `${(stats.getBlocks / ticks).toFixed(2)} block searches, ${(stats.getBlock / ticks).toFixed(1)} block reads, ${(stats.getEntities / ticks).toFixed(2)} entity searches`);
    assert.equal(wood(), logs, `every log was felled once (statuses: ${team.lumber.map((b) => K.STATUS_KEYS[b.status])})`);
    assert.ok(quarryDone(), `the pit is finished (statuses: ${team.quarry.map((b) => K.STATUS_KEYS[b.status])})`);
    let left = 0;
    for (let x = 74; x <= 85; x++) for (let y = 60; y <= 63; y++) for (let z = 96; z <= 107; z++) if (sim.block(x, y, z) !== "minecraft:air") left++;
    assert.equal(left, 4, "only the staircase is left in the pit");
    for (const b of team.follow) assert.ok(Math.hypot(b.e.location.x - player.location.x, b.e.location.z - player.location.z) < 12, "the followers kept up");
    assert.ok(perTick < 1.0, `scripts stay cheap: ${perTick.toFixed(3)} ms a tick`);
    assert.ok(stats.getBlocks / ticks < 3.01, "block searches are rationed");
    assertClean("after thirty Bubies");
});
