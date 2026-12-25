// When things are not ideal: no area, no chest, a full chest, a worn tool, no energy, water in the way, a deep pit
// to climb out of, chunks that are not loaded, a Bubie that unloads and comes back, an owner who leaves.
import assert from "node:assert/strict";
import { test } from "node:test";
import { K, ItemStack, assertClean, bubies, cfg, giveTool, newBubie, newPlayer, sim, swallowed } from "./helpers.mjs";

const player = newPlayer("Senna", 98.5, 64, 98.5);

async function statuses(b, ticks) {
    const seen = new Set();
    for (let t = 0; t < ticks; t += 4) {
        await sim.run(4);
        seen.add(K.STATUS_KEYS[b.status]);
    }
    return seen;
}

test("it says what it is missing: an area, a chest with room, a tool, energy", async () => {
    const b = await newBubie(player, 100, 63, 100);
    b.setJob(K.Job.QUARRY);
    b.setMode(K.Mode.WORK);
    await sim.run(20);
    assert.equal(b.status, K.Status.NO_AREA);
    b.setArea([102, 60, 100, 180, 63, 104]);
    await sim.run(20);
    assert.equal(b.status, K.Status.AREA_TOO_BIG);
    b.setArea([102, 62, 100, 105, 63, 103]);
    assert.ok((await statuses(b, 1600)).has("no_tool"), "a quarry needs a pickaxe for the stone");
    giveTool(b, "minecraft:iron_pickaxe");
    // a tiny drive, so it fills up fast, and no chest
    b.d.drive = "hdd";
    for (let i = 0; i < 17; i++) b.e._inv.setItem(i, new ItemStack("minecraft:oak_planks", 64));
    const seen = await statuses(b, 2400);
    assert.ok(seen.has("no_chest"), `a full Bubie with nowhere to unload says so (${[...seen]})`);
    // a chest, but a full one
    sim.setBlock(99, 64, 101, "minecraft:chest");
    const chest = sim.container(99, 64, 101);
    for (let i = 0; i < 27; i++) chest.setItem(i, new ItemStack("minecraft:granite", 64));
    b.setChest([99, 64, 101]);
    assert.ok((await statuses(b, 1200)).has("chest_full"));
    for (let i = 0; i < 27; i++) chest.setItem(i, undefined);
    // out of energy, no Station
    b.setEnergy(0);
    await sim.run(20);
    assert.equal(b.status, K.Status.NO_ENERGY);
    b.d.fuel = 2; // redstone in its own tank
    await sim.run(60);
    assert.ok(b.energy > 0, "the tank fed the battery");
    const done = await statuses(b, 4000);
    assert.ok(done.has("done"), `it finished the pit (${[...done]})`);
    assertClean("after the hardships");
});

test("a worn tool stops it; a spare in its cargo is swapped in", async () => {
    player._loc = { x: 198.5, y: 64, z: 198.5 };
    sim.setBlock(199, 64, 199, "minecraft:chest");
    sim.fill(202, 64, 198, 204, 66, 201, "minecraft:stone");
    const b = await newBubie(player, 200, 63, 199);
    const worn = new ItemStack("minecraft:stone_pickaxe", 1);
    worn.getComponent("minecraft:durability").damage = 131 - 4;
    b.setTool(worn);
    b.setChest([199, 64, 199]);
    b.setArea([202, 64, 198, 204, 66, 201]);
    b.setJob(K.Job.QUARRY);
    b.setMode(K.Mode.WORK);
    const seen = await statuses(b, 1500);
    assert.ok(seen.has("tool_low"), `it stops before the tool breaks (${[...seen]})`);
    assert.ok(b.tool, "the tool is still there");
    b.give(new ItemStack("minecraft:iron_pickaxe", 1));
    const after = await statuses(b, 4000);
    assert.equal(b.tool.typeId, "minecraft:iron_pickaxe", "it took the good one from its cargo");
    assert.ok(after.has("done"), `and finished (${[...after]})`);
    assertClean("after the worn tool");
});

test("water beside the dig is plugged with filler first", async () => {
    player._loc = { x: 298.5, y: 64, z: 298.5 };
    sim.setBlock(299, 64, 299, "minecraft:chest");
    sim.fill(306, 63, 300, 306, 63, 303, "minecraft:water"); // a pond along the east side
    const b = await newBubie(player, 300, 63, 299);
    giveTool(b, "minecraft:iron_pickaxe");
    b.setChest([299, 64, 299]);
    b.setArea([302, 62, 300, 305, 63, 303]);
    b.setJob(K.Job.QUARRY);
    b.setMode(K.Mode.WORK);
    const seen = await statuses(b, 3000);
    assert.ok(seen.has("need_filler") || seen.has("done"), [...seen].join());
    b.give(new ItemStack("minecraft:cobblestone", 16));
    const after = await statuses(b, 5000);
    assert.ok(after.has("done"), `finished once it had something to plug the water with (${[...after]})`);
    let wet = 0;
    for (let z = 300; z <= 303; z++) if (sim.block(306, 63, z) === "minecraft:water") wet++;
    assert.equal(wet, 0, "the water next to the pit was plugged");
    assertClean("after the pond");
});

