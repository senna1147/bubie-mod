// Everything around the five tabs of a Bubie (menu.js): its extras, the Station, the tracker, a Dummy's log and the
// journal, on screens drawn in the same style. Only what takes sliders or typing is an ordinary form of the game.
import { BlockVolume, ItemStack, system } from "@minecraft/server";
import { FormCancelationReason, ModalFormData } from "@minecraft/server-ui";
import { pet } from "./behavior.js";
import { CONTAINER_TYPES } from "./blocks.js";
import { Bubie, bubies } from "./bubie.js";
import { cardsOn, code, setCards, short } from "./cards.js";
import { cfg, configLimits, saveConfig } from "./config.js";
import { FUEL_TANK_MAX, ITEM, Job, STATUS_KEYS } from "./const.js";
import { formatDamage, streak } from "./damagelog.js";
import { say, showArea, startCam } from "./hud.js";
import { giveTo, heldItem, inventoryOf, isCreative, packUp, setHeldItem } from "./items.js";
import { ADVANCEMENTS, earned, grant } from "./journal.js";
import { draw, editArea, facePictures, openBubieMenu, shortStatus } from "./menu.js";
import { isPlain, setPlain } from "./plain.js";
import { allLivingAt, countOn, report } from "./registry.js";
import { nearest } from "./scan.js";
import { addFuel, dismantle, nearestStation, setAuto, stationAt } from "./station.js";
import { blockOf, distSq, now, safe, text, tr } from "./util.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").RawMessage} RawMessage */
/**
 * A button of a list: `icon` is one of tools/menu_icons.py; `on` makes it a switch, showing whether it is on.
 * @typedef {{text: RawMessage | string, icon?: string, on?: boolean, run?: () => (void | Promise<void>)}} Item
 */

const UI = "textures/bubie/ui2/", ICONS = UI + "icon/";

// ------------------------------------------------------------------------------------------------- form helpers
/**
 * Shows a form, waiting while the player is busy (a chest still closing, the chat open).
 * @template {{canceled: boolean, cancelationReason?: FormCancelationReason}} R
 * @param {Player} player @param {{show: (player: Player) => Promise<R>}} form
 * @returns {Promise<R | undefined>} the answer, or undefined when the player closed it
 */
export async function show(player, form) {
    for (let i = 0; i < 40; i++) {
        /** @type {R} */
        let r;
        try {
            r = await form.show(player);
        } catch {
            return undefined;
        }
        if (!r.canceled) return r;
        if (r.cancelationReason !== FormCancelationReason.UserBusy) return undefined;
        await system.waitTicks(4);
        if (!player.isValid) return undefined;
    }
    return undefined;
}

/**
 * Shows a list of buttons and runs what the player picked. With a Bubie it has its face beside it and room for ten
 * buttons; without, eight lines to read and six buttons. More than that takes turns, with a button to go on.
 * @param {Player} player
 * @param {{title: RawMessage | string, body?: (RawMessage | string)[], items: Item[], bubie?: Bubie, back?: (() => (void | Promise<void>)) | null}} look
 */
async function menu(player, look) {
    const b = look.bubie, body = look.body ?? [], slots = b ? 10 : 6, rows = b ? body.length || 1 : 8;
    const pages = Math.max(1, Math.ceil(body.length / rows), look.items.length > slots ? Math.ceil(look.items.length / (slots - 1)) : 1);
    const each = pages > 1 ? slots - 1 : slots;
    for (let page = 0; ; page = (page + 1) % pages) {
        // when only one of the two goes on, the other stays where it is
        const from = page * each < look.items.length ? page * each : 0, line = page * rows < body.length ? page * rows : 0;
        const items = look.items.slice(from, from + each);
        if (pages > 1) items.push({ text: tr("bubie.m.next"), icon: "next" });
        /** @type {import("./menu.js").Parts} */
        const parts = { title: look.title, body: lines(...body.slice(line, line + rows)) };
        if (look.back) parts.back = "on";
        if (b) {
            Object.assign(parts, facePictures(b), {
                [b.problem || b.d.off ? "st_bad" : "st"]: shortStatus(b),
                batt: { t: Math.round(b.energyFraction * 100) + "%", i: UI + "bar/r" + code(Math.round(b.energyFraction * 66)) },
            });
        }
        items.forEach((it, i) => {
            const icon = it.on === undefined ? it.icon : it.on ? "box_on" : "box_off";
            parts["b" + i] = { t: it.on ? "on" : "off", i: icon ? ICONS + icon + (it.on ? "_dark" : "") : undefined };
            parts[(it.on ? "u" : "t") + i] = it.text;
        });
        const hit = await draw(player, b ? "list" : "page", parts);
        if (!hit || hit === "close") return;
        if (hit === "back") return look.back?.();
        const at = Number(hit.slice(1));
        if (pages > 1 && at === items.length - 1) continue;
        return items[at]?.run?.();
    }
}

