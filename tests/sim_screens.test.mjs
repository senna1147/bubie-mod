// The drawn screens: every part that can be pressed is pressed, on every tab, in many states, and does what it says;
// items are never made or lost by tapping; and the cards on the HUD say what the resource pack expects.
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { ItemStack, K, assertClean, bubies, cfg, newBubie, newPlayer, sim } from "./helpers.mjs";

const { openBubieMenu } = await import("../packs/Bubie_BP/scripts/menu.js");
const { moreMenu } = await import("../packs/Bubie_BP/scripts/ui.js");
const { SCREENS, HUD } = await import("../packs/Bubie_BP/scripts/screens.js");
const { iconOf } = await import("../packs/Bubie_BP/scripts/slots.js");
const { isPlain, setPlain } = await import("../packs/Bubie_BP/scripts/plain.js");
const cards = await import("../packs/Bubie_BP/scripts/cards.js");
const { hits } = { hits: JSON.parse(readFileSync(new URL("../tools/screens.json", import.meta.url), "utf8")).screens };

const player = newPlayer("Senna", 98.5, 64, 98.5);
const screenOf = (form) => Object.keys(SCREENS).find((n) => String(form.titleText).startsWith(SCREENS[n].title));
const names = Object.fromEntries(Object.entries(SCREENS).map(([n, s]) => [n, Object.keys(s.entries)]));

/** What a form shows of one part. */
const part = (form, name) => form.buttons[SCREENS[screenOf(form)].entries[name]];

/** Opens the menu and presses the named parts one after another; returns every form that was shown. */
async function press(b, tab, taps, other) {
    const seen = [];
    let i = 0;
    sim.onForm = (_p, form) => {
        seen.push(form);
        const on = screenOf(form);
        if (!on) return other ? other(form) : undefined;
        assert.equal(form.buttons.length, names[on].length + 1, "one entry for each part, and the way out");
        if (i >= taps.length) return undefined;
        const name = taps[i++];
        assert.ok(name in SCREENS[on].entries, `${name} is on ${on}`);
        assert.ok(hits[on].hits[name], `${name} can be pressed`);
        assert.notEqual(part(form, name).text, "no", `${name} is showing on ${on}`);
        return { selection: SCREENS[on].entries[name] };
    };
    await openBubieMenu(player, b, tab);
    await sim.run(2);
    sim.onForm = null;
    return seen;
}

const mine = player._inv;
const put = (box, slot, id, n = 1) => box.setItem(slot, id ? new ItemStack(id, n) : undefined);
async function fresh(setup = () => {}) {
    let b = [...bubies.values()].find((x) => x.e.isValid);
    for (let i = 0; i < 36; i++) put(mine, i, null);
    player.selectedSlotIndex = 0;
    b ??= await newBubie(player, 100, 63, 100);
    put(mine, 0, null);
    if (b.d.off) {
        b.startBoot();
        await sim.run(60);
    }
    for (let i = 0; i < b.inv.size; i++) put(b.inv, i, null);
    b.e._loc = { x: 100.5, y: 64, z: 100.5 };
    player._loc = { x: 98.5, y: 64, z: 98.5 };
    Object.assign(b.d, { mode: K.Mode.STAY, job: K.Job.NONE, area: null, chest: null, home: null, chips: [], drive: "hdd", disc: "", djVol: 70,
        fuel: 0, radius: 8, filter: 15, mineMode: 0, courierMode: 0, tunnelDir: -1, fw: 0,
        look: { shell: 0, cloth: 0, glow: 0, eyes: 0, mouth: 0, outfit: 0, hideHat: false, hatOver: false } });
    b.energy = b.maxEnergy; // so nothing is burnt from the tank meanwhile
    b.stopDj();
    b.runner.reset();
    setup(b);
    b.syncLook();
    return b;
}
/** Everything the two of them hold, counted. */
function census(b) {
    const n = {};
    const add = (id, k) => (n[id] = (n[id] ?? 0) + k);
    for (const box of [mine, b.inv]) for (const s of box._slots) if (s) add(s.typeId, s.amount);
    for (const c of b.d.chips) add("bubie:chip_" + c, 1);
    if (b.d.drive) add(K.DRIVE_ITEMS[b.d.drive], 1);
    if (b.d.disc) add(b.d.disc, 1);
    add("minecraft:redstone", b.d.fuel);
    const blocks = n["minecraft:redstone_block"] ?? 0;
    delete n["minecraft:redstone_block"];
    n["minecraft:redstone"] += blocks * 9;
    return Object.fromEntries(Object.entries(n).filter(([, k]) => k).sort());
}

