// Plans that need the job classes (and so the simulator): the branch tunnel, the quarry's staircase, areas by numbers.
import assert from "node:assert/strict";
import { test } from "node:test";
import "./helpers.mjs";

const { tunnelPlan, QuarryJob } = await import("../packs/Bubie_BP/scripts/jobs.js");
const { nearest } = await import("../packs/Bubie_BP/scripts/scan.js");
const { areaBox, areaOf } = await import("../packs/Bubie_BP/scripts/area.js");

test("the branch tunnel: a corridor along the long side, branches every 4 blocks, a torch every 8", () => {
    const area = areaOf({ x: 0, y: 10, z: 0 }, { x: 15, y: 11, z: 8 }); // 16 long (x), 9 wide (z)
    const t = tunnelPlan(area, -1);
    assert.deepEqual(t.forward, { x: 1, z: 0 }, "along the long side");
    assert.equal(t.length, 16);
    assert.equal(t.leftLen + t.rightLen + 1, 9, "the branches reach both walls");
    const main = t.floors.filter((f) => f.z === 4);
    assert.equal(main.length, 16);
    assert.ok(t.floors.every((f) => f.y === 10 && f.x >= 0 && f.x <= 15 && f.z >= 0 && f.z <= 8), "all of it inside the area");
    const branchAt = new Set(t.floors.filter((f) => f.z !== 4).map((f) => f.x));
    assert.deepEqual([...branchAt].sort((a, b) => a - b), [4, 8, 12]);
    assert.deepEqual([...t.torches].sort(), ["12,10,4", "4,10,4"]);
    assert.equal(new Set(t.floors.map((f) => `${f.x},${f.z}`)).size, t.floors.length, "no block twice");
    // told to go north in the same area
    const north = tunnelPlan(area, 2);
    assert.deepEqual(north.forward, { x: 0, z: -1 });
    assert.equal(north.length, 9);
    assert.equal(north.floors[0].z, 8, "it starts at the south wall");
});

test("the quarry's staircase: one step a layer, each next to the last, all the way down", () => {
    for (const [w, d, h] of [[3, 3, 12], [5, 4, 9], [12, 12, 30], [16, 3, 7]]) {
        const area = areaOf({ x: 100, y: 0, z: 200 }, { x: 100 + w - 1, y: h - 1, z: 200 + d - 1 });
        const job = new QuarryJob(/** @type {any} */ ({ e: { dimension: {} } }), area);
        let prev = null;
        for (let y = h - 1; y >= 0; y--) {
            const steps = [];
            for (let x = 100; x < 100 + w; x++) for (let z = 200; z < 200 + d; z++) if (job.isProtected({ x, y, z })) steps.push({ x, z });
            assert.equal(steps.length, 1, `one step on layer ${y} of a ${w}x${d} pit`);
            const s = steps[0];
            assert.ok(s.x === 100 || s.x === 100 + w - 1 || s.z === 200 || s.z === 200 + d - 1, "on the wall");
            if (prev) assert.equal(Math.abs(prev.x - s.x) + Math.abs(prev.z - s.z), 1, `layer ${y}: next to the step above`);
            prev = s;
        }
    }
    // too small for stairs: nothing is kept
    const tiny = new QuarryJob(/** @type {any} */ ({ e: { dimension: {} } }), areaOf({ x: 0, y: 0, z: 0 }, { x: 1, y: 5, z: 1 }));
    assert.equal(tiny.isProtected({ x: 0, y: 5, z: 0 }), false);
});

test("an area by numbers, around a block", () => {
    assert.deepEqual(areaBox({ x: 10, y: 64, z: -5 }, 9, 5, 4, 1, 32), [6, 63, -7, 14, 68, -3]);
    assert.deepEqual(areaBox({ x: 0, y: 64, z: 0 }, 1, 1, 0, 0, 32), [0, 64, 0, 0, 64, 0]);
    const big = areaBox({ x: 0, y: 64, z: 0 }, 99, 99, 60, 60, 32);
    assert.deepEqual([big[3] - big[0] + 1, big[4] - big[1] + 1, big[5] - big[2] + 1], [32, 32, 32], "no side longer than allowed");
    assert.ok(big[1] <= 64 && big[4] >= 64, "and the block itself stays inside");
});

test("the nearest few of many", () => {
    const list = [];
    for (let x = 0; x < 40; x++) for (let z = 0; z < 40; z++) list.push({ x, y: 0, z });
    const got = nearest(list, { x: 20.2, y: 0, z: 20.1 }, 5);
    assert.equal(got.length, 5);
    assert.deepEqual(got[0], { x: 20, y: 0, z: 20 });
    assert.deepEqual(got.slice(0, 3), [{ x: 20, y: 0, z: 20 }, { x: 21, y: 0, z: 20 }, { x: 20, y: 0, z: 21 }], "nearest first");
    assert.ok(got.every((p) => Math.hypot(p.x - 20.2, p.z - 20.1) < 1.3));
    assert.deepEqual(nearest([{ x: 3, y: 0, z: 0 }, { x: 1, y: 0, z: 0 }], { x: 0, y: 0, z: 0 }, 5).map((p) => p.x), [1, 3]);
});