test("it climbs out of a deep pit to unload, and comes home when the job is done", async () => {
    player._loc = { x: 398.5, y: 64, z: 398.5 };
    sim.setBlock(399, 64, 399, "minecraft:chest");
    const b = await newBubie(player, 400, 63, 399);
    giveTool(b, "minecraft:diamond_pickaxe");
    b.d.chips = ["speed", "speed"];
    b.setChest([399, 64, 399]);
    b.setArea([402, 54, 400, 406, 63, 404]); // 5 x 10 x 5
    b.setJob(K.Job.QUARRY);
    b.setMode(K.Mode.WORK);
    const seen = await statuses(b, 14000);
    assert.ok(seen.has("done"), `the deep pit is finished (${[...seen]}; at ${JSON.stringify(b.e.location)})`);
    await sim.run(400);
    const l = b.e.location;
    assert.ok(Math.hypot(l.x - 399.5, l.z - 399.5) < 7 && l.y >= 63, `it came back up to its chest (${JSON.stringify(l)})`);
    assert.ok(sim.container(399, 64, 399).count("minecraft:cobblestone") > 150, "and brought the stone");
    assertClean("after the deep pit");
});

test("half its area in chunks that are not loaded: it works the rest and does not fall over", async () => {
    player._loc = { x: 498.5, y: 64, z: 498.5 };
    sim.setBlock(499, 64, 499, "minecraft:chest");
    for (const x of [503, 506, 515, 519]) for (let y = 64; y < 68; y++) sim.setBlock(x, y, 500, "minecraft:oak_log");
    for (const x of [503, 506, 515, 519]) sim.setBlock(x, 68, 500, "minecraft:oak_leaves", { persistent_bit: false });
    sim.loaded = (x) => x < 512;
    const b = await newBubie(player, 500, 63, 499);
    giveTool(b, "minecraft:iron_axe");
    b.setChest([499, 64, 499]);
    b.setArea([501, 62, 495, 522, 70, 505]);
    b.setJob(K.Job.LUMBERJACK);
    b.setMode(K.Mode.WORK);
    await sim.run(2500);
    assert.equal(sim.container(499, 64, 499).count("minecraft:oak_log"), 8, "the two trees it could reach");
    sim.loaded = null;
    await sim.run(2500);
    assert.equal(sim.container(499, 64, 499).count("minecraft:oak_log"), 16, "and the other two once their chunks loaded");
    assertClean("after the unloaded chunks");
});

test("a Bubie that unloads with its chunk comes back as it was and picks its work up again", async () => {
    player._loc = { x: 598.5, y: 64, z: 598.5 };
    sim.setBlock(599, 64, 599, "minecraft:chest");
    sim.fill(602, 62, 600, 605, 63, 603, "minecraft:sand");
    const b = await newBubie(player, 600, 63, 599);
    giveTool(b, "minecraft:iron_shovel");
    b.rename("Zé");
    b.setChest([599, 64, 599]);
    b.setArea([602, 62, 600, 605, 63, 603]);
    b.setJob(K.Job.DIGGER);
    b.setMode(K.Mode.WORK);
    await sim.run(200);
    const energy = b.energy;
    const old = sim.unload(b.e);
    await sim.run(40);
    assert.equal(bubies.has(old.id), false, "forgotten while it is away");
    const e = sim.reload(old);
    await sim.run(4);
    const again = bubies.get(e.id);
    assert.ok(again && again !== b);
    assert.equal(again.uid, b.uid);
    assert.equal(again.name, "Zé");
    assert.equal(again.d.job, K.Job.DIGGER);
    assert.ok(Math.abs(again.energy - energy) <= 30, "its battery was saved (to the second)");
    assert.ok(again.e._groups.has("bubie:on"));
    const seen = new Set();
    for (let t = 0; t < 4000 && again.status !== K.Status.DONE; t += 20) {
        await sim.run(20);
        seen.add(K.STATUS_KEYS[again.status]);
    }
    assert.equal(again.status, K.Status.DONE, [...seen].join());
    assertClean("after unloading");
});

test("its owner leaves the game: a follower waits, a worker carries on; the limit per player holds", async () => {
    const guest = newPlayer("Visita", 698.5, 64, 698.5);
    const follower = await newBubie(guest, 700, 63, 699);
    cfg.maxPerPlayer = 1;
    guest.hold(new ItemStack("bubie:bubie", 1));
    await sim.tapBlock(guest, 702, 63, 699);
    await sim.run(2);
    assert.equal(guest.actionbar.translate, "bubie.message.limit");
    assert.equal(guest._inv.getItem(0)?.typeId, "bubie:bubie", "the item stays in hand");
    cfg.maxPerPlayer = 12;
    sim.removePlayer(guest);
    await sim.run(200);
    assert.ok(follower.e.isValid);
    assert.equal(follower.status, K.Status.FOLLOWING);
    assert.equal(follower.mover.busy, false, "it waits where it is");
    assert.deepEqual(swallowed, []);
    assertClean("after the owner left");
});

