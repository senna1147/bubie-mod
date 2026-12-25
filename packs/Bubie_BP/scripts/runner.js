// The work loop of one Bubie (job/JobRunner.java): SEEK a target, MOVE next to it, WORK on it (breaking takes as
// long as it would take a player with the same tool), back to SEEK; DEPOSIT at the chest or Station whenever the
// cargo fills up; IDLE when there is nothing left. It runs once every few ticks, with `dt` the ticks since last time.
import { sameArea } from "./area.js";
import { breakProgress, isFiller, isLiquidType, soundGroup, toolFor, toolScore, weaponDamage } from "./blocks.js";
import { claim, release, takenByOther } from "./claims.js";
import { cfg } from "./config.js";
import { Face, Job, JOB_SWING, Status, enumOf } from "./const.js";
import { boxSound } from "./boxsound.js";
import { containerAt, depositInto, efficiencyOf, enchantLevel, isUsableTool, isWorn, wearTool } from "./inv.js";
import { GuardJob, LumberJob, MinerJob, NOTHING, makeJob } from "./jobs.js";
import { Move } from "./mover.js";
import { blockAt, blockOf, centerOf, distSq, key, now, safe, sound, DIRS6 } from "./util.js";

const S = enumOf({ SEEK: 0, MOVE: 1, WORK: 2, DEPOSIT: 3, FETCH_TOOL: 4, RETURN: 5, IDLE: 6 });
const ITEM_RETRY = 600;
/** How far its little arms reach for a drop it walked to. */
const GRAB_REACH = 1.6;

export class Runner {
    /** @param {import("./bubie.js").Bubie} b */
    constructor(b) {
        this.b = b;
        this.state = S.SEEK;
        /** @type {import("./jobs.js").JobBase | null} */ this.job = null;
        /** @type {import("./area.js").Area | null} */ this.jobArea = null;
        this.jobSig = "";
        /** @type {import("@minecraft/server").Vector3 | null} */ this.target = null;
        /** @type {import("@minecraft/server").Entity | null} */ this.itemTarget = null;
        /** @type {import("@minecraft/server").Entity | null} */ this.enemy = null;
        this.attackCooldown = 0;
        this.progress = 0;
        this.effort = 1;
        this.stateTicks = 0;
        this.idleUntil = 0;
        this.fluidsChecked = false;
        this.finishedAnnounced = false;
        this.returned = false;
        this.delivering = false;
        /** @type {Map<string, number>} */ this.blacklist = new Map();
        /** @type {Map<string, number>} */ this.skippedItems = new Map();
        /** @type {import("@minecraft/server").Vector3 | null} */ this.depositPos = null;
        this.lastToolFetch = -100000;
        this.toolWanted = "";
        this.toolWhy = Status.NO_TOOL;
        /** The block it gave up on for want of a tool, and until when that is its trouble. */
        /** @type {import("@minecraft/server").Vector3 | null} */ this.toolTarget = null;
        this.toolProblemUntil = 0;
        this.toolFor = "";
        this.toolVersion = -1;
        this.moveFails = 0;
        this.wayFails = 0;
        this.swingAt = 0;
        this.lookedAt = 0;
    }

    // --------------------------------------------------------------------------------------------- lifecycle
    reset() {
        this.enemy = null;
        this.unclaim();
        this.job = null;
        this.jobArea = null;
        this.jobSig = "";
        this.state = S.SEEK;
        this.target = null;
        this.itemTarget = null;
        this.blacklist.clear();
        this.skippedItems.clear();
        this.finishedAnnounced = false;
        this.returned = false;
        this.idleUntil = 0;
        this.toolWanted = "";
        this.toolTarget = null;
        this.toolProblemUntil = 0;
        this.toolFor = "";
        this.toolVersion = -1;
        this.moveFails = 0;
        this.wayFails = 0;
        this.progress = 0;
        this.b.working = false;
    }

