// The Bubie journal: the Java mod's advancements, kept per player in the world (Bedrock has no advancements for
// add-ons). Each one is granted once, with a line in the chat and a chime.
import { safe, tell } from "./util.js";

/** In the order the journal shows them. "backpack_buddy" (carrying a Bubie on your back) is Java only. */
export const ADVANCEMENTS = ["root", "first_snack", "good_boy", "shift_friends", "party_time", "overclocked"];
const KEY = "bubie:journal";

/** @param {import("@minecraft/server").Player} player @returns {string[]} */
export function earned(player) {
    const raw = safe(() => player.getDynamicProperty(KEY));
    if (typeof raw !== "string") return [];
    try {
        const list = JSON.parse(raw);
        return Array.isArray(list) ? list.filter((x) => typeof x === "string") : [];
    } catch {
        return [];
    }
}

/** @param {import("@minecraft/server").Player} player @param {string} id */
export function grant(player, id) {
    if (!ADVANCEMENTS.includes(id)) return;
    const have = earned(player);
    if (have.includes(id)) return;
    have.push(id);
    if (!safe(() => (player.setDynamicProperty(KEY, JSON.stringify(have)), true), false)) return;
    tell(player, { rawtext: [{ text: "§a★ " }, { translate: "bubie.be.journal.earned" }, { text: " §f" }, { translate: "advancements.bubie." + id + ".title" },
        { text: "\n§7" }, { translate: "advancements.bubie." + id + ".desc" }] });
    safe(() => player.playSound("random.levelup", { volume: 0.5, pitch: 1.3 }));
}
