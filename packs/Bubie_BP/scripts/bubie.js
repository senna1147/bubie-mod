// One Bubie: its saved settings, what the client must know to draw it (entity properties), energy, cargo, mood and
// gestures. What it decides to do lives in behavior.js and runner.js.
import { EquipmentSlot, ItemStack } from "@minecraft/server";
import { areaAround, areaFromArr, largestSide } from "./area.js";
import { SMELTS } from "./blocks.js";
import { cfg } from "./config.js";
import {
    ADVANCED_JOBS, CHIP_SLOTS, DRIVE_SLOTS, Face, FACE_PARTS, FUEL_TANK_MAX, Gesture, HEALTH, HEALTH_RESERVE, Job, JOB_HAT, Mode,
    PERSONALITIES,
    Screen, Status, STATUS_PROBLEM, discSound, discTicks,
} from "./const.js";
import { Mover } from "./mover.js";
import { Runner } from "./runner.js";
import { blockAt, clamp, fromArr, now, particle, playerById, safe, sound } from "./util.js";

const P_DATA = "bubie:d", P_OWNER = "bubie:owner", P_OWNER_NAME = "bubie:owner_name", P_UID = "bubie:uid", P_ENERGY = "bubie:energy";

/** The settings every Bubie starts with. */
export function defaultData() {
    return {
        mode: Mode.FOLLOW, job: Job.NONE, mineMode: 0, tunnelDir: -1, courierMode: 0, filter: 15, radius: cfg.homeRadius,
        look: { shell: 0, cloth: 0, glow: 0, eyes: 0, mouth: 0, outfit: 0, hideHat: false, hatOver: false },
        fw: 0,
        /** @type {number[] | null} */ area: null,
        /** @type {number[] | null} */ chest: null,
        /** @type {number[] | null} */ home: null,
        homeDim: "",
        /** @type {string[]} */ chips: [],
        drive: "hdd", disc: "", djVol: 70, fuel: 0, fuelFromCargo: false, off: false,
        /** Experience from the ores it mined, handed to its owner when they come by. */
        xp: 0,
        /** Whether its tool is known to be in the last of 37 slots. */
        wide: false,
    };
}

export function newUid() {
    return Date.now().toString(36) + Math.floor(Math.random() * 1e9).toString(36);
}

let nextPhase = 0;

export class Bubie {
    /** @param {import("@minecraft/server").Entity} entity */
    constructor(entity) {
        this.e = entity;
        this.id = entity.id;
        /** Spreads the Bubies over the ticks, so they don't all think on the same one. */
        this.phase = nextPhase++ % 20;
        this.d = defaultData();
        this.owner = "";
        this.ownerName = "";
        this.uid = "";
        this.energy = 0;
        this.energySaved = 0;
        this.energyDebt = 0;
        this.load();

        this.status = Status.IDLE;
        this.face = Face.IDLE;
        this.moodFace = Face.IDLE;
        this.moodUntil = 0;
        this.lastGesture = -1000;
        this.hurtUntil = 0;
        this.glitchUntil = 0;
        /** A boot or shutdown in progress: the CRT frames are stepped on the server. */
        /** @type {{kind: "boot" | "shutdown", t: number} | null} */ this.seq = null;
        this.ambient = 0;
        this.hearsMusic = false;
        this.idleTicks = 0;
        this.saver = false;
        this.working = false;
        /** Distance (squared) to the nearest player, refreshed once a second; cosmetics only run for an audience. */
        this.playerDistSq = Infinity;
        /** @type {{until: number, sound: string} | null} */ this.djPlaying = null;
        /** @type {Record<string, string | number | boolean>} */ this.props = {};
        this.storageVersion = 0;
        /** @type {import("@minecraft/server").Container | undefined} */ this._inv = undefined;
        // behavior state (see behavior.js)
        this.fleeUntil = 0;
        /** @type {{sameTicks: number, lastEnergy: number, ticks: number} | null} */ this.rest = null;
        this.noPowerUntil = 0;
        this.followGoalAt = 0;
        /**
         * @type {{nextCheck: number, lastGreet: number, lastChat: number, lastAlert: number, lastAdore: number, lookUntil: number, look: import("@minecraft/server").Entity | null}}
         */
        this.social = { nextCheck: 0, lastGreet: -400, lastChat: -500, lastAlert: -120, lastAdore: -260, lookUntil: 0, look: null };
        /** The monster it is running from. @type {import("@minecraft/server").Entity | null} */ this.threat = null;
        this.fleePlanAt = 0;
        this.restPlanAt = 0;
        this.following = false;
        this.torchAt = 0;
        this.healTick = 0;
        this.balloonAt = 0;
        /** @type {{partner: string, phase: number, at: number} | null} */ this.chat = null;
        this.crouch = { count: 0, last: -1000, lastWave: -1000 };
        this.lastPet = -1000;
        /** @type {import("./damagelog.js").Hit[]} */ this.hits = [];
        this.lastReport = "";
        this.shownTool = "?";
        this.entityMode = "";
        /**
         * Standing still and facing a point while its owner edits its look: its own face stays on the screen.
         * @type {{until: number, at: import("@minecraft/server").Vector3} | null}
         */
        this.pose = null;
        this.xpSaved = this.d.xp;

        this.mover = new Mover(this);
        this.runner = new Runner(this);
    }