test("even killed outright (/kill), a Bubie is not lost: it folds into its item", async () => {
    player._loc = { x: 798.5, y: 64, z: 798.5 };
    const b = await newBubie(player, 800, 63, 799);
    b.rename("Teimoso");
    b.d.chips = ["range"];
    const uid = b.uid;
    b.e.kill();
    await sim.run(2);
    assert.equal(bubies.has(b.id), false);
    const drop = sim.overworld().getEntities({ type: "minecraft:item" }).map((e) => e._item).find((i) => i.typeId === "bubie:bubie");
    assert.ok(drop, "its item lies where it stood");
    assert.equal(drop.nameTag, "Teimoso");
    assert.equal(drop.getDynamicProperty("bubie:uid"), uid);
    assert.deepEqual(JSON.parse(drop.getDynamicProperty("bubie:d")).chips, ["range"]);
    assertClean("after /kill");
});

test("a Bubie that falls out of the world comes back to its owner, on or off", async () => {
    player._loc = { x: 898.5, y: 64, z: 898.5 };
    const b = await newBubie(player, 900, 63, 899);
    // the ground is gone under it
    b.e._loc = { x: 950.5, y: -72, z: 950.5 };
    await sim.run(40);
    assert.ok(b.e.isValid, "it is still there");
    assert.ok(b.e.location.y > 60, `it is back up (y ${b.e.location.y})`);
    assert.ok(Math.hypot(b.e.location.x - 898.5, b.e.location.z - 898.5) < 6, "next to its owner");
    assert.equal(b.d.off, false, "the void did not switch it off");
    assert.equal(b.health, 20);
    // a husk (switched off) is brought back as well, and stays off
    b.shutDown();
    await sim.run(60);
    b.e._loc = { x: 950.5, y: -90, z: 950.5 };
    await sim.run(40);
    assert.ok(b.e.isValid && b.e.location.y > 60, "the husk is back up");
    assert.equal(b.d.off, true);
    assertClean("after the void");
});

test("without its owner around it comes back onto its Station", async () => {
    const guest = newPlayer("Ausente", 1098.5, 64, 1098.5);
    const b = await newBubie(guest, 1100, 63, 1099);
    guest.hold(new ItemStack("bubie:bubie_station", 1));
    sim.setBlock(1102, 64, 1100, "bubie:bubie_station");
    b.setHome([1102, 64, 1100]);
    b.setMode(K.Mode.STAY);
    sim.removePlayer(guest);
    b.e._loc = { x: 1120.5, y: -75, z: 1120.5 };
    await sim.run(40);
    assert.ok(b.e.isValid);
    assert.deepEqual([Math.floor(b.e.location.x), Math.floor(b.e.location.z)], [1102, 1100]);
    assert.ok(b.e.location.y >= 65, "standing on the Station");
    assertClean("after the void, owner away");
});

test("a game that ignores the floor under its health still cannot kill it with ordinary damage", async () => {
    player._loc = { x: 1198.5, y: 64, z: 1198.5 };
    const b = await newBubie(player, 1200, 63, 1199);
    sim.ignoreMinHealth = true;
    try {
        const zombie = sim.overworld().spawnEntity("minecraft:zombie", { x: 1201.5, y: 64, z: 1199.5 });
        // lava, a fall of arrows, then a hit as hard as a point-blank creeper while it is already low
        for (let i = 0; i < 4; i++) {
            b.e.applyDamage(4, { cause: "lava" });
            await sim.run(10);
        }
        assert.equal(b.d.off, false);
        assert.ok(b.health >= 4 && b.health <= 5, `nearly gone (${b.health}; it mends a point now and then)`);
        b.e.applyDamage(22, { cause: "entityExplosion", damagingEntity: zombie });
        await sim.run(40);
        assert.ok(b.e.isValid, "it is still there");
        assert.equal(b.d.off, true, "and switched off");
        for (let i = 0; i < 10; i++) assert.equal(b.e.applyDamage(4, { cause: "lava" }), false, "off, nothing hurts it");
    } finally {
        sim.ignoreMinHealth = false;
    }
    assertClean("after ordinary damage without a health floor");
});

test("if the game lets one enormous hit end it after all, it folds into its item (once) and nothing is left behind", async () => {
    player._loc = { x: 1298.5, y: 64, z: 1298.5 };
    const b = await newBubie(player, 1300, 63, 1299);
    b.rename("Vidro");
    sim.ignoreMinHealth = true;
    try {
        const zombie = sim.overworld().spawnEntity("minecraft:zombie", { x: 1301.5, y: 64, z: 1299.5 });
        b.e.applyDamage(100, { cause: "entityAttack", damagingEntity: zombie });
        await sim.run(4);
    } finally {
        sim.ignoreMinHealth = false;
    }
    assert.equal(bubies.has(b.id), false);
    const drops = sim.overworld().getEntities({ type: "minecraft:item" }).map((e) => e._item).filter((i) => i.typeId === "bubie:bubie" && i.nameTag === "Vidro");
    assert.equal(drops.length, 1);
    assert.equal(JSON.parse(drops[0].getDynamicProperty("bubie:d")).off, false, "its item is not a switched-off one");
    assertClean("after a fatal hit");
});
