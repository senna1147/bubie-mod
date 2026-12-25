// Every menu, every button: a crawler presses its way through all the forms a player can open and checks that
// nothing throws, every line of text exists in the language files and every slider and list is well formed.
import assert from "node:assert/strict";
import { test } from "node:test";
import { K, ItemStack, assertClean, bubies, newBubie, newPlayer, sim } from "./helpers.mjs";

const player = newPlayer("Senna", 98.5, 64, 98.5);
const ui = { ...(await import("../packs/Bubie_BP/scripts/ui.js")), ...(await import("../packs/Bubie_BP/scripts/menu.js")) };
const { SCREENS } = await import("../packs/Bubie_BP/scripts/screens.js");
const { stationAt } = await import("../packs/Bubie_BP/scripts/station.js");

/**
 * Opens a menu again and again, each time following one more path of buttons, until every path up to `depth` taps
 * deep has been walked. Value forms are answered twice: as they are, and with every control pushed to its far end.
 */
async function crawl(open, depth) {
    const paths = [[]];
    let runs = 0;
    while (paths.length) {
        const path = paths.shift();
        let step = 0;
        sim.onForm = (_p, form) => {
            if (step < path.length) {
                const choice = path[step++];
                if (form.kind === "action") return typeof choice === "number" && choice < form.buttons.length ? { selection: choice } : undefined;
                return { formValues: form.fields.map((f) => answer(f, choice === "far")) };
            }
            if (path.length < depth) {
                if (form.kind === "action") for (const i of choices(form)) paths.push([...path, i]);
                else paths.push([...path, "as is"], [...path, "far"]);
            }
            step++;
            return undefined; // close it
        };
        await open();
        await sim.run(1);
        runs++;
        assert.ok(runs < 4000, "the crawl ends");
    }
    sim.onForm = null;
    return runs;
}

/** What can be pressed on a form. The tabs and the editor are pressed in sim_screens.test.mjs, so the crawl stops there. */
function choices(form) {
    const name = Object.keys(SCREENS).find((n) => String(form.titleText).startsWith(SCREENS[n].title));
    if (!name) return form.buttons.map((_, i) => i);
    if (!["list", "page", "journal"].includes(name)) return [];
    return Object.entries(SCREENS[name].entries).filter(([part, i]) => /^(b\d|back|close)$/.test(part) && form.buttons[i].text !== "no").map(([, i]) => i);
}

function answer(field, far) {
    switch (field.type) {
        case "slider": return far ? field.max : field.defaultValue ?? field.min;
        case "toggle": return far ? !(field.defaultValue ?? false) : field.defaultValue ?? false;
        case "dropdown": return far ? field.items.length - 1 : field.defaultValueIndex ?? 0;
        default: return far ? "  Zé §4do\u0007 Brejo e um nome comprido demais para caber  " : field.defaultValue ?? "";
    }
}

/** A Bubie in a known state, made again when a path packed the last one up. */
async function freshBubie(setup) {
    let b = [...bubies.values()].find((x) => x.e.isValid);
    if (!b) {
        const slot = player._inv._slots.findIndex((s) => s && s.typeId === "bubie:bubie");
        if (slot >= 0) player._inv._slots[slot] = undefined;
        player.selectedSlotIndex = 0;
        b = await newBubie(player, 100, 63, 100);
    }
    if (b.d.off) b.startBoot();
    for (let i = 0; i < 36; i++) if (i !== player.selectedSlotIndex) player._inv._slots[i] = undefined;
    player.selectedSlotIndex = 0;
    player.hold(new ItemStack("minecraft:iron_pickaxe", 1));
    player._inv._slots[9] = new ItemStack("minecraft:redstone", 20);
    b.e._loc = { x: 100.5, y: 64, z: 100.5 };
    setup(b);
    return b;
}