/** @param {Bubie} b @param {Player} player */
export function usable(b, player) {
    if (!player.isValid || !b.e.isValid || bubies.get(b.id) !== b) return false;
    if (!b.canCommand(player)) {
        say(player, tr("bubie.message.not_yours"));
        return false;
    }
    if (b.e.dimension.id !== player.dimension.id || distSq(b.e.location, player.location) > 24 * 24) {
        say(player, tr("bubie.be.too_far"));
        return false;
    }
    return true;
}

/** @param {(RawMessage | string)[]} parts */
const lines = (...parts) => text(...parts.flatMap((p, i) => (i ? ["\n", p] : [p])));
/** The name of an item, in the player's language where the game gives one. @param {ItemStack | undefined} stack */
export function itemName(stack) {
    if (!stack) return tr("bubie.ui.none");
    if (stack.nameTag) return { text: stack.nameTag };
    if (stack.typeId.startsWith("bubie:")) return tr(stack.typeId === ITEM.STATION ? "tile.bubie:bubie_station.name" : "item." + stack.typeId);
    const key = safe(() => stack.localizationKey);
    return key ? { translate: key } : { text: stack.typeId.replace(/^minecraft:/, "").replace(/_/g, " ") };
}

/**
 * A Bubie that shut down at 0 health: switch it back on, get at its cargo or pack it up.
 * @param {import("@minecraft/server").Player} player
 * @param {import("./bubie.js").Bubie} b
 */
export async function offMenu(player, b) {
    await menu(player, { title: "§r" + b.name, bubie: b, body: [tr("bubie.m.help.off")], items: [
        { text: tr("bubie.m.l.power"), icon: "power", run: () => {
            if (!usable(b, player) || !b.d.off) return;
            if (!isCreative(player) && countOn(b.owner) >= cfg.maxPerPlayer) return say(player, tr("bubie.message.limit", cfg.maxPerPlayer));
            b.startBoot();
            b.showMood(1, 60);
            report(b);
        } },
        { text: tr("bubie.m.l.cargo"), icon: "chest", run: () => openBubieMenu(player, b, "items") },
        { text: tr("bubie.m.l.pack"), icon: "pack", run: () => {
            if (usable(b, player)) packUp(b, player);
        } },
    ] });
}

/** @param {import("@minecraft/server").Player} player @param {import("./bubie.js").Bubie} b */
export function deliver(player, b) {
    if (!usable(b, player)) return;
    if (!b.hasStoredItems || !b.runner.resolveDeposit()) return say(player, tr("bubie.msg.no_home_or_empty"));
    const target = b.runner.resolveDeposit();
    if (target && distSq(b.e.location, target) > 64 * 64) return say(player, tr("bubie.msg.home_too_far"));
    b.runner.startOneShotDeposit();
    say(player, text(b.name + ": ", tr("bubie.status.depositing")));
}

// ------------------------------------------------------------------------------------------------- area
/**
 * Marking an area without the Clipboard, and using a chest or a Station that is near. Returns whether to go on to the
 * Area tab (false: closed with the X).
 * @param {import("@minecraft/server").Player} player @param {import("./bubie.js").Bubie} b
 */
