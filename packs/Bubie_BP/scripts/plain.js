// The simple menu: the same screens as ordinary forms of the game, for when the drawn ones do not work (an update of
// the game, or another pack that changes the menus). It is made from the very parts the drawn screens get, so both do
// the same things. Turned on by a button that only a broken screen shows, by /bubie:menu, or in More.
import { ActionFormData } from "@minecraft/server-ui";
import { JOB_ICONS, JOB_KEYS, PERSONALITIES } from "./const.js";
import { SCREENS } from "./screens.js";
import { safe, text, tr } from "./util.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").RawMessage} RawMessage */
/** @typedef {import("./menu.js").Part} Part */
/** @typedef {{hit: string, label: RawMessage | string, icon?: string}} Button */

const P_PLAIN = "bubie:plain";

/** @param {Player} player */
export const isPlain = (player) => safe(() => player.getDynamicProperty(P_PLAIN), undefined) === true;

/** @param {Player} player @param {boolean} on */
export function setPlain(player, on) {
    safe(() => player.setDynamicProperty(P_PLAIN, on ? true : undefined));
}

/** The words of a part that only says something. @type {Record<string, string[]>} */
const SAYS = {
    status: ["job_name", "job_help", "job_l2", "job_l3", "energy"], job: ["desc"], items: ["count"], area: ["area", "radius", "chest", "home"],
    dj: ["disc_name", "disc_l2", "disc_help", "vol"], look: ["eyes", "mouth"], outfits: [], firmware: [], zone: ["size", "note"],
    list: ["body"], page: ["body"], journal: ["n0", "d0", "n1", "d1", "n2", "d2", "n3", "d3", "n4", "d4", "n5", "d5"],
};
/** What stands before some of them. @type {Record<string, string>} */
const BEFORE = { chest: "bubie.m.chest_caps", home: "bubie.m.home_caps", area: "bubie.m.area_caps", eyes: "bubie.look.eyes", mouth: "bubie.look.mouth",
    vol: "bubie.be.dj.volume", energy: "bubie.m.energy" };
/** Buttons whose text never changes. @type {Record<string, string>} */
const WORDS = {
    edit: "bubie.m.edit", deliver: "bubie.m.deliver", more_area: "bubie.m.area_options", set_radius: "bubie.be.area.radius", forget_area: "bubie.m.l.forget",
    show: "bubie.ui.show", play: "bubie.be.dj.play", stop: "bubie.m.stop", eject: "bubie.m.eject", random: "bubie.m.random", default: "bubie.m.default",
    save: "bubie.look.save", hat: "bubie.m.hat", here: "bubie.m.z.here", tool: "bubie.m.tool", fuel: "bubie.m.fuel", drive: "bubie.m.drive",
    tab_status: "bubie.m.tab.status", tab_job: "bubie.m.tab.job", tab_items: "bubie.m.tab.items", tab_area: "bubie.m.tab.area", tab_dj: "bubie.m.tab.dj",
    tab_look: "bubie.m.ed.look", tab_outfits: "bubie.m.ed.outfits", tab_firmware: "bubie.m.ed.firmware",
    opt_vein: "bubie.m.vein", opt_tunnel: "bubie.m.tunnel", opt_gather: "bubie.courier.gather", opt_sort: "bubie.courier.sort",
    vol_down: "bubie.be.dj.volume", vol_up: "bubie.be.dj.volume", go_up: "bubie.m.z.move", go_down: "bubie.m.z.move", go_left: "bubie.m.z.move", go_right: "bubie.m.z.move",
};
/** @type {Record<string, string>} */
const AFTER = { vol_down: " -", vol_up: " +", go_up: " ↑", go_down: " ↓", go_left: " ←", go_right: " →" };

/** What a pressable part says on its button, or null for one the simple menu leaves out. @param {string} hit @param {(name: string) => Part} get @returns {RawMessage | string | null} */
function labelOf(hit, get) {
    if (hit in WORDS) return AFTER[hit] ? text(tr(WORDS[hit]), AFTER[hit]) : tr(WORDS[hit]);
    let m;
    if ((m = /^mode_(\w+)$/.exec(hit))) return tr("bubie.mode." + m[1]);
    if ((m = /^job_(\w+)$/.exec(hit)) && JOB_KEYS.includes(m[1])) return tr("bubie.job." + m[1]);
    if ((m = /^opt_(sand|gravel|dirt|clay)$/.exec(hit))) return tr("bubie.filter." + m[1]);
    if (hit === "opt_dir") return get("opt_dir_text").t ?? null;
    if ((m = /^(shell|cloth|glow)(\d+)$/.exec(hit))) return text(tr("bubie.look." + m[1]), " " + (Number(m[2]) + 1));
    if ((m = /^(eyes|mouth)_(prev|next)$/.exec(hit))) return text(tr("bubie.look." + m[1]), m[2] === "prev" ? " <" : " >");
    if ((m = /^outfit(\d)$/.exec(hit))) return tr("bubie.m.outfit." + ["none", "santa", "elf", "maid", "wizard", "astro", "cat"][Number(m[1])]);
    if ((m = /^fw(\d)$/.exec(hit))) return tr("bubie.firmware." + PERSONALITIES[Number(m[1])].id);
    if ((m = /^(width|length|above|below)_(minus|plus)$/.exec(hit))) return text(tr("bubie.m.z." + m[1]), m[2] === "plus" ? " +" : " -", "  (", get(m[1]).t ?? "", ")");
    if ((m = /^forget_(chest|home)$/.exec(hit))) return text(tr(`bubie.m.${m[1]}_caps`), ": ", tr(get(hit).t === "forget" ? "bubie.m.forget" : "bubie.m.nearest"));
    if (hit === "step") return text(get("step").t ?? "");
    if ((m = /^b(\d)$/.exec(hit))) return get("t" + m[1]).t ?? get("u" + m[1]).t ?? null;
    return null;
}

