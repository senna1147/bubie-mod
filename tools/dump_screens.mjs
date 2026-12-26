// Plays the scenes of the mockups against the simulator and writes down the forms and the title the scripts send, for
// tools/check_screens.py to draw.   node --import ./tests/sim/register.mjs tools/dump_screens.mjs out.json
import { writeFileSync } from "node:fs";
import { buttonOf, ItemStack, K, assertClean, newBubie, newPlayer, sim } from "../tests/helpers.mjs";

const { openBubieMenu } = await import("../packs/Bubie_BP/scripts/menu.js");
const { cfg } = await import("../packs/Bubie_BP/scripts/config.js");
const player = newPlayer("Senna", 98.5, 64, 98.5);
const b = await newBubie(player, 100, 63, 100);
const out = {};

/** Opens a tab, follows some taps and keeps the last form. */
async function shoot(name, tab, taps = []) {
    let last = null, i = 0;
    const { SCREENS } = await import("../packs/Bubie_BP/scripts/screens.js");
    sim.onForm = (_p, form) => {
        last = form;
        if (i >= taps.length) return undefined;
        const screen = Object.values(SCREENS).find((s) => form.titleText.startsWith(s.title));
        return { selection: screen.entries[taps[i++]] };
    };
    await openBubieMenu(player, b, tab);
    await sim.run(2);
    sim.onForm = null;
    out[name] = { title: last.titleText, buttons: last.buttons };
}

/** Holds what the Bubie shows still, as in the mockup. */
function pose(status, face, mode, job) {
    b.d.job = job;
    b.d.mode = mode;
    b.status = status;
    b.face = face;
}
const put = (box, slot, id, n = 1) => box.setItem(slot, new ItemStack(id, n));

b.d.look = { shell: 0, cloth: 0, glow: 0, eyes: 0, mouth: 0, outfit: 0, hideHat: false, hatOver: false };
b.d.fw = 0;
b.d.chips = ["speed", "magnet"];
b.d.drive = "hdd";
b.d.fuel = 24;
b.energy = Math.round(cfg.maxEnergy * 0.69);
b.setChest([128, 64, -312]);
b.setHome([131, 64, -309]);
b.d.radius = 8;
["wheat", "wheat", "wheat_seeds", "carrot", "potato"].forEach((id, i) => put(b.inv, i, "minecraft:" + id, [64, 21, 64, 38, 17][i]));
put(b.inv, 9, "minecraft:wheat_seeds", 12);
b.setTool(new ItemStack("minecraft:iron_hoe", 1));
const mine = player._inv;
for (let i = 0; i < 36; i++) mine.setItem(i, undefined);
[["cobblestone", 64], ["cobblestone", 41], ["dirt", 64], ["bread", 12]].forEach(([id, n], i) => put(mine, 9 + i, "minecraft:" + id, n));
put(mine, 18, "minecraft:oak_log", 33);
put(mine, 19, "minecraft:oak_planks", 64);
put(mine, 22, "minecraft:redstone", 43);
[["iron_pickaxe", 1], ["iron_axe", 1], ["iron_sword", 1], null, ["torch", 64], null, null, null, ["bread", 5]].forEach((x, i) => x && put(mine, i, "minecraft:" + x[0], x[1]));
put(mine, 6, "bubie:bubie_clipboard");

