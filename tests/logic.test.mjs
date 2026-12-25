// The parts that are plain arithmetic: damage streaks, areas, the tunnel plan, the quarry's staircase, break times.
import assert from "node:assert/strict";
import { test } from "node:test";
import { areaOf, around, contains, largestSide, sizeX, sizeY, sizeZ } from "../packs/Bubie_BP/scripts/area.js";
import { breakProgress, toolScore, weaponDamage } from "../packs/Bubie_BP/scripts/blocks.js";
import { discSound, discTicks, FACE_PARTS, Gesture, JOB_KEYS, JOB_MENU, Status, STATUS_KEYS, STATUS_PROBLEM } from "../packs/Bubie_BP/scripts/const.js";
import { addHit, formatDamage, MAX_HITS, streak } from "../packs/Bubie_BP/scripts/damagelog.js";

test("damage reads the way players read it", () => {
    assert.equal(formatDamage(7), "7");
    assert.equal(formatDamage(7.5), "7.5");
    assert.equal(formatDamage(7.04), "7");
    assert.equal(formatDamage(0.26), "0.3");
});

test("a streak is the hits with no pause of five seconds, and its damage per second", () => {
    const hits = [];
    const hit = (time, amount) => addHit(hits, { time, attacker: "p", weapon: "", type: "entityAttack", amount });
    assert.equal(streak(hits, 0).hits, 0);
    hit(100, 6);
    assert.deepEqual(streak(hits, 100), { hits: 1, total: 6, biggest: 6, dps: 6, seconds: 0 }, "one hit reads as its own damage");
    hit(120, 8);
    hit(160, 4);
    const s = streak(hits, 170);
    assert.equal(s.hits, 3);
    assert.equal(s.total, 18);
    assert.equal(s.biggest, 8);
    assert.equal(s.dps, 6, "18 damage over 3 seconds");
    assert.equal(streak(hits, 261).hits, 0, "over once five seconds have gone by");
    hit(400, 5);
    assert.equal(streak(hits, 400).hits, 1, "a new streak after a long pause");
    for (let i = 0; i < 100; i++) hit(401 + i, 1);
    assert.equal(hits.length, MAX_HITS);
});

test("areas", () => {
    const a = areaOf({ x: 5, y: 70, z: -3 }, { x: 1, y: 64, z: 4 });
    assert.deepEqual(a, { min: { x: 1, y: 64, z: -3 }, max: { x: 5, y: 70, z: 4 } });
    assert.deepEqual([sizeX(a), sizeY(a), sizeZ(a), largestSide(a)], [5, 7, 8, 8]);
    assert.ok(contains(a, { x: 5, y: 70, z: 4 }) && !contains(a, { x: 6, y: 70, z: 4 }));
    assert.deepEqual(around({ x: 0, y: 64, z: 0 }, 8, 3, 5), { min: { x: -8, y: 61, z: -8 }, max: { x: 8, y: 69, z: 8 } });
});

test("break times follow the game: the right tool, its tier, and bare hands", () => {
    const ticks = (block, tool) => Math.ceil(1 / breakProgress(block, tool).perTick);
    assert.equal(ticks("minecraft:stone", "minecraft:iron_pickaxe"), 8, "stone with an iron pickaxe: 0.4 s");
    assert.equal(ticks("minecraft:stone", "minecraft:wooden_pickaxe"), 23);
    assert.equal(ticks("minecraft:stone", undefined), 150, "by hand: 7.5 s, and it drops nothing");
    assert.equal(breakProgress("minecraft:stone", undefined).harvest, false);
    assert.equal(ticks("minecraft:oak_log", "minecraft:iron_axe"), 10);
    assert.equal(ticks("minecraft:oak_log", undefined), 60);
    assert.equal(breakProgress("minecraft:diamond_ore", "minecraft:stone_pickaxe").harvest, false);
    assert.equal(breakProgress("minecraft:diamond_ore", "minecraft:iron_pickaxe").harvest, true);
    assert.equal(breakProgress("minecraft:obsidian", "minecraft:iron_pickaxe").harvest, false);
    assert.equal(breakProgress("minecraft:obsidian", "minecraft:diamond_pickaxe").harvest, true);
    assert.equal(breakProgress("minecraft:bedrock", "minecraft:netherite_pickaxe").perTick, 0);
    assert.ok(toolScore("minecraft:stone", "minecraft:diamond_pickaxe") > toolScore("minecraft:stone", "minecraft:iron_pickaxe"));
    assert.equal(toolScore("minecraft:stone", "minecraft:iron_axe"), -1);
    assert.equal(weaponDamage("minecraft:iron_sword"), 6);
    assert.equal(weaponDamage("minecraft:diamond_axe"), 6);
    assert.equal(weaponDamage(undefined), 0);
});

test("the tables agree with each other", () => {
    assert.equal(STATUS_KEYS.length, STATUS_PROBLEM.length);
    for (const [name, value] of Object.entries(Status)) assert.equal(STATUS_KEYS[value], name.toLowerCase());
    for (const job of JOB_MENU) assert.ok(JOB_KEYS[job]);
    for (const parts of Object.values(FACE_PARTS)) {
        assert.ok(parts[0] >= 0 && parts[0] <= 18, "eyes within the property's range");
        assert.ok(parts[1] >= 0 && parts[1] <= 10, "mouth within the property's range");
    }
    assert.equal(discSound("minecraft:music_disc_pigstep"), "record.pigstep");
    assert.equal(discSound("minecraft:stick"), undefined);
    assert.equal(discTicks("minecraft:music_disc_11"), 71 * 20);
    assert.equal(discTicks("minecraft:music_disc_from_the_future"), 180 * 20);
    assert.ok(Gesture.BOOT.ticks > 20);
});
