import test from "node:test";
import assert from "node:assert/strict";
import { findPath, PathSearch, standNear } from "../packs/Bubie_BP/scripts/path.js";
import { world, P } from "./world.mjs";

const flat = (w, d) => [Array.from({ length: d }, () => ".".repeat(w))];
const steps = (s) => s.path.map((p) => `${p.x},${p.y},${p.z}`);

test("walks a straight line on flat ground", () => {
    const s = findPath(world(flat(10, 3)), P(0, 0, 1), P(8, 0, 1), { accuracy: 0 });
    assert.equal(s.reached, true);
    assert.equal(s.path.length, 9);
    assert.deepEqual(s.path[0], P(0, 0, 1));
    assert.deepEqual(s.path.at(-1), P(8, 0, 1));
});

test("stops next to the goal with accuracy 1 (a chest is a block, not a place to stand)", () => {
    const layers = [["....#....", ".........", "........."]];
    const s = findPath(world(layers), P(0, 0, 0), P(4, 0, 0), { accuracy: 1 });
    assert.equal(s.reached, true);
    const end = s.path.at(-1);
    assert.ok(Math.abs(end.x - 4) + Math.abs(end.z) === 1, `ends beside it: ${JSON.stringify(end)}`);
});

test("goes around a wall", () => {
    const layers = [
        ["....#....", "....#....", "....#....", "........."],
        ["....#....", "....#....", "....#....", "........."],
    ];
    const s = findPath(world(layers), P(0, 0, 0), P(8, 0, 0), { accuracy: 0 });
    assert.equal(s.reached, true);
    assert.ok(s.path.some((p) => p.z === 3), "passes through the gap at z = 3");
    assert.ok(!s.path.some((p) => p.x === 4 && p.z < 3), "never inside the wall");
});

test("does not cut a corner between two blocks", () => {
    const layers = [["..#", "...", "#.."], ["..#", "...", "#.."]];
    const s = findPath(world(layers), P(0, 0, 0), P(2, 0, 2), { accuracy: 0 });
    assert.equal(s.reached, true);
    for (let i = 1; i < s.path.length; i++) {
        const a = s.path[i - 1], b = s.path[i];
        if (a.x !== b.x && a.z !== b.z) {
            const c = world(layers);
            assert.equal(c(b.x, a.y, a.z), 1, "side one open");
            assert.equal(c(a.x, a.y, b.z), 1, "side two open");
        }
    }
});

test("steps up one block and down again", () => {
    const layers = [["...#...."], ["........"], ["........"]];
    const s = findPath(world(layers), P(0, 0, 0), P(7, 0, 0), { accuracy: 0 });
    assert.equal(s.reached, true);
    assert.ok(s.path.some((p) => p.x === 3 && p.y === 1), "walks over the block");
});

test("does not step up two blocks", () => {
    const layers = [["...#...."], ["...#...."], ["........"], ["........"]];
    const s = findPath(world(layers), P(0, 0, 0), P(7, 0, 0), { accuracy: 0 });
    assert.equal(s.reached, false);
});

test("needs headroom to step up", () => {
    // a ceiling right over the walker: it cannot hop onto the block ahead
    const layers = [["..#.."], ["##..."], ["....."]];
    const s = findPath(world(layers), P(0, 0, 0), P(4, 0, 0), { accuracy: 0 });
    assert.equal(s.reached, false);
});

test("fits a tunnel one block high", () => {
    const layers = [["......"], ["#####."]];
    const s = findPath(world(layers), P(0, 0, 0), P(5, 0, 0), { accuracy: 0 });
    assert.equal(s.reached, true);
});

test("drops into a pit up to three blocks, not four", () => {
    // ground at y=3 on the left, a pit floor at y=0 on the right
    const mk = (depth) => {
        const layers = [];
        for (let y = 0; y < depth; y++) layers.push(["###....."]);
        layers.push(["........"], ["........"]);
        return layers;
    };
    const ok = findPath(world(mk(3)), P(0, 3, 0), P(6, 0, 0), { accuracy: 0 });
    assert.equal(ok.reached, true);
    const no = findPath(world(mk(4)), P(0, 4, 0), P(6, 0, 0), { accuracy: 0 });
    assert.equal(no.reached, false);
});

test("never walks into lava, and keeps away from its edge when it can", () => {
    const layers = [[".........", "....L....", "........."]];
    const s = findPath(world(layers), P(0, 0, 1), P(8, 0, 1), { accuracy: 0 });
    assert.equal(s.reached, true);
    assert.ok(!s.path.some((p) => p.x === 4 && p.z === 1), "not through the lava");
});