    /** Another thing (fleeing, charging) took over: drop the current step but remember the job. */
    pause() {
        this.progress = 0;
        if (this.state === S.WORK || this.state === S.MOVE) {
            this.state = S.SEEK;
            this.target = null;
            this.itemTarget = null;
        }
        this.b.working = false;
        this.b.mover.stop();
    }

    unclaim() {
        safe(() => release(this.b.e.dimension.id, this.b.id));
    }

    /** Which tool swing the body shows while it works. */
    swingKind() {
        return JOB_SWING[this.b.d.job] ?? 6;
    }

    /** @param {import("@minecraft/server").Vector3} pos */
    blacklisted(pos) {
        const k = key(pos);
        const until = this.blacklist.get(k);
        if (until === undefined) return false;
        if (until <= now()) {
            this.blacklist.delete(k);
            return false;
        }
        return true;
    }

    /** @param {import("@minecraft/server").Vector3} pos @param {number} ticks */
    fail(pos, ticks) {
        this.blacklist.set(key(pos), now() + ticks);
        this.target = null;
        this.b.working = false;
        this.b.mover.stop();
        this.setState(S.SEEK);
    }

    /** @param {number} next */
    setState(next) {
        this.state = next;
        this.stateTicks = 0;
        this.wayFails = 0;
        if (next !== S.WORK) this.b.working = false;
    }

    /** @param {number} status */
    idle(status) {
        this.b.mover.stop();
        this.b.setStatus(status);
        this.b.working = false;
    }

    /** @param {number} status @param {number} ticks */
    restFor(status, ticks) {
        this.b.setStatus(status);
        this.b.mover.stop();
        this.idleUntil = now() + ticks;
        this.setState(S.IDLE);
    }

    // --------------------------------------------------------------------------------------------- tick
    /** @param {number} dt ticks since the last call */
    tick(dt) {
        const b = this.b;
        if (this.delivering) {
            this.deliverStep(dt);
            return;
        }
        if (b.d.job === Job.DUMMY) {
            // a training dummy: no area, chest or energy needed, it just stands there and takes the hits
            if (this.job) this.reset();
            this.idle(Status.TRAINING);
            return;
        }
        if (b.jobLocked) {
            this.idle(Status.NEEDS_PROGRAM);
            return;
        }
        const area = b.workArea;
        if (!area) {
            this.idle(Status.NO_AREA);
            return;
        }
        if (b.areaTooBig) {
            this.idle(Status.AREA_TOO_BIG);
            return;
        }
        const sig = `${b.d.job}:${b.d.mineMode}:${b.d.courierMode}:${b.d.filter}:${b.d.tunnelDir}`;
        if (!this.job || !sameArea(area, this.jobArea) || sig !== this.jobSig) {
            this.reset();
            this.job = makeJob(b, area);
            this.jobArea = area;
            this.jobSig = sig;
        }
        if (!b.hasEnergy) {
            this.idle(Status.NO_ENERGY);
            return;
        }
        this.stateTicks += dt;
        if (this.target && (this.state === S.MOVE || this.state === S.WORK)) claim(b.e.dimension.id, this.target, b.id);
        // one step, and the next one right away when a step ends at once (found a target within reach: start on
        // it now, not at the next turn)
        for (let i = 0; i < 3; i++) {
            const before = this.state;
            this.step(i === 0 ? dt : 0);
            if (this.state === before || this.state === S.IDLE) break;
        }
    }

    /** @param {number} dt */
    step(dt) {
        switch (this.state) {
            case S.IDLE:
                if (now() >= this.idleUntil) this.setState(S.SEEK);
                break;
            case S.SEEK:
                this.seek();
                break;
            case S.MOVE:
                this.move(dt);
                break;
            case S.WORK:
                this.work(dt);
                break;
            case S.DEPOSIT:
                this.deposit();
                break;
            case S.FETCH_TOOL:
                this.fetchTool();
                break;
            case S.RETURN:
                this.goBack();
                break;
            default:
                this.setState(S.SEEK);
        }
    }