export async function areaMenu(player, b) {
    if (!usable(b, player)) return false;
    let stay = true;
    /** @type {Item[]} */
    const items = [
        { text: tr("bubie.m.l.new_area"), icon: "area", run: async () => {
            stay = await editArea(player, b, true);
        } },
        { text: tr("bubie.m.l.chest"), icon: "chest", run: () => useNearestChest(player, b) },
        { text: tr("bubie.m.l.station"), icon: "station", run: () => useNearestStation(player, b) },
    ];
    if (b.markedArea) items.push({ text: tr("bubie.m.l.forget"), icon: "clear", run: () => {
        if (usable(b, player)) b.setArea(null);
    } });
    let closed = true;
    for (const it of items) {
        const run = it.run;
        it.run = () => {
            closed = false;
            return run?.();
        };
    }
    await menu(player, { title: tr("bubie.m.area_options"), bubie: b, body: [tr("bubie.m.help.area")], items, back: () => {
        closed = false;
    } });
    return !closed && stay;
}

/** @param {import("@minecraft/server").Player} player @param {import("./bubie.js").Bubie} b */
export function useNearestChest(player, b) {
    if (!usable(b, player)) return;
    const chest = nearestContainer(b);
    if (!chest) return say(player, tr("bubie.be.area.no_chest_near"));
    b.setChest([chest.x, chest.y, chest.z]);
    say(player, tr("bubie.clipboard.chest", chest.x, chest.y, chest.z));
}

/** @param {import("@minecraft/server").Player} player @param {import("./bubie.js").Bubie} b */
export function useNearestStation(player, b) {
    if (!usable(b, player)) return;
    const home = nearestStation(b.e.dimension, blockOf(b.e.location));
    if (!home) return say(player, tr("bubie.be.area.no_station_near"));
    b.setHome([home.x, home.y, home.z]);
    report(b);
    say(player, tr("bubie.clipboard.home", home.x, home.y, home.z));
}

/** The container nearest to a Bubie, within 8 blocks. @param {Bubie} b */
export function nearestContainer(b) {
    const c = blockOf(b.e.location);
    try {
        const found = b.e.dimension.getBlocks(new BlockVolume({ x: c.x - 8, y: c.y - 4, z: c.z - 8 }, { x: c.x + 8, y: c.y + 4, z: c.z + 8 }), { includeTypes: CONTAINER_TYPES }, true);
        const list = [];
        for (const p of found.getBlockLocationIterator()) list.push({ x: p.x, y: p.y, z: p.z });
        return nearest(list, c, 1)[0];
    } catch {
        return undefined;
    }
}

/** @param {import("@minecraft/server").Player} player @param {import("./bubie.js").Bubie} b */
export async function radiusForm(player, b) {
    if (!usable(b, player)) return;
    const max = b.maxWorkRadius;
    const form = new ModalFormData().title(text(b.name + " - ", tr("bubie.ui.tab.area")))
        .slider(tr("bubie.be.area.radius"), 2, max, { defaultValue: Math.min(max, Math.max(2, b.workRadius)), valueStep: 1 })
        .submitButton(tr("bubie.look.save"));
    const r = await show(player, form);
    if (!r || !r.formValues || !usable(b, player)) return;
    b.setWorkRadius(Number(r.formValues[0]));
    showArea(player, b);
}

// ------------------------------------------------------------------------------------------------- equipment
/**
 * Takes redstone out of a player's inventory, dust first, blocks while nine still fit. Returns the dust taken.
 * @param {import("@minecraft/server").Player} player
 * @param {number} want
 */
function takeRedstone(player, want) {
    const inv = inventoryOf(player);
    if (!inv || want <= 0) return 0;
    let got = 0;
    for (const [id, worth] of [["minecraft:redstone", 1], ["minecraft:redstone_block", 9]]) {
        for (let i = 0; i < inv.size && want - got >= Number(worth); i++) {
            const it = inv.getItem(i);
            if (!it || it.typeId !== id) continue;
            const n = Math.min(it.amount, Math.floor((want - got) / Number(worth)));
            if (n <= 0) continue;
            if (n >= it.amount) inv.setItem(i, undefined);
            else {
                it.amount -= n;
                inv.setItem(i, it);
            }
            got += n * Number(worth);
        }
    }
    return got;
}

