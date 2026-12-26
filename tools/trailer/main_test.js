// The trailer world with a simulated player in place of a person: try_world.sh bundles this instead of main.js.
import { GameMode, system, world } from "@minecraft/server";
import { spawnSimulatedPlayer } from "@minecraft/server-gametest";
import "../../packs/Bubie_BP/scripts/main.js";
import { take, use, face } from "./director.js";
import { raise } from "./make.js";
import { at, dim, p } from "./set.js";

world.afterEvents.worldLoad.subscribe(async () => {
    const log = (s) => console.warn("[TR] " + s);
    try {
        Object.assign(at, SPOT);
        const t0 = system.currentTick;
        await raise();
        log(`built in ${system.currentTick - t0} ticks; ground ${dim().getBlock(p(20, -1, 22))?.typeId}, far ${dim().getTopmostBlock({ x: at.x + 60, z: at.z - 60 })?.typeId}`);
        const player = spawnSimulatedPlayer({ dimension: dim(), ...p(0, 1, 12) }, "Actor", GameMode.Creative);
        await system.waitTicks(20);
        log("hill behind: y " + dim().getTopmostBlock({ x: at.x, z: at.z - 62 })?.location.y);
        log("player " + player.name + " " + JSON.stringify(player.location));
        use(face(player));
        const t1 = system.currentTick;
        await take(player);
        log(`filmed in ${system.currentTick - t1} ticks`);
    } catch (err) {
        log("BROKE " + err + " " + err?.stack);
    }
    log("END");
});
