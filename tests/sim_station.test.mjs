// The Station (its core, fuel, charging, taking it away), the Clipboard and the Wireless Station.
import assert from "node:assert/strict";
import { test } from "node:test";
import { buttonOf, K, ItemStack, assertClean, bubies, cfg, newBubie, newPlayer, sim } from "./helpers.mjs";

const player = newPlayer("Senna", 98.5, 64, 98.5);
const { stations, stationAt } = await import("../packs/Bubie_BP/scripts/station.js");
const ui = await import("../packs/Bubie_BP/scripts/ui.js");
const dim = sim.overworld();
const cores = () => dim.getEntities({ type: "bubie:station_core" });
let b;

test("placing a Station gives it a core and a home to the Bubies around", async () => {
    b = await newBubie(player, 101, 63, 100);
    assert.equal(b.d.home, null);
    sim.placeBlock(player, 100, 64, 100, "bubie:bubie_station");
    await sim.run(2);
    assert.equal(cores().length, 1);
    assert.deepEqual(b.d.home, [100, 64, 100], "the Bubie nearby moved in");
    const s = stationAt(dim, { x: 100, y: 64, z: 100 });
    assert.ok(s);
    // a tap opens its storage; a sneaking tap its menu
    assert.equal(await sim.tapEntity(player, s.e), true);
    player.isSneaking = true;
    sim.forms.length = 0;
    assert.equal(await sim.tapEntity(player, s.e), false);
    await sim.run(2);
    player.isSneaking = false;
    assert.equal(sim.forms.length, 1, "the Station menu opened");
    assertClean("after placing the Station");
});

test("a working Bubie with a flat battery goes home, charges from the tank and goes back to work", async () => {
    const s = stationAt(dim, { x: 100, y: 64, z: 100 });
    // fuel from the player's pocket, through the menu
    player.hold(undefined);
    player._inv.addItem(new ItemStack("minecraft:redstone", 10));
    player._inv.addItem(new ItemStack("minecraft:redstone_block", 2));
    sim.onForm = (_p, form) => {
        if (form.kind === "modal") return { formValues: [form.fields[0].max] };
        return sim.forms.filter((f) => f.kind === "modal").length ? undefined : { selection: buttonOf(form, "bubie.m.l.fuel") };
    };
    await ui.openStationMenu(player, s);
    sim.onForm = null;
    assert.equal(s.fuel, 28, "ten dust and two blocks went into the tank");
    assert.equal(player._inv.count("minecraft:redstone") + player._inv.count("minecraft:redstone_block"), 0);
    // a job far enough from home that it has to walk back
    sim.fill(112, 64, 100, 112, 66, 104, "minecraft:stone");
    for (let z = 100; z <= 104; z++) sim.setBlock(112, 65, z, "minecraft:coal_ore");
    b.setTool(new ItemStack("minecraft:iron_pickaxe", 1));
    b.setArea([108, 64, 98, 113, 67, 106]);
    b.setJob(K.Job.MINER);
    b.setMode(K.Mode.WORK);
    // let it walk out to the rock first, away from the Station's reach
    for (let t = 0; t < 600 && b.e.location.x < 108; t += 10) await sim.run(10);
    assert.ok(b.e.location.x >= 108, "it walked to its work");
    b.setEnergy(Math.floor(cfg.maxEnergy * 0.03));
    const seen = new Set();
    let charged = false;
    for (let t = 0; t < 4000; t += 10) {
        await sim.run(10);
        seen.add(K.STATUS_KEYS[b.status]);
        if (b.energyFraction >= 0.95) {
            charged = true;
            break;
        }
    }
    assert.ok(charged, `it charged (statuses: ${[...seen]}; energy ${b.energyFraction})`);
    assert.ok(seen.has("going_home") && seen.has("charging"));
    assert.ok(s.fuel < 28, "the tank paid for it");
    assert.ok(sim.played.animations.has("animation.bubie.gesture.stretch"), "a good stretch when it is charged");
    await sim.run(1200);
    assert.ok(s.e._inv.count("minecraft:coal") + b.count("minecraft:coal") >= 5, "and it went back and mined the coal");
    assert.ok(s.e._inv.count("minecraft:coal") >= 1, "storing it at home, in the Station");
    assertClean("after charging");
});

test("the Clipboard marks an area, a chest and a home, and hands them to a Bubie", async () => {
    sim.setBlock(96, 64, 96, "minecraft:chest");
    player.selectedSlotIndex = 3;
    player.hold(new ItemStack("bubie:bubie_clipboard", 1));
    assert.equal(await sim.tapBlock(player, 90, 63, 90), false, "the tap is the Clipboard's");
    await sim.run(8);
    await sim.tapBlock(player, 94, 65, 95);
    await sim.run(8);
    assert.equal(await sim.tapBlock(player, 96, 64, 96), false, "the chest does not open: it is being marked");
    await sim.run(8);
    const s = stationAt(dim, { x: 100, y: 64, z: 100 });
    await sim.tapEntity(player, s.e);
    await sim.run(8);
    const lore = player._inv.getItem(3).getLore();
    assert.deepEqual(lore, ["§6▦ 5x3x6", "§7▣ 96 64 96", "§7⌂ 100 64 100"]);
    b.setHome(null);
    b.setJob(K.Job.COLLECTOR);
    b.setMode(K.Mode.STAY);
    await sim.tapEntity(player, b.e);
    await sim.run(8);
    assert.deepEqual(b.d.area, [90, 63, 90, 94, 65, 95]);
    assert.deepEqual(b.d.chest, [96, 64, 96]);
    assert.deepEqual(b.d.home, [100, 64, 100]);
    assert.equal(b.d.mode, K.Mode.WORK, "and it goes to work");
    // sneak + use in the air wipes it
    await sim.run(10);
    player.isSneaking = true;
    sim.useItem(player);
    player.isSneaking = false;
    assert.deepEqual(player._inv.getItem(3).getLore(), []);
    assertClean("after the Clipboard");
});