/** @param {import("@minecraft/server").Player} player */
function redstoneCarried(player) {
    const inv = inventoryOf(player);
    let n = 0;
    if (inv) {
        for (let i = 0; i < inv.size; i++) {
            const it = inv.getItem(i);
            if (it) n += Bubie.fuelDust(it.typeId) * it.amount;
        }
    }
    return n;
}

/**
 * Asks how much redstone to put in a tank and takes it from the player. Returns the dust to add.
 * @param {import("@minecraft/server").Player} player
 * @param {number} room
 */
async function fuelForm(player, room) {
    const have = redstoneCarried(player);
    const most = Math.min(have, room);
    if (have <= 0) {
        say(player, tr("bubie.be.fuel.none"));
        return 0;
    }
    if (most <= 0) {
        say(player, tr("bubie.be.fuel.full"));
        return 0;
    }
    if (most === 1) return takeRedstone(player, 1);
    const form = new ModalFormData().title(tr("bubie.be.fuel.add"))
        .slider(tr("bubie.be.fuel.amount"), 1, most, { defaultValue: Math.min(most, 8), valueStep: 1 })
        .submitButton(tr("bubie.be.fuel.add"));
    const r = await show(player, form);
    if (!r || !r.formValues) return 0;
    return takeRedstone(player, Math.round(Number(r.formValues[0])));
}

// ------------------------------------------------------------------------------------------------- more
/**
 * Everything the drawn screens have no place for. Opened by the Bubie's face on them, or by sneaking and tapping it.
 * @param {import("@minecraft/server").Player} player @param {import("./bubie.js").Bubie} b
 */
export async function moreMenu(player, b) {
    if (!usable(b, player)) return;
    if (b.d.off) return offMenu(player, b);
    const again = () => moreMenu(player, b);
    /** @type {Item[]} */
    const items = [
        { text: tr("bubie.m.l.pet"), icon: "pet", run: () => {
            if (usable(b, player) && pet(b, player)) grant(player, "good_boy");
        } },
        { text: tr("bubie.be.cam"), icon: "cam", run: () => {
            if (usable(b, player)) startCam(player, b);
        } },
        { text: tr("bubie.m.l.name"), icon: "name", run: async () => {
            await renameForm(player, b);
            return again();
        } },
        { text: tr("bubie.m.l.journal"), icon: "journal", run: () => journalMenu(player, again) },
    ];
    if (b.d.job === Job.DUMMY) items.push({ text: tr("bubie.m.l.log"), icon: "log", run: () => dummyMenu(player, b) });
    items.push({ text: tr("bubie.m.l.cards"), on: cardsOn(player), run: () => {
        setCards(player, !cardsOn(player));
        return again();
    } });
    if (cfg.requireEnergy) items.push({ text: tr("bubie.m.l.burn"), on: b.d.fuelFromCargo, run: () => {
        if (!usable(b, player)) return;
        b.d.fuelFromCargo = !b.d.fuelFromCargo;
        b.save();
        return again();
    } });
    items.push({ text: tr("bubie.m.l.plain"), on: isPlain(player), run: () => {
        setPlain(player, !isPlain(player));
        return again();
    } });
    if (isOperator(player)) items.push({ text: tr("bubie.m.l.settings"), icon: "settings", run: () => configForm(player) });
    items.push({ text: tr("bubie.m.l.pack"), icon: "pack", run: () => {
        if (usable(b, player)) packUp(b, player);
    } });
    await menu(player, { title: "§r" + b.name, bubie: b, body: [tr("bubie.m.help.pack")], items, back: () => openBubieMenu(player, b) });
}

/** @param {import("@minecraft/server").Player} player @param {import("./bubie.js").Bubie} b */
export async function renameForm(player, b) {
    if (!usable(b, player)) return;
    const form = new ModalFormData().title(tr("bubie.ui.rename"))
        .textField(tr("bubie.be.rename.label"), "Bubie", { defaultValue: b.e.nameTag ?? "" }).submitButton(tr("bubie.look.save"));
    const r = await show(player, form);
    if (!r || !r.formValues || !usable(b, player)) return;
    b.rename(String(r.formValues[0] ?? ""));
    report(b);
}

/**
 * What a Dummy was hit with: the current streak and the last hits.
 * @param {import("@minecraft/server").Player} player
 * @param {import("./bubie.js").Bubie} b
 */
