// The pack of the trailer world: the add-on itself plus the director. On the server (no SPOT) it looks for a good place,
// builds the set and rehearses. On the player's device the place is known: it builds the set once, then films.
import { system, world } from "@minecraft/server";
import "../../packs/Bubie_BP/scripts/main.js";
import { face, ready, use } from "./director.js";
import { make, raise } from "./make.js";
import { at } from "./set.js";

const BUILT = "trailer:built";
let on = false;
world.afterEvents.worldLoad.subscribe(() => {
    if (typeof SPOT === "undefined") make();
    else Object.assign(at, SPOT);
});
world.afterEvents.playerSpawn.subscribe(async ({ player, initialSpawn }) => {
    if (!initialSpawn || on || typeof SPOT === "undefined") return;
    on = true;
    try {
        await system.waitTicks(40);
        use(face(player));
        if (world.getDynamicProperty(BUILT) !== true) {
            player.teleport({ x: at.x, y: at.y + 30, z: at.z });
            player.onScreenDisplay.setTitle("Building the set...", { fadeInDuration: 0, stayDuration: 1200, fadeOutDuration: 10 });
            await raise();
            world.setDynamicProperty(BUILT, true);
            player.onScreenDisplay.setTitle(" ", { fadeInDuration: 0, stayDuration: 1, fadeOutDuration: 0 });
        }
        await ready(player);
    } catch (err) {
        if (player.isValid) player.sendMessage("Trailer: " + err);
    }
    on = false;
});