    // ------------------------------------------------------------------------------------------- saved state
    load() {
        const e = this.e;
        const raw = e.getDynamicProperty(P_DATA);
        if (typeof raw === "string") {
            try {
                const saved = JSON.parse(raw);
                const def = defaultData();
                this.d = { ...def, ...saved, look: { ...def.look, ...(saved.look ?? {}) } };
            } catch {
                this.d = defaultData();
            }
        }
        this.owner = String(e.getDynamicProperty(P_OWNER) ?? "");
        this.ownerName = String(e.getDynamicProperty(P_OWNER_NAME) ?? "");
        this.uid = String(e.getDynamicProperty(P_UID) ?? "");
        if (!this.uid) {
            this.uid = newUid();
            e.setDynamicProperty(P_UID, this.uid);
        }
        const en = e.getDynamicProperty(P_ENERGY);
        this.energy = typeof en === "number" ? en : 0;
        this.energySaved = this.energy;
    }

    save() {
        if (!this.e.isValid) return;
        this.e.setDynamicProperty(P_DATA, JSON.stringify(this.d));
    }

    saveEnergy() {
        if (this.energy === this.energySaved || !this.e.isValid) return;
        this.e.setDynamicProperty(P_ENERGY, this.energy);
        this.energySaved = this.energy;
    }

    /** @param {import("@minecraft/server").Player} player */
    setOwner(player) {
        this.owner = player.id;
        this.ownerName = player.name;
        this.e.setDynamicProperty(P_OWNER, this.owner);
        this.e.setDynamicProperty(P_OWNER_NAME, this.ownerName);
    }

    /** Applies settings carried by a Bubie item (or any partial set) and saves. @param {Record<string, any>} data */
    applyData(data) {
        const def = defaultData();
        this.d = { ...def, ...this.d, ...data, look: { ...def.look, ...this.d.look, ...(data.look ?? {}) } };
        this.save();
    }

    get ownerPlayer() {
        return playerById(this.owner);
    }

    /** Its own health, 0 to 20: what the entity has above the reserve it never shows. */
    get health() {
        const h = safe(() => this.e.getComponent("minecraft:health"));
        return h ? Math.max(0, Math.min(HEALTH, h.currentValue - HEALTH_RESERVE)) : HEALTH;
    }

    /** Mends it by some points (20 is all of it); the reserve underneath is topped up as well. @param {number} points */
    heal(points) {
        const h = safe(() => this.e.getComponent("minecraft:health"));
        if (!h) return;
        const to = Math.min(h.effectiveMax, Math.max(h.currentValue, HEALTH_RESERVE) + points);
        if (to > h.currentValue) safe(() => h.setCurrentValue(to));
    }

    /** Owners, and operators in creative, may give orders. @param {import("@minecraft/server").Player} player */
    canCommand(player) {
        if (player.id === this.owner) return true;
        return safe(() => player.getGameMode() === "Creative" && player.commandPermissionLevel >= 1, false) === true;
    }

    get name() {
        return this.e.nameTag || "Bubie";
    }