async function dummyMenu(player, b) {
    if (!usable(b, player)) return;
    const t = now();
    const st = streak(b.hits, t);
    const out = [];
    if (st.hits > 0) {
        out.push(text("§e", tr("bubie.ui.dummy.streak"), "§r: ", tr("bubie.ui.dummy.total", formatDamage(st.total), st.hits), " - ",
            tr("bubie.ui.dummy.dps", formatDamage(st.dps), formatDamage(st.biggest))));
    }
    if (!b.hits.length) out.push(tr("bubie.ui.dummy.empty"));
    for (const hit of b.hits.slice(0, 14)) {
        const who = hit.attacker ? { text: hit.attacker } : tr("bubie.ui.dummy.world");
        out.push(text("§c" + formatDamage(hit.amount) + "§r  ", who, hit.weapon ? " - " + hit.weapon : "", " - " + hit.type + "  §7",
            tr("bubie.ui.dummy.tip.ago", Math.max(0, Math.round((t - hit.time) / 20))), "§r"));
    }
    await menu(player, { title: text(b.name + " - ", tr("bubie.ui.dummy.log")), body: out, back: () => moreMenu(player, b), items: [
        { text: tr("bubie.m.l.clear"), icon: "clear", run: () => {
            if (usable(b, player)) b.hits.length = 0;
            return dummyMenu(player, b);
        } },
    ] });
}

// ------------------------------------------------------------------------------------------------- journal
/** @param {Player} player @param {(() => void | Promise<void>) | null} goBack */
export async function journalMenu(player, goBack = null) {
    const have = earned(player);
    /** @type {import("./menu.js").Parts} */
    const parts = { title: text(tr("bubie.be.journal"), "  " + have.length + "/" + ADVANCEMENTS.length) };
    if (goBack) parts.back = "on";
    ADVANCEMENTS.forEach((id, i) => {
        parts["i" + i] = { i: ICONS + (have.includes(id) ? "done" : "todo_dim") };
        parts["n" + i] = text(have.includes(id) ? "" : "§7", tr("advancements.bubie." + id + ".title"));
        parts["d" + i] = tr("advancements.bubie." + id + ".desc");
    });
    if ((await draw(player, "journal", parts)) === "back") return goBack?.();
}

// ------------------------------------------------------------------------------------------------- Station, tracker
/** @param {Player} player */
export function isOperator(player) {
    return safe(() => player.commandPermissionLevel >= 1, false);
}

/** @param {import("./registry.js").Sighting} s @returns {RawMessage} */
function sightingStatus(s) {
    return tr("bubie.h." + (s.off ? "zz" : code(STATUS_KEYS[s.s] ? s.s : 0)));
}

/**
 * One line per Bubie living at a Station: its name, what it is doing, its battery and how far it is.
 * @param {import("@minecraft/server").Player} player
 * @param {any[]} list
 */
function trackerLines(player, list) {
    if (!list.length) return [tr("bubie.ui.station.none")];
    return list.map(([, s]) => {
        const far = s.dim !== player.dimension.id
            ? tr("bubie.ui.tracker.elsewhere")
            : tr("bubie.ui.tracker.distance", Math.round(Math.sqrt(distSq({ x: s.p[0], y: s.p[1], z: s.p[2] }, player.location))));
        return text("§6" + short(s.n || "Bubie", 14) + "§r  " + s.e + "%  ", far, "  §7" + s.p.join(" ") + "  ", sightingStatus(s), "§r");
    });
}

/**
 * What a Station keeps, as buttons: a script cannot open the game's own chest screen, and on a touch screen a tap on the
 * Station does not reach it either.
 * @param {Player} player @param {import("./station.js").Station} s
 */