pose(K.Status.FOLLOWING, K.Face.IDLE, K.Mode.FOLLOW, K.Job.FARMER);
await shoot("status", "status");
pose(K.Status.WORKING, K.Face.WORK, K.Mode.WORK, K.Job.DIGGER);
b.d.filter = 15 & ~K.DigFilter.DIRT;
await shoot("job", "job");
pose(K.Status.STAYING, K.Face.IDLE, K.Mode.STAY, K.Job.FARMER);
await shoot("items", "items");
await shoot("items_picked", "items", ["p0", "p0"]);
pose(K.Status.WORKING, K.Face.WORK, K.Mode.WORK, K.Job.FARMER);
await shoot("area", "area");
pose(K.Status.FOLLOWING, K.Face.IDLE, K.Mode.FOLLOW, K.Job.FARMER);
await shoot("editor", "status", ["edit"]);
await shoot("outfits", "status", ["edit", "tab_outfits"]);
await shoot("firmware", "status", ["edit", "tab_firmware"]);
await shoot("dj_empty", "dj");
b.d.disc = "minecraft:music_disc_cat";
put(mine, 7, "minecraft:music_disc_pigstep");
put(mine, 30, "minecraft:music_disc_wait");
await shoot("dj", "dj");
// the same Bubie in trouble, and with other jobs
pose(K.Status.NO_TOOL, K.Face.ERROR, K.Mode.WORK, K.Job.MINER);
b.d.mineMode = K.MineMode.TUNNEL;
b.setHome(null);
b.setChest(null);
await shoot("status_problem", "status");
await shoot("job_miner", "job");
b.setArea([90, 60, 90, 99, 66, 99]);
pose(K.Status.NO_TOOL, K.Face.ERROR, K.Mode.WORK, K.Job.COURIER);
await shoot("area_marked", "area");
await shoot("zone", "area", ["show", "width_plus"]);
await shoot("job_courier", "job");
b.setArea(null);
b.d.drive = "";
await shoot("items_no_drive", "items");
b.d.drive = "ssd";
await shoot("items_ssd", "items");

// the lists
const ui = await import("../packs/Bubie_BP/scripts/ui.js");
async function list(name, open, press = []) {
    let last = null;
    sim.onForm = (_p, form) => {
        last = form;
        return press.length ? { selection: buttonOf(form, press.shift()) } : undefined;
    };
    await open();
    sim.onForm = null;
    out[name] = { title: last.titleText, buttons: last.buttons };
}
pose(K.Status.FOLLOWING, K.Face.IDLE, K.Mode.FOLLOW, K.Job.DUMMY);
await list("more", () => ui.moreMenu(player, b));
await list("area_options", () => ui.areaMenu(player, b));
await list("journal", () => ui.journalMenu(player, () => {}));
b.d.off = true;
await list("off", () => ui.offMenu(player, b));
b.d.off = false;
b.setHome([131, 64, -309]);
(await import("../packs/Bubie_BP/scripts/registry.js")).report(b);
await list("tracker", () => ui.openTracker(player, { dim: player.dimension.id, pos: { x: 131, y: 64, z: -309 } }));
{
    // a Station and what it keeps
    const { ensureStation } = await import("../packs/Bubie_BP/scripts/station.js");
    sim.setBlock(101, 63, 103, "bubie:bubie_station");
    const s = ensureStation(player.dimension, { x: 101, y: 63, z: 103 });
    const { ItemStack } = await import("@minecraft/server");
    for (const [id, n] of [["oak_log", 64], ["cobblestone", 64], ["redstone", 12], ["wheat", 30], ["egg", 5]]) s.e.getComponent("minecraft:inventory").container.addItem(new ItemStack("minecraft:" + id, n));
    player.teleport({ x: 101.5, y: 63, z: 101.5 });
    await list("station", () => ui.openStationMenu(player, s));
    await list("station_items", () => ui.openStationMenu(player, s), ["bubie.m.tab.items"]);
}

// the cards
const { updateCards } = await import("../packs/Bubie_BP/scripts/cards.js");
player.selectedSlotIndex = 3;
const c = await newBubie(player, 103, 63, 100);
b.uid = "a";
c.uid = "b";
c.e.nameTag = "Pixel";
c.d.look.glow = 1;
c.energy = Math.round(cfg.maxEnergy * 0.42);
pose(K.Status.FOLLOWING, K.Face.IDLE, K.Mode.FOLLOW, K.Job.FARMER);
b.energy = Math.round(cfg.maxEnergy * 0.69);
c.status = K.Status.NO_TOOL;
c.face = K.Face.ERROR;
updateCards(player, b);
out.hud = { hud: player.title, names: player.subtitle };
assertClean("while making the screens");
writeFileSync(process.argv[2], JSON.stringify(out, null, 1));
process.exit(0);