    /** A name from the menu: trimmed, cut to 32; empty clears it. @param {string} name */
    rename(name) {
        let clean = String(name ?? "").replace(/§./g, "").replace(/[\u0000-\u001f]/g, "").trim();
        if (clean.length > 32) clean = clean.slice(0, 32).trim();
        this.e.nameTag = clean;
        if (clean) {
            this.showMood(Face.HAPPY, 40);
            this.voice("bubie.chirp_happy", 0.7);
        }
    }

    // ------------------------------------------------------------------------------------------- settings

    /** Work mode needs a job: a Bubie with no job only follows or stays. @param {number} mode */
    setMode(mode) {
        if (mode === this.d.mode || (mode === Mode.WORK && this.d.job === Job.NONE)) return;
        this.d.mode = mode;
        this.mover.stop();
        this.runner.reset();
        this.rest = null;
        this.following = false;
        this.save();
        this.syncMode();
    }


    /** @param {number} job */
    setJob(job) {
        if (job === this.d.job) return;
        this.d.job = job;
        this.runner.reset();
        if (job === Job.NONE && this.d.mode === Mode.WORK) this.d.mode = Mode.FOLLOW;
        this.hits.length = 0;
        this.save();
        this.syncMode();
        this.setProp("hat", this.hatIndex());
    }

    /** @param {"mineMode" | "tunnelDir" | "courierMode" | "filter" | "radius"} name @param {number} value */
    setOption(name, value) {
        if (this.d[name] === value) return;
        this.d[name] = value;
        this.runner.reset();
        this.save();
    }

    get personality() {
        return PERSONALITIES[this.d.fw] ?? PERSONALITIES[0];
    }

    get markedArea() {
        return areaFromArr(this.d.area);
    }

    /** A new area forgets the tunnel's direction. @param {number[] | null} arr */
    setArea(arr) {
        this.d.area = arr;
        this.d.tunnelDir = -1;
        this.runner.reset();
        this.save();
    }

    get chest() {
        return fromArr(this.d.chest);
    }

    get home() {
        return fromArr(this.d.home);
    }

    /** @param {number[] | null} arr */
    setChest(arr) {
        this.d.chest = arr;
        this.runner.reset();
        this.save();
    }

    /** @param {number[] | null} arr */
    setHome(arr) {
        this.d.home = arr;
        this.d.homeDim = arr ? this.e.dimension.id : "";
        this.save();
    }

    get homeHere() {
        return !!this.d.home && (!this.d.homeDim || this.d.homeDim === this.e.dimension.id);
    }

    /** Where it works without a marked area: its chest, or else its Station. */
    get workCenter() {
        return this.chest ?? (this.homeHere ? this.home : null);
    }

    /** @param {string} chip */
    chipCount(chip) {
        let n = 0;
        for (const c of this.d.chips) if (c === chip) n++;
        return n;
    }

    get maxAreaSide() {
        return cfg.areaSize * (1 + this.chipCount("range"));
    }

    get maxWorkRadius() {
        return Math.max(2, Math.min(60, Math.floor((this.maxAreaSide - 1) / 2)));
    }

    get workRadius() {
        return Math.min(this.d.radius, this.maxWorkRadius);
    }

    /** @param {number} r */
    setWorkRadius(r) {
        this.setOption("radius", clamp(Math.round(r), 2, this.maxWorkRadius));
    }

    /** The marked area, or the ground around its chest or Station. */
    get workArea() {
        const marked = this.markedArea;
        if (marked) return marked;
        const c = this.workCenter;
        return c ? areaAround(this.e.dimension, c, this.workRadius, this.d.job) : null;
    }

    get areaTooBig() {
        const a = this.workArea;
        return !!a && largestSide(a) > this.maxAreaSide;
    }

    /** Whether this job is locked until a Program Chip is installed (world setting). */
    get jobLocked() {
        return ADVANCED_JOBS.has(this.d.job) && cfg.advancedJobsNeedChip && this.chipCount("program") === 0;
    }

    get isDummy() {
        return this.d.mode === Mode.WORK && this.d.job === Job.DUMMY;
    }

    walkFactor() {
        return 1 + 0.2 * this.chipCount("speed");
    }

    // ------------------------------------------------------------------------------------------- energy
    get maxEnergy() {
        return cfg.maxEnergy;
    }

    /** @param {number} v */
    setEnergy(v) {
        this.energy = clamp(Math.round(v), 0, this.maxEnergy);
    }

