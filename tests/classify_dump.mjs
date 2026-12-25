// Prints how every vanilla block is classified, to eyeball the tables in blocks.js.
import { readFileSync } from "node:fs";
import * as B from "../packs/Bubie_BP/scripts/blocks.js";
const src = readFileSync("node_modules/@minecraft/vanilla-data/lib/mojang-block.d.ts", "utf8");
const ids = [...new Set([...src.matchAll(/= "(minecraft:[a-z0-9_]+)"/g)].map((m) => m[1]))];
const names = Object.fromEntries(Object.entries(B.C).map(([k, v]) => [v, k]));
const groups = {};
for (const i of ids) (groups[names[B.classOfType(i)]] ??= []).push(i.slice(10));
const which = process.argv[2];
for (const [g, list] of Object.entries(groups)) {
    console.log(`\n== ${g} (${list.length})`);
    if (g !== "SOLID" || which === "all") console.log(list.join(" "));
}
console.log("\nlogs:", ids.filter(B.isLog).length, " ores:", ids.filter(B.isOre).map((i) => i.slice(10)).join(" "));
console.log("\nsolid, small or odd (check):", groups.SOLID.filter((n) => /slab|stairs|trapdoor|pane|bars|chain|lantern|pot|head|skull|cake|candle|egg|coral|pickle|amethyst_bud|cluster|dripleaf|azalea|lily|anvil|bell|grindstone|bed$|chorus|cocoa|conduit|rod|hanging|plant|flower|fan|sprout|vine|roots|bush|grass|moss|petal|carpet|layer|plate|button|lever|door|gate/.test(n)).join(" "));