    // --------------------------------------------------------------------------------------------- DELIVER
    /** The menu's "deliver" button: walks home, unloads everything and gives the Bubie back to its mode. */
    startOneShotDeposit() {
        this.reset();
        this.depositPos = this.resolveDeposit();
        this.delivering = true;
        this.stateTicks = 0;
        if (!this.depositPos) {
            this.finishDeliver(false);
            return;
        }
        this.b.setStatus(Status.DEPOSITING);
    }

    /** @param {number} dt */
    deliverStep(dt) {
        const b = this.b;
        this.stateTicks += dt;
        b.setStatus(Status.DEPOSITING);
        const pos = this.depositPos;
        if (!pos) return this.finishDeliver(false);
        if (!b.hasStoredItems) return this.finishDeliver(true);
        if (distSq(b.e.location, centerOf(pos)) > 2.8 * 2.8) {
            // a delivery only walks; a Station on the other side of the world is not worth a marathon
            b.mover.moveTo(pos, 1, 1.1);
            if (b.mover.state === Move.FAILED || this.stateTicks > 1200) this.finishDeliver(false);
            return;
        }
        b.mover.stop();
        b.lookAtBlock(pos);
        const target = containerAt(b.e.dimension, pos);
        if (target) this.putInto(pos, target, () => 0);
        this.finishDeliver(true);
    }

    /** @param {boolean} unloaded */
    finishDeliver(unloaded) {
        const b = this.b;
        this.delivering = false;
        this.depositPos = null;
        b.mover.stop();
        if (unloaded) {
            b.showMood(Face.HAPPY, 40);
            b.voice("bubie.chirp_happy", 0.65);
        } else {
            b.showMood(Face.ERROR, 40);
            b.voice("bubie.error", 0.6);
        }
        this.reset();
    }

    // --------------------------------------------------------------------------------------------- SEEK
    seek() {
        const b = this.b;
        const job = /** @type {import("./jobs.js").JobBase} */ (this.job);
        if (job instanceof GuardJob) {
            const enemy = job.findEnemy();
            if (enemy) {
                this.enemy = enemy;
                b.setStatus(Status.GUARDING);
                this.setState(S.MOVE);
                return;
            }
        }
        // A sorting Courier handles its own trips: its chest is the source to take from, never a place to dump back.
        const sorting = b.d.job === Job.COURIER && b.d.courierMode === 1;
        if (!sorting && !b.hasFreeSlot && this.depositableItems()) {
            this.startDeposit(true);
            return;
        }
        if (job.collectsItems) {
            // carrying wood already: only the drops right next to it, not a trip across the area for a stick
            const reach = job instanceof LumberJob && b.hasStoredItems ? 8 : 1e9;
            const item = this.nearestLooseItem(reach * reach);
            if (item) {
                this.itemTarget = item;
                this.target = null;
                b.setStatus(Status.COLLECTING);
                this.setState(S.MOVE);
                return;
            }
        }
        const next = job.next(this);
        if (next === null) {
            b.setStatus(Status.WORKING);
            return; // still looking
        }
        if (next === NOTHING) {
            if (sorting) {
                // a Sorter with a full load and nowhere to put it: say so instead of walking in circles
                this.restFor(b.hasStoredItems ? Status.CHEST_FULL : Status.NOTHING_TO_DO, 100);
                return;
            }
            if (b.hasStoredItems && this.resolveDeposit() && this.depositableItems()) {
                this.startDeposit(false);
                return;
            }
            const finished = job.isDone();
            if (finished && !this.returned) {
                // done: back to its chest or home
                const home = this.resolveDeposit();
                if (home && distSq(b.e.location, centerOf(home)) > 6 * 6) {
                    this.setState(S.RETURN);
                    return;
                }
                this.returned = true;
            }
            if (finished) {
                if (!this.finishedAnnounced) {
                    this.finishedAnnounced = true;
                    b.showMood(Face.HAPPY, 60);
                    b.voice("bubie.chirp_happy", 0.75);
                }
                this.restFor(Status.DONE, 200);
            } else {
                const guard = job instanceof GuardJob;
                // a job that must dig everything is held up by the block it has no tool for: say that
                const held = now() < this.toolProblemUntil && (job.layered || (job instanceof MinerJob && job.mode === 1));
                this.restFor(guard ? Status.ON_GUARD : held ? this.toolWhy : Status.NOTHING_TO_DO, guard ? 12 : 100);
            }
            return;
        }
        if (takenByOther(b.e.dimension.id, next, b.id, job.claimRadius)) {
            this.blacklist.set(key(next), now() + 100); // another Bubie is on it: pick something else
            return;
        }
        claim(b.e.dimension.id, next, b.id);
        this.returned = false;
        this.target = next;
        this.itemTarget = null;
        this.progress = 0;
        this.fluidsChecked = false;
        this.moveFails = 0;
        b.setStatus(Status.WORKING);
        this.setState(S.MOVE);
    }

