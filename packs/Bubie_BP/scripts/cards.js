// The "My Bubies" cards in the corner of the screen. A script cannot draw on the HUD, so the values travel in a title
// that the resource pack hides and reads (ui/hud_screen.json, made by tools/build_screens.py): a marker, then a token
// for each thing to show, such as ~0sab~ (card 0, status ab). The names go in the subtitle, one on each line.
import { bubies } from "./bubie.js";
import { InputMode } from "@minecraft/server";
import { FACE_PARTS } from "./const.js";
import { isPlain } from "./plain.js";
import { HUD } from "./screens.js";
import { distSq, now, safe } from "./util.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("./bubie.js").Bubie} Bubie */

const P_OFF = "bubie:cards_off", RANGE = 64, STAY = 60, RESEND = 30;
/** What each player's screen shows, and when it was sent. @type {Map<string, {text: string, at: number}>} */
const shown = new Map();

/** Whether a player wants the cards. With the simple menu there are none: they need the same drawing. @param {Player} player */
export function cardsOn(player) {
    return !isPlain(player) && safe(() => player.getDynamicProperty(P_OFF), undefined) !== true;
}

/** @param {Player} player @param {boolean} on */
export function setCards(player, on) {
    safe(() => player.setDynamicProperty(P_OFF, on ? undefined : true));
}

/** A number as two letters: the pack's pictures and texts are named with them. @param {number} k */
export function code(k) {
    return String.fromCharCode(97 + Math.floor(k / 26), 97 + (k % 26));
}

/** A name that fits a narrow place: at most `n` letters. @param {string} name @param {number} n */
export function short(name, n) {
    const all = [...name.replace(/[\n\r]/g, " ")];
    return all.length > n ? all.slice(0, n - 1).join("").trimEnd() + ".." : all.join("");
}

/** What the title says about one card. @param {Bubie} b @param {number} i which card */
export function cardOf(b, i) {
    const look = b.d.look, parts = b.d.off ? undefined : FACE_PARTS[b.face];
    const [eyes, mouth] = parts ?? [look.eyes, look.mouth];
    return ["on", "g" + code(look.glow), "e" + code(eyes), "m" + code(mouth), "b" + code(Math.round(b.energyFraction * HUD.bar)),
        "s" + (b.d.off ? "zz" : code(b.status))].map((t) => "~" + i + t + "~").join("");
}

/** On a touch screen the third card would lie under the thumb that walks. @param {Player} player */
function room(player) {
    return safe(() => player.inputInfo.lastInputModeUsed) === InputMode.Touch ? 2 : HUD.cards;
}

/**
 * Which Bubies get a card: the one being looked at, then the ones with a problem, then the nearest.
 * @param {Player} player @param {Bubie | undefined} looked
 */
export function pickCards(player, looked) {
    const at = player.location, dim = player.dimension.id;
    /** @type {{b: Bubie, rank: number}[]} */
    const list = [];
    for (const b of bubies.values()) {
        if (b.owner !== player.id || !b.e.isValid || b.seq || b.e.dimension.id !== dim) continue;
        const d = distSq(b.e.location, at);
        if (d > RANGE * RANGE) continue;
        list.push({ b, rank: b === looked ? -1 : (b.problem || b.d.off ? 0 : RANGE * RANGE) + d });
    }
    // they keep their order on the screen: only who is shown depends on the rank
    return list.sort((x, y) => x.rank - y.rank).slice(0, room(player)).map((x) => x.b).sort((x, y) => (x.uid < y.uid ? -1 : 1));
}

/**
 * Brings a player's cards up to date (twice a second). Returns whether any are up.
 * @param {Player} player @param {Bubie | undefined} looked
 */
export function updateCards(player, looked) {
    const list = cardsOn(player) ? pickCards(player, looked) : [];
    const was = shown.get(player.id);
    if (!list.length) {
        if (was) clearCards(player);
        return false;
    }
    const title = HUD.mark + list.map(cardOf).join(""), subtitle = HUD.names + list.map((b) => short(b.name, 14)).join("\n");
    const t = now(), all = title + subtitle;
    if (was && was.text === all && t - was.at < RESEND) return true;
    shown.set(player.id, { text: all, at: t });
    safe(() => player.onScreenDisplay.setTitle(title, { subtitle, fadeInDuration: 0, stayDuration: STAY, fadeOutDuration: 0 }));
    return true;
}

/** Takes the cards off a player's screen. @param {Player} player */
export function clearCards(player) {
    if (!shown.delete(player.id)) return;
    safe(() => player.onScreenDisplay.setTitle("§r", { subtitle: "§r", fadeInDuration: 0, stayDuration: 1, fadeOutDuration: 0 }));
}

/** @param {string} playerId */
export function forgetCards(playerId) {
    shown.delete(playerId);
}