    get energyFraction() {
        return this.maxEnergy <= 0 ? 0 : this.energy / this.maxEnergy;
    }

    get hasEnergy() {
        return !cfg.requireEnergy || this.energy > 0;
    }

    /** Spends work energy; fractions add up so efficiency chips work at any rate. @param {number} amount */
    spendEnergy(amount) {
        if (!cfg.requireEnergy) return;
        this.energyDebt += amount * Math.pow(0.6, this.chipCount("efficiency"));
        if (this.energyDebt >= 1) {
            const whole = Math.floor(this.energyDebt);
            this.energyDebt -= whole;
            this.setEnergy(this.energy - whole);
        }
    }

    /**
     * Energy from one item of fuel: redstone dust, or a block of redstone (nine dusts). Coal is not fuel.
     * @param {string} typeId
     */
    static fuelDust(typeId) {
        return typeId === "minecraft:redstone" ? 1 : typeId === "minecraft:redstone_block" ? 9 : 0;
    }

    /** Once a second: tops the battery up from the fuel tank, a dust at a time, when a dust fits. */
    burnFuel() {
        if (!cfg.requireEnergy) return;
        if (this.d.fuelFromCargo && this.d.fuel < 8) this.refuelFromCargo();
        if (this.d.fuel <= 0) return;
        const room = this.maxEnergy - this.energy;
        if (room < cfg.redstoneEnergy) return;
        this.d.fuel--;
        this.setEnergy(this.energy + cfg.redstoneEnergy);
        this.save();
    }

    refuelFromCargo() {
        const inv = this.inv;
        if (!inv) return;
        for (let i = 0; i < this.cap; i++) {
            const it = inv.getItem(i);
            if (!it) continue;
            const dust = Bubie.fuelDust(it.typeId);
            if (!dust) continue;
            const take = Math.min(it.amount, Math.floor((FUEL_TANK_MAX - this.d.fuel) / dust));
            if (take <= 0) return;
            if (take >= it.amount) inv.setItem(i, undefined);
            else {
                it.amount -= take;
                inv.setItem(i, it);
            }
            this.d.fuel += take * dust;
            this.storageVersion++;
            this.save();
            return;
        }
    }

    // ------------------------------------------------------------------------------------------- cargo
    /** @returns {import("@minecraft/server").Container | undefined} */
    get inv() {
        if (this._inv && this._inv.isValid) return this._inv;
        const inv = this._inv = safe(() => this.e.getComponent("minecraft:inventory")?.container);
        if (inv && inv.size > 27 && !this.d.wide) {
            // its container grew from 27 slots: the tool moves from the old last slot to the new one
            this.d.wide = true;
            if (inv.getItem(26) && !inv.getItem(inv.size - 1)) inv.swapItems(26, inv.size - 1, inv);
            this.save();
        }
        return inv;
    }

    /** Cargo slots its drive opens (0 without one). */
    get cap() {
        return Math.min(DRIVE_SLOTS[this.d.drive] ?? 0, this.toolSlot);
    }

    /**
     * Where its tool is: the last slot of its container. (A Bubie from before 1.1 has 27 slots, not 37, for as long
     * as the game keeps the container it was made with.)
     */
    get toolSlot() {
        return (this.inv?.size ?? 37) - 1;
    }

    /**
     * Puts a stack into the open cargo slots. @param {ItemStack} stack
     * @returns {ItemStack | undefined} what did not fit
     */
    insert(stack) {
        const inv = this.inv;
        if (!inv) return stack;
        const cap = this.cap;
        let left = stack.amount;
        const max = stack.maxAmount;
        let firstEmpty = -1;
        if (max > 1) {
            for (let i = 0; i < cap && left > 0; i++) {
                const it = inv.getItem(i);
                if (!it) {
                    if (firstEmpty < 0) firstEmpty = i;
                    continue;
                }
                if (it.amount >= max || !it.isStackableWith(stack)) continue;
                const add = Math.min(left, max - it.amount);
                it.amount += add;
                inv.setItem(i, it);
                left -= add;
            }
        }
        for (let i = firstEmpty >= 0 ? firstEmpty : 0; i < cap && left > 0; i++) {
            if (inv.getItem(i)) continue;
            const put = stack.clone();
            put.amount = Math.min(left, max);
            inv.setItem(i, put);
            left -= put.amount;
        }
        if (left !== stack.amount) this.storageVersion++;
        if (left <= 0) return undefined;
        const rest = stack.clone();
        rest.amount = left;
        return rest;
    }

