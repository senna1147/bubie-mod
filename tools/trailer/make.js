// On the server: finds a good spot, builds the set, rehearses every shot with a stand-in for the player and writes down
// what a camera would see, for preview.py.
import { system, world } from "@minecraft/server";
import { bubies } from "../../packs/Bubie_BP/scripts/bubie.js";
import { camera, film, watch } from "./director.js";
import { at, build, dim, N, p, S, W } from "./set.js";

const log = (s) => console.warn("[TR] " + s);
const cmd = (c) => dim().runCommand(c);

async function loaded(list) {
    for (let i = 0; i < 600; i++) {
        await system.waitTicks(10);
        if (list.every(([x, z]) => { try { return !!dim().getBlock({ x, y: 64, z }); } catch { return false; } })) return true;
    }
    return false;
}

/** The flattest dry grass around spawn, with something to look at behind it (to the north). */
async function scout() {
    const c = world.getDefaultSpawnLocation(), R = 160;
    const areas = [[-1, -1], [0, -1], [-1, 0], [0, 0]];
    areas.forEach(([i, k], n) => cmd(`tickingarea add ${c.x + i * R} 0 ${c.z + k * R} ${c.x + i * R + R - 17} 0 ${c.z + k * R + R - 17} scout${n} true`));
    const pts = [];
    for (let x = -R + 8; x < R - 24; x += 16) for (let z = -R + 8; z < R - 24; z += 16) pts.push([c.x + x, c.z + z]);
    log("ground there: " + (await loaded(pts)));
    const h = new Map();
    for (let x = -R; x < R - 17; x += 4) {
        for (let z = -R; z < R - 17; z += 4) {
            let y = NaN, good = 0;
            try {
                let b = dim().getTopmostBlock({ x: c.x + x, z: c.z + z });
                while (b && /leaves|log|vine|mushroom|snow_layer|short|tall|flower|fern|bush|poppy|dandelion/.test(b.typeId)) b = b.below();
                if (b) y = b.location.y, good = /grass_block|dirt|podzol/.test(b.typeId) ? 1 : 0;
            } catch { /* not there */ }
            h.set(x + "," + z, [y, good]);
        }
        await system.waitTicks(1);
    }
    let best = null;
    for (let x = -R + 48; x < R - 64; x += 4) for (let z = -R + 72; z < R - 60; z += 4) {
        const hs = [];
        let good = 0, n = 0;
        for (let dx = -W; dx <= W; dx += 4) for (let dz = N; dz <= S; dz += 4) {
            const e = h.get(Math.round((x + dx) / 4) * 4 + "," + Math.round((z + dz) / 4) * 4);
            if (!e || Number.isNaN(e[0])) continue;
            hs.push(e[0]), n++, good += e[1];
        }
        if (n < 150) continue;
        hs.sort((a, b) => a - b);
        const mid = hs[n >> 1], rough = hs.reduce((s, v) => s + Math.abs(v - mid), 0) / n;
        let back = 0;
        for (let dx = -40; dx <= 40; dx += 8) for (let dz = -72; dz <= -40; dz += 8) back = Math.max(back, (h.get(Math.round((x + dx) / 4) * 4 + "," + Math.round((z + dz) / 4) * 4)?.[0] ?? 0) - mid);
        const score = (good / n) * 20 - rough * 3 + Math.min(20, back) * 0.35;
        if (!best || score > best.score) best = { score, x: c.x + x, y: mid + 1, z: c.z + z, rough, good: good / n, back };
    }
    areas.forEach((_, n) => cmd(`tickingarea remove scout${n}`));
    log("spot " + JSON.stringify(best));
    return best;
}

async function dump() {
    // the set and what is around it, layer by layer, run-length coded
    const X = 72, Z0 = -72, Z1 = 56, names = new Map(), out = [];
    for (let y = -12; y <= 44; y++) {
        if (y % 2 === 0) await system.waitTicks(1);
        let row = "", last = -1, n = 0;
        for (let z = Z0; z <= Z1; z++) for (let x = -X; x <= X; x++) {
            let id = "air";
            try { id = dim().getBlock(p(x, y, z))?.typeId.replace("minecraft:", "") ?? "air"; } catch { /* outside */ }
            if (!names.has(id)) names.set(id, names.size);
            const k = names.get(id);
            if (k === last) n++;
            else { if (n) row += last + "x" + n + " "; last = k, n = 1; }
        }
        out.push(`B ${y} ${row}${last}x${n}`);
    }
    log("N " + [...names.keys()].join(" "));
    for (const l of out) for (let i = 0; i < l.length; i += 3000) log((i ? "+" : "") + l.slice(i, i + 3000) + (i + 3000 < l.length ? "\\" : ""));
}