const SLOT = /^[sp]\d+$|^c\d$|^d\d$|^(tool|fuel|drive)$/;

/**
 * The slots as a list: what there is to take, or, with something picked, where it can go.
 * @param {string} name @param {(name: string) => Part} get @param {string | undefined} mark the slot that is picked @returns {Button[]}
 */
function slotButtons(name, get, mark) {
    /** @type {Button[]} */
    const out = [];
    const refs = Object.keys(SCREENS[name].entries).filter((r) => SLOT.test(r));
    const full = (/** @type {string} */ r) => !!get(r).i;
    /** @param {string} r @returns {RawMessage | string} */
    const place = (r) => (r[0] === "s" ? tr("bubie.m.storage") : r[0] === "p" ? tr("bubie.m.inventory") : r[0] === "c" ? tr("bubie.ui.chips") : tr(WORDS[r]));
    /** @param {string} r @returns {RawMessage | string} */
    const what = (r) => text(get(r).n ?? "", " ", get(r).t ?? "");
    if (!mark || name !== "items") {
        for (const r of refs) if (full(r)) out.push({ hit: r, label: name === "dj" ? get(r).n ?? "" : text(what(r), "§r\n§8", place(r)), icon: get(r).i });
        return out;
    }
    out.push({ hit: mark, label: what(mark), icon: get(mark).i }); // again: half of it, then one
    const cap = parseInt(String(get("count").t ?? "0"), 10);
    for (const kind of [/^s\d+$/, /^p\d+$/, /^c\d$/]) {
        const free = refs.find((r) => kind.test(r) && r !== mark && !full(r) && !(r[0] === "s" && Number(r.slice(1)) >= cap));
        if (free) out.push({ hit: free, label: text("> ", place(free)) });
    }
    for (const r of ["tool", "fuel", "drive"]) if (r !== mark) out.push({ hit: r, label: text("> ", place(r)) });
    return out;
}

/**
 * One screen as an ordinary form: what to show, and the part behind each button.
 * @param {string} name @param {Record<string, Part>} parts @param {string} [mark]
 */
export function plainForm(name, parts, mark) {
    const screen = SCREENS[name];
    /** @param {string} n @returns {Part} */
    const get = (n) => parts[n] ?? {};
    /** @param {string} n */
    const shown = (n) => get(n).t !== "no" && !(screen.gated.includes(n) && !parts[n]);
    const form = new ActionFormData().title(get("title").t ?? get("name").t ?? tr(name === "zone" ? "bubie.ui.show" : "bubie.m.edit"));
    /** @type {(RawMessage | string)[]} */
    const lines = [];
    for (const n of ["st", "st_bad", "batt"]) if (get(n).t && get(n).t !== "§r") lines.push(n === "batt" ? text(tr("bubie.m.energy"), ": ", get(n).t ?? "") : get(n).t ?? "");
    for (const n of SAYS[name]) {
        const t = get(n).t;
        if (!t || t === "§r" || (n === "energy" && name === "status")) continue;
        lines.push(BEFORE[n] ? text(tr(BEFORE[n]), ": ", t) : t);
    }
    form.body(text(...lines.flatMap((l, i) => (i ? ["\n", l] : [l]))));
    /** @type {Button[]} */
    const own = [];
    /** @type {Button[]} */
    const after = [];
    for (const n of Object.keys(screen.entries)) {
        if (SLOT.test(n) || !shown(n)) continue;
        const label = labelOf(n, get);
        if (label === null) continue;
        const icon = /^b\d$/.test(n) ? get(n).i : n.startsWith("job_") ? JOB_ICONS[JOB_KEYS.indexOf(n.slice(4))] : undefined;
        (/^(tab|mode)_/.test(n) ? after : own).push({ hit: n, label: get(n).t === "on" && !(n in AFTER) && !(n in WORDS && !n.startsWith("opt_") && n !== "hat") && !/^b\d$/.test(n) ? text("§l> ", label) : label, icon });
    }
    // a switch of a list says so in words: there is no box to tick here
    for (const b of own) if (/^b\d$/.test(b.hit) && /box_o(n|ff)/.test(b.icon ?? "")) b.label = text(get(b.hit).t === "on" ? "[x] " : "[  ] ", b.label);
    if (name === "items" || name === "dj") own.push(...slotButtons(name, get, mark));
    if (get("name").t) after.push({ hit: "name", label: tr("bubie.m.l.name") }, { hit: "eyes", label: tr("bubie.m.next") });
    if (get("back").t) after.push({ hit: "back", label: "<" });
    const all = [...own, ...after];
    if (!all.length) all.push({ hit: "close", label: "OK" });
    for (const b of all) form.button(b.label, b.icon);
    return { form, hits: all.map((b) => b.hit) };
}
