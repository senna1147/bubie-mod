// Walks a Bubie along a planned path. Bedrock scripts cannot give a mob a destination, so each tick this sets the
// Bubie's velocity toward the next block of its path (the engine does gravity, collisions and stepping), turns it
// that way, hops where the path climbs, and opens the doors on its way.
import { enumOf } from "./const.js";
import { C, classOf } from "./blocks.js";
import { requestPath } from "./sched.js";
import { blockAt, blockOf, distSq, now, sameBlock, sound, wrapDeg, yawTo } from "./util.js";

export const Move = enumOf({ IDLE: 0, PLANNING: 1, MOVING: 2, ARRIVED: 3, FAILED: 4 });

/** Blocks per tick at speed 1: the Java Bubie's walk (movement speed 0.28). */
const WALK = 0.173;
const JUMP = 0.42;

export class Mover {
    /** @param {import("./bubie.js").Bubie} b */
    constructor(b) {
        this.b = b;
        this.state = Move.IDLE;
        /** @type {import("./path.js").Pos[] | null} */ this.path = null;
        this.i = 0;
        /** @type {import("./path.js").Pos | null} */ this.goal = null;
        this.acc = 1;
        this.speed = 1;
        /** Whether the path gets all the way (false: it ends at the closest point it could find). */
        this.reached = false;
        /** @type {{cancel: () => void} | null} */ this.handle = null;
        /** @type {import("@minecraft/server").Vector3 | null} */ this.steer = null;
        /** @type {import("@minecraft/server").Vector3 | null} */ this.checkPos = null;
        this.checkAt = 0;
        this.stuck = 0;
        this.replans = 0;
        this.yaw = NaN;
        /** @type {{pos: import("./path.js").Pos, at: number}[]} */ this.doors = [];
        /** @type {import("./path.js").PathOptions} */ this.opts = {};
    }

    get busy() {
        return this.state === Move.PLANNING || this.state === Move.MOVING;
    }

    /**
     * Heads for a block (or next to it, within `acc` blocks). Asking again for the same goal changes nothing.
     * @param {import("./path.js").Pos} goal @param {number} acc @param {number} speed
     * @param {import("./path.js").PathOptions} [opts]
     */
    moveTo(goal, acc = 1, speed = 1, opts = {}) {
        this.speed = speed;
        if (this.goal && sameBlock(goal, this.goal) && acc === this.acc && this.busy && !this.steer) return;
        this.cancel();
        this.goal = { x: goal.x, y: goal.y, z: goal.z };
        this.acc = acc;
        this.opts = opts;
        this.replans = 0;
        this.plan();
    }

    plan() {
        const e = this.b.e;
        this.state = Move.PLANNING;
        this.path = null;
        const goal = /** @type {import("./path.js").Pos} */ (this.goal);
        this.handle = requestPath(e.dimension, blockOf(e.location), goal, { accuracy: this.acc, ...this.opts }, (s) => {
            this.handle = null;
            if (this.state !== Move.PLANNING) return;
            this.reached = s.reached;
            if (s.path.length <= 1) {
                // already as close as it can get
                this.state = s.reached ? Move.ARRIVED : Move.FAILED;
                return;
            }
            this.path = s.path;
            this.i = 1;
            this.state = Move.MOVING;
            this.stuck = 0;
            this.checkPos = null;
        });
    }

    /**
     * Walks straight at a point, no path (the last step to a dropped item, a hop aside).
     * @param {import("@minecraft/server").Vector3} pos
     */
    steerTo(pos, speed = 1) {
        this.cancel();
        this.steer = { x: pos.x, y: pos.y, z: pos.z };
        this.goal = blockOf(pos);
        this.speed = speed;
        this.state = Move.MOVING;
        this.stuck = 0;
        this.checkPos = null;
    }

    cancel() {
        if (this.handle) this.handle.cancel();
        this.handle = null;
        this.path = null;
        this.steer = null;
    }

    stop() {
        const moving = this.state === Move.MOVING;
        this.cancel();
        this.goal = null;
        this.state = Move.IDLE;
        if (moving) this.halt();
    }

    halt() {
        try {
            const v = this.b.e.getVelocity();
            if (v.x !== 0 || v.z !== 0) this.b.e.applyImpulse({ x: -v.x, y: 0, z: -v.z });
        } catch {
            // unloaded
        }
    }

    /** @param {number} state */
    finish(state) {
        this.path = null;
        this.steer = null;
        this.state = state;
        this.halt();
    }