function rules() {
    for (const r of ["domobspawning false", "dodaylightcycle false", "doweathercycle false", "sendcommandfeedback false", "commandblockoutput false", "dofiretick false", "mobgriefing false", "showdeathmessages false", "randomtickspeed 0"]) cmd("gamerule " + r);
    cmd("weather clear"), cmd("difficulty normal"), cmd("time set 10500");
}

/** Loads the ground at the set's place and builds it there. */
export async function raise() {
    rules();
    cmd(`tickingarea add ${at.x - 72} 0 ${at.z - 72} ${at.x + 71} 0 ${at.z + 71} film true`);
    await loaded([-70, -35, 0, 35, 70].flatMap((x) => [-70, -35, 0, 35, 70].map((z) => [at.x + x, at.z + z])));
    await system.waitTicks(40);
    await build();
    await system.waitTicks(20);
    for (const e of dim().getEntities({ location: p(0, 0, 0), maxDistance: 90, type: "minecraft:item" })) e.remove();
    world.setDefaultSpawnLocation(p(0, 0, 12));
}

export async function make() {
    try {
        rules();
        const spot = await scout();
        if (!spot) return log("no spot"), log("END");
        Object.assign(at, { x: Math.floor(spot.x), y: spot.y, z: Math.floor(spot.z) });
        await raise();
        log("built");
        await dump();
        const stand = { id: "test", name: "Tester", camera: { setCamera() {}, fade() {} }, teleport() {} };
        watch((shot, t) => {
            if (t % 5) return;
            const c = camera(), list = [...bubies.values()].filter((b) => b.e.isValid);
            const pos = (e) => [e.location.x - at.x, e.location.y - at.y, e.location.z - at.z].map((v) => +v.toFixed(2));
            const f = c.was ? Math.min(1, (system.currentTick - c.t0) / c.ticks) : 1, e = 0.5 - Math.cos(Math.PI * f) / 2, mix = (a, b) => a.map((v, i) => +(v + (b[i] - v) * e).toFixed(2));
            const mobs = dim().getEntities({ location: p(0, 0, 0), maxDistance: 60, type: "minecraft:zombie" }).map(pos);
            log(`F ${shot} ${t} ${JSON.stringify({ c: c.was ? mix(c.was.from, c.from) : c.from, l: c.was ? mix(c.was.to, c.to) : c.to, b: list.map((b) => [...pos(b.e), Math.round(b.e.getRotation().y), b.d.look.shell, b.d.look.outfit, b.status]), z: mobs })}`);
            if (t % 40 === 0 && /tree|farm|mine|quarry|charge/.test(shot)) changes(shot, t);
        });
        await film(stand);
        log("SPOT " + JSON.stringify(at));
    } catch (err) {
        log("BROKE " + err + " " + err?.stack);
    }
    log("END");
}

/** The blocks of the set that are not what they were, for the preview. */
const first = new Map();
function changes(shot, t) {
    const boxes = { tree: [-17, 0, -3, -10, 8, 5], farm: [10, 0, -9, 20, 0, 1], mine: [15, 0, 8, 16, 4, 18], quarry: [-24, -9, 11, -16, 0, 19], charge: [3, 0, -10, 9, 1, -4] };
    const [x0, y0, z0, x1, y1, z1] = boxes[shot], out = [];
    for (let x = x0; x <= x1; x++) for (let y = y0; y <= y1; y++) for (let z = z0; z <= z1; z++) {
        const id = dim().getBlock(p(x, y, z))?.typeId.replace("minecraft:", ""), k = shot + x + "," + y + "," + z;
        if (t === 0 && shot !== "charge") first.set(k, id);
        else if ((first.get(k) ?? "air") !== id) out.push(`${x},${y},${z},${id}`), first.set(k, id);
    }
    if (t || out.length) for (let i = 0; i < out.length || i === 0; i += 60) log(`C ${shot} ${t} ${out.slice(i, i + 60).join(" ")}`);
}