test("every part of every screen can be pressed, in every state, two taps deep", async () => {
    const states = [
        (b) => {},
        (b) => {
            b.d.job = K.Job.DIGGER;
            b.d.mode = K.Mode.WORK;
            b.d.chips = ["speed", "magnet", "efficiency", "range"];
            b.d.drive = "ssd";
            b.d.disc = "minecraft:music_disc_cat";
            b.d.fuel = 5;
            b.setChest([97, 64, 101]);
            b.setHome([103, 64, 101]);
            b.setTool(new ItemStack("minecraft:iron_shovel", 1));
            put(b.inv, 35, "minecraft:dirt", 9);
            put(mine, 12, "minecraft:music_disc_wait");
            put(mine, 3, "minecraft:redstone", 20);
        },
        (b) => {
            b.d.job = K.Job.MINER;
            b.d.mineMode = 1;
            b.d.mode = K.Mode.WORK;
            b.d.drive = "";
            b.setArea([90, 60, 90, 99, 66, 99]);
        },
        (b) => {
            b.d.job = K.Job.COURIER;
            b.setHome([103, 64, 101]);
            put(b.inv, 0, "minecraft:dirt", 9);
        },
    ];
    let pressed = 0;
    const done = new Set();
    for (const setup of states) {
        for (const tab of ["status", "job", "items", "area", "dj", "look", "outfits", "firmware", "zone"]) {
            const way = tab === "zone" ? ["show"] : tab === "look" ? ["edit"] : tab === "outfits" || tab === "firmware" ? ["edit", "tab_" + tab] : [];
            const start = tab === "zone" ? "area" : way.length ? "status" : tab;
            // what shows in this state
            const b0 = await fresh(setup);
            const form = (await press(b0, start, way)).at(-1);
            const showing = Object.keys(hits[tab].hits).filter((n) => part(form, n).text !== "no");
            for (const name of showing) {
                const b = await fresh(setup);
                await press(b, start, [...way, name], (f) => (f.kind === "modal" ? { formValues: f.fields.map((x) => x.defaultValue ?? 0) } : undefined));
                await sim.run(1);
                assert.equal(player._camera, null, `${tab}/${name}: the camera is given back`);
                assertClean(`after ${name} on ${tab}`);
                done.add(tab + "/" + name);
                pressed++;
            }
        }
    }
    const never = Object.keys(hits).filter((t) => !["list", "page", "journal"].includes(t)).flatMap((t) => Object.keys(hits[t].hits).map((n) => t + "/" + n)).filter((x) => !done.has(x));
    assert.deepEqual(never, ["dj/stop"], "parts that never showed (Stop needs music playing)");
    assert.ok(pressed > 700, `${pressed} presses`);
});

test("tabs, modes, name, closing", async () => {
    const b = await fresh();
    let seen = await press(b, "status", ["tab_job", "tab_items", "tab_area", "tab_dj", "tab_status", "close"]);
    assert.deepEqual(seen.map(screenOf), ["status", "job", "items", "area", "dj", "status"], "and nothing after the X");
    // Work without a job: the Job tab opens; with one it goes to work
    seen = await press(b, "status", ["mode_work", "job_farmer", "mode_follow", "mode_stay"]);
    assert.deepEqual(seen.map(screenOf), ["status", "job", "job", "job", "job"]);
    assert.equal(part(seen[2], "job_farmer").text, "on");
    assert.equal(part(seen[2], "mode_work").text, "on", "a job puts it to work");
    assert.equal(part(seen[3], "mode_follow").text, "on");
    assert.equal(b.d.mode, K.Mode.STAY);
    await press(b, "status", ["name"], (f) => ({ formValues: ["Pixel"] }));
    assert.equal(b.name, "Pixel");
    b.rename("");
    // options
    await press(b, "job", ["job_digger", "opt_dirt"]);
    assert.equal(b.d.filter, 15 & ~K.DigFilter.DIRT);
    await press(b, "job", ["job_miner", "opt_tunnel", "opt_dir"]);
    assert.deepEqual([b.d.mineMode, b.d.tunnelDir], [1, 2]);
    assertClean("after the tabs");
});

