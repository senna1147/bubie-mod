// The Farmer, the Collector, the Courier (gather and sort), the Rancher and the Guard.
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

test("farmer: harvests what is ripe, replants it, leaves the rest", async () => {
    player._loc = { x: 98.5, y: 64, z: 98.5 };
    sim.setBlock(99, 64, 99, "minecraft:chest");
    sim.fill(102, 63, 100, 106, 63, 104, "minecraft:farmland");
    sim.fill(102, 64, 100, 106, 64, 103, "minecraft:wheat", { growth: 7 });
    sim.fill(102, 64, 104, 106, 64, 104, "minecraft:wheat", { growth: 3 }); // not ripe
    sim.setBlock(104, 63, 102, "minecraft:water");
    sim.setBlock(104, 64, 102, "minecraft:air");
    // sugar cane three high next to it, and a pumpkin on its stem
    sim.setBlock(107, 64, 97, "minecraft:reeds");
    sim.setBlock(107, 65, 97, "minecraft:reeds");
    sim.setBlock(107, 66, 97, "minecraft:reeds");
    sim.setBlock(105, 64, 107, "minecraft:pumpkin_stem");
    sim.setBlock(106, 64, 107, "minecraft:pumpkin");
    sim.setBlock(107, 64, 105, "minecraft:sweet_berry_bush", { growth: 7 });
    const b = await newBubie(player, 100, 63, 99);
    b.setChest([99, 64, 99]);
    b.setJob(K.Job.FARMER);
    b.setMode(K.Mode.WORK);
    const chest = sim.container(99, 64, 99);
    await work(b, () => chest.count("minecraft:wheat") >= 19 && chest.count("minecraft:sugar_cane") >= 2 && chest.count("minecraft:pumpkin") >= 1
        && chest.count("minecraft:sweet_berries") >= 2, 6000, "the harvest is in the chest");
    for (let x = 102; x <= 106; x++) {
        for (let z = 100; z <= 103; z++) {
            if (x === 104 && z === 102) continue;
            const cell = sim.overworld()._get(x, 64, z);
            assert.equal(cell.type, "minecraft:wheat", `replanted at ${x},${z}`);
            assert.equal(cell.states.growth, 0);
        }
    }
    assert.equal(sim.overworld()._get(103, 64, 104).states.growth, 3, "unripe wheat was left alone");
    assert.equal(sim.block(107, 64, 97), "minecraft:reeds", "the bottom of the cane stays");
    assert.equal(sim.block(107, 65, 97), "minecraft:air", "the rest of it was cut");
    assert.equal(sim.block(105, 64, 107), "minecraft:pumpkin_stem");
    assert.equal(sim.overworld()._get(107, 64, 105).states.growth, 3, "the berry bush was picked, not broken");
    assert.equal(sim.block(104, 63, 102), "minecraft:water", "the farm keeps its water");
    assertClean("after the farm");
});

test("collector: picks up what lies in its area and stores it", async () => {
    player._loc = { x: 198.5, y: 64, z: 198.5 };
    sim.setBlock(199, 64, 199, "minecraft:chest");
    const b = await newBubie(player, 200, 63, 199);
    b.setChest([199, 64, 199]);
    b.setJob(K.Job.COLLECTOR);
    b.setMode(K.Mode.WORK);
    for (const [x, z, id, n] of [[203, 201, "minecraft:egg", 5], [196, 203, "minecraft:feather", 3], [205, 196, "minecraft:wheat", 20]]) {
        sim.overworld().spawnItem(new ItemStack(id, n), { x: x + 0.5, y: 64, z: z + 0.5 });
    }
    const chest = sim.container(199, 64, 199);
    await work(b, () => chest.total() === 28, 4000, "all three drops are in the chest");
    assertClean("after collecting");
});

test("courier: gathers from the containers of its area, then sorts them back", async () => {
    player._loc = { x: 298.5, y: 64, z: 298.5 };
    sim.setBlock(299, 64, 299, "minecraft:chest");
    sim.setBlock(303, 64, 301, "minecraft:barrel");
    sim.setBlock(296, 64, 303, "minecraft:furnace");
    sim.setBlock(304, 64, 296, "minecraft:chest");
    sim.container(303, 64, 301).addItem(new ItemStack("minecraft:cobblestone", 64));
    sim.container(303, 64, 301).addItem(new ItemStack("minecraft:oak_log", 12));
    const furnace = sim.container(296, 64, 303);
    furnace.setItem(0, new ItemStack("minecraft:raw_iron", 8)); // input: not to be touched
    furnace.setItem(1, new ItemStack("minecraft:coal", 4)); // fuel: not to be touched
    furnace.setItem(2, new ItemStack("minecraft:iron_ingot", 6)); // output
    sim.container(304, 64, 296).addItem(new ItemStack("minecraft:oak_log", 1));
    const b = await newBubie(player, 300, 63, 299);
    b.setChest([299, 64, 299]);
    b.setJob(K.Job.COURIER);
    b.setMode(K.Mode.WORK);
    const own = sim.container(299, 64, 299);
    await work(b, () => own.count("minecraft:cobblestone") === 64 && own.count("minecraft:oak_log") === 13 && own.count("minecraft:iron_ingot") === 6, 4000, "everything was gathered");
    assert.equal(furnace.count("minecraft:raw_iron"), 8, "the furnace keeps what it is smelting");
    assert.equal(furnace.count("minecraft:coal"), 4, "and its fuel");
    // now the other way round: file each item where the area keeps it
    sim.container(304, 64, 296).addItem(new ItemStack("minecraft:oak_log", 1));
    own.setItem(own._slots.findIndex((s) => s && s.typeId === "minecraft:oak_log"), new ItemStack("minecraft:oak_log", 12));
    b.setOption("courierMode", K.CourierMode.SORT);
    await work(b, () => sim.container(304, 64, 296).count("minecraft:oak_log") === 13 && own.count("minecraft:cobblestone") === 0, 6000, "the logs went to the chest that holds logs, the stone to an empty one");
    assert.equal(sim.container(303, 64, 301).count("minecraft:cobblestone") + sim.container(304, 64, 296).count("minecraft:cobblestone"), 64);
    assertClean("after the courier");
});