test("the Wireless Station links to a Station and shows who lives there", async () => {
    const s = stationAt(dim, { x: 100, y: 64, z: 100 });
    player.selectedSlotIndex = 4;
    player.hold(new ItemStack("bubie:wireless_station", 1));
    sim.forms.length = 0;
    sim.useItem(player);
    await sim.run(2);
    assert.equal(player.actionbar.translate, "bubie.wireless.unlinked");
    await sim.run(10);
    await sim.tapEntity(player, s.e);
    await sim.run(60); // the Bubie reports where it is every two seconds
    assert.deepEqual(player._inv.getItem(4).getLore(), ["§6⌂ 100 64 100"]);
    sim.useItem(player);
    await sim.run(2);
    const form = sim.forms.at(-1);
    assert.ok(form, "the tracker opened");
    assert.ok(JSON.stringify(form.buttons).includes(b.name), "it lists the Bubie that lives there");
    // a tap on any block does the same (on a touch screen that is the easy way)
    await sim.run(10);
    sim.forms.length = 0;
    assert.equal(await sim.tapBlock(player, 90, 63, 110), false);
    await sim.run(2);
    assert.equal(sim.forms.length, 1, "the tracker opened from a tap on the ground");
    assertClean("after the Wireless Station");
});

test("touch: a tap on the Station arrives as a hit, and opens it instead of picking it up", async () => {
    const s = stationAt(dim, { x: 100, y: 64, z: 100 });
    const box = s.e._inv, before = box.count("minecraft:cobblestone");
    const mode = player._mode;
    player._inputMode = "Touch";
    for (const creative of [true, false]) {
        player._mode = creative ? "Creative" : "Survival";
        for (const held of [undefined, "minecraft:iron_pickaxe"]) {
            player.hold(held && new ItemStack(held, 1));
            await sim.run(10);
            sim.forms.length = 0;
            sim.hit(player, s.e);
            sim.hit(player, s.e); // a held finger hits again and again
            await sim.run(3);
            assert.equal(sim.block(100, 64, 100), "bubie:bubie_station");
            assert.equal(sim.forms.length, 1, "its menu, once");
        }
    }
    player._mode = mode;
    // its storage through the menu: put 40 in, take them out again
    player.hold(new ItemStack("minecraft:cobblestone", 40));
    const had = player._inv.count("minecraft:cobblestone");
    const steps = ["bubie.m.tab.items", "bubie.m.l.store"];
    sim.onForm = (_p, form) => (steps.length ? { selection: buttonOf(form, steps.shift()) } : undefined);
    await ui.openStationMenu(player, s);
    assert.equal(box.count("minecraft:cobblestone"), before + 40);
    assert.equal(player._inv.count("minecraft:cobblestone"), had - 40);
    box.addItem(new ItemStack("minecraft:oak_log", 3)); // two kinds, so there is an "everything"
    const kept = box.count("minecraft:cobblestone"), logs = player._inv.count("minecraft:oak_log") + box.count("minecraft:oak_log");
    steps.push("bubie.m.tab.items", "bubie.m.l.takeall");
    await ui.openStationMenu(player, s);
    sim.onForm = null;
    assert.equal(box.count("minecraft:cobblestone"), 0);
    assert.equal(player._inv.count("minecraft:cobblestone"), had - 40 + kept, "nothing lost, nothing doubled");
    assert.equal(player._inv.count("minecraft:oak_log"), logs);
    player._inputMode = "KeyboardAndMouse";
    assertClean("after the touches");
});

test("a pickaxe takes the Station away with everything in it; a Station without its block takes itself apart", async () => {
    const s = stationAt(dim, { x: 100, y: 64, z: 100 });
    s.e._inv.addItem(new ItemStack("minecraft:oak_log", 7));
    const fuel = s.fuel;
    player.selectedSlotIndex = 5;
    player.hold(undefined);
    sim.hit(player, s.e);
    await sim.run(2);
    assert.equal(sim.block(100, 64, 100), "bubie:bubie_station", "bare hands do nothing");
    player.hold(new ItemStack("minecraft:iron_pickaxe", 1));
    sim.hit(player, s.e);
    await sim.run(3);
    assert.equal(sim.block(100, 64, 100), "minecraft:air");
    assert.equal(cores().length, 0);
    const drops = dim.getEntities({ type: "minecraft:item" }).map((e) => e._item);
    const count = (id) => drops.filter((d) => d.typeId === id).reduce((n, d) => n + d.amount, 0);
    assert.equal(count("bubie:bubie_station"), 1);
    assert.equal(count("minecraft:oak_log"), 7);
    assert.equal(count("minecraft:redstone") + 9 * count("minecraft:redstone_block"), fuel, "the fuel comes back as redstone");
    // a Station whose block vanishes (an explosion, a command)
    sim.placeBlock(player, 120, 64, 120, "bubie:bubie_station");
    await sim.run(2);
    assert.equal(cores().length, 1);
    sim.setBlock(120, 64, 120, "minecraft:air");
    await sim.run(12);
    assert.equal(cores().length, 0);
    assert.equal(stations.size, 0);
    // and a Station block that lost its core gets one back when it is tapped
    sim.setBlock(124, 64, 120, "bubie:bubie_station");
    player.hold(undefined);
    assert.equal(await sim.tapBlock(player, 124, 64, 120), false);
    await sim.run(3);
    assert.equal(cores().length, 1);
    assert.ok(bubies.size >= 1);
    assertClean("after taking Stations away");
});