test("Items: picking, putting down, halves, merging and changing places", async () => {
    const b = await fresh(() => {
        put(mine, 9, "minecraft:cobblestone", 64);
        put(mine, 10, "minecraft:cobblestone", 10);
        put(mine, 0, "minecraft:iron_pickaxe");
        put(mine, 1, "minecraft:iron_axe");
        put(mine, 2, "minecraft:redstone_block", 64);
        put(mine, 3, "bubie:chip_speed");
        put(mine, 4, "bubie:chip_range");
        put(mine, 5, "bubie:solid_state_drive");
        put(mine, 6, "minecraft:dirt", 3);
    });
    const before = census(b);
    let seen = await press(b, "items", ["p0", "s0"]);
    assert.equal(seen[1].titleText, "bubie.ui.items~[p0]", "the picked slot is marked");
    assert.equal(seen[2].titleText, "bubie.ui.items~");
    assert.equal(part(seen[2], "s0").text, "§r64");
    assert.equal(part(seen[2], "s0").icon, String(4 * 65536), "cobblestone is drawn from its number");
    // tapping again: half, one, none
    seen = await press(b, "items", ["s0", "s0", "s1", "s0", "s0", "s0", "s2"]);
    assert.equal(part(seen[2], "s0").text, "§e32");
    assert.equal(b.inv.getItem(1).amount, 32);
    assert.equal(b.inv.getItem(0).amount, 31);
    assert.equal(b.inv.getItem(2).amount, 1);
    // merging up to a full stack, the rest stays
    await press(b, "items", ["p1", "s1"]);
    assert.equal(b.inv.getItem(1).amount, 42);
    assert.equal(mine.getItem(10), undefined);
    // the tool, and changing it for another
    await press(b, "items", ["p27", "tool", "p28", "tool"]);
    assert.equal(b.tool.typeId, "minecraft:iron_axe");
    assert.equal(mine.getItem(1).typeId, "minecraft:iron_pickaxe", "they changed places");
    // chips go in the chip slots, and nowhere else but storage
    await press(b, "items", ["p30", "c0", "p31", "tool", "p31", "c2"]);
    assert.deepEqual(b.d.chips, ["speed", "range"]);
    await press(b, "items", ["c0", "p20"]);
    assert.deepEqual(b.d.chips, ["range"]);
    // the tank holds a stack of blocks; what does not fit stays
    await press(b, "items", ["p29", "fuel"]);
    assert.equal(b.d.fuel, 576);
    assert.equal(mine.getItem(2), undefined);
    await press(b, "items", ["fuel", "p10"]);
    assert.equal(b.d.fuel, 512);
    await press(b, "items", ["p33", "fuel"]);
    assert.equal(mine.getItem(6).amount, 3, "dirt is not fuel");
    // the drive: an SSD opens all 36, and it cannot leave while there are things in it
    await press(b, "items", ["p32", "drive"]);
    assert.equal(b.cap, 36);
    assert.equal(mine.getItem(5).typeId, "bubie:hard_drive");
    await press(b, "items", ["p33", "s35"]);
    assert.equal(b.inv.getItem(35).typeId, "minecraft:dirt");
    await press(b, "items", ["drive", "p25"]);
    assert.equal(b.d.drive, "ssd");
    assert.equal(b.tool.typeId, "minecraft:iron_axe", "the tool is in a slot of its own");
    assert.deepEqual(census(b), before, "nothing made, nothing lost");
    assertClean("after moving things");
});

