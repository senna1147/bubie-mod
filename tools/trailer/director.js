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
const CHESTS = [[-11, 0, 3], [9, 0, -3], [12, 0, 10], [-15, 0, 15], [8, 0, -10]];
function chests() {
    for (const c of CHESTS) {
        const block = dim().getBlock(p(...c));
        if (block?.typeId !== "minecraft:chest") set(...c, "chest");
        else block.getComponent("minecraft:inventory")?.container?.clearAll();
    }
}
const STATION = [5, 0, -6];
function station() {
    set(...STATION, "bubie:bubie_station");
    const s = ensureStation(dim(), p(...STATION));
    if (s) addFuel(s, 200);
}

const LUMBER = { tool: "iron_axe", give: [["oak_sapling", 6]], chest: [-11, 0, 3], job: K.Job.LUMBERJACK };
const HERO = [0.5, 3.5];

/** Every shot: what to prepare while the screen is magenta, then what happens. Times are in ticks (20 a second). */
export const SHOTS = [
    { name: "tree", ticks: 170, time: 10500, async ready() {
        grove();
        const b = cast(-12.5, 2.5, { ...LUMBER, area: [-16, -1, -2, -11, 9, 4], face: [-14, 1, 0] });
        place([-7.4, 1.5, -1.2], [-13.0, 1.75, 1.6]);
        return b;
    }, async play(b) {
        go(b);
        move([-8.4, 1.2, -0.8], [-12.9, 1.6, 1.8], 170);
        /** @type {number[][] | null} */ let leaves = null;
        for (let t = 0; t < 170; t++) {
            await wait(1);
            if (!leaves && dim().getBlock(p(-14, 2, 0))?.isAir) {
                // the leaves of a felled tree go at their own slow pace: hurry them
                leaves = [];
                for (let x = -16; x <= -12; x++) for (let y = 3; y <= 6; y++) for (let z = -2; z <= 2; z++) if (dim().getBlock(p(x, y, z))?.typeId.endsWith("_leaves")) leaves.push([x, y, z]);
                leaves.sort((m, n) => Math.sin(m[0] * 91 + m[1] * 37 + m[2] * 53) - Math.sin(n[0] * 91 + n[1] * 37 + n[2] * 53));
            }
            if (leaves) for (const l of leaves.splice(0, 3)) set(l[0], l[1], l[2], "air");
        }
    } },
    { name: "turn", ticks: 90, time: 10500, async ready() {
        const b = cast(...HERO, { face: [-6, 1, -2] });
        place([1.1, 1.0, 6.3], [0.5, 0.72, 3.5]);
        return b;
    }, async play(b) {
        await wait(24);
        posed(b, [1.0, 1.0, 6.4]);
        move([0.8, 0.9, 5.8], [0.5, 0.75, 3.5], 60, EasingType.OutCubic);
        await wait(34);
        b.pose = null;
        b.playGesture(K.Gesture.WAVE_BACK);
        b.voice("bubie.chirp_happy", 0.8);
        await wait(32);
    } },
    { name: "boot", ticks: 100, time: 10500, async ready() {
        const b = cast(...HERO, { face: [0.9, 1, 6.4] });
        b.d.off = true, b.syncMode(), b.setProp("off", true);
        place([0.9, 0.9, 6.3], [0.5, 0.72, 3.5]);
        return b;
    }, async play(b) {
        await wait(8);
        b.startBoot();
        move([0.7, 0.9, 5.75], [0.5, 0.75, 3.5], 90);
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
        const list = [cast(14.8, 1.6, { ...o, face: [14, 0, -3] }), cast(16.3, 1.6, { ...o, name: "Pixel", look: { shell: 3 }, face: [16, 0, -3] })];
        place([15.9, 1.9, -4.2], [15.5, 0.45, 1.4]);
        return list;
    }, async play(list) {
        go(...list);
        move([15.1, 1.6, -3.4], [15.5, 0.45, 1.4], 130);
        await wait(130);
    } },
    { name: "mine", ticks: 130, time: 10500, async ready() {
        rock();
        const b = cast(13.2, 13.5, { tool: "diamond_pickaxe", chest: [12, 0, 10], job: K.Job.MINER, area: [12, 0, 8, 16, 4, 18], fast: true, face: [15, 1, 14] });
        place([10.0, 1.3, 16.6], [14.2, 0.95, 13.3]);
        return b;
    }, async play(b) {
        go(b);
        move([10.5, 1.15, 15.9], [14.2, 0.95, 13.3], 130);
        await wait(130);
    } },
    { name: "quarry", ticks: 130, time: 10500, async ready() {
        pit();
        const o = { tool: "diamond_pickaxe", give: [["cobblestone", 32]], chest: [-15, 0, 15], job: K.Job.QUARRY, area: [-23, -9, 12, -17, -1, 18], fast: true, y: -3 };
        const list = [cast(-19.5, 14.5, o), cast(-18.5, 16.5, { ...o, name: "Pixel", look: { shell: 3 } }), cast(-21.5, 16.5, { ...o, name: "Dot", look: { shell: 5 } })];
        place([-20.4, 5.2, 21.0], [-20, -2.8, 15.4]);
        return list;
    }, async play(list) {
        go(...list);
        move([-19.6, 6.4, 20.2], [-20, -3, 15.2], 130);
        await wait(130);
    } },
    { name: "guard", ticks: 130, time: 10500, async ready() {
        const b = cast(0.5, 9.5, { tool: "diamond_sword", job: K.Job.GUARD, chest: [8, 0, -10], area: [-7, -1, -4, 7, 3, 12], face: [0.5, 1, 4] });
        place([3.6, 1.5, 11.6], [0.5, 0.85, 7.6]);
        return b;
    }, async play(b) {
        const z = dim().spawnEntity("minecraft:zombie", p(0.5, 0, 5));
        z.addEffect("fire_resistance", 2000, { showParticles: false });
        move([3.4, 1.3, 6.4], [0.5, 0.8, 2.6], 90);
        await wait(14);
        go(b);
        await wait(116);
    } },
    { name: "charge", ticks: 140, time: 10500, async ready() {
        station();
        const b = cast(6.8, -0.8, { energy: 0.03, home: STATION, chest: [8, 0, -10], tool: "iron_axe", job: K.Job.LUMBERJACK, area: [-16, -1, -2, -11, 9, 4], face: [5.5, 1, -6] });
        place([8.4, 1.5, -8.0], [5.9, 0.55, -4.2]);
        return b;
    }, async play(b) {
        go(b);
        move([7.7, 1.15, -7.2], [5.8, 0.55, -4.3], 140);
        await wait(140);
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
    { name: "crowd", ticks: 200, time: 10500, async ready() {
        const all = [], tools = ["iron_axe", "diamond_pickaxe", "iron_hoe", "iron_shovel", "iron_sword"];
        const jobs = [K.Job.LUMBERJACK, K.Job.MINER, K.Job.FARMER, K.Job.DIGGER, K.Job.GUARD];
        for (let r = 0; r < 4; r++) for (let i = 0; i < 5; i++) {
            const n = r * 5 + i, x = 0.5 + (i - 2) * 1.55 + (r % 2 ? 0.45 : -0.35) * (i === 2 && r === 0 ? 0 : 1), z = 8 - r * 2.1;
            const b = cast(x, z, { tool: tools[(i + r * 2) % 5], job: jobs[(i + r * 2) % 5], look: { shell: n % 8, cloth: (n * 5) % 12, glow: (n * 3) % 8 }, name: "Bubie" });
            posed(b, [0.5, 1.5, 24]);
            all.push(b);
        }
        place([0.5, 0.95, 10.4], [0.5, 0.75, 8]);
        return all;
    }, async play(all) {
        await wait(16);
        move([0.5, 6.2, 18.5], [0.5, 0.1, 4.6], 110, EasingType.InOutCubic);
        await wait(80);
        for (const [i, b] of all.entries()) system.runTimeout(() => { if (b.e.isValid) b.playGesture(K.Gesture.CELEBRATE), i % 4 || b.voice("bubie.chirp_happy", 0.8); }, (i * 7) % 20);
        await wait(52);
        for (const [i, b] of all.entries()) system.runTimeout(() => { if (b.e.isValid) b.playGesture(K.Gesture.WAVE_BACK); }, (i * 3) % 12);
        await wait(52);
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

/** One take, with everything but the scene out of the picture. @param {import("@minecraft/server").Player} player */
export async function take(player, only = null) {
    player.setGameMode(GameMode.Spectator);
    player.onScreenDisplay.hideAllExcept([]);
    for (const c of PERMS) player.inputPermissions.setPermissionCategory(c, false);
    await wait(10);
    try {
        await film(face(player), only);
    } finally {
        player.camera.clear();
        player.onScreenDisplay.resetHudElementsVisibility();
        for (const c of PERMS) player.inputPermissions.setPermissionCategory(c, true);
        player.setGameMode(GameMode.Creative);
    }
}

/** On the player's device: the button that starts it. */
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
        await take(player);
        await new ActionFormData().title("Bubie trailer").body("Done! Stop the recording now.\n\nPress the button to film it again.").button("OK").show(player).catch(() => null);
    }
}
/** The player as the shots use them. */
export function face(player) {
    return { real: player, id: player.id, name: player.name, camera: player.camera, teleport: (l, o) => player.teleport(l, o) };
}
export function use(player) { who = player; }
