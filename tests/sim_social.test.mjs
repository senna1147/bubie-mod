// The little things: running from monsters, waving back, thunder, rain, a warm fire, chatting, the screensaver,
// the magnet, dancing to a DJ, the status line, balloons, the area outline and the Bubie Cam.
import assert from "node:assert/strict";
import { test } from "node:test";
import { K, ItemStack, assertClean, newBubie, newPlayer, sim } from "./helpers.mjs";

const player = newPlayer("Senna", 98.5, 64, 98.5);
const hud = await import("../packs/Bubie_BP/scripts/hud.js");
let a, b;

test("it runs from a monster and comes back; a Bubie told to stay does not", async () => {
    a = await newBubie(player, 102, 63, 100);
    await sim.run(40);
    const zombie = sim.spawn("minecraft:zombie", { x: 105.5, y: 64, z: 100.5 });
    let fled = false;
    for (let t = 0; t < 200; t += 4) {
        await sim.run(4);
        if (a.status === K.Status.FLEEING) fled = true;
    }
    assert.ok(fled, "it ran");
    assert.ok(Math.hypot(a.e.location.x - 105.5, a.e.location.z - 100.5) > 5, "and got away from it");
    zombie._gone();
    await sim.run(200);
    assert.equal(a.status, K.Status.FOLLOWING);
    assertClean("after fleeing");
});

test("two quick crouches get a wave; lightning startles; rain worries; a fire warms", async () => {
    player._loc = { x: 100.5, y: 64, z: 100.5 };
    a.e._loc = { x: 102.5, y: 64, z: 100.5 };
    a.setMode(K.Mode.STAY);
    await sim.run(30);
    sim.press(player, "Sneak");
    await sim.run(6);
    sim.press(player, "Sneak");
    await sim.run(4);
    assert.ok(sim.played.animations.has("animation.bubie.gesture.wave_back"));
    assert.ok(player.messages.some((m) => JSON.stringify(m).includes("advancements.bubie.shift_friends.title")), "the journal noted it");
    sim.spawn("minecraft:lightning_bolt", { x: 110.5, y: 64, z: 100.5 });
    await sim.run(4);
    assert.ok(sim.played.animations.has("animation.bubie.gesture.startle"));
    sim.weather("Rain");
    await sim.run(60);
    assert.equal(a.e.getProperty("bubie:ambient"), 1, "rain on its screen");
    sim.fill(101, 67, 99, 103, 67, 101, "minecraft:oak_planks"); // a roof
    await sim.run(60);
    assert.equal(a.e.getProperty("bubie:ambient"), 0, "dry under a roof");
    sim.setBlock(104, 64, 101, "minecraft:campfire", { extinguished: false });
    await sim.run(60);
    assert.equal(a.e.getProperty("bubie:ambient"), 2, "cosy by the fire");
    sim.setBlock(104, 64, 101, "minecraft:air");
    sim.weather("Clear");
    assertClean("after the weather");
});

test("two idle Bubies chat; left alone, the screensaver comes on; a DJ makes the other one dance", async () => {
    player.selectedSlotIndex = 1;
    b = await newBubie(player, 104, 63, 102);
    player.selectedSlotIndex = 0;
    b.setMode(K.Mode.STAY);
    let chatted = false;
    for (let t = 0; t < 1400 && !chatted; t += 20) {
        await sim.run(20);
        chatted = sim.played.animations.has("animation.bubie.gesture.chat_nod");
    }
    assert.ok(chatted, "they had a chat");
    assert.ok(sim.played.sounds.has("bubie.chat"));
    // the owner steps back (but stays in sight): after a while of nothing, the screensaver
    b.d.fw = 1; // "cozy" Firmware: the screensaver comes sooner than its next fidget can
    b.e._loc = { x: 140.5, y: 64, z: 100.5 };
    b.e._vel = { x: 0, y: 0, z: 0 };
    player._loc = { x: 150.5, y: 64, z: 100.5 };
    let saver = false;
    for (let t = 0; t < 900 && !saver; t += 20) {
        await sim.run(20);
        saver = b.e.getProperty("bubie:screen") === K.Screen.SAVER;
    }
    assert.ok(saver, "the screensaver came on");
    // a DJ nearby
    a.e._loc = { x: 143.5, y: 64, z: 100.5 };
    a.d.disc = "minecraft:music_disc_pigstep";
    assert.equal(a.playDj(), true);
    await sim.run(60);
    assert.equal(b.e.getProperty("bubie:screen"), K.Screen.MUSIC, "the one staying nearby dances along");
    assert.equal(a.e.getProperty("bubie:dj"), true);
    a.stopDj();
    assert.ok(sim.played.commands.some((c) => c.includes("stopsound") && c.includes("record.pigstep")));
    assertClean("after the chat");
});

test("a Magnet Chip pulls in what lies within five blocks", async () => {
    a.setMode(K.Mode.FOLLOW);
    player._loc = { x: 144.5, y: 64, z: 101.5 };
    await sim.run(20);
    a.installChip("magnet");
    sim.overworld().spawnItem(new ItemStack("minecraft:diamond", 3), { x: a.e.location.x + 4, y: 64, z: a.e.location.z });
    await sim.run(60);
    assert.equal(a.count("minecraft:diamond"), 3);
    assertClean("after the magnet");
});

