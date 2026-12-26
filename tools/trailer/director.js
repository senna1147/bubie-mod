// Plays the trailer, shot after shot, on the player's own screen: it places the Bubies, moves the camera and opens the
// menus while the screen is being recorded. A magenta screen between two shots tells the editing script where to cut.
import { EasingType, GameMode, InputPermissionCategory, ItemStack, system, world } from "@minecraft/server";
import { ActionFormData, uiManager } from "@minecraft/server-ui";
import { pet } from "../../packs/Bubie_BP/scripts/behavior.js";
import { adopt, bubies } from "../../packs/Bubie_BP/scripts/bubie.js";
import { setCards } from "../../packs/Bubie_BP/scripts/cards.js";
import * as K from "../../packs/Bubie_BP/scripts/const.js";
import { openBubieMenu } from "../../packs/Bubie_BP/scripts/menu.js";
import { ensureStation, addFuel } from "../../packs/Bubie_BP/scripts/station.js";
import { arr, dim, field, grove, p, pit, rock, set } from "./set.js";

const MARK = { red: 1, green: 0, blue: 1 };
/** How long the screen stays magenta: time for the next shot to be put together. */
export const GAP = 34;

/** @type {any} */ let who;
let onStep = (_shot, _tick) => {};
export const watch = (f) => { onStep = f; };

const item = (id, n = 1) => new ItemStack("minecraft:" + id, n);

/** A Bubie on its mark. @param {any} o */
function cast(x, z, o = {}) {
    const b = adopt(dim().spawnEntity("bubie:bubie", { ...p(x, o.y ?? 0, z) }));
    b.setOwner(who);
    b.d.name = o.name ?? "Bubie";
    b.setEnergy(b.maxEnergy * (o.energy ?? 1));
    Object.assign(b.d.look, o.look ?? {});
    if (o.fast) b.d.chips = ["speed", "speed"];
    if (o.tool) b.setTool(item(o.tool));
    for (const [id, n] of o.give ?? []) b.give(item(id, n));
    if (o.chest) b.setChest([p(...o.chest).x, p(...o.chest).y, p(...o.chest).z]);
    if (o.home) b.setHome([p(...o.home).x, p(...o.home).y, p(...o.home).z]);
    if (o.area) b.setArea(arr(...o.area));
    b.setJob(o.job ?? K.Job.NONE);
    b.setMode(K.Mode.STAY);
    b.syncLook();
    if (o.face) b.lookAt(p(...o.face));
    return b;
}
const go = (...list) => { for (const b of list) b.setMode(K.Mode.WORK); };
const wait = (n) => system.waitTicks(n);
/** Keeps it standing, looking at a point with the face it was given. */
const posed = (b, spot) => { b.pose = { until: Infinity, at: p(...spot) }; };

/** The camera: where it is and what it looks at, at the start and at the end of a shot. */
let cam = null;
function place(from, to) {
    cam = { from, to };
    who.camera.setCamera("minecraft:free", { location: p(...from), facingLocation: p(...to) });
    // the player rides behind the camera: sounds are heard from there, and Bubies look that way
    const dx = from[0] - to[0], dz = from[2] - to[2], d = Math.hypot(dx, dz) || 1;
    who.teleport(p(from[0] + (dx / d) * 1.2, from[1] - 0.6, from[2] + (dz / d) * 1.2), { rotation: { x: -80, y: 0 } });
}
function move(from, to, ticks, ease = EasingType.InOutSine) {
    cam = { from, to, was: cam, t0: system.currentTick, ticks };
    who.camera.setCamera("minecraft:free", { location: p(...from), facingLocation: p(...to), easeOptions: { easeTime: ticks / 20, easeType: ease } });
}
export const camera = () => cam;

function clean() {
    for (const b of [...bubies.values()]) if (b.e.isValid) b.e.remove();
    for (const e of dim().getEntities({ location: p(0, 0, 0), maxDistance: 70, excludeTypes: ["minecraft:player", "bubie:station_core"] })) if (e.isValid) e.remove();
    chests();
}
/** The boxes the Bubies work for, empty. */
const CHESTS = [[-11, 0, 3], [9, 0, -3], [12, 0, 10], [-15, 0, 15], [7, 0, -8]];
function chests() {
    for (const c of CHESTS) {
        const block = dim().getBlock(p(...c));
        if (block?.typeId !== "minecraft:chest") set(...c, "chest");
        else block.getComponent("minecraft:inventory")?.container?.clearAll();
    }
}
const STATION = [5, 0, -8];
function station() {
    set(...STATION, "bubie:bubie_station");
    const s = ensureStation(dim(), p(...STATION));
    if (s) addFuel(s, 200);
}