    /** Inserts, and drops at its feet whatever did not fit. @param {ItemStack} stack */
    give(stack) {
        const rest = this.insert(stack);
        if (rest) safe(() => this.e.dimension.spawnItem(rest, this.e.location));
    }

    /** @param {string} typeId */
    count(typeId) {
        const inv = this.inv;
        if (!inv) return 0;
        let n = 0;
        for (let i = 0; i < this.cap; i++) {
            const it = inv.getItem(i);
            if (it && it.typeId === typeId) n += it.amount;
        }
        return n;
    }

    /**
     * Takes one item matching the test out of the cargo.
     * @param {(typeId: string, stack: ItemStack) => boolean} test @returns {ItemStack | undefined}
     */
    takeOne(test) {
        const inv = this.inv;
        if (!inv) return undefined;
        for (let i = 0; i < this.cap; i++) {
            const it = inv.getItem(i);
            if (!it || !test(it.typeId, it)) continue;
            const one = it.clone();
            one.amount = 1;
            if (it.amount <= 1) inv.setItem(i, undefined);
            else {
                it.amount -= 1;
                inv.setItem(i, it);
            }
            this.storageVersion++;
            return one;
        }
        return undefined;
    }

    get hasFreeSlot() {
        const inv = this.inv;
        if (!inv) return false;
        for (let i = 0; i < this.cap; i++) if (!inv.getItem(i)) return true;
        return false;
    }

    get hasStoredItems() {
        const inv = this.inv;
        if (!inv) return false;
        for (let i = 0; i < this.cap; i++) if (inv.getItem(i)) return true;
        return false;
    }

    /** @returns {ItemStack | undefined} */
    get tool() {
        return this.inv?.getItem(this.toolSlot);
    }

    /** @param {ItemStack | undefined} stack */
    setTool(stack) {
        this.inv?.setItem(this.toolSlot, stack);
        this.refreshHand();
    }

    /** Shows a copy of the tool in its hand (the real one stays in the tool slot of its cargo). */
    refreshHand() {
        const tool = this.tool;
        this.setProp("tool", !!tool);
        const shown = tool ? tool.typeId : "";
        if (shown === this.shownTool) return;
        this.shownTool = shown;
        try {
            const eq = this.e.getComponent("minecraft:equippable");
            if (eq) {
                eq.setEquipment(EquipmentSlot.Mainhand, tool ? new ItemStack(tool.typeId, 1) : undefined);
                return;
            }
        } catch {
            // fall through to the command
        }
        safe(() => this.e.runCommand(`replaceitem entity @s slot.weapon.mainhand 0 ${tool ? tool.typeId : "air"}`));
    }

    /** What a raw ore turns into with a Smelting Chip (for extra energy). @param {ItemStack} stack */
    processed(stack) {
        if (this.chipCount("smelting") === 0) return stack;
        const out = SMELTS[stack.typeId];
        if (!out) return stack;
        this.spendEnergy(100 * stack.amount);
        return new ItemStack(out, stack.amount);
    }

    /**
     * Picks up a dropped item (as much as fits); true if it took any.
     * @param {import("@minecraft/server").Entity} item
     */
    collect(item) {
        try {
            const stack = item.getComponent("minecraft:item")?.itemStack;
            if (!stack) return false;
            const before = stack.amount;
            const rest = this.insert(this.processed(stack));
            if (rest && rest.amount >= before) return false;
            const at = item.location;
            item.remove();
            if (rest) this.e.dimension.spawnItem(rest, at);
            return true;
        } catch {
            return false;
        }
    }

    // ------------------------------------------------------------------------------------------- mood, gestures
    /** @param {number} face @param {number} ticks */
    showMood(face, ticks) {
        this.moodFace = face;
        this.moodUntil = now() + ticks;
    }

    get watched() {
        return this.playerDistSq < 48 * 48;
    }

    /** Its own CRT voice, pitched by its Firmware. @param {string} id */
    voice(id, volume = 0.55, pitch = 1) {
        if (!this.watched) return;
        sound(this.e.dimension, id, this.e.location, volume, pitch * this.personality.pitch * (0.94 + Math.random() * 0.12));
    }