test("the status line, a balloon over a Bubie in trouble and the area outline", async () => {
    // looking at one of your Bubies shows its name, battery and what it is doing
    a.setMode(K.Mode.STAY);
    a.e._loc = { x: 160.5, y: 64, z: 110.5 };
    b.setJob(K.Job.MINER);
    b.setMode(K.Mode.WORK); // no chest, no area: "No work area"
    player._loc = { x: 137.5, y: 64, z: 100.5 };
    player._rot = { x: 0, y: -90 }; // facing east, at b
    player.actionbar = null;
    await sim.run(60);
    assert.equal(player.actionbar, null, "the cards say it all");
    assert.ok(String(player.title).startsWith("~bubiehud~"));
    const { setCards } = await import("../packs/Bubie_BP/scripts/cards.js");
    setCards(player, false);
    await sim.run(20);
    assert.ok(player.actionbar, "a status line for who does without the cards");
    const line = JSON.stringify(player.actionbar);
    const top = player.actionbar.rawtext[0].text;
    assert.ok(line.includes("bubie.status.no_area") && line.includes(K.GLYPH.warn), line);
    assert.ok(top.includes(b.name) && top.includes(K.GLYPH.chest), "name, battery and cargo");
    const cells = [...top].filter((ch) => [K.GLYPH.seg_good, K.GLYPH.seg_mid, K.GLYPH.seg_low, K.GLYPH.seg_none].includes(ch));
    assert.equal(cells.length, 10, "a battery of ten cells");
    assert.equal(top.includes(K.GLYPH.heart), false, "no health while it is whole");
    assert.equal(hud.bar(0), K.GLYPH.seg_none.repeat(10));
    assert.equal(hud.bar(0.04), K.GLYPH.seg_low + K.GLYPH.seg_none.repeat(9), "a nearly flat battery still shows one cell");
    assert.equal(hud.bar(0.4), K.GLYPH.seg_mid.repeat(4) + K.GLYPH.seg_none.repeat(6));
    assert.equal(hud.bar(1), K.GLYPH.seg_good.repeat(10));
    assert.ok(sim.played.particles.has("bubie:balloon"), "and a balloon over it");
    // the outline of a work area
    b.setArea([135, 63, 95, 145, 66, 105]);
    sim.played.particles.delete("bubie:outline");
    assert.equal(hud.showArea(player, b), true);
    await sim.run(30);
    assert.ok(sim.played.particles.has("bubie:outline"));
    const pts = hud.edgePoints({ min: { x: 0, y: 0, z: 0 }, max: { x: 64, y: 8, z: 64 }, rgb: [1, 1, 1] });
    assert.ok(pts.length <= 12 * 17, `${pts.length} dots for a big area`);
    assertClean("after the HUD");
});

test("the Bubie Cam always lets go: walking, looking around, jumping, sneaking, time, a Bubie that goes dark", async () => {
    b.setMode(K.Mode.STAY);
    const home = { x: 137.5, y: 64, z: 100.5 };
    const begin = async () => {
        player._loc = { ...home };
        player._rot = { x: 0, y: -90 };
        await sim.run(2);
        assert.equal(hud.startCam(player, b), true);
        await sim.run(20);
        assert.equal(player._camera?.preset, "minecraft:free", "the camera is on the Bubie");
        const bar = JSON.stringify(player.actionbar);
        assert.ok(bar.includes("bubie.ui.cam.live") && bar.includes("bubie.be.cam.hint"), "it says how to leave");
    };
    const over = async (what) => {
        await sim.run(4);
        assert.equal(player._camera, null, what);
        assert.equal(hud.camActive(player), false);
    };
    // standing still and looking nowhere keeps it on
    await begin();
    await sim.run(100);
    assert.equal(player._camera?.preset, "minecraft:free", "still on while the player does nothing");
    // a step (a thumb on the joystick)
    player._loc = { x: home.x + 0.6, y: home.y, z: home.z };
    await over("a step ends it");
    // a swipe across the screen
    await begin();
    player._rot = { x: 0, y: -60 };
    await over("looking around ends it");
    await begin();
    player._rot = { x: 25, y: -90 };
    await over("looking up or down ends it");
    // across the +-180 seam the turn is still small
    player._rot = { x: 0, y: 179 };
    await sim.run(2);
    hud.startCam(player, b);
    await sim.run(20);
    player._rot = { x: 0, y: -179 };
    await sim.run(6);
    assert.equal(player._camera?.preset, "minecraft:free", "two degrees across the seam is not a turn");
    hud.stopCam(player);
    // the buttons
    for (const button of ["Jump", "Sneak"]) {
        await begin();
        sim.press(player, button);
        await over(button + " ends it");
    }
    // nothing at all: it ends by itself
    await begin();
    await sim.run(20 * 31);
    await over("half a minute ends it");
    // the Bubie switches off
    await begin();
    b.shutDown();
    await over("a Bubie that goes dark ends it");
    b.startBoot();
    await sim.run(60);
    // joining (or coming back to life) with a camera left on from before
    player.camera.setCamera("minecraft:free", { location: { x: 0, y: 80, z: 0 }, rotation: { x: 0, y: 0 } });
    sim.fire(sim.world.afterEvents.playerSpawn, { player, initialSpawn: true });
    assert.equal(player._camera, null, "a player who joins gets their own eyes");
    assertClean("after the Bubie Cam");

});