    /** The nearest dropped item in the area it can get to, or null. @param {number} maxDistSq */
    nearestLooseItem(maxDistSq) {
        const b = this.b;
        const a = /** @type {import("./area.js").Area} */ (this.jobArea);
        const here = b.e.location;
        const centre = { x: (a.min.x + a.max.x + 1) / 2, y: (a.min.y + a.max.y + 1) / 2, z: (a.min.z + a.max.z + 1) / 2 };
        const radius = Math.hypot(a.max.x - a.min.x + 3, a.max.y - a.min.y + 5, a.max.z - a.min.z + 3) / 2;
        const items = safe(() => b.e.dimension.getEntities({ type: "minecraft:item", location: centre, maxDistance: radius }), []) ?? [];
        const t = now();
        /** @type {import("@minecraft/server").Entity | null} */ let best = null;
        let bestD = maxDistSq;
        for (const item of items) {
            const l = item.location;
            if (l.x < a.min.x - 1 || l.x > a.max.x + 2 || l.z < a.min.z - 1 || l.z > a.max.z + 2 || l.y < a.min.y - 2 || l.y > a.max.y + 3) continue;
            const skipped = this.skippedItems.get(item.id);
            if (skipped !== undefined) {
                if (skipped > t) continue;
                this.skippedItems.delete(item.id);
            }
            // a drop still high above the ground (a canopy letting go) falls on its own and is picked up then
            if (l.y - here.y > 2.2) continue;
            const d = distSq(l, here);
            if (d < bestD) {
                bestD = d;
                best = item;
            }
        }
        return best;
    }

    // --------------------------------------------------------------------------------------------- GUARD
    /**
     * Chase the monster and hit it with the weapon in its tool slot; back to watching when it is gone.
     * @param {number} dt
     */
    fight(dt) {
        const b = this.b;
        const enemy = this.enemy;
        if (!enemy) return false;
        const job = this.job;
        if (!enemy.isValid || !(job instanceof GuardJob) || !job.isEnemy(enemy) || this.stateTicks > 600) {
            this.enemy = null;
            b.mover.stop();
            b.working = false;
            this.setState(S.SEEK);
            return true;
        }
        b.setStatus(Status.GUARDING);
        const here = b.e.location, there = enemy.location;
        if (this.attackCooldown > 0) this.attackCooldown -= dt;
        const reach = 2.4;
        if (distSq(here, there) <= reach * reach) {
            b.mover.stop();
            b.lookAt({ x: there.x, y: there.y + 0.8, z: there.z });
            b.working = true;
            if (this.attackCooldown <= 0) {
                const weapon = b.tool;
                const usable = weapon && !isWorn(weapon) ? weapon : undefined;
                const damage = 2 + weaponDamage(usable?.typeId) + 1.25 * enchantLevel(usable, "sharpness");
                const hit = safe(() => enemy.applyDamage(damage, { cause: /** @type {any} */ ("entityAttack"), damagingEntity: b.e }), false);
                if (hit && usable) {
                    b.inv?.setItem(b.toolSlot, wearTool(usable));
                    b.refreshHand();
                }
                b.spendEnergy(5);
                this.attackCooldown = 12;
            }
        } else {
            b.working = false;
            b.mover.moveTo(blockOf(there), 1, 1.25);
        }
        return true;
    }