const LUMBER = { tool: "iron_axe", give: [["oak_sapling", 6]], chest: [-11, 0, 3], job: K.Job.LUMBERJACK, fast: true };
const HERO = [0.5, 3.5];

/** Every shot: what to prepare while the screen is magenta, then what happens. Times are in ticks (20 a second). */
export const SHOTS = [
    { name: "tree", ticks: 170, time: 10500, async ready() {
        grove();
        const b = cast(-12.5, 2.5, { ...LUMBER, area: [-16, -1, -2, -11, 9, 4], face: [-14, 1, 0] });
        place([-9.2, 1.5, 7.4], [-13.4, 2.5, 0.5]);
        return b;
    }, async play(b) {
        go(b);
        move([-10.4, 1.2, 6.6], [-13.4, 2.6, 0.5], 170);
        await wait(170);
    } },
    { name: "turn", ticks: 90, time: 10500, async ready() {
        const b = cast(...HERO, { face: [-6, 1, -2] });
        place([1.1, 1.0, 6.3], [0.5, 0.72, 3.5]);
        return b;
    }, async play(b) {
        await wait(24);
        posed(b, [1.0, 1.0, 6.4]);
        move([0.8, 0.85, 5.5], [0.5, 0.72, 3.5], 60, EasingType.OutCubic);
        await wait(34);
        b.pose = null;
        b.playGesture(K.Gesture.WAVE_BACK);
        b.voice("bubie.chirp_happy", 0.8);
        await wait(32);
    } },
    { name: "boot", ticks: 100, time: 10500, async ready() {
        const b = cast(...HERO, { face: [0.9, 1, 6.4] });
        b.d.off = true, b.syncMode(), b.setProp("off", true);
        place([0.9, 0.8, 5.9], [0.5, 0.68, 3.5]);
        return b;
    }, async play(b) {
        await wait(8);
        b.startBoot();
        move([0.7, 0.85, 5.4], [0.5, 0.72, 3.5], 90);
        await wait(62);
        b.playGesture(K.Gesture.CELEBRATE);
        await wait(30);
    } },
    { name: "menu", ticks: 170, time: 10500, async ready() {
        const b = cast(...HERO, { tool: "iron_axe", chest: [-11, 0, 3], face: [0.9, 1, 7] });
        place([0.8, 1.3, 7.0], [0.5, 0.8, 3.5]);
        return b;
    }, async play(b) {
        const open = (tab) => { if (who.real) openBubieMenu(who.real, b, tab).catch(() => {}); };
        const shut = () => { if (who.real) uiManager.closeAllForms(who.real); };
        await wait(10);
        open("status");
        await wait(45);
        shut();
        await wait(2);
        open("job");
        await wait(45);
        shut();
        b.setJob(K.Job.LUMBERJACK);
        await wait(2);
        open("job");
        await wait(45);
        shut();
        b.playGesture(K.Gesture.CELEBRATE);
        await wait(21);
    } },
    { name: "farm", ticks: 130, time: 10500, async ready() {
        field();
        const o = { tool: "iron_hoe", give: [["wheat_seeds", 20], ["carrot", 12]], chest: [9, 0, -3], job: K.Job.FARMER, area: [11, -1, -8, 19, 1, 0], fast: true };
        const list = [cast(14.5, 1.6, { ...o, face: [14, 0, -3] }), cast(16.5, 1.6, { ...o, name: "Pixel", look: { shell: 3 }, face: [16, 0, -3] })];
        place([15.6, 1.5, 5.4], [15.4, 0.6, -1.5]);
        return list;
    }, async play(list) {
        go(...list);
        move([15.2, 2.1, 4.4], [15.2, 0.4, -2.5], 130);
        await wait(130);
    } },
    { name: "mine", ticks: 130, time: 10500, async ready() {
        rock();
        const b = cast(13.2, 13.5, { tool: "diamond_pickaxe", chest: [12, 0, 10], job: K.Job.MINER, area: [12, 0, 8, 16, 4, 18], fast: true, face: [15, 1, 14] });
        place([9.6, 1.5, 15.4], [14.8, 1.2, 13.6]);
        return b;
    }, async play(b) {
        go(b);
        move([10.4, 1.3, 14.6], [15, 1.1, 13.7], 130);
        await wait(130);
    } },
    { name: "quarry", ticks: 130, time: 10500, async ready() {
        pit();
        const o = { tool: "diamond_pickaxe", give: [["cobblestone", 32]], chest: [-15, 0, 15], job: K.Job.QUARRY, area: [-23, -9, 12, -17, -1, 18], fast: true, y: -3 };
        const list = [cast(-19.5, 14.5, o), cast(-18.5, 16.5, { ...o, name: "Pixel", look: { shell: 3 } }), cast(-21.5, 16.5, { ...o, name: "Dot", look: { shell: 5 } })];
        place([-20, 4.2, 23.2], [-20, -2.4, 15.4]);
        return list;
    }, async play(list) {
        go(...list);
        move([-19.4, 5.2, 21.8], [-20, -3, 15.4], 130);
        await wait(130);
    } },
    { name: "guard", ticks: 130, time: 10500, async ready() {
        const b = cast(-0.5, 9.5, { tool: "diamond_sword", job: K.Job.GUARD, chest: [7, 0, -8], area: [-7, -1, 3, 7, 3, 15], face: [5, 1, 9.5] });
        place([1.8, 1.4, 14.6], [1.6, 0.9, 9.5]);
        return b;
    }, async play(b) {
        go(b);
        const z = dim().spawnEntity("minecraft:zombie", p(5.5, 0, 9.5));
        z.addEffect("fire_resistance", 2000, { showParticles: false });
        z.setRotation({ x: 0, y: 90 });
        move([1.0, 1.2, 13.4], [1.2, 0.8, 9.5], 130);
        await wait(130);
    } },
    { name: "charge", ticks: 120, time: 10500, async ready() {
        station();
        const b = cast(5.6, -4.4, { energy: 0.03, home: STATION, chest: [7, 0, -8], tool: "iron_axe", job: K.Job.LUMBERJACK, area: [-16, -1, -2, -11, 9, 4], face: [5.5, 1, -8] });
        place([7.4, 1.5, -2.6], [5.6, 0.7, -7]);
        return b;
    }, async play(b) {
        go(b);
        move([6.6, 1.2, -3.8], [5.6, 0.7, -7], 120);
        await wait(120);
    } },
    { name: "outfits", ticks: 170, time: 10500, async ready() {
        const b = cast(...HERO, { face: [0.7, 1, 6] });
        posed(b, [0.7, 1, 6.2]);
        place([0.9, 1.05, 6.0], [0.5, 0.85, 3.5]);
        return b;
    }, async play(b) {
        move([0.3, 1.0, 5.8], [0.5, 0.85, 3.5], 170, EasingType.Linear);
        const looks = [[0, 0, 0], [1, 0, 0], [4, 7, 4], [5, 5, 3], [6, 2, 2], [3, 0, 2], [2, 4, 1], [0, 3, 6]];
        for (const [outfit, shell, glow] of looks) {
            Object.assign(b.d.look, { outfit, shell, glow });
            b.syncLook();
            b.puff("minecraft:villager_happy", 5, 0.7, 0.5);
            await wait(21);
        }
        await wait(2);
    } },
    { name: "crowd", ticks: 230, time: 10500, async ready() {
        grove(), field(), rock(), pit();
        const o = { fast: true }, all = [];
        const L = { ...LUMBER, area: [-27, -1, -7, -11, 9, 10] };
        for (const [i, [x, z]] of [[-12, 3], [-18, 1], [-19, -1], [-15, 7], [-23, 1]].entries()) all.push(cast(x + 0.5, z + 0.5, { ...L, look: { shell: i } }));
        for (const [i, [x, z]] of [[12, 2], [14, 2], [16, 2], [18, 2]].entries()) all.push(cast(x + 0.5, z + 0.5, { ...o, tool: "iron_hoe", give: [["wheat_seeds", 20], ["carrot", 12]], chest: [9, 0, -3], job: K.Job.FARMER, area: [11, -1, -8, 19, 1, 0], look: { shell: 7 - i } }));
        for (const [i, [x, z]] of [[13, 12], [13, 14], [13, 16]].entries()) all.push(cast(x + 0.5, z + 0.5, { ...o, tool: "diamond_pickaxe", chest: [12, 0, 10], job: K.Job.MINER, area: [12, 0, 8, 16, 4, 18], look: { shell: i * 2 } }));
        for (const [i, [x, z]] of [[-20, 14], [-18, 16], [-22, 16], [-20, 17]].entries()) all.push(cast(x + 0.5, z + 0.5, { ...o, y: -3, tool: "diamond_pickaxe", give: [["cobblestone", 32]], chest: [-15, 0, 15], job: K.Job.QUARRY, area: [-23, -9, 12, -17, -1, 18], look: { shell: 6 - i } }));
        for (const [i, [x, z]] of [[-3, 8], [4, 6], [-4, 1], [4, 1]].entries()) all.push(cast(x + 0.5, z + 0.5, { ...o, tool: "iron_sword", chest: [7, 0, -8], job: K.Job.GUARD, area: [-8, -1, -6, 8, 3, 16], look: { shell: i } }));
        place([0.5, 2.6, 15.5], [0.5, 1.2, 0]);
        return all;
    }, async play(all) {
        go(...all);
        move([0.5, 25, 39], [0.5, -3, 3], 215);
        await wait(230);
    } },
    { name: "pet", ticks: 130, time: 12300, async ready() {
        const b = cast(...HERO, { face: [0.7, 1, 6] });
        place([1.0, 1.1, 6.1], [0.5, 0.8, 3.5]);
        return b;
    }, async play(b) {
        await wait(8);
        if (who.real) pet(b, who.real);
        else b.playGesture(K.Gesture.PETTED);
        move([0.7, 0.95, 5.5], [0.5, 0.75, 3.5], 122);
        await wait(122);
    } },
];