test("Items: ten thousand random taps neither make nor lose anything", async () => {
    let seed = 7;
    const rnd = (n) => (seed = (seed * 1103515245 + 12345) & 0x7fffffff) % n;
    const kinds = ["minecraft:dirt", "minecraft:redstone", "minecraft:redstone_block", "bubie:chip_speed", "bubie:chip_magnet", "bubie:hard_drive",
        "bubie:solid_state_drive", "minecraft:iron_axe", "minecraft:ender_pearl", "bubie:bubie_clipboard"];
    const refs = Object.keys(hits.items.hits).filter((r) => /^[sp]\d+$|^c\d$|^(tool|fuel|drive)$/.test(r));
    for (let round = 0; round < 10; round++) {
        const b = await fresh((x) => {
            x.d.drive = "ssd";
            for (let i = 0; i < 28; i++) {
                const id = kinds[rnd(kinds.length)];
                put(mine, i, id, 1 + rnd(new ItemStack(id, 1).maxAmount));
            }
        });
        const before = census(b), dropped = sim.entitiesOf?.("minecraft:item")?.length ?? 0;
        await press(b, "items", Array.from({ length: 1000 }, () => refs[rnd(refs.length)]));
        const after = census(b);
        for (const e of sim.overworld().getEntities({ type: "minecraft:item" })) {
            const it = e.getComponent("minecraft:item").itemStack;
            const worth = it.typeId === "minecraft:redstone_block" ? ["minecraft:redstone", 9 * it.amount] : [it.typeId, it.amount];
            after[worth[0]] = (after[worth[0]] ?? 0) + worth[1];
            e.remove();
        }
        assert.deepEqual(Object.fromEntries(Object.entries(after).sort()), before, `round ${round}`);
        assertClean(`after round ${round} (${dropped})`);
    }
});

test("Items: what was picked is gone by the time it is put down", async () => {
    const b = await fresh((x) => put(x.inv, 0, "minecraft:dirt", 5));
    let n = 0;
    sim.onForm = () => {
        n++;
        if (n === 1) return { selection: SCREENS.items.entries.s0 };
        if (n === 2) {
            put(b.inv, 0, "minecraft:diamond", 1); // the Bubie delivered the dirt and found something better
            return { selection: SCREENS.items.entries.p5 };
        }
        return undefined;
    };
    await openBubieMenu(player, b, "items");
    sim.onForm = null;
    assert.equal(mine.getItem(14), undefined);
    assert.equal(b.inv.getItem(0).typeId, "minecraft:diamond");
    assertClean("after a late tap");
});

test("a Bubie from before 1.1: its tool finds the new last slot", async () => {
    const b = await fresh();
    b.d.wide = false;
    put(b.inv, 26, "minecraft:iron_hoe");
    b._inv = undefined;
    assert.equal(b.toolSlot, 36);
    assert.equal(b.tool.typeId, "minecraft:iron_hoe");
    assert.equal(b.inv.getItem(26), undefined);
    // and one whose container stayed small keeps working with 26
    const small = { ...b.inv };
    assert.ok(small);
    const Box = b.inv.constructor;
    const real = b.e._inv;
    b.e._inv = new Box(27);
    b._inv = undefined;
    b.d.drive = "ssd";
    assert.equal(b.toolSlot, 26);
    assert.equal(b.cap, 26);
    b.e._inv = real;
    b._inv = undefined;
    assertClean("after the slots");
});

test("Area and DJ", async () => {
    sim.setBlock(97, 64, 101, "minecraft:chest");
    const b = await fresh();
    let seen = await press(b, "area", ["forget_chest", "plus", "plus", "minus", "forget_chest"]);
    assert.equal(part(seen[0], "plus").text, "no", "no radius without a centre");
    assert.equal(part(seen[1], "chest").text, "§r97 64 101");
    assert.equal(b.d.radius, 9);
    assert.equal(b.chest, null);
    b.setArea([90, 60, 90, 99, 66, 99]);
    seen = await press(b, "area", ["forget_area"]);
    assert.equal(part(seen[0], "plus").text, "no");
    assert.equal(b.markedArea, null);
    put(mine, 11, "minecraft:music_disc_cat");
    put(mine, 13, "minecraft:music_disc_wait");
    seen = await press(b, "dj", ["d0", "vol_up", "stop", "play", "d0", "eject"]);
    assert.equal(part(seen[1], "stop").text, "on", "it plays at once");
    assert.equal(b.d.djVol, 80);
    assert.equal(b.d.disc, "");
    assert.deepEqual([mine.count("minecraft:music_disc_cat"), mine.count("minecraft:music_disc_wait")], [1, 1]);
    assertClean("after area and DJ");
});