    // --------------------------------------------------------------------------------------------- MOVE
    /** @param {number} dt */
    move(dt) {
        const b = this.b;
        if (this.fight(dt)) return;
        const mover = b.mover;
        if (this.itemTarget) {
            const item = this.itemTarget;
            if (!item.isValid) {
                this.itemTarget = null;
                this.setState(S.SEEK);
                return;
            }
            b.setStatus(Status.COLLECTING);
            const here = b.e.location, at = item.location;
            const dx = at.x - here.x, dz = at.z - here.z, dy = at.y - here.y;
            if (dx * dx + dz * dz <= GRAB_REACH * GRAB_REACH && dy > -1.1 && dy < 1.6) {
                // close enough to reach: take it now
                if (!b.collect(item)) this.skippedItems.set(item.id, now() + ITEM_RETRY); // no room for it
                this.itemTarget = null;
                mover.stop();
                this.setState(S.SEEK);
                return;
            }
            if (dx * dx + dz * dz < 9 && Math.abs(dy) < 1.5 && !mover.busy) {
                // the path ends up to a block short of it: walk the last steps straight at the drop
                mover.steerTo(at, 1);
            } else if (!mover.busy || this.stateTicks % 20 < dt) {
                mover.moveTo(blockOf(at), 1, 1.1);
            }
            if (this.stateTicks > 200 || mover.state === Move.FAILED) {
                this.skippedItems.set(item.id, now() + ITEM_RETRY);
                this.itemTarget = null;
                mover.stop();
                this.setState(S.SEEK);
            }
            return;
        }
        const target = this.target;
        if (!target) {
            this.setState(S.SEEK);
            return;
        }
        b.setStatus(Status.WORKING);
        if (b.canReach(target)) {
            mover.stop();
            const job = /** @type {import("./jobs.js").JobBase} */ (this.job);
            this.effort = Math.max(1, job.effort(target));
            this.setState(S.WORK);
            return;
        }
        if (mover.state === Move.FAILED) {
            // nowhere it can walk to from here; many times in a row means it is boxed in
            if (++this.moveFails >= 12) {
                this.moveFails = 0;
                this.fail(target, 1200);
                this.restFor(Status.STUCK, 200);
                return;
            }
            this.fail(target, 1200);
            return;
        }
        if (mover.state === Move.ARRIVED) {
            // as close as the path gets, and still out of reach
            this.fail(target, 600);
            return;
        }
        mover.moveTo(target, 2, 1);
        if (this.stateTicks > 600) this.fail(target, 1200);
    }