test("rancher: shears, milks and feeds a pair", async () => {
    player._loc = { x: 398.5, y: 64, z: 398.5 };
    sim.setBlock(399, 64, 399, "minecraft:chest");
    const sheep = sim.spawn("minecraft:sheep", { x: 403.5, y: 64, z: 401.5 });
    sheep._color = 14;
    const cow = sim.spawn("minecraft:cow", { x: 402.5, y: 64, z: 396.5 });
    sim.spawn("minecraft:cow", { x: 397.5, y: 64, z: 403.5 });
    const b = await newBubie(player, 400, 63, 399);
    giveTool(b, "minecraft:shears");
    b.give(new ItemStack("minecraft:bucket", 1));
    b.give(new ItemStack("minecraft:wheat", 4));
    b.setChest([399, 64, 399]);
    b.setJob(K.Job.RANCHER);
    b.setMode(K.Mode.WORK);
    const chest = sim.container(399, 64, 399);
    const cows = () => sim.overworld().getEntities({ type: "minecraft:cow" }).length;
    await work(b, () => chest.count("minecraft:red_wool") >= 1 && chest.count("minecraft:milk_bucket") === 1 && cows() === 3, 4000, "wool and milk in the chest, and a calf");
    assert.ok(sheep._sheared);
    assert.ok(cow.isValid);
    assert.equal(b.count("minecraft:wheat"), 2, "two wheat fed the pair; it keeps the rest");
    assertClean("after the ranch");
});

test("guard: fights a zombie in its area with its sword, leaves creepers alone, and does not run", async () => {
    player._loc = { x: 498.5, y: 64, z: 498.5 };
    sim.setBlock(499, 64, 499, "minecraft:chest");
    const b = await newBubie(player, 500, 63, 499);
    giveTool(b, "minecraft:iron_sword");
    b.setChest([499, 64, 499]);
    b.setJob(K.Job.GUARD);
    b.setMode(K.Mode.WORK);
    await sim.run(100);
    assert.equal(b.status, K.Status.ON_GUARD);
    const zombie = sim.spawn("minecraft:zombie", { x: 504.5, y: 64, z: 502.5 });
    const creeper = sim.spawn("minecraft:creeper", { x: 496.5, y: 64, z: 503.5 });
    await work(b, () => !zombie.isValid, 1200, "the zombie is dealt with");
    assert.ok(creeper.isValid, "the creeper was left alone");
    assert.ok(b.tool && b.tool.getComponent("minecraft:durability").damage > 0, "the sword wore a little");
    assertClean("after the guard");
});

test("dummy: takes the hit, keeps its health, shows the damage", async () => {
    player._loc = { x: 598.5, y: 64, z: 598.5 };
    const b = await newBubie(player, 600, 63, 599);
    b.setJob(K.Job.DUMMY);
    b.setMode(K.Mode.WORK);
    await sim.run(20);
    assert.ok(b.e._groups.has("bubie:dummy") && !b.e._groups.has("bubie:on"));
    player.hold(new ItemStack("minecraft:diamond_sword", 1));
    assert.equal(b.e.applyDamage(8, { cause: "entityAttack", damagingEntity: player }), true, "a Dummy can be hit by players");
    await sim.run(10);
    b.e.applyDamage(7, { cause: "entityAttack", damagingEntity: player });
    await sim.run(2);
    assert.equal(b.health, 20);
    assert.equal(b.hits.length, 2);
    assert.equal(b.hits[0].weapon, "diamond_sword");
    assert.equal(player.actionbar.translate, "bubie.dummy.hit");
    assert.deepEqual(player.actionbar.with, ["7", "15", "15"]);
    assert.equal(b.status, K.Status.TRAINING);
    b.setJob(K.Job.NONE);
    await sim.run(4);
    assert.ok(b.e._groups.has("bubie:on") && !b.e._groups.has("bubie:dummy"), "back to normal when the job changes");
    assertClean("after the dummy");
});

test("farmer: a bed left bare for want of a seed is planted once it has one", async () => {
    player._loc = { x: 698.5, y: 64, z: 698.5 };
    sim.setBlock(699, 64, 699, "minecraft:chest");
    for (let x = 702; x < 705; x++) {
        sim.setBlock(x, 63, 700, "minecraft:farmland");
        sim.setBlock(x, 64, 700, "minecraft:wheat", { growth: 7 });
    }
    const b = await newBubie(player, 700, 63, 699);
    b.setChest([699, 64, 699]);
    b.setJob(K.Job.FARMER);
    // a harvest without a single seed
    const give = b.give.bind(b);
    b.give = (stack) => (stack.typeId === "minecraft:wheat_seeds" ? undefined : give(stack));
    b.setMode(K.Mode.WORK);
    const type = (x) => sim.overworld().getBlock({ x, y: 64, z: 700 }).typeId;
    await work(b, () => [702, 703, 704].every((x) => type(x) === "minecraft:air"), 1200, "the wheat is cut");
    b.give = give;
    b.give(new ItemStack("minecraft:wheat_seeds", 3));
    await work(b, () => [702, 703, 704].every((x) => type(x) === "minecraft:wheat"), 1200, "and sown again");
    assertClean("after sowing the bare beds");
});