test("Edit my Bubie: worn at once, Save keeps, the X brings the old look back", async () => {
    const b = await fresh();
    let seen = await press(b, "status", ["edit", "shell4", "eyes_prev", "mouth_next", "tab_outfits", "outfit3", "hat", "tab_firmware", "fw3", "save"]);
    assert.deepEqual({ ...b.d.look }, { shell: 4, cloth: 0, glow: 0, eyes: 17, mouth: 1, outfit: 3, hideHat: false, hatOver: true });
    assert.equal(b.d.fw, 3);
    assert.equal(part(seen[2], "shell4").text, "on");
    assert.equal(part(seen[2], "shell0").text, "§r");
    assert.equal(screenOf(seen.at(-1)), "status", "back at its menu");
    const kept = JSON.stringify(b.d.look);
    seen = await press(b, "status", ["edit", "random", "default", "cloth7", "tab_firmware", "fw0", "close"]);
    assert.equal(JSON.stringify(b.d.look), kept);
    assert.equal(b.d.fw, 3);
    assert.equal(screenOf(seen.at(-1)), "status");
    // closed by the system (the back gesture of a phone, B on a controller)
    seen = await press(b, "status", ["edit", "glow5"]);
    assert.equal(screenOf(seen.at(-1)), "look");
    assert.equal(JSON.stringify(b.d.look), kept);
    assertClean("after the editor");
});

test("the tap on it opens its menu, sneaking opens the rest, and the game's chest screen never opens", async () => {
    const b = await fresh();
    await sim.run(10);
    const seen = [];
    sim.onForm = (_p, form) => {
        seen.push(form);
        return undefined;
    };
    assert.notEqual(await sim.tapEntity(player, b.e), true);
    await sim.run(10);
    player.isSneaking = true;
    assert.notEqual(await sim.tapEntity(player, b.e), true);
    await sim.run(10);
    player.isSneaking = false;
    sim.onForm = null;
    assert.equal(screenOf(seen[0]), "status");
    assert.equal(screenOf(seen[1]), "list");
    assert.equal(part(seen[1], "t0").text.translate, "bubie.m.l.pet");
    // every line of it
    for (let i = 0; i < names.list.length; i++) {
        if (!names.list[i].match(/^(b\d|back|close)$/) || seen[1].buttons[i].text === "no") continue;
        const c = await fresh();
        let first = true;
        sim.onForm = (_p, form) => {
            if (!first) return undefined;
            first = false;
            return i < form.buttons.length ? { selection: i } : undefined;
        };
        await moreMenu(player, c);
        await sim.run(20);
        player._loc = { x: 96, y: 64, z: 96 };
        await sim.run(20);
    }
    sim.onForm = null;
    cards.setCards(player, true);
    setPlain(player, false); // one of the lines turned the simple menu on
    assertClean("after sneaking");
});

test("every item has a picture", () => {
    const missing = [];
    const vanilla = JSON.parse(readFileSync(new URL("../tools/icon_names.json", import.meta.url), "utf8"));
    for (const name of vanilla) if (iconOf("minecraft:" + name).endsWith("unknown")) missing.push(name);
    assert.ok(vanilla.length > 1500);
    assert.deepEqual(missing.sort(), ["red_shrub", "shelf_mushroom", "sulfur_cube_bucket"]);
    assert.ok(iconOf("other:thing").endsWith("unknown"));
});