    // --------------------------------------------------------------------------------------------- WORK
    /** @param {number} dt */
    work(dt) {
        const b = this.b;
        const job = /** @type {import("./jobs.js").JobBase} */ (this.job);
        const target = /** @type {import("@minecraft/server").Vector3} */ (this.target);
        if (!target) return this.setState(S.SEEK);
        const dim = b.e.dimension;
        const block = blockAt(dim, target);
        if (!block || !job.isTarget(block)) {
            this.target = null;
            this.setState(S.SEEK);
            return;
        }
        if (!b.canReach(target)) {
            this.setState(S.MOVE);
            return;
        }
        if (this.stateTicks - this.lookedAt >= 20 || this.stateTicks <= dt) {
            this.lookedAt = this.stateTicks;
            b.lookAtBlock(target);
        }
        if (job.instant) {
            b.setStatus(job instanceof GuardJob ? Status.GUARDING : Status.CARRYING);
            b.working = true;
            if (this.stateTicks < 8) return; // a moment at the container, so it reads as work
            this.target = null;
            const ok = job.perform(block);
            if (ok === false) return this.fail(target, 200);
            this.setState(S.SEEK);
            return;
        }
        b.setStatus(Status.WORKING);
        const typeId = block.typeId;
        const harvest = job.isHarvest(block);
        // standing on it: step aside first (or, in a pit with nowhere to go, dig down like a player would)
        const feet = blockOf(b.e.location);
        const under = target.x === feet.x && target.z === feet.z && (target.y === feet.y - 1 || target.y === feet.y);
        if (!harvest && under && this.stateTicks <= 40) {
            if (!b.mover.busy) {
                const spot = this.stepAside(feet);
                if (spot) b.mover.moveTo(spot, 0, 1);
            }
            return;
        }
        if (!harvest && !this.fluidsChecked && job.plugsFluids) {
            if (!this.plugFluids(target)) {
                this.fail(target, 600);
                this.restFor(Status.NEED_FILLER, 60);
                return;
            }
            this.fluidsChecked = true;
        }
        let perTick = 1;
        if (!harvest) {
            if (this.toolFor !== typeId || this.toolVersion !== b.storageVersion) this.selectBestTool(typeId);
            const own = b.tool;
            const worn = isWorn(own);
            const usable = !!own && !worn;
            const p = breakProgress(typeId, usable ? own.typeId : undefined, usable ? efficiencyOf(own) : 0);
            if (!p.harvest) {
                // the block gives nothing without its tool: try the chest for one, else wait for the owner
                const why = worn ? Status.TOOL_LOW : Status.NO_TOOL;
                this.toolWhy = why;
                this.toolProblemUntil = now() + 700;
                if (this.tryFetchTool(typeId, why, target)) return;
                this.fail(target, 600);
                // jobs that must dig everything wait for a tool; the others skip this block
                if (job.layered || job instanceof MinerJob) this.restFor(why, 100);
                else b.setStatus(why);
                return;
            }
            if (p.perTick <= 0) return this.fail(target, 6000); // unbreakable
            perTick = p.perTick;
        }
        b.working = true;
        const speed = cfg.breakSpeed * (1 + 0.5 * b.chipCount("speed"));
        this.progress += (harvest ? 1 : (perTick * speed) / this.effort) * dt;
        b.spendEnergy(dt);
        if (!harvest && b.watched && this.stateTicks >= this.swingAt) {
            this.swingAt = this.stateTicks + 8;
            sound(dim, "hit." + soundGroup(typeId), centerOf(target), 0.35, 0.7);
        }
        if (this.progress < 1) return;
        const result = job.perform(block);
        if (result === "more") return; // a tree comes down over a few turns
        this.progress = 0;
        this.target = null;
        this.swingAt = 0;
        if (result === false) return this.fail(target, 2400);
        this.setState(S.SEEK);
    }

    /**
     * A free spot next to where it stands, to get off the block it is about to break.
     * @param {import("@minecraft/server").Vector3} feet
     */
    stepAside(feet) {
        const dim = this.b.e.dimension;
        for (const d of [[1, 0], [-1, 0], [0, 1], [0, -1], [1, 1], [-1, -1], [1, -1], [-1, 1]]) {
            const p = { x: feet.x + d[0], y: feet.y, z: feet.z + d[1] };
            const body = blockAt(dim, p), floor = blockAt(dim, { x: p.x, y: p.y - 1, z: p.z });
            if (body && floor && body.isAir && !floor.isAir && !floor.isLiquid) return p;
        }
        return null;
    }

    /**
     * Before digging next to water or lava, plug it with a filler block. False if there is nothing to plug it with.
     * @param {import("@minecraft/server").Vector3} pos
     */
    plugFluids(pos) {
        const b = this.b;
        const dim = b.e.dimension;
        for (const d of DIRS6) {
            const side = blockAt(dim, { x: pos.x + d.x, y: pos.y + d.y, z: pos.z + d.z });
            if (!side || !isLiquidType(side.typeId)) continue;
            const filler = b.takeOne((id) => isFiller(id));
            if (!filler) return false;
            if (!safe(() => (side.setType(filler.typeId), true), false)) {
                b.give(filler);
                return false;
            }
            sound(dim, "dig.stone", centerOf(side.location), 0.6, 0.8);
        }
        return true;
    }

