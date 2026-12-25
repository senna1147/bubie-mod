// Shared by the scene tests: loads the real scripts against the simulator and gives the tests a player, a Bubie
// and a way to ask "did anything go wrong?".
import assert from "node:assert/strict";
import { ItemStack, sim } from "./sim/server.mjs";

/** Errors the scripts caught and carried on from: fine for the game's own refusals, never for a slip in the code. */
export const swallowed = [];
globalThis.__bubieTestHook = (err) => {
    if (err instanceof TypeError || err instanceof ReferenceError || err instanceof RangeError || /^sim:/.test(String(err?.message))) {
        swallowed.push(String(err?.stack ?? err));
    }
};

await import("../packs/Bubie_BP/scripts/main.js");
export const { bubies } = await import("../packs/Bubie_BP/scripts/bubie.js");
export const K = await import("../packs/Bubie_BP/scripts/const.js");
export const { cfg } = await import("../packs/Bubie_BP/scripts/config.js");
sim.start();

export { ItemStack, sim };

/** Nothing the game would have complained about, and nothing swallowed. */
export function assertClean(what = "") {
    assert.deepEqual(sim.problems, [], "problems " + what);
    assert.deepEqual(swallowed, [], "swallowed errors " + what);
}

export function newPlayer(name = "Senna", x = 0.5, y = 64, z = 0.5) {
    return sim.addPlayer(name, { x, y, z });
}

/** The player switches a new Bubie on at a block and waits for it to boot. */
export async function newBubie(player, x, y, z) {
    const before = new Set(bubies.keys());
    player.hold(new ItemStack("bubie:bubie", 1));
    await sim.tapBlock(player, x, y, z, "Up");
    await sim.run(1);
    const id = [...bubies.keys()].find((k) => !before.has(k));
    assert.ok(id, "a Bubie was placed");
    const b = bubies.get(id);
    await sim.run(60);
    assert.equal(b.seq, null, "it finished booting");
    return b;
}

/** Gives a Bubie a tool, straight into its tool slot. */
export function giveTool(b, typeId) {
    b.setTool(new ItemStack(typeId, 1));
}

/** Runs until a condition holds; fails after `max` ticks. */
export async function until(cond, max, what) {
    for (let t = 0; t < max; t += 20) {
        if (cond()) return t;
        await sim.run(20);
    }
    assert.ok(cond(), `${what} (after ${max} ticks)`);
    return max;
}

const { SCREENS } = await import("../packs/Bubie_BP/scripts/screens.js");
/** The entry to press for the button of a drawn list that says a text. */
export function buttonOf(form, key) {
    const entries = SCREENS[Object.keys(SCREENS).find((n) => form.titleText.startsWith(SCREENS[n].title))].entries;
    const said = Object.keys(entries).find((n) => /^[tu]\d$/.test(n) && form.buttons[entries[n]].text.translate === key);
    return entries["b" + said[1]];
}