async function stationItems(player, s) {
    const near = () => player.isValid && s.e.isValid && s.e.dimension.id === player.dimension.id && distSq(s.pos, player.location) <= 8 * 8;
    const box = safe(() => s.e.getComponent("minecraft:inventory")?.container);
    if (!near() || !box) return;
    const again = () => stationItems(player, s);
    /** Hands over a slot; what does not fit in the player's pockets stays. @param {number} slot @param {string} typeId */
    const take = (slot, typeId) => {
        const it = box.getItem(slot), mine = inventoryOf(player);
        if (!it || it.typeId !== typeId || !mine) return true; // gone meanwhile: a Bubie or a hopper was quicker
        const rest = mine.addItem(it);
        box.setItem(slot, rest);
        return !rest;
    };
    /** @type {{slot: number, it: ItemStack}[]} */
    const full = [];
    for (let slot = 0; slot < box.size; slot++) {
        const it = box.getItem(slot);
        if (it) full.push({ slot, it });
    }
    /** @type {Item[]} */
    const items = [];
    const held = heldItem(player);
    if (held && held.lockMode === "none") items.push({ text: tr("bubie.m.l.store"), icon: "chest", run: () => {
        const now = near() ? heldItem(player) : undefined;
        if (now && now.typeId === held.typeId && now.lockMode === "none") setHeldItem(player, box.addItem(now));
        return again();
    } });
    if (full.length > 1) items.push({ text: tr("bubie.m.l.takeall"), icon: "pack", run: () => {
        if (near()) for (const { slot, it } of full) if (!take(slot, it.typeId)) break;
        return again();
    } });
    for (const { slot, it } of full) items.push({ text: text(itemName(it), " x" + it.amount), run: () => {
        if (near()) take(slot, it.typeId);
        return again();
    } });
    await menu(player, { title: tr("tile.bubie:bubie_station.name"), body: [text("§6" + full.length + "/" + box.size), tr("bubie.m.st.hint")], items,
        back: () => openStationMenu(player, s) });
}

/**
 * The menu of a Station: its fuel, who lives there, and taking it away.
 * @param {Player} player @param {import("./station.js").Station} s
 * @param {boolean} remote opened from a Wireless Station: no picking it up from afar
 */
export async function openStationMenu(player, s, remote = false) {
    if (!player.isValid || !s.e.isValid) return;
    const again = () => openStationMenu(player, s, remote);
    const dimId = s.e.dimension.id;
    const living = allLivingAt(dimId, s.pos);
    const body = [
        text("§7", tr("bubie.ui.tracker.station", s.pos.x, s.pos.y, s.pos.z)),
        text(tr("bubie.be.fuel.tank"), ": §6" + s.fuel + "/" + FUEL_TANK_MAX + "  §a", s.charging ? tr("bubie.ui.charging") : ""),
        text("§7", tr("bubie.ui.station.bubies")),
        ...trackerLines(player, living),
    ];
    /** @type {Item[]} */
    const items = [
        { text: tr("bubie.m.l.fuel"), icon: "fuel", run: async () => {
            const dust = await fuelForm(player, FUEL_TANK_MAX - s.fuel);
            if (dust > 0) {
                if (s.e.isValid) addFuel(s, dust);
                else giveTo(player, new ItemStack("minecraft:redstone", Math.min(64, dust)));
            }
            return again();
        } },
        { text: tr("bubie.m.l.burn"), on: s.auto, run: () => {
            if (s.e.isValid) setAuto(s, !s.auto);
            return again();
        } },
    ];
    for (const [, sight] of living) {
        const b = bubies.get(sight.id);
        if (b && b.e.isValid && b.canCommand(player)) items.push({ text: text(tr("bubie.be.cam"), ": " + short(b.name, 10)), icon: "cam", run: () => {
            startCam(player, b);
        } });
    }
    if (!remote) {
        items.unshift({ text: tr("bubie.m.tab.items"), icon: "chest", run: () => stationItems(player, s) });
        items.push({ text: tr("bubie.m.l.take"), icon: "pack", run: () => {
            if (!s.e.isValid || distSq(s.pos, player.location) > 8 * 8) return;
            dismantle(s, true, !isCreative(player));
        } });
    }
    await menu(player, { title: tr("tile.bubie:bubie_station.name"), body, items });
}

/**
 * The Wireless Station was used: the tracker of the Station it is linked to.
 * @param {import("@minecraft/server").Player} player
 * @param {{dim: string, pos: import("@minecraft/server").Vector3} | null} link
 */