    /** @param {string} id */
    puff(id, n = 1, dy = 1.05, spread = 0.25) {
        if (!this.watched) return;
        const l = this.e.location;
        for (let i = 0; i < n; i++) {
            particle(this.e.dimension, id, { x: l.x + (Math.random() - 0.5) * 2 * spread, y: l.y + dy + Math.random() * 0.15, z: l.z + (Math.random() - 0.5) * 2 * spread });
        }
    }

    /** Plays a gesture for everyone around; the screen goes with the body. @param {{id: string, ticks: number}} g */
    playGesture(g) {
        this.lastGesture = now();
        if (this.watched) safe(() => this.e.playAnimation("animation.bubie.gesture." + g.id, { blendOutTime: 0.15 }));
        switch (g) {
            case Gesture.CELEBRATE:
            case Gesture.WAVE_BACK:
            case Gesture.SNACK:
                this.showMood(Face.HAPPY, g.ticks);
                break;
            case Gesture.PETTED:
                this.showMood(Face.ADORE, Math.max(g.ticks, 50));
                break;
            case Gesture.STARTLE:
                this.showMood(Face.HURT, 24);
                this.glitchUntil = now() + 8;
                break;
            case Gesture.SHRUG:
                this.showMood(Face.ERROR, g.ticks);
                this.voice("bubie.error", 0.6);
                break;
            case Gesture.STRETCH:
                this.showMood(Face.SLEEP, g.ticks);
                break;
            default:
                break;
        }
    }

    /** @param {number} status */
    setStatus(status) {
        const old = this.status;
        if (old === status) return;
        this.status = status;
        if (now() - this.lastGesture < 100) return;
        if (status === Status.DONE) this.playGesture(Gesture.CELEBRATE);
        else if (STATUS_PROBLEM[status] && !STATUS_PROBLEM[old]) this.playGesture(Gesture.SHRUG);
    }

    get dancing() {
        return !!this.djPlaying || (this.hearsMusic && this.d.mode === Mode.STAY);
    }

    pickFace() {
        const t = now();
        if (this.pose) return Face.IDLE; // being dressed: the eyes and mouth its owner is choosing
        if (t < this.hurtUntil) return Face.HURT;
        if (t < this.moodUntil) return this.moodFace;
        if (this.dancing) return Face.MUSIC;
        const s = this.status;
        if (s === Status.NO_ENERGY || s === Status.CHARGING || s === Status.RESTING) return Face.SLEEP;
        if (s === Status.STUCK) return Face.LOST;
        if (STATUS_PROBLEM[s]) return Face.ERROR;
        if (s === Status.WORKING) return Face.WORK;
        if (this.ambient === 1) return Face.WORRIED;
        if (this.ambient === 2) return Face.COZY;
        return Face.IDLE;
    }

    /** True when docked right beside its Station to charge or rest. */
    get docked() {
        if (this.status !== Status.CHARGING && this.status !== Status.RESTING) return false;
        const h = this.home;
        if (!h) return false;
        const l = this.e.location;
        const dx = l.x - (h.x + 0.5), dz = l.z - (h.z + 0.5);
        return dx * dx + dz * dz <= 3.2 * 3.2;
    }

    // ------------------------------------------------------------------------------------------- what the client draws
    /** @param {string} name @param {string | number | boolean} value */
    setProp(name, value) {
        if (this.props[name] === value) return;
        this.props[name] = value;
        safe(() => this.e.setProperty("bubie:" + name, value));
    }

    /** The hat on its head: its trade's, unless the look says otherwise. */
    hatIndex() {
        const look = this.d.look;
        const jobHat = JOB_HAT[this.d.job] ?? 0;
        if (!jobHat) return 0;
        return look.outfit === 0 ? (look.hideHat ? 0 : jobHat) : look.hatOver ? jobHat : 0;
    }

    /** Pushes the look (colours, outfit, hat) to the client; called when it changes. */
    syncLook() {
        const look = this.d.look;
        this.setProp("shell", clamp(look.shell, 0, 7));
        this.setProp("cloth", clamp(look.cloth, 0, 11));
        this.setProp("glow", clamp(look.glow, 0, 7));
        this.setProp("outfit", clamp(look.outfit, 0, 6));
        this.setProp("hat", this.hatIndex());
        this.syncFace(true);
    }