test("the cards: who is on them, and every token has a control waiting for it", async () => {
    const b = await fresh();
    cfg.maxPerPlayer = 64;
    const all = [b];
    for (let i = 0; i < 4; i++) {
        player.selectedSlotIndex = 0;
        all.push(await newBubie(player, 104 + 2 * i, 63, 100));
    }
    put(mine, 0, null);
    for (const x of all) x.setMode(K.Mode.STAY);
    await sim.run(20);
    all[4].status = K.Status.NO_TOOL;
    all[4].e.nameTag = "Açaí do Zé com nome comprido";
    const got = cards.pickCards(player, all[3]);
    assert.equal(got.length, 3);
    assert.ok(got.includes(all[4]) && got.includes(all[3]), "the one in trouble and the one looked at come first");
    // everything a title can say is something the pack shows, once
    const ui = readFileSync(new URL("../packs/Bubie_RP/ui/hud_screen.json", import.meta.url), "utf8");
    const waiting = [...ui.matchAll(/ - '(~\d[a-z]+~)'/g)].map((m) => m[1]);
    assert.equal(new Set(waiting).size, waiting.length);
    const said = (x) => cards.cardOf(x, 2).match(/~\d[a-z]+~/g);
    for (let glow = 0; glow < 8; glow++) for (let eyes = 0; eyes < 18; eyes++) {
        b.d.look = { ...b.d.look, glow, eyes, mouth: eyes % 10 };
        b.face = K.Face.IDLE;
        for (const t of said(b)) assert.ok(waiting.includes(t), t);
    }
    for (const face of Object.values(K.Face)) {
        b.face = face;
        for (const t of said(b)) assert.ok(waiting.includes(t), t);
    }
    K.STATUS_KEYS.forEach((key, i) => {
        b.status = i;
        for (const t of said(b)) assert.ok(waiting.includes(t), t);
        const label = JSON.stringify(JSON.parse(ui).bubie_cards.controls.find((c) => c["status0_" + cards.code(i)]));
        assert.equal(label.includes("0.71"), !!K.STATUS_PROBLEM[i], key + " is red only when it is a problem");
    });
    for (let e = 0; e <= 100; e++) {
        b.energy = (cfg.maxEnergy * e) / 100;
        for (const t of said(b)) assert.ok(waiting.includes(t), t);
    }
    cards.clearCards(player);
    cards.updateCards(player, undefined);
    assert.ok(player.title.startsWith(HUD.mark));
    assert.equal(player.title.match(/~\don~/g).length, 3);
    assert.equal(player.subtitle.split("\n").length, 3);
    assert.ok(player.subtitle.startsWith(HUD.names) && player.subtitle.includes("Açaí do Zé"));
    // switched off: gone from the screen, and no title is sent any more
    cards.setCards(player, false);
    assert.equal(cards.updateCards(player, undefined), false);
    assert.equal(player.title, "§r");
    cards.setCards(player, true);
    assertClean("after the cards");
});