export async function openTracker(player, link) {
    if (!link) return say(player, tr("bubie.wireless.unlinked"));
    const dim = safe(() => player.dimension.id === link.dim ? player.dimension : undefined);
    const station = dim ? stationAt(dim, link.pos) : undefined;
    if (station) return openStationMenu(player, station, true);
    // the Station is not loaded (or is in another dimension): what the registry last heard
    const living = allLivingAt(link.dim, link.pos);
    await menu(player, { title: tr("bubie.ui.tracker"), items: [], body: [
        text("§7", tr("bubie.ui.tracker.station", link.pos.x, link.pos.y, link.pos.z)), text("§7", tr("bubie.be.tracker.far")), ...trackerLines(player, living),
    ] });
}

// ------------------------------------------------------------------------------------------------- world settings
/** The world's settings, for operators (the Java mod's server config). @param {Player} player */
export async function configForm(player) {
    if (!isOperator(player)) return say(player, tr("bubie.be.settings.denied"));
    /** @param {string} k */
    const lim = (k) => configLimits(k) ?? [0, 100];
    const form = new ModalFormData().title(tr("bubie.be.settings"))
        .slider(tr("bubie.be.cfg.maxPerPlayer"), lim("maxPerPlayer")[0], lim("maxPerPlayer")[1], { defaultValue: cfg.maxPerPlayer, valueStep: 1 })
        .toggle(tr("bubie.be.cfg.requireEnergy"), { defaultValue: cfg.requireEnergy })
        .slider(tr("bubie.be.cfg.maxEnergy"), 6, 240, { defaultValue: Math.max(6, Math.min(240, Math.round(cfg.maxEnergy / 1000))), valueStep: 6 })
        .slider(tr("bubie.be.cfg.redstoneEnergy"), 1, 60, { defaultValue: Math.max(1, Math.min(60, Math.round(cfg.redstoneEnergy / 1200))), valueStep: 1 })
        .slider(tr("bubie.be.cfg.breakSpeed"), 5, 300, { defaultValue: Math.max(5, Math.min(300, Math.round(cfg.breakSpeed * 100))), valueStep: 5 })
        .slider(tr("bubie.be.cfg.areaSize"), 8, 128, { defaultValue: Math.max(8, Math.min(128, cfg.areaSize)), valueStep: 8 })
        .slider(tr("bubie.be.cfg.homeRadius"), 2, 32, { defaultValue: Math.max(2, Math.min(32, cfg.homeRadius)), valueStep: 1 })
        .toggle(tr("bubie.be.cfg.teleportWhenStuck"), { defaultValue: cfg.teleportWhenStuck })
        .toggle(tr("bubie.be.cfg.advancedJobsNeedChip"), { defaultValue: cfg.advancedJobsNeedChip })
        .toggle(tr("bubie.be.cfg.balloons"), { defaultValue: cfg.balloons })
        .slider(tr("bubie.be.cfg.tickBudgetMs"), lim("tickBudgetMs")[0], lim("tickBudgetMs")[1], { defaultValue: cfg.tickBudgetMs, valueStep: 1 })
        .toggle(tr("bubie.be.cfg.lookCamera"), { defaultValue: cfg.lookCamera })
        .submitButton(tr("bubie.look.save"));
    const r = await show(player, form);
    if (!r || !r.formValues || !isOperator(player)) return;
    const v = r.formValues;
    cfg.maxPerPlayer = Math.round(Number(v[0]));
    cfg.requireEnergy = v[1] === true;
    cfg.maxEnergy = Math.round(Number(v[2])) * 1000;
    cfg.redstoneEnergy = Math.round(Number(v[3])) * 1200;
    cfg.breakSpeed = Math.round(Number(v[4])) / 100;
    cfg.areaSize = Math.round(Number(v[5]));
    cfg.homeRadius = Math.round(Number(v[6]));
    cfg.teleportWhenStuck = v[7] === true;
    cfg.advancedJobsNeedChip = v[8] === true;
    cfg.balloons = v[9] === true;
    cfg.tickBudgetMs = Math.round(Number(v[10]));
    cfg.lookCamera = v[11] === true;
    saveConfig();
    say(player, tr("bubie.be.settings.saved"));
}