    /** The face, the screen and the pose: computed every think, sent only when something changed. */
    syncFace(force = false) {
        const t = now();
        const face = this.seq ? Face.IDLE : this.pickFace();
        this.face = face;
        const parts = FACE_PARTS[face];
        const look = this.d.look;
        this.setProp("face", face);
        this.setProp("fe", parts ? parts[0] : clamp(look.eyes, 0, 17));
        this.setProp("fm", parts ? parts[1] : clamp(look.mouth, 0, 9));
        let screen = Screen.FACE;
        if (this.pose) screen = Screen.FACE;
        else if (t < this.glitchUntil) screen = Screen.GLITCH;
        else if (face === Face.MUSIC) screen = Screen.MUSIC;
        else if (this.status === Status.CHARGING) screen = Screen.CHARGING;
        else if (this.saver) screen = Screen.SAVER;
        this.setProp("screen", screen);
        if (screen === Screen.CHARGING) this.setProp("batt", clamp(Math.floor((Math.round(this.energyFraction * 100) + 10) / 20), 0, 5));
        const seated = !this.pose && !this.mover.busy && !this.runner.delivering && (this.d.mode === Mode.STAY || this.docked);
        this.setProp("pose", seated ? 1 : 0);
        this.setProp("ambient", this.pose ? 0 : this.ambient);
        this.setProp("swing", this.working && !this.pose ? (this.runner.swingKind()) : 0);
        this.setProp("dj", !!this.djPlaying);
        if (force) {
            this.setProp("off", this.d.off);
            this.setProp("hat", this.hatIndex());
        }
    }

    // ------------------------------------------------------------------------------------------- power
    /** Whether its status is a problem its owner should see. */
    get problem() {
        return !!STATUS_PROBLEM[this.status];
    }

    /**
     * Tells the entity which state it is in (see the component groups in entities/bubie.json): switched on, switched
     * off (nothing hurts or moves it) or a training Dummy (everything hits it, players too).
     */
    syncMode() {
        const mode = this.d.off ? "off" : this.isDummy ? "dummy" : "on";
        if (mode === this.entityMode) return;
        this.entityMode = mode;
        safe(() => this.e.triggerEvent("bubie:mode_" + mode));
    }

    /** Everything the entity and the client need after loading: its state, its look, its tool. */
    syncState() {
        this.syncMode();
        this.setProp("seed", this.phase % 16);
        this.setProp("crt", 0);
        this.syncLook();
        this.refreshHand();
    }

    /** Just switched on: the screen comes up like an old TV and the body wakes. */
    startBoot() {
        this.seq = { kind: "boot", t: 0 };
        this.d.off = false;
        this.save();
        this.syncMode();
        this.heal(HEALTH);
        this.setProp("off", false);
        this.setProp("crt", 1);
        this.lastGesture = now();
        safe(() => this.e.playAnimation("animation.bubie.gesture.boot", { blendOutTime: 0.15 }));
        sound(this.e.dimension, "bubie.boot", this.e.location, 0.8, 1);
    }

    /** At 0 health a Bubie powers down where it stands, cargo and settings intact, until its owner switches it on. */
    shutDown() {
        if (this.d.off || (this.seq && this.seq.kind === "shutdown")) return;
        this.mover.stop();
        this.runner.reset();
        this.stopDj();
        this.seq = { kind: "shutdown", t: 0 };
        this.d.off = true;
        this.save();
        this.syncMode();
        this.threat = null;
        this.rest = null;
        sound(this.e.dimension, "bubie.shutdown", this.e.location, 0.8, 1);
        const owner = this.ownerPlayer;
        if (owner) {
            const l = this.e.location;
            safe(() => owner.sendMessage({ translate: "bubie.message.shut_down", with: [this.name, String(Math.floor(l.x)), String(Math.floor(l.y)), String(Math.floor(l.z))] }));
        }
    }