test("Adjust in the world: every tap moves the outline, Save keeps, anything else changes nothing", async () => {
    const zone = await import("../packs/Bubie_BP/scripts/zone.js");
    const b = await fresh();
    const views = [[0, [0, 1]], [90, [-1, 0]], [180, [0, -1]], [-90, [1, 0]], [-179, [0, -1]], [359, [0, 1]]];
    for (const [yaw, [x, z]] of views) {
        const f = zone.facing(yaw);
        assert.deepEqual([f.x + 0, f.z + 0], [x, z], `facing ${yaw}`);
        b.setArea([95, 63, 95, 103, 68, 103]);
        player._rot = { x: 0, y: yaw };
        // up on the screen is where the player looks, right is right of it
        await press(b, "area", ["show", "go_up", "go_up", "go_right", "save"]);
        const rx = -z, rz = x;
        assert.deepEqual(b.d.area, [95 + 2 * x + rx, 63, 95 + 2 * z + rz, 103 + 2 * x + rx, 68, 103 + 2 * z + rz], `yaw ${yaw}`);
        // width is across the screen, whichever way that is in the world
        b.setArea([95, 63, 95, 103, 68, 103]);
        await press(b, "area", ["show", "width_plus", "width_plus", "save"]);
        const [x0, , z0, x1, , z1] = b.d.area;
        assert.deepEqual([x1 - x0, z1 - z0], x ? [8, 10] : [10, 8], `width, yaw ${yaw}`);
    }
    player._rot = { x: 0, y: 0 };
    // there and back again
    const start = [95, 63, 95, 103, 68, 103];
    b.setArea(start);
    let seen = await press(b, "area", ["show", "step", "width_plus", "length_plus", "above_plus", "below_plus", "below_minus", "above_minus", "length_minus", "width_minus", "save"]);
    assert.deepEqual(b.d.area, start);
    assert.equal(part(seen[2], "step").text, "x5");
    assert.equal(part(seen[3], "width").text, "§r14");
    assert.ok(seen[3].titleText.endsWith("[width_plus]"), "a controller goes on from the button it pressed");
    assert.equal(screenOf(seen.at(-1)), "area", "back at the tab");
    // the X, and closing with the phone's back gesture
    for (const end of [["close"], []]) {
        await press(b, "area", ["show", "go_left", "above_plus", ...end]);
        assert.deepEqual(b.d.area, start);
        assert.equal(player._camera, null);
        assert.equal(zone.zoneOf(player.id), undefined);
    }
    // no side longer than allowed, none shorter than one block
    seen = await press(b, "area", ["show", "step", ...Array(12).fill("width_plus"), "save"]);
    assert.equal(b.d.area[3] - b.d.area[0] + 1, b.maxAreaSide);
    assert.ok(JSON.stringify(part(seen.at(-2), "note")).includes("bubie.m.z.max"), "it says why it stopped");
    await press(b, "area", ["show", "step", ...Array(12).fill("width_minus"), ...Array(4).fill("above_minus"), "save"]);
    assert.equal(b.d.area[3], b.d.area[0]);
    assert.equal(b.d.area[4], b.d.area[1]);
    // around a chest: looking changes nothing, changing it makes it an area of its own
    sim.setBlock(97, 64, 101, "minecraft:chest");
    b.setArea(null);
    b.setChest([97, 64, 101]);
    await press(b, "area", ["show", "save"]);
    assert.equal(b.d.area, null);
    await press(b, "area", ["show", "go_up", "save"]);
    assert.ok(b.markedArea);
    // far away: no camera into the void, and one tap brings it here
    b.setArea([400, 63, 400, 408, 68, 408]);
    seen = await press(b, "area", ["show", "here", "save"]);
    assert.ok(JSON.stringify(part(seen[1], "note")).includes("bubie.m.z.far"));
    assert.equal(part(seen[2], "note").text, "§r");
    assert.deepEqual([b.d.area[0], b.d.area[2]], [94, 94]);
    assertClean("after adjusting areas");
});

test("Adjust in the world: the whole area is in the picture, left of the buttons, and under a roof the camera stays home", async () => {
    const zone = await import("../packs/Bubie_BP/scripts/zone.js");
    const b = await fresh();
    for (const [w, l, up] of [[1, 1, 1], [9, 9, 6], [32, 32, 5], [32, 4, 3], [4, 32, 3], [16, 16, 28], [64, 64, 10]]) {
        const x = 98 - (w >> 1), z = 98 - (l >> 1);
        zone.startZone(player, b, { min: { x, y: 64, z }, max: { x: x + w - 1, y: 63 + up, z: z + l - 1 } });
        const { location: c, rotation } = player._camera.options;
        const yaw = (rotation.y * Math.PI) / 180, pitch = (rotation.x * Math.PI) / 180;
        const fwd = [-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch)];
        const right = [-Math.cos(yaw), 0, -Math.sin(yaw)];
        const upv = [-Math.sin(yaw) * Math.sin(pitch), Math.cos(pitch), Math.cos(yaw) * Math.sin(pitch)];
        for (const px of [x, x + w]) for (const py of [64, 64 + up]) for (const pz of [z, z + l]) {
            const d = [px - c.x, py - c.y, pz - c.z], dot = (v) => v[0] * d[0] + v[1] * d[1] + v[2] * d[2];
            const deep = dot(fwd);
            // the game's 60 degrees up and down, on a 20:9 phone
            const t = Math.tan(Math.PI / 6), sx = dot(right) / deep / (t * 20 / 9), sy = dot(upv) / deep / t;
            assert.ok(deep > 0 && sx > -1.02 && sx < -0.2 && Math.abs(sy) < 1.02, `${w}x${up}x${l}: corner at ${sx.toFixed(2)}, ${sy.toFixed(2)}`);
        }
        zone.stopZone(player);
    }
    for (let x = 96; x < 101; x++) for (let z = 96; z < 101; z++) sim.setBlock(x, 90, z, "minecraft:stone");
    const z = zone.startZone(player, b, { min: { x: 95, y: 63, z: 95 }, max: { x: 103, y: 68, z: 103 } });
    assert.equal(z.view, "covered");
    assert.equal(player._camera, null);
    zone.stopZone(player);
    for (let x = 96; x < 101; x++) for (let zz = 96; zz < 101; zz++) sim.setBlock(x, 90, zz, "minecraft:air");
    assertClean("after the camera over an area");
});