test("a switched-off Bubie, the Dummy log, the Station, the tracker, the journal and the world settings", async () => {
    await crawl(async () => {
        const b = await freshBubie((x) => {
            x.d.off = true;
        });
        await ui.openBubieMenu(player, b);
    }, 2);
    const { addHit } = await import("../packs/Bubie_BP/scripts/damagelog.js");
    await crawl(async () => {
        const b = await freshBubie((x) => {
            x.d.job = K.Job.DUMMY;
            x.d.mode = K.Mode.WORK;
            addHit(x.hits, { time: sim.tick - 5, attacker: "Senna", weapon: "diamond_sword", type: "entityAttack", amount: 7.5 });
            addHit(x.hits, { time: sim.tick, attacker: "", weapon: "", type: "lava", amount: 4 });
        });
        let n = 0;
        const inner = sim.onForm;
        sim.onForm = (p, form) => {
            n++;
            if (n === 1) return { selection: form.buttons.findIndex((x) => x.text.translate === "bubie.ui.dummy.log") };
            return inner(p, form);
        };
        await ui.moreMenu(player, b);
    }, 2);
    await sim.run(60);
    await crawl(async () => {
        if (sim.block(103, 64, 101) !== "bubie:bubie_station") sim.placeBlock(player, 103, 64, 101, "bubie:bubie_station");
        await sim.run(2);
        const b = await freshBubie((x) => x.setHome([103, 64, 101]));
        await sim.run(45);
        assert.ok(b.e.isValid);
        await ui.openStationMenu(player, stationAt(sim.overworld(), { x: 103, y: 64, z: 101 }));
    }, 3);
    await crawl(() => ui.openTracker(player, { dim: "minecraft:overworld", pos: { x: 103, y: 64, z: 101 } }), 2);
    await crawl(() => ui.openTracker(player, { dim: "minecraft:nether", pos: { x: 1, y: 2, z: 3 } }), 2);
    await crawl(() => ui.openTracker(player, null), 1);
    await crawl(() => ui.journalMenu(player), 2);
    // world settings: not for everyone
    await ui.configForm(player);
    assert.equal(player.actionbar.translate, "bubie.be.settings.denied");
    player.commandPermissionLevel = 1;
    await crawl(() => ui.configForm(player), 2);
    const { cfg } = await import("../packs/Bubie_BP/scripts/config.js");
    assert.equal(cfg.maxPerPlayer, 64, "the far end of every slider was saved");
    assert.equal(typeof sim.world.getDynamicProperty("bubie:config"), "string");
    // and the commands that open them
    for (const name of ["bubie:config", "bubie:journal"]) {
        const result = sim.commands[name].cb({ sourceEntity: player });
        assert.equal(result.status, 0);
    }
    await sim.run(3);
    assertClean("after the other menus");
});

// ------------------------------------------------------------------------------------------------- Edit my Bubie
const hud = await import("../packs/Bubie_BP/scripts/hud.js");
const { cfg, DEFAULTS } = await import("../packs/Bubie_BP/scripts/config.js");
/** The crawl above pushed every world setting to its far end: back to how a new world has them. */
const resetSettings = () => Object.assign(cfg, DEFAULTS);

