// What is heard when a Bubie puts things in a container or takes them out. (The lid of a chest does not move: only a
// player can open one, scripts have no way to ask for it.)
import { system } from "@minecraft/server";
import { ITEM } from "./const.js";
import { blockAt, centerOf, key, sound } from "./util.js";

/** The places that are sounding "open" and have not been shut yet. @type {Set<string>} */
const open = new Set();

/** @param {string} type @returns {[string, string] | null} */
function sounds(type) {
    if (type === "minecraft:chest" || type === "minecraft:trapped_chest") return ["random.chestopen", "random.chestclosed"];
    if (type === "minecraft:barrel") return ["block.barrel.open", "block.barrel.close"];
    if (!/copper_chest$/.test(type)) return null;
    const s = "block.copper_chest." + (/weathered/.test(type) ? "weathered." : /oxidized/.test(type) ? "oxidized." : "");
    return [s + "open", s + "closed"];
}

/** @param {import("@minecraft/server").Dimension} dim @param {import("@minecraft/server").Vector3} pos */
export function boxSound(dim, pos) {
    const type = blockAt(dim, pos)?.typeId, at = centerOf(pos), id = dim.id + key(pos);
    if (!type || open.has(id)) return;
    const pair = sounds(type);
    if (!pair) {
        if (type === ITEM.STATION || type === "minecraft:hopper") sound(dim, "random.pop", at, 0.3, 1.2);
        return;
    }
    open.add(id);
    sound(dim, pair[0], at, 0.4, 1.1);
    system.runTimeout(() => {
        open.delete(id);
        sound(dim, pair[1], at, 0.4, 1.1);
    }, 15);
}