    // --------------------------------------------------------------------------------------------- tools
    /** Puts the best tool for a block (from its hand and its cargo) in its hand. @param {string} blockType */
    selectBestTool(blockType) {
        const b = this.b;
        this.toolFor = blockType;
        const inv = b.inv;
        if (!inv || !toolFor(blockType)) {
            this.toolVersion = b.storageVersion;
            return;
        }
        /** @param {import("@minecraft/server").ItemStack | undefined} s */
        const score = (s) => (s ? toolScore(blockType, s.typeId, efficiencyOf(s), isWorn(s)) : -1);
        let best = score(b.tool), bestSlot = -1;
        for (let i = 0; i < b.cap; i++) {
            const s = inv.getItem(i);
            if (!s || s.maxAmount > 1) continue;
            const sc = score(s);
            if (sc > best) {
                best = sc;
                bestSlot = i;
            }
        }
        if (bestSlot >= 0) {
            safe(() => inv.swapItems(bestSlot, b.toolSlot, inv));
            b.storageVersion++;
            b.refreshHand();
        }
        this.toolVersion = b.storageVersion;
    }

    /**
     * Heads for the chest to swap a missing or worn tool, instead of standing there asking the owner.
     * @param {string} blockType
     * @param {number} why
     * @param {import("@minecraft/server").Vector3} target the block that needs the tool
     */
    tryFetchTool(blockType, why, target) {
        if (now() - this.lastToolFetch < 200) return false; // just tried: don't run back and forth every block
        const pos = this.resolveDeposit();
        if (!pos) return false;
        this.lastToolFetch = now();
        this.depositPos = pos;
        this.toolWanted = blockType;
        this.toolWhy = why;
        this.toolTarget = target;
        this.target = null;
        this.b.mover.stop();
        this.b.setStatus(Status.FETCHING);
        this.setState(S.FETCH_TOOL);
        return true;
    }

    /** At the chest: takes a tool that breaks the block it gave up on, and leaves the worn one behind. */
    fetchTool() {
        const b = this.b;
        b.setStatus(Status.FETCHING);
        const pos = this.depositPos;
        if (!pos || !this.toolWanted) {
            this.toolWanted = "";
            return this.setState(S.SEEK);
        }
        if (!this.approach(pos)) return;
        const source = containerAt(b.e.dimension, pos);
        if (!source) {
            this.toolWanted = "";
            return this.restFor(Status.NO_CHEST, 100);
        }
        let bestSlot = -1, best = -1;
        for (let i = 0; i < source.size; i++) {
            const s = source.getItem(i);
            if (!s) continue;
            const sc = toolScore(this.toolWanted, s.typeId, efficiencyOf(s), isWorn(s));
            if (sc > best) {
                best = sc;
                bestSlot = i;
            }
        }
        const why = this.toolWhy;
        this.toolWanted = "";
        if (bestSlot < 0) {
            // nothing in the chest fits: leave that block for now, show why and wait a while
            if (this.toolTarget) this.blacklist.set(key(this.toolTarget), now() + 600);
            this.toolProblemUntil = now() + 800;
            return this.restFor(why, 200);
        }
        this.toolProblemUntil = 0;
        const fresh = source.getItem(bestSlot);
        const old = b.tool;
        source.setItem(bestSlot, undefined);
        if (b.watched) boxSound(b.e.dimension, pos);
        b.setTool(fresh);
        if (old) {
            const rest = safe(() => source.addItem(old), old);
            if (rest) b.give(rest);
        }
        b.showMood(Face.HAPPY, 30);
        this.setState(S.SEEK);
    }

    // --------------------------------------------------------------------------------------------- DEPOSIT
    /** Its chest, or its Station in this world, if it is there to hold items. */
    resolveDeposit() {
        const b = this.b;
        const dim = b.e.dimension;
        const chest = b.chest;
        if (chest && containerAt(dim, chest)) return chest;
        const home = b.homeHere ? b.home : null;
        if (home && containerAt(dim, home)) return home;
        return null;
    }

