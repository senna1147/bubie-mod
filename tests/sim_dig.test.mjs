// The digging jobs: Quarry (with its staircase), Digger (filters), Miner (veins, and a branch tunnel with torches).
import assert from "node:assert/strict";
import { test } from "node:test";
import { K, ItemStack, assertClean, giveTool, newBubie, newPlayer, sim } from "./helpers.mjs";

const player = newPlayer("Senna", 0.5, 64, 0.5);

async function work(b, done, max, what) {
    const seen = new Set();
    for (let t = 0; t < max && !done(); t += 20) {
        await sim.run(20);
        seen.add(K.STATUS_KEYS[b.status]);
    }
    assert.ok(done(), `${what} (statuses seen: ${[...seen]}; now ${K.STATUS_KEYS[b.status]} at ${JSON.stringify(b.e.location)})`);
}

test("quarry: digs its marked area out, layer by layer, and leaves a staircase", async () => {
    player._loc = { x: 198.5, y: 64, z: 198.5 };
    sim.setBlock(199, 64, 199, "minecraft:chest");
    const b = await newBubie(player, 200, 63, 199);
    giveTool(b, "minecraft:iron_pickaxe");
    b.setChest([199, 64, 199]);
    b.setArea([202, 60, 200, 206, 63, 204]); // 5 x 4 x 5
    b.setJob(K.Job.QUARRY);
    b.setMode(K.Mode.WORK);
    await work(b, () => b.status === K.Status.DONE, 12000, "the quarry finishes");
    let left = 0;
    for (let x = 202; x <= 206; x++) for (let y = 60; y <= 63; y++) for (let z = 200; z <= 204; z++) {
        if (sim.block(x, y, z) !== "minecraft:air") left++;
    }
    assert.equal(left, 4, "only the four steps of the staircase are left (one per layer)");
    const chest = sim.container(199, 64, 199);
    assert.ok(chest.count("minecraft:cobblestone") + b.count("minecraft:cobblestone") >= 70, "the stone was kept");
    assert.ok(chest.count("minecraft:dirt") + b.count("minecraft:dirt") >= 20, "and the dirt from the top layer (some stays with it, to plug water)");
    assertClean("after the quarry");
});

test("digger: takes only what its filters say", async () => {
    player._loc = { x: 298.5, y: 64, z: 298.5 };
    sim.setBlock(299, 64, 299, "minecraft:chest");
    sim.fill(302, 62, 300, 305, 63, 303, "minecraft:sand");
    sim.fill(302, 62, 304, 305, 63, 305, "minecraft:gravel");
    const b = await newBubie(player, 300, 63, 299);
    giveTool(b, "minecraft:iron_shovel");
    b.setChest([299, 64, 299]);
    b.setArea([302, 62, 300, 305, 63, 305]);
    b.setOption("filter", K.DigFilter.SAND);
    b.setJob(K.Job.DIGGER);
    b.setMode(K.Mode.WORK);
    await work(b, () => b.status === K.Status.DONE, 8000, "the digger finishes");
    const chest = sim.container(299, 64, 299);
    assert.equal(chest.count("minecraft:sand") + b.count("minecraft:sand"), 32);
    assert.equal(sim.block(303, 63, 304), "minecraft:gravel", "gravel was not in its filters");
    assertClean("after the digger");
});

test("miner (vein): mines the ores open to the air, and needs the right pickaxe", async () => {
    player._loc = { x: 398.5, y: 64, z: 398.5 };
    sim.setBlock(399, 64, 399, "minecraft:chest");
    // a rock face with ores showing
    sim.fill(404, 64, 398, 404, 66, 402, "minecraft:stone");
    sim.setBlock(404, 64, 399, "minecraft:coal_ore");
    sim.setBlock(404, 65, 400, "minecraft:iron_ore");
    sim.setBlock(404, 64, 401, "minecraft:diamond_ore");
    const b = await newBubie(player, 400, 63, 399);
    giveTool(b, "minecraft:stone_pickaxe"); // stone cannot mine diamond
    b.setChest([399, 64, 399]);
    b.setJob(K.Job.MINER);
    b.setMode(K.Mode.WORK);
    const chest = sim.container(399, 64, 399);
    await work(b, () => chest.count("minecraft:coal") >= 1 && chest.count("minecraft:raw_iron") >= 1, 5000, "coal and iron are in the chest");
    assert.equal(sim.block(404, 64, 401), "minecraft:diamond_ore", "the diamond waits for a better pickaxe");
    // an iron pickaxe in the chest: it goes and fetches it by itself
    chest.addItem(new ItemStack("minecraft:iron_pickaxe", 1));
    await work(b, () => chest.count("minecraft:diamond") >= 1, 6000, "it swapped pickaxes and mined the diamond");
    assert.equal(b.tool?.typeId, "minecraft:iron_pickaxe");
    // coal may give none, as in the game; a diamond always gives some
    assert.ok(b.d.xp + player.xp >= 3, "the ore experience goes to its owner (kept until they come by)");
    assertClean("after the vein miner");
});

test("miner (tunnel): a branch tunnel with torches, and the ores it uncovers", async () => {
    player._loc = { x: 498.5, y: 64, z: 498.5 };
    // a hillside: stone from y 64 to 68, the tunnel goes in at ground level
    sim.fill(502, 64, 494, 520, 68, 506, "minecraft:stone");
    sim.setBlock(506, 64, 501, "minecraft:iron_ore");
    sim.setBlock(506, 64, 502, "minecraft:iron_ore");
    sim.setBlock(499, 64, 499, "minecraft:chest");
    const b = await newBubie(player, 500, 63, 499);
    giveTool(b, "minecraft:iron_pickaxe");
    b.give(new ItemStack("minecraft:torch", 16));
    b.setChest([499, 64, 499]);
    b.setArea([502, 64, 496, 513, 65, 504]); // 12 long (x), 9 wide (z)
    b.setOption("mineMode", K.MineMode.TUNNEL);
    b.setOption("tunnelDir", 5); // east
    b.setJob(K.Job.MINER);
    b.setMode(K.Mode.WORK);
    await work(b, () => b.status === K.Status.DONE, 16000, "the tunnel is finished");
    for (let x = 502; x <= 513; x++) {
        assert.notEqual(sim.block(x, 65, 500), "minecraft:stone", `the main corridor is open at x=${x}`);
        assert.ok(["minecraft:air", "minecraft:torch"].includes(sim.block(x, 64, 500)), `floor level open at x=${x}`);
    }
    assert.equal(sim.block(506, 64, 498), "minecraft:air", "a side branch");
    assert.equal(sim.block(505, 64, 498), "minecraft:stone", "but not between branches");
    assert.equal(sim.block(506, 64, 501), "minecraft:air", "the ore beside the branch was taken");
    assert.equal(sim.block(506, 64, 502), "minecraft:air", "and the rest of its vein");
    let torches = 0;
    for (let x = 502; x <= 513; x++) if (sim.block(x, 64, 500) === "minecraft:torch") torches++;
    assert.ok(torches >= 1, "it lit its tunnel");
    assertClean("after the tunnel");
});
