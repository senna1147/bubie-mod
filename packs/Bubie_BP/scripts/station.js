// The Bubie Station (block/StationBlock.java, StationBlockEntity.java): a Bubie's home. It charges the Bubies
// standing next to it from the redstone in its fuel tank and stores what they bring back.
//
// On Bedrock a custom block cannot hold items, so each Station block has a "core": an invisible entity inside the
// block that owns the 27 storage slots (a tap on the Station opens them, hoppers below pull from them) and keeps
// the fuel tank. The core is made when the block is placed and takes itself apart when the block is gone.
import { ItemStack, system } from "@minecraft/server";
import { bubies } from "./bubie.js";
import { cfg } from "./config.js";
import { ENTITY, FUEL_TANK_MAX, ITEM } from "./const.js";
import { blockAt, distSq, now, particle, safe, sound } from "./util.js";

/** Bubie energy given per 10 ticks to each Bubie at home (a full battery in about a minute). */
const CHARGE_PER_CYCLE = 400;
export const AUTO_LINK_RADIUS = 16;
const P_FUEL = "bubie:fuel", P_BUFFER = "bubie:buffer", P_AUTO = "bubie:auto";

/**
 * @typedef {{e: import("@minecraft/server").Entity, pos: import("@minecraft/server").Vector3, phase: number,
 *     fuel: number, buffer: number, auto: boolean, charging: boolean, saved: string}} Station
 */
/** The loaded Stations, by the id of their core. @type {Map<string, Station>} */
export const stations = new Map();
let nextPhase = 0;

/** @param {import("@minecraft/server").Entity} core @returns {Station} */
export function trackCore(core) {
    let s = stations.get(core.id);
    if (s && s.e === core) return s;
    const l = core.location;
    s = {
        e: core, pos: { x: Math.floor(l.x), y: Math.floor(l.y), z: Math.floor(l.z) }, phase: nextPhase++ % 10,
        fuel: Number(core.getDynamicProperty(P_FUEL) ?? 0) || 0, buffer: Number(core.getDynamicProperty(P_BUFFER) ?? 0) || 0,
        auto: core.getDynamicProperty(P_AUTO) === true, charging: false, saved: "",
    };
    s.saved = s.fuel + "," + s.buffer + "," + s.auto;
    stations.set(core.id, s);
    return s;
}

/**
 * The Station at a block, if its core is loaded.
 * @param {import("@minecraft/server").Dimension} dim
 * @param {import("@minecraft/server").Vector3} pos
 */
export function stationAt(dim, pos) {
    for (const s of stations.values()) {
        if (s.pos.x === pos.x && s.pos.y === pos.y && s.pos.z === pos.z && s.e.isValid && s.e.dimension.id === dim.id) return s;
    }
    return undefined;
}

/**
 * The Station at a block, giving the block its core if it has none yet (a Station moved by a piston, say).
 * @param {import("@minecraft/server").Dimension} dim @returns {Station | undefined}
 * @param {import("@minecraft/server").Vector3} pos
 */
export function ensureStation(dim, pos) {
    const block = blockAt(dim, pos);
    if (!block || block.typeId !== ITEM.STATION) return undefined;
    const known = stationAt(dim, pos);
    if (known) return known;
    const at = { x: pos.x + 0.5, y: pos.y, z: pos.z + 0.5 };
    const there = safe(() => dim.getEntities({ type: ENTITY.CORE, location: { x: at.x, y: at.y + 0.5, z: at.z }, maxDistance: 0.9 }), []);
    if (there.length) return trackCore(there[0]);
    const core = safe(() => dim.spawnEntity(ENTITY.CORE, at));
    return core ? trackCore(core) : undefined;
}

/** @param {Station} s */
function save(s) {
    const sig = s.fuel + "," + s.buffer + "," + s.auto;
    if (sig === s.saved || !s.e.isValid) return;
    s.saved = sig;
    s.e.setDynamicProperty(P_FUEL, s.fuel);
    s.e.setDynamicProperty(P_BUFFER, s.buffer);
    s.e.setDynamicProperty(P_AUTO, s.auto);
}

/** Adds redstone (in dust) to the tank; returns how many went in. @param {Station} s @param {number} dust */
export function addFuel(s, dust) {
    const add = Math.max(0, Math.min(dust, FUEL_TANK_MAX - s.fuel));
    s.fuel += add;
    save(s);
    return add;
}

/** @param {Station} s @param {boolean} on */
export function setAuto(s, on) {
    s.auto = !!on;
    save(s);
}

/**
 * One more dust for the buffer: from the tank, or (when allowed) from the redstone in its storage.
 * @param {Station} s
 */
function burn(s) {
    if (s.fuel > 0) {
        s.fuel--;
        s.buffer += cfg.redstoneEnergy;
        return true;
    }
    if (!s.auto) return false;
    const inv = safe(() => s.e.getComponent("minecraft:inventory")?.container);
    if (!inv) return false;
    for (let i = 0; i < inv.size; i++) {
        const it = inv.getItem(i);
        if (!it) continue;
        const dust = it.typeId === "minecraft:redstone" ? 1 : it.typeId === "minecraft:redstone_block" ? 9 : 0;
        if (!dust) continue;
        if (it.amount <= 1) inv.setItem(i, undefined);
        else {
            it.amount -= 1;
            inv.setItem(i, it);
        }
        s.fuel += dust - 1;
        s.buffer += cfg.redstoneEnergy;
        return true;
    }
    return false;
}

