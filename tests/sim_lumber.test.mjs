// A Lumberjack with a chest and three trees: fells them whole, replants, stores the wood.
import assert from "node:assert/strict";
import { test } from "node:test";
import { K, ItemStack, assertClean, giveTool, newBubie, newPlayer, sim, until } from "./helpers.mjs";

function tree(x, z, height = 5, type = "oak") {
    for (let y = 64; y < 64 + height; y++) sim.setBlock(x, y, z, `minecraft:${type}_log`, { pillar_axis: "y" });
    for (let dx = -2; dx <= 2; dx++) {
        for (let dz = -2; dz <= 2; dz++) {
            for (let dy = height - 2; dy <= height; dy++) {
                if (dx === 0 && dz === 0 && dy < height) continue;
                sim.setBlock(x + dx, 64 + dy, z + dz, `minecraft:${type}_leaves`, { persistent_bit: false });
            }
        }
    }
    return height;
}

test("lumberjack", async () => {
    const player = newPlayer("Senna", 98.5, 64, 98.5);
    sim.setBlock(100, 64, 100, "minecraft:chest");
    const logs = tree(105, 100) + tree(103, 106, 6, "birch") + tree(96, 104, 4);
    // a log cabin wall: logs touching planks, no leaves: it must be left alone
    for (let y = 64; y < 67; y++) {
        sim.setBlock(94, y, 97, "minecraft:spruce_log");
        sim.setBlock(94, y, 98, "minecraft:spruce_planks");
    }
    const b = await newBubie(player, 101, 63, 100);
    giveTool(b, "minecraft:iron_axe");
    b.give(new ItemStack("minecraft:oak_sapling", 2));
    b.give(new ItemStack("minecraft:birch_sapling", 1));
    b.setChest([100, 64, 100]);
    b.setJob(K.Job.LUMBERJACK);
    b.setMode(K.Mode.WORK);
    const seen = new Set();
    const chest = sim.container(100, 64, 100);
    const wood = () => chest.count("minecraft:oak_log") + chest.count("minecraft:birch_log");
    for (let t = 0; t < 6000 && wood() < logs; t += 20) {
        await sim.run(20);
        seen.add(K.STATUS_KEYS[b.status]);
    }
    assert.equal(wood(), logs, `all the wood is in the chest (statuses seen: ${[...seen]}; now ${K.STATUS_KEYS[b.status]} at ${JSON.stringify(b.e.location)})`);
    assert.equal(sim.block(105, 64, 100), "minecraft:oak_sapling", "replanted the oak");
    assert.equal(sim.block(103, 64, 106), "minecraft:birch_sapling", "replanted the birch");
    assert.equal(sim.block(94, 64, 97), "minecraft:spruce_log", "the cabin still stands");
    await until(() => b.status === K.Status.NOTHING_TO_DO, 600, "it settles down with nothing to do");
    assert.ok(b.e._inv.getItem(b.toolSlot)?.typeId === "minecraft:iron_axe", "kept its axe");
    assert.ok(sim.played.sounds.has("dig.wood") && sim.played.particles.has("bubie:debris"));
    assertClean("after the grove");
});