/** @param {any} player the player, or something that behaves enough like one */
export async function film(player, only = null) {
    who = player;
    for (const shot of SHOTS) {
        if (only && !only.includes(shot.name)) continue;
        who.camera.fade({ fadeColor: MARK, fadeTime: { fadeInTime: 0, holdTime: GAP / 20, fadeOutTime: 0 } });
        const t0 = system.currentTick;
        clean();
        world.setTimeOfDay(shot.time);
        await wait(1);
        const cast_ = await shot.ready();
        await wait(Math.max(1, GAP - (system.currentTick - t0)));
        const from = system.currentTick;
        onStep(shot.name, 0);
        const step = system.runInterval(() => onStep(shot.name, system.currentTick - from), 1);
        await shot.play(cast_);
        system.clearRun(step);
    }
    who.camera.fade({ fadeColor: MARK, fadeTime: { fadeInTime: 0, holdTime: 1.5, fadeOutTime: 0 } });
    clean();
    await wait(20);
}

const PERMS = [InputPermissionCategory.Camera, InputPermissionCategory.Movement];

/** On the player's device: the button that starts it, and everything out of the picture. */
export async function ready(player) {
    player.setGameMode(GameMode.Creative);
    setCards(player, false);
    for (;;) {
        place([0.8, 1.2, 7.5], [0.5, 1.4, -4]);
        const form = new ActionFormData().title("Bubie trailer").body("Start the screen recording first.\nThen press the button and don't touch the screen for about 2 minutes.").button("START");
        const r = await form.show(player).catch(() => null);
        if (!player.isValid) return;
        if (!r || r.canceled) {
            await wait(20);
            continue;
        }
        player.setGameMode(GameMode.Spectator);
        player.onScreenDisplay.hideAllExcept([]);
        for (const c of PERMS) player.inputPermissions.setPermissionCategory(c, false);
        await wait(10);
        try {
            await film(face(player));
        } finally {
            player.onScreenDisplay.resetHudElementsVisibility();
            for (const c of PERMS) player.inputPermissions.setPermissionCategory(c, true);
            player.setGameMode(GameMode.Creative);
        }
        await new ActionFormData().title("Bubie trailer").body("Done! Stop the recording now.\n\nPress the button to film it again.").button("OK").show(player).catch(() => null);
    }
}
/** The player as the shots use them. */
export function face(player) {
    return { real: player, id: player.id, name: player.name, camera: player.camera, teleport: (l, o) => player.teleport(l, o) };
}
export function use(player) { who = player; }