/** Pays for Bubie energy: fuel already burnt, then another dust. @param {Station} s @param {number} need */
function supply(s, need) {
    let given = 0;
    for (let guard = 0; guard < 4 && given < need; guard++) {
        if (s.buffer <= 0 && !burn(s)) break;
        const take = Math.min(need - given, s.buffer);
        s.buffer -= take;
        given += take;
    }
    return given;
}

/** Called every tick: each Station works once every 10 ticks, not all on the same one. */
export function tickStations() {
    const t = now();
    for (const [id, s] of stations) {
        if ((t + s.phase) % 10 !== 0) continue;
        if (!s.e.isValid) {
            stations.delete(id);
            continue;
        }
        const dim = s.e.dimension;
        const block = blockAt(dim, s.pos);
        if (!block) continue; // not loaded right now
        if (block.typeId !== ITEM.STATION) {
            dismantle(s, false, false); // the block is gone: the core goes with it and leaves its things behind
            continue;
        }
        s.charging = false;
        if (cfg.requireEnergy) {
            const centre = { x: s.pos.x + 0.5, y: s.pos.y + 0.5, z: s.pos.z + 0.5 };
            for (const b of bubies.values()) {
                if (b.d.off || !b.e.isValid || b.e.dimension.id !== dim.id) continue;
                const l = b.e.location;
                if (Math.abs(l.x - centre.x) > 3.8 || Math.abs(l.z - centre.z) > 3.8 || Math.abs(l.y + 0.45 - centre.y) > 3.95) continue;
                const home = b.home;
                if (home && (home.x !== s.pos.x || home.y !== s.pos.y || home.z !== s.pos.z)) continue;
                const need = Math.min(CHARGE_PER_CYCLE, b.maxEnergy - b.energy);
                if (need <= 0) continue;
                const given = supply(s, need);
                if (given <= 0) continue;
                b.setEnergy(b.energy + given);
                s.charging = true;
                if (b.watched && Math.random() * 3 < 1) {
                    for (let i = 0; i < 3; i++) particle(dim, "minecraft:electric_spark_particle", { x: l.x + (Math.random() - 0.5) * 0.4, y: l.y + 0.3 + Math.random() * 0.5, z: l.z + (Math.random() - 0.5) * 0.4 });
                }
            }
        }
        save(s);
    }
}

/**
 * Takes a Station apart: its storage and the redstone in its tank drop where it stood.
 * @param {Station} s @param {boolean} removeBlock also take the block away
 * @param {boolean} dropBlock and leave it as an item (not for creative players)
 */
export function dismantle(s, removeBlock, dropBlock) {
    stations.delete(s.e.id);
    if (!s.e.isValid) return;
    const dim = s.e.dimension;
    const at = { x: s.pos.x + 0.5, y: s.pos.y + 0.5, z: s.pos.z + 0.5 };
    if (removeBlock) {
        const block = blockAt(dim, s.pos);
        if (block && block.typeId === ITEM.STATION) safe(() => block.setType("minecraft:air"));
        sound(dim, "dig.stone", at, 0.8, 0.9);
        if (dropBlock) safe(() => dim.spawnItem(new ItemStack(ITEM.STATION, 1), at));
    }
    const inv = safe(() => s.e.getComponent("minecraft:inventory")?.container);
    if (inv) {
        for (let i = 0; i < inv.size; i++) {
            const it = inv.getItem(i);
            if (!it) continue;
            inv.setItem(i, undefined);
            safe(() => dim.spawnItem(it, at));
        }
    }
    let dust = s.fuel;
    s.fuel = 0;
    while (dust > 0) {
        const blocks = Math.min(64, Math.floor(dust / 9));
        if (blocks > 0) {
            safe(() => dim.spawnItem(new ItemStack("minecraft:redstone_block", blocks), at));
            dust -= blocks * 9;
        } else {
            safe(() => dim.spawnItem(new ItemStack("minecraft:redstone", dust), at));
            dust = 0;
        }
    }
    const core = s.e;
    system.run(() => safe(() => core.remove()));
}

/**
 * A Station was placed: it gets its core, and the placer's Bubies around that have no home yet move in.
 * @param {import("@minecraft/server").Player} player @param {import("@minecraft/server").Block} block
 */
export function stationPlaced(player, block) {
    const dim = block.dimension;
    const pos = block.location;
    ensureStation(dim, pos);
    const centre = { x: pos.x + 0.5, y: pos.y + 0.5, z: pos.z + 0.5 };
    for (const b of bubies.values()) {
        if (b.d.home || !b.e.isValid || b.e.dimension.id !== dim.id || !b.canCommand(player)) continue;
        if (distSq(b.e.location, centre) > (AUTO_LINK_RADIUS + 0.5) * (AUTO_LINK_RADIUS + 0.5)) continue;
        b.setHome([pos.x, pos.y, pos.z]);
    }
}

/**
 * The nearest Station within 16 blocks of a spot, or null.
 * @param {import("@minecraft/server").Dimension} dim
 * @param {import("@minecraft/server").Vector3} pos
 */
export function nearestStation(dim, pos) {
    /** @type {import("@minecraft/server").Vector3 | null} */
    let best = null;
    let bestD = AUTO_LINK_RADIUS * AUTO_LINK_RADIUS;
    for (const s of stations.values()) {
        if (!s.e.isValid || s.e.dimension.id !== dim.id) continue;
        const d = distSq(s.pos, pos);
        if (d <= bestD) {
            bestD = d;
            best = s.pos;
        }
    }
    return best;
}