    /** What the job keeps of an item. @param {import("@minecraft/server").ItemStack} stack */
    keep(stack) {
        const job = this.job;
        if (!job) return 0;
        let k = job.keep(stack);
        if (job.keepsTools && isUsableTool(stack)) k = Math.max(k, 64);
        return k;
    }

    /** Anything beyond what the job keeps (seeds, saplings, cobblestone)? */
    depositableItems() {
        const b = this.b;
        const inv = b.inv;
        if (!inv) return false;
        /** @type {Map<string, number>} */ const kept = new Map();
        for (let i = 0; i < b.cap; i++) {
            const s = inv.getItem(i);
            if (!s) continue;
            const already = kept.get(s.typeId) ?? 0;
            if (s.amount > this.keep(s) - already) return true;
            kept.set(s.typeId, already + s.amount);
        }
        return false;
    }

    /** @param {boolean} full */
    startDeposit(full) {
        this.depositPos = this.resolveDeposit();
        if (!this.depositPos) {
            this.restFor(full ? Status.NO_CHEST : Status.NOTHING_TO_DO, 100);
            return;
        }
        this.b.setStatus(Status.DEPOSITING);
        this.setState(S.DEPOSIT);
    }

    /**
     * depositInto(), heard when something went in and somebody is near enough.
     * @param {import("@minecraft/server").Vector3} pos
     * @param {import("@minecraft/server").Container} target
     * @param {(stack: import("@minecraft/server").ItemStack) => number} keep
     */
    putInto(pos, target, keep) {
        const b = this.b, before = b.storageVersion;
        const full = depositInto(b, target, keep);
        if (b.storageVersion !== before && b.watched) boxSound(b.e.dimension, pos);
        return full;
    }

    deposit() {
        const b = this.b;
        b.setStatus(Status.DEPOSITING);
        const pos = this.depositPos;
        if (!pos) return this.setState(S.SEEK);
        if (!this.approach(pos)) return;
        const target = containerAt(b.e.dimension, pos);
        if (!target) return this.restFor(Status.NO_CHEST, 100);
        if (this.putInto(pos, target, (s) => this.keep(s))) return this.restFor(Status.CHEST_FULL, 200);
        this.setState(S.SEEK);
    }

    /**
     * Walks next to a container; true once it is there. As a last resort it teleports to its own chest or Station.
     * @param {import("@minecraft/server").Vector3} pos
     */
    approach(pos) {
        const b = this.b;
        if (distSq(b.e.location, centerOf(pos)) <= 2.8 * 2.8) {
            b.mover.stop();
            b.lookAtBlock(pos);
            return true;
        }
        const mover = b.mover;
        if (mover.state === Move.FAILED || mover.state === Move.ARRIVED) {
            this.wayFails++;
            mover.stop();
        }
        if (this.wayFails >= 3 || this.stateTicks > 900) {
            // no way there it can find: its own chest or Station is the one place it may teleport to
            this.wayFails = 0;
            if (cfg.teleportWhenStuck && b.teleportNear(pos)) {
                this.stateTicks = 0;
                return false;
            }
            this.restFor(Status.NO_CHEST, 200);
            return false;
        }
        mover.moveTo(pos, 1, 1.1);
        return false;
    }

    // --------------------------------------------------------------------------------------------- RETURN
    goBack() {
        const b = this.b;
        b.setStatus(Status.WORKING);
        const home = this.resolveDeposit();
        if (!home || distSq(b.e.location, centerOf(home)) <= 9) {
            b.mover.stop();
            this.returned = true;
            this.setState(S.SEEK);
            return;
        }
        const mover = b.mover;
        if (mover.state === Move.FAILED || mover.state === Move.ARRIVED) {
            this.wayFails++;
            mover.stop();
        }
        if (this.wayFails >= 3 || this.stateTicks > 1200) {
            this.wayFails = 0;
            this.returned = true;
            if (cfg.teleportWhenStuck && b.teleportNear(home)) {
                this.setState(S.SEEK);
                return;
            }
            this.restFor(Status.STUCK, 600);
            return;
        }
        mover.moveTo(home, 1, 1.1);
    }
}