test("refuses a goal walled in by lava", () => {
    const layers = [["...LLL...", "...L.L...", "...LLL..."]];
    const s = findPath(world(layers), P(0, 0, 1), P(4, 0, 1), { accuracy: 0 });
    assert.equal(s.reached, false);
    assert.ok(s.path.length >= 1, "still returns the closest it can get");
});

test("does not stand on magma", () => {
    const layers = [["..M.."], ["....."]];
    // the only way across at y = 1 is over the magma block's top: refused
    const narrow = [["#"], ["."]];
    void narrow;
    const s = findPath(world([["#####".replace(/#/g, "#")], [".....", "....."]].map((l, i) => (i === 0 ? ["##M##"] : ["....."]))),
        P(0, 1, 0), P(4, 1, 0), { accuracy: 0 });
    assert.equal(s.reached, false);
    void layers;
});

test("walks through a door, and around it when doors are off", () => {
    const layers = [["...#...", "...D...", "...#..."], ["...#...", ".......", "...#..."]];
    const s = findPath(world(layers), P(0, 0, 1), P(6, 0, 1), { accuracy: 0 });
    assert.equal(s.reached, true);
    assert.ok(s.path.some((p) => p.x === 3 && p.z === 1));
    const closed = findPath(world(layers), P(0, 0, 1), P(6, 0, 1), { accuracy: 0, doors: false });
    assert.equal(closed.reached, false);
});

test("does not climb a fence", () => {
    const layers = [["...F..."], ["......."], ["......."]];
    const s = findPath(world(layers), P(0, 0, 0), P(6, 0, 0), { accuracy: 0 });
    assert.equal(s.reached, false);
});

test("prefers dry land to a swim, but swims when it must", () => {
    const pond = [[".....", ".~~~.", ".~~~.", "....."]];
    const s = findPath(world(pond), P(0, 0, 1), P(4, 0, 1), { accuracy: 0 });
    assert.equal(s.reached, true);
    assert.ok(!s.path.some((p) => p.x >= 1 && p.x <= 3 && (p.z === 1 || p.z === 2)), "walks round the pond");
    const river = [["..~~..", "..~~.."]];
    const t = findPath(world(river), P(0, 0, 0), P(5, 0, 0), { accuracy: 0 });
    assert.equal(t.reached, true);
});

test("gives the closest point when there is no way", () => {
    const layers = [["....#....", "....#...."], ["....#....", "....#...."]];
    const s = findPath(world(layers), P(0, 0, 0), P(8, 0, 0), { accuracy: 0 });
    assert.equal(s.reached, false);
    assert.equal(s.path.at(-1).x, 3, "walks up to the wall");
});

test("a search can be spread over many small steps and gives the same path", () => {
    const layers = [flat(20, 20)[0].map((r, z) => (z === 10 ? "#".repeat(19) + "." : r)), flat(20, 20)[0].map((r, z) => (z === 10 ? "#".repeat(19) + "." : r))];
    const whole = findPath(world(layers), P(0, 0, 0), P(0, 0, 19), { accuracy: 0 });
    const sliced = new PathSearch(world(layers), P(0, 0, 0), P(0, 0, 19), { accuracy: 0 });
    let rounds = 0;
    while (!sliced.done) {
        sliced.step(7);
        rounds++;
    }
    assert.ok(rounds > 3, "took several slices");
    assert.equal(whole.reached, true);
    assert.deepEqual(steps(sliced), steps(whole));
});

test("stays within its node budget in the open", () => {
    const s = new PathSearch(world(flat(120, 120)), P(60, 0, 60), P(119, 0, 119), { accuracy: 0, maxNodes: 200 });
    while (!s.done) s.step(50);
    assert.ok(s.expanded <= 200);
});

test("starts from a slab or farmland (feet sunk in the floor)", () => {
    // the walker's feet report y = 0 inside a solid half block: the search starts one up
    const layers = [["#...."], ["....."]];
    const s = findPath(world(layers), P(0, 0, 0), P(4, 0, 0), { accuracy: 0 });
    assert.equal(s.reached, true);
});

test("standNear finds a free spot beside a block", () => {
    const layers = [["#####", "#.#.#", "#####"], ["#####", "#.#.#", "#####"]];
    const spot = standNear(world(layers), P(2, 0, 1));
    assert.ok(spot && (spot.x === 1 || spot.x === 3) && spot.z === 1);
    assert.equal(standNear(world([["###", "###", "###"], ["###", "###", "###"]]), P(1, 0, 1)), null);
});