test("the stage camera: the Bubie on the left, nothing in the way, and never left on", async () => {
    resetSettings();
    const b = await freshBubie((x) => {
        x.d.mode = K.Mode.FOLLOW;
    });
    b.e._loc = { x: 100.5, y: 64, z: 100.5 };
    player._loc = { x: 98.5, y: 64, z: 98.5 };
    sim.fill(95, 64, 95, 106, 66, 106, "minecraft:air");
    await sim.run(4);
    assert.equal(hud.startStage(player, b), true);
    const cam = player._camera.options;
    const l = b.e.location;
    const dx = l.x - cam.location.x, dz = l.z - cam.location.z;
    assert.ok(Math.abs(Math.hypot(dx, dz) - 3.4) < 0.01, "3.4 blocks from the Bubie");
    const yaw = (cam.rotation.y * Math.PI) / 180;
    const forward = { x: -Math.sin(yaw), z: Math.cos(yaw) }, right = { x: -Math.cos(yaw), z: -Math.sin(yaw) };
    const d = Math.hypot(dx, dz);
    const ahead = (dx * forward.x + dz * forward.z) / d, side = (dx * right.x + dz * right.z) / d;
    assert.ok(ahead > 0, "the Bubie is in front of the camera");
    assert.ok(side < 0, "and to the left of the middle");
    assert.ok(Math.abs((Math.atan2(-side, ahead) * 180) / Math.PI - 38) < 0.5, "38 degrees to the left");
    assert.ok(cam.rotation.y >= -180 && cam.rotation.y <= 180);
    // the player's own body is not between the camera and the Bubie: it is well to the right of it in the picture
    const px = player.location.x - cam.location.x, pz = player.location.z - cam.location.z;
    const playerAt = (Math.atan2(px * right.x + pz * right.z, px * forward.x + pz * forward.z) * 180) / Math.PI;
    assert.ok(playerAt > -38 + 20, `the player is at ${playerAt.toFixed(0)} degrees, the Bubie at -38`);
    // it does not walk off after its owner while it is being dressed, and it looks at the camera
    await sim.run(40);
    assert.equal(b.mover.busy, false);
    assert.ok(Math.hypot(b.e.location.x - 100.5, b.e.location.z - 100.5) < 0.2, "it stayed where it was");
    const facing = (b.e.getRotation().y * Math.PI) / 180;
    const toCam = Math.atan2(-(cam.location.x - l.x), cam.location.z - l.z);
    assert.ok(Math.abs(((facing - toCam + Math.PI * 3) % (Math.PI * 2)) - Math.PI) < 0.1, "facing the camera");
    // asking again only keeps it going
    const first = player._camera;
    assert.equal(hud.startStage(player, b), true);
    assert.equal(player._camera, first, "no second camera move");
    // the player walks away with it on (a form cannot be open then): it ends by itself
    player._loc = { x: 95.5, y: 64, z: 96.5 };
    await sim.run(12);
    assert.equal(player._camera, null);
    assert.equal(b.pose, null);
    // a Bubie walled in on the player's side: the camera goes round to where there is room
    b.setMode(K.Mode.STAY);
    b.mover.stop();
    b.e._loc = { x: 100.5, y: 64, z: 100.5 };
    b.e._vel = { x: 0, y: 0, z: 0 };
    player._loc = { x: 98.5, y: 64, z: 98.5 };
    sim.fill(98, 64, 99, 99, 66, 99, "minecraft:stone");
    sim.fill(99, 64, 98, 99, 66, 99, "minecraft:stone");
    assert.equal(hud.startStage(player, b), true);
    const round = player._camera.options.location;
    for (let step = 0.8; step <= 3.4; step += 0.65) {
        const x = l.x + ((round.x - l.x) * step) / 3.4, z = l.z + ((round.z - l.z) * step) / 3.4;
        assert.equal(sim.block(Math.floor(x), 64, Math.floor(z)), "minecraft:air", "a clear line to the Bubie");
    }
    hud.stopStage(player);
    // no room at all: no camera, and the editor still opens
    sim.fill(99, 64, 99, 102, 66, 102, "minecraft:stone");
    sim.fill(100, 64, 100, 100, 65, 100, "minecraft:air");
    assert.equal(hud.startStage(player, b), false);
    assert.equal(player._camera, null);
    let editor = null;
    sim.onForm = (_p, form) => {
        if (form.titleText.startsWith("bubie.ui.status")) return editor ? undefined : { selection: SCREENS.status.entries.edit };
        editor = form;
        return undefined;
    };
    await ui.openBubieMenu(player, b);
    await sim.run(2);
    sim.onForm = null;
    assert.ok(editor, "the editor opens without the camera");
    sim.fill(99, 64, 99, 102, 66, 102, "minecraft:air");
    sim.fill(98, 64, 98, 99, 66, 99, "minecraft:air");
    // switched off in the world settings
    cfg.lookCamera = false;
    assert.equal(hud.startStage(player, b), false);
    cfg.lookCamera = true;
    // the Bubie Cam and the stage never run together
    assert.equal(hud.startStage(player, b), true);
    assert.equal(hud.startCam(player, b), true);
    assert.equal(hud.stageActive(player), false);
    assert.equal(b.pose, null);
    assert.equal(hud.startStage(player, b), true);
    assert.equal(hud.camActive(player), false);
    // leaving the game in the middle of it
    const guest = newPlayer("Visita", 98.5, 64, 101.5);
    b.owner = guest.id;
    hud.stopStage(player);
    assert.equal(hud.startStage(guest, b), true);
    sim.removePlayer(guest);
    assert.equal(b.pose, null, "the Bubie stops posing when its owner leaves");
    b.owner = player.id;
    assertClean("after the stage");
});
