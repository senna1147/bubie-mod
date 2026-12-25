// One shared budget per tick for the expensive things many Bubies want at once: path searches and area scans.
// A Bubie asks and gets its answer a few ticks later; twenty of them asking together never stall a tick.
import { cfg } from "./config.js";
import { classOf } from "./blocks.js";
import { PathSearch } from "./path.js";
import { blockAt } from "./util.js";

/**
 * @typedef {{search: PathSearch, cb: (s: PathSearch) => void, cancelled: boolean}} PathJob
 */
/** @type {PathJob[]} */
const pathJobs = [];
let scanTokens = 0;

/**
 * A walking-class reader for a dimension (what path searches and spot checks look at).
 * @param {import("@minecraft/server").Dimension} dim
 */
export function classReader(dim) {
    const p = { x: 0, y: 0, z: 0 };
    /** @param {number} x @param {number} y @param {number} z */
    return (x, y, z) => {
        p.x = x;
        p.y = y;
        p.z = z;
        return classOf(blockAt(dim, p));
    };
}

/**
 * Plans a walk in the background. The callback gets the finished search (reached or not, with the closest path).
 * @param {import("@minecraft/server").Dimension} dim
 * @param {import("./path.js").Pos} start @param {import("./path.js").Pos} goal
 * @param {import("./path.js").PathOptions} opts
 * @param {(s: PathSearch) => void} cb
 * @returns {{cancel: () => void}}
 */
export function requestPath(dim, start, goal, opts, cb) {
    /** @type {PathJob} */
    const job = { search: new PathSearch(classReader(dim), start, goal, opts), cb, cancelled: false };
    pathJobs.push(job);
    return {
        cancel() {
            job.cancelled = true;
        },
    };
}

/** Whether an area scan may run now (a few per tick, first come first served). */
export function takeScanToken() {
    if (scanTokens <= 0) return false;
    scanTokens--;
    return true;
}

/** Called once per tick, after the Bubies have had their turn. */
export function runScheduler() {
    scanTokens = 3;
    if (pathJobs.length === 0) return;
    const deadline = Date.now() + cfg.tickBudgetMs;
    // round robin in small slices, so one long search does not starve the short ones
    let guard = pathJobs.length * 40 + 8;
    while (pathJobs.length > 0 && guard-- > 0) {
        const job = /** @type {PathJob} */ (pathJobs.shift());
        if (job.cancelled) continue;
        let failed = false;
        try {
            job.search.step(48);
        } catch {
            failed = true;
        }
        if (failed || job.search.done) {
            if (failed) job.search.finish(-1);
            try {
                job.cb(job.search);
            } catch {
                // the Bubie that asked is gone
            }
        } else {
            pathJobs.push(job);
        }
        if (Date.now() >= deadline) break;
    }
}