    /** One tick of walking. */
    tick() {
        if (this.doors.length) this.closeDoors();
        if (this.state !== Move.MOVING) return;
        const e = this.b.e;
        const loc = e.location;
        let tx, ty, tz, last;
        if (this.steer) {
            tx = this.steer.x;
            ty = this.steer.y;
            tz = this.steer.z;
            last = true;
        } else {
            const path = /** @type {import("./path.js").Pos[]} */ (this.path);
            const n = path[this.i];
            tx = n.x + 0.5;
            ty = n.y;
            tz = n.z + 0.5;
            last = this.i === path.length - 1;
        }
        const dx = tx - loc.x, dz = tz - loc.z;
        const d2 = dx * dx + dz * dz;
        const dy = ty - loc.y;
        const near = last ? 0.2 : 0.4;
        if (d2 < near * near && dy < 0.6 && dy > -1.6) {
            if (this.steer) {
                this.finish(Move.ARRIVED);
                return;
            }
            const path = /** @type {import("./path.js").Pos[]} */ (this.path);
            this.i++;
            if (this.i >= path.length) {
                this.finish(this.reached ? Move.ARRIVED : Move.FAILED);
                return;
            }
            this.openDoorAt(path[this.i]);
            return;
        }
        // strayed far from the path (pushed, fell): plan again from here
        if (d2 > 9 && !this.steer) {
            this.replan();
            return;
        }
        const d = Math.sqrt(d2);
        const sp = Math.min(WALK * this.speed * this.b.walkFactor(), d);
        const v = e.getVelocity();
        // right above or below the spot (d = 0): no sideways push, only the hop or the fall
        const ix = d > 1e-4 ? (dx / d) * sp - v.x : -v.x, iz = d > 1e-4 ? (dz / d) * sp - v.z : -v.z;
        let iy = 0;
        if (dy > 0.55 && d2 < 1.7 && e.isOnGround && v.y <= 0.01) iy = JUMP;
        e.applyImpulse({ x: ix, y: iy, z: iz });
        // turn toward where it is going, at most 30 degrees a tick
        if (d2 > 0.01) {
            const want = yawTo(loc, { x: tx, z: tz });
            if (Number.isNaN(this.yaw)) this.yaw = e.getRotation().y;
            const diff = wrapDeg(want - this.yaw);
            if (Math.abs(diff) > 2) {
                this.yaw = wrapDeg(this.yaw + Math.max(-30, Math.min(30, diff)));
                e.setRotation({ x: 0, y: this.yaw });
            }
        }
        // not getting anywhere: hop once, then plan again, then give up
        const t = now();
        if (t >= this.checkAt) {
            this.checkAt = t + 20;
            if (this.checkPos && distSq(loc, this.checkPos) < 0.04) {
                this.stuck++;
                if (this.stuck === 1 && e.isOnGround) e.applyImpulse({ x: 0, y: JUMP, z: 0 });
                else if (this.stuck >= 2) this.replan();
            } else {
                this.stuck = 0;
            }
            this.checkPos = loc;
        }
    }

    replan() {
        if (this.steer || !this.goal || ++this.replans > 2) {
            this.finish(Move.FAILED);
            return;
        }
        this.halt();
        this.plan();
    }

    /**
     * Opens a wooden door on the path and remembers to close it behind itself.
     * @param {import("./path.js").Pos} node
     */
    openDoorAt(node) {
        const dim = this.b.e.dimension;
        let block = blockAt(dim, node);
        if (!block || classOf(block) !== C.DOOR) return;
        try {
            if (block.permutation.getState("upper_block_bit")) block = block.below() ?? block;
            if (block.permutation.getState("open_bit")) return;
            block.setPermutation(block.permutation.withState("open_bit", true));
            sound(dim, "random.door_open", block.location, 0.6, 1);
            this.doors.push({ pos: { x: block.x, y: block.y, z: block.z }, at: now() + 24 });
        } catch {
            // not a door after all
        }
    }

    closeDoors() {
        const t = now();
        if (t % 4 !== 0) return;
        const e = this.b.e;
        for (let k = this.doors.length - 1; k >= 0; k--) {
            const d = this.doors[k];
            if (t < d.at) continue;
            const here = e.location;
            const dx = here.x - (d.pos.x + 0.5), dz = here.z - (d.pos.z + 0.5);
            if (dx * dx + dz * dz < 1.3 * 1.3 && t < d.at + 100) continue; // still in the doorway
            this.doors.splice(k, 1);
            const block = blockAt(e.dimension, d.pos);
            if (!block || classOf(block) !== C.DOOR) continue;
            try {
                if (!block.permutation.getState("open_bit")) continue;
                block.setPermutation(block.permutation.withState("open_bit", false));
                sound(e.dimension, "random.door_close", block.location, 0.6, 1);
            } catch {
                // gone
            }
        }
    }
}
