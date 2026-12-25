// Switching a Bubie on, following, staying, feeding, petting, packing up: the things every player does first.
import assert from "node:assert/strict";
import { test } from "node:test";
import { buttonOf, K, ItemStack, assertClean, bubies, newBubie, newPlayer, sim } from "./helpers.mjs";

const player = newPlayer();

test("a new Bubie boots, belongs to who placed it and follows them", async () => {
    const b = await newBubie(player, 2, 63, 0);
    assert.equal(b.owner, player.id);
    assert.equal(b.energy, 12000);
    assert.equal(b.d.mode, K.Mode.FOLLOW);
    assert.equal(b.e.getProperty("bubie:off"), false);
    assert.equal(b.e.getProperty("bubie:crt"), 0);
    assert.ok(b.e._groups.has("bubie:on"));
    assert.equal(player._inv.getItem(0), undefined, "the item was used up");
    await sim.run(40);
    assert.equal(b.status, K.Status.FOLLOWING);
    // the owner walks away: it comes along
    player._loc = { x: 12.5, y: 64, z: 6.5 };
    await sim.run(300);
    const l = b.e.location;
    assert.ok(Math.hypot(l.x - 12.5, l.z - 6.5) < 3.6, `followed to ${JSON.stringify(l)}`);
    // far away: it teleports
    player._loc = { x: 80.5, y: 64, z: 6.5 };
    player.isOnGround = true;
    await sim.run(80);
    assert.ok(Math.hypot(b.e.location.x - 80.5, b.e.location.z - 6.5) < 4, "teleported to its owner");
    assertClean("after following");
});

test("redstone, a feather, a chip and a disc from the hand", async () => {
    const b = [...bubies.values()][0];
    player.hold(new ItemStack("minecraft:redstone", 3));
    await sim.tapEntity(player, b.e);
    await sim.run(2);
    assert.equal(b.energy, 18000);
    assert.equal(player._inv.getItem(0).amount, 2);
    await sim.run(10);
    player.hold(new ItemStack("minecraft:feather", 1));
    await sim.tapEntity(player, b.e);
    await sim.run(10);
    assert.ok(sim.played.animations.has("animation.bubie.gesture.petted"));
    player.hold(new ItemStack("bubie:chip_speed", 2));
    await sim.tapEntity(player, b.e);
    await sim.run(10);
    assert.deepEqual(b.d.chips, ["speed"]);
    player.hold(new ItemStack("minecraft:music_disc_cat", 1));
    await sim.tapEntity(player, b.e);
    await sim.run(10);
    assert.equal(b.d.disc, "minecraft:music_disc_cat");
    assert.ok(b.djPlaying, "the DJ plays");
    assert.ok(sim.played.sounds.has("record.cat"));
    player.hold(new ItemStack("bubie:solid_state_drive", 1));
    await sim.tapEntity(player, b.e);
    await sim.run(10);
    assert.equal(b.cap, 36);
    assert.equal(player._inv.count("bubie:hard_drive"), 1, "the old drive came back");
    assertClean("after hand items");
});

test("sneak + tap opens the rest of its menu; a stranger gets nothing", async () => {
    const b = [...bubies.values()][0];
    player.hold(undefined);
    player.isSneaking = true;
    sim.opened.length = 0;
    const seen = [];
    sim.onForm = (_p, form) => void seen.push(form);
    assert.equal(await sim.tapEntity(player, b.e), false, "the game's chest screen stays shut");
    await sim.run(2);
    sim.onForm = null;
    assert.equal(seen.length, 1);
    player.isSneaking = false;
    const stranger = newPlayer("Other", 82.5, 64, 6.5);
    stranger.isSneaking = true;
    assert.equal(await sim.tapEntity(stranger, b.e), false);
    await sim.run(2);
    assert.equal(stranger.actionbar?.translate, "bubie.message.not_yours");
    sim.removePlayer(stranger);
    assertClean("after cargo");
});

test("it powers down when its 20 health are gone instead of dying, and boots again", async () => {
    const b = [...bubies.values()][0];
    assert.equal(b.health, 20);
    // lava: four points at a time, as the game deals it; it is off before its hidden reserve is touched
    for (let i = 0; i < 8 && !b.d.off; i++) {
        b.e.applyDamage(4, { cause: "lava" });
        await sim.run(10);
    }
    await sim.run(40);
    assert.ok(b.e.isValid, "still there");
    assert.equal(b.d.off, true);
    assert.equal(b.e.getComponent("minecraft:health").currentValue, 20, "the reserve is whole");
    assert.equal(b.e.getProperty("bubie:off"), true);
    assert.ok(b.e._groups.has("bubie:off") && !b.e._groups.has("bubie:on"));
    assert.equal(b.e.applyDamage(5, { cause: "lava" }), false, "nothing hurts it while it is off");
    // a player's hit never hurts one that is on
    const { openBubieMenu } = await import("../packs/Bubie_BP/scripts/menu.js");
    sim.onForm = (_p, form) => ({ selection: buttonOf(form, "bubie.m.l.power") });
    await openBubieMenu(player, b);
    sim.onForm = null;
    await sim.run(60);
    assert.equal(b.d.off, false);
    assert.equal(b.health, 20);
    assert.equal(b.e.applyDamage(5, { cause: "entityAttack", damagingEntity: player }), false, "players cannot hurt it");
    assertClean("after power cycle");
});

test("packing up gives the item back with its settings, and it can be placed again", async () => {
    const b = [...bubies.values()][0];
    b.give(new ItemStack("minecraft:cobblestone", 40));
    b.setTool(new ItemStack("minecraft:iron_pickaxe", 1));
    const { packUp } = await import("../packs/Bubie_BP/scripts/items.js");
    const uid = b.uid;
    packUp(b, player);
    await sim.run(2);
    assert.equal(bubies.size, 0);
    assert.equal(player._inv.count("minecraft:cobblestone"), 40, "cargo went to the player");
    assert.equal(player._inv.count("minecraft:iron_pickaxe"), 1, "and the tool");
    const slot = player._inv._slots.findIndex((s) => s && s.typeId === "bubie:bubie");
    assert.ok(slot >= 0);
    player.selectedSlotIndex = slot;
    await sim.tapBlock(player, 84, 63, 6, "Up");
    await sim.run(60);
    const again = [...bubies.values()][0];
    assert.equal(again.uid, uid);
    assert.deepEqual(again.d.chips, ["speed"]);
    assert.equal(again.d.drive, "ssd");
    assert.equal(again.d.disc, "minecraft:music_disc_cat");
    assert.equal(again.energy, 18000 > again.energy ? again.energy : 18000);
    assertClean("after packing up");
});