test("the simple menu does everything the drawn screens do", async () => {
    const { areaMenu, journalMenu } = await import("../packs/Bubie_BP/scripts/ui.js");
    const said = (t) => (typeof t === "string" ? t : t.rawtext ? t.rawtext.map(said).join("") : t.text ?? t.translate);
    /** Presses the buttons whose words match, one after another. */
    const walk = async (open, ...words) => {
        const seen = [], missed = [];
        sim.onForm = (_p, form) => {
            seen.push(form);
            if (form.kind === "modal") return { formValues: form.fields.map((x) => x.defaultValue ?? 0) };
            if (isPlain(player) && screenOf(form)) missed.push("a drawn screen: " + screenOf(form));
            if (!form.buttons.length || !form.buttons.every((b) => said(b.text).trim())) missed.push("a button that says nothing");
            if (!words.length) return undefined;
            const w = words.shift(), i = form.buttons.findIndex((b) => said(b.text).includes(w));
            if (i < 0) missed.push(`${w} is not among ${form.buttons.map((b) => said(b.text))}`);
            return { selection: i };
        };
        await open();
        await sim.run(2);
        sim.onForm = null;
        assert.deepEqual([missed, words], [[], []], "every word found, every step taken");
        return seen;
    };
    const b = await fresh();
    // a drawn screen that the game shows as a list: its last button is the way out
    let first = true;
    sim.onForm = (_p, form) => {
        if (!first) return undefined;
        first = false;
        return { selection: form.buttons.length - 1 };
    };
    await openBubieMenu(player, b, "status");
    sim.onForm = null;
    assert.equal(isPlain(player), true);
    assert.equal(cards.cardsOn(player), false, "no cards either: they need the same drawing");
    const menu = (tab = "status") => () => openBubieMenu(player, b, tab);
    await walk(menu(), "bubie.m.tab.job", "bubie.job.digger", "bubie.filter.dirt", "bubie.mode.stay");
    assert.deepEqual([b.d.job, b.d.filter, b.d.mode], [K.Job.DIGGER, 15 & ~K.DigFilter.DIRT, K.Mode.STAY]);
    // items: from the player to the Bubie, half of it, and a tool into its hand
    put(mine, 5, "minecraft:dirt", 10);
    put(mine, 6, "minecraft:iron_shovel");
    const before = census(b);
    await walk(menu("items"), "item.dirt", "item.dirt", "> bubie.m.storage", "iron_shovel", "> bubie.m.tool");
    assert.equal(b.count("minecraft:dirt"), 5);
    assert.equal(b.tool?.typeId, "minecraft:iron_shovel");
    b.setTool(undefined);
    put(mine, 6, "minecraft:iron_shovel");
    assert.deepEqual(census(b), before, "nothing made or lost");
    sim.setBlock(97, 64, 101, "minecraft:chest");
    await walk(menu("area"), "bubie.m.chest_caps: bubie.m.nearest", "bubie.ui.show", "bubie.m.z.width +", "bubie.m.z.move ↑", "bubie.look.save");
    assert.ok(b.chest && b.markedArea);
    await walk(menu(), "bubie.m.edit", "bubie.look.shell 4", "bubie.m.ed.outfits", "bubie.m.outfit.elf", "bubie.look.save");
    assert.deepEqual([b.d.look.shell, b.d.look.outfit], [3, 2]);
    await walk(() => areaMenu(player, b), "bubie.m.l.forget");
    assert.equal(b.markedArea, null);
    await walk(() => journalMenu(player));
    const burnt = b.d.fuelFromCargo;
    await walk(() => moreMenu(player, b), "bubie.m.l.burn", "bubie.m.l.plain");
    assert.equal(b.d.fuelFromCargo, !burnt);
    assert.equal(isPlain(player), false, "and off again");
    assertClean("after the simple menu");
    setPlain(player, false);
});