    /** Steps a boot or shutdown: one CRT frame every two ticks. */
    stepSeq() {
        const s = this.seq;
        if (!s) return;
        const t = s.t++;
        if (s.kind === "boot") {
            if (t < 10) return; // still dark
            const f = Math.floor((t - 10) / 2);
            if (f <= 6) this.setProp("crt", 2 + f);
            if (t === 20) this.puff("minecraft:electric_spark_particle", 6, 0.8, 0.4);
            if (t >= Gesture.BOOT.ticks + 4) {
                this.setProp("crt", 0);
                this.seq = null;
            }
        } else {
            const f = Math.floor(t / 2);
            if (f <= 6) this.setProp("crt", 8 - f);
            if (t === 14) this.puff("minecraft:basic_smoke_particle", 2, 1.0, 0.1);
            if (t >= 16) {
                this.setProp("crt", 0);
                this.setProp("off", true);
                this.seq = null;
            }
        }
    }

    // ------------------------------------------------------------------------------------------- the DJ
    /** Plays the disc it carries, over and over, for everyone nearby. */
    playDj() {
        const id = discSound(this.d.disc);
        if (!id || this.d.off) return false;
        this.stopDj();
        sound(this.e.dimension, id, this.e.location, Math.max(0.05, this.d.djVol / 100) * 1.5, 1);
        const length = discTicks(this.d.disc) + 20; // a breath before it starts over
        this.djPlaying = { until: now() + length, sound: id };
        return true;
    }

    stopDj() {
        if (!this.djPlaying) return;
        const id = this.djPlaying.sound;
        this.djPlaying = null;
        safe(() => this.e.runCommand(`stopsound @a[r=96] ${id}`));
    }

    // ------------------------------------------------------------------------------------------- helpers
    /**
     * Within arm's reach of a block (robot arms reach a bit further than they look).
     * @param {import("@minecraft/server").Vector3} pos
     */
    canReach(pos) {
        const l = this.e.location;
        const dx = pos.x + 0.5 - l.x, dy = pos.y + 0.5 - (l.y + 0.6), dz = pos.z + 0.5 - l.z;
        return dx * dx + dy * dy + dz * dz <= 4.5 * 4.5;
    }

    /** @param {import("@minecraft/server").Vector3} pos */
    lookAt(pos) {
        safe(() => this.e.lookAt(pos));
    }

    /** @param {import("@minecraft/server").Vector3} pos */
    lookAtBlock(pos) {
        this.lookAt({ x: pos.x + 0.5, y: pos.y + 0.5, z: pos.z + 0.5 });
    }

    /**
     * Moves to a free spot next to a block (used when stuck), with a little puff.
     * @param {import("@minecraft/server").Vector3} target
     */
    teleportNear(target) {
        const dim = this.e.dimension;
        for (let r = 1; r <= 2; r++) {
            for (let dy = 0; dy >= -1; dy--) {
                for (let dx = -r; dx <= r; dx++) {
                    for (let dz = -r; dz <= r; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) !== r) continue;
                        const p = { x: target.x + dx, y: target.y + dy, z: target.z + dz };
                        const body = blockAt(dim, p), below = blockAt(dim, { x: p.x, y: p.y - 1, z: p.z });
                        if (!body || !below || !body.isAir || below.isAir || below.isLiquid) continue;
                        this.puff("minecraft:basic_smoke_particle", 4, 0.5, 0.2);
                        this.mover.stop();
                        const ok = safe(() => this.e.tryTeleport({ x: p.x + 0.5, y: p.y, z: p.z + 0.5 }, { checkForBlocks: true }), false);
                        if (!ok) continue;
                        sound(dim, "mob.endermen.portal", this.e.location, 0.3, 1.6);
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Chips installed, as item ids. @param {string} chip */
    installChip(chip) {
        if (this.d.chips.length >= CHIP_SLOTS) return false;
        this.d.chips.push(chip);
        this.runner.reset();
        this.save();
        return true;
    }

}

/** The loaded Bubies, by entity id. */
/** @type {Map<string, Bubie>} */
export const bubies = new Map();

/** The Bubie of an entity, made on first sight. @param {import("@minecraft/server").Entity} entity */
export function adopt(entity) {
    let b = bubies.get(entity.id);
    if (!b || b.e !== entity) {
        b = new Bubie(entity);
        bubies.set(entity.id, b);
        b.syncState();
    }
    return b;
}

/** @param {import("@minecraft/server").Entity | undefined} entity @returns {Bubie | undefined} */
export function bubieOf(entity) {
    return entity ? bubies.get(entity.id) : undefined;
}

