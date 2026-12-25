// What a Bubie does from moment to moment (the Java goals: BubieFleeGoal, RestGoal, FollowOwnerGoal, WorkGoal,
// BubieSocialGoal) and its little reactions: greeting, chatting, petting, the weather, the screensaver.
// think() runs every few ticks for each Bubie, slow() once a second; the cosmetic parts only run for an audience.
import { BlockVolume } from "@minecraft/server";
import { C, classOf, isLitWarmth } from "./blocks.js";
import { bubies } from "./bubie.js";
import { cfg } from "./config.js";
import { ENTITY, Face, Gesture, HEALTH, ITEM, Job, Mode, Status } from "./const.js";
import { placeTorch } from "./jobs.js";
import { Move } from "./mover.js";
import { blockAt, blockOf, chance, distSq, now, safe, sound } from "./util.js";

const COME_HOME = 0.05, CHARGED = 0.95, NO_POWER_TICKS = 100, NO_POWER_COOLDOWN = 400;
const FOLLOW_START = 3.5, FOLLOW_STOP = 2.0, FOLLOW_TELEPORT = 20;
const FLEE_RANGE = 6;
const WARM_TYPES = ["minecraft:lit_furnace", "minecraft:lit_blast_furnace", "minecraft:lit_smoker", "minecraft:campfire",
    "minecraft:soul_campfire"];

/** Rain or thunder in each dimension, as the game last announced it. @type {Map<string, boolean>} */
const raining = new Map();

/** @param {string} dimId @param {boolean} isRaining */
export function setRaining(dimId, isRaining) {
    raining.set(dimId, isRaining);
}

/** @param {import("./bubie.js").Bubie} b */
function exposedToRain(b) {
    const dim = b.e.dimension;
    if (dim.id !== "minecraft:overworld" || !raining.get(dim.id)) return false;
    const l = b.e.location;
    const top = safe(() => dim.getTopmostBlock({ x: Math.floor(l.x), z: Math.floor(l.z) }));
    return !top || top.y < l.y;
}

// ------------------------------------------------------------------------------------------------- think
/**
 * One decision step. @param {import("./bubie.js").Bubie} b @param {number} dt ticks since the last one
 */
export function think(b, dt) {
    if (b.d.off || b.seq) return;
    const t = now();
    if (b.pose) {
        // its owner is choosing its look: it stands still, facing them, until they are done
        if (t < b.pose.until) {
            if (b.mover.busy) b.mover.stop();
            b.lookAt(b.pose.at);
            b.syncFace();
            return;
        }
        b.pose = null;
    }
    if (b.chat && t >= b.chat.at) chatStep(b, t);
    if (b.runner.delivering) {
        b.runner.tick(dt); // the one thing it does in any mode: walking its load home
    } else if (!flee(b, t) && !rest(b, dt, t)) {
        switch (b.d.mode) {
            case Mode.FOLLOW:
                follow(b, t);
                break;
            case Mode.WORK:
                b.runner.tick(dt);
                break;
            default:
                if (b.mover.busy) b.mover.stop();
                b.setStatus(Status.STAYING);
        }
    }
    if (b.social.lookUntil > t && b.social.look && !b.mover.busy) {
        const target = b.social.look;
        if (target.isValid) b.lookAt({ x: target.location.x, y: target.location.y + 0.7, z: target.location.z });
    }
    b.syncFace();
}

// ------------------------------------------------------------------------------------------------- flee
/**
 * Bubies don't fight: they run from monsters and go back to what they were doing.
 * @param {import("./bubie.js").Bubie} b
 * @param {number} t
 */
function flee(b, t) {
    const threat = b.threat;
    if (!threat) return false;
    const guarding = b.d.mode === Mode.WORK && b.d.job === Job.GUARD && healthFraction(b) > 0.25;
    if (b.d.mode === Mode.STAY || guarding || b.isDummy || !threat.isValid || t > b.fleeUntil
        || threat.dimension.id !== b.e.dimension.id) {
        endFlee(b);
        return false;
    }
    const here = b.e.location, from = threat.location;
    const dx = here.x - from.x, dz = here.z - from.z;
    const d2 = dx * dx + dz * dz;
    if (d2 > 10 * 10) {
        endFlee(b);
        return false;
    }
    if (b.status !== Status.FLEEING) {
        b.runner.pause();
        b.rest = null;
        b.setStatus(Status.FLEEING);
        b.fleePlanAt = 0;
    }
    if (t >= b.fleePlanAt) {
        b.fleePlanAt = t + 12;
        const d = Math.sqrt(d2) || 1;
        // a spot eight blocks further away from it; the path finder gets as close to that as the ground allows
        const goal = { x: Math.floor(here.x + (dx / d) * 8), y: Math.floor(here.y), z: Math.floor(here.z + (dz / d) * 8) };
        b.mover.moveTo(goal, 1, d2 < 7 * 7 ? 1.4 : 1.1);
    }
    return true;
}

/** @param {import("./bubie.js").Bubie} b */
function endFlee(b) {
    b.threat = null;
    if (b.status === Status.FLEEING) {
        b.mover.stop();
        b.setStatus(Status.IDLE);
    }
}

/** @param {import("./bubie.js").Bubie} b */
function healthFraction(b) {
    return b.health / HEALTH;
}

/** Once a second: is a monster close enough to run from? @param {import("./bubie.js").Bubie} b @param {number} t */
function watchForMonsters(b, t) {
    if (b.d.mode === Mode.STAY || b.isDummy || b.threat) return;
    if (b.d.mode === Mode.WORK && b.d.job === Job.GUARD && healthFraction(b) > 0.25) return;
    const found = safe(() => b.e.dimension.getEntities({ families: ["monster"], location: b.e.location, maxDistance: FLEE_RANGE, closest: 1 }), []);
    if (!found.length) return;
    b.threat = found[0];
    b.fleeUntil = t + 100;
}

/**
 * Hurt by something: remember who, so it runs.
 * @param {import("@minecraft/server").Entity | undefined} attacker
 * @param {import("./bubie.js").Bubie} b
 */
export function onHurt(b, attacker) {
    const t = now();
    b.hurtUntil = t + 10;
    b.glitchUntil = t + 6;
    b.voice("bubie.hurt", 0.7);
    b.saver = false;
    b.idleTicks = 0;
    if (attacker && attacker.isValid && attacker.typeId !== "minecraft:player" && attacker.typeId !== ENTITY.BUBIE) {
        b.threat = attacker;
        b.fleeUntil = t + 100;
    }
}

// ------------------------------------------------------------------------------------------------- rest
/**
 * A Bubie in Work mode with a Station goes home only when its battery is almost empty (under 5%). It stays there
 * until it is charged; the Station does the charging.
 * @param {import("./bubie.js").Bubie} b
 * @param {number} dt
 * @param {number} t
 */
function rest(b, dt, t) {
    /** @param {number} below */
    const lowBattery = (below) => cfg.requireEnergy && b.energyFraction < below;
    const home = b.homeHere ? b.home : null;
    const homeBlock = home ? blockAt(b.e.dimension, home) : undefined;
    const homeExists = !!homeBlock && homeBlock.typeId === ITEM.STATION;
    if (!b.rest) {
        if (b.d.mode !== Mode.WORK || !homeExists || t < b.noPowerUntil || !lowBattery(COME_HOME)) return false;
        b.rest = { sameTicks: 0, lastEnergy: b.energy, ticks: 0 };
        b.restPlanAt = 0;
        b.runner.pause();
    } else {
        let stop = b.d.mode !== Mode.WORK || !homeExists;
        if (!stop && b.energyFraction < CHARGED) {
            // a Station with no fuel can't charge it: back off before trying again
            if (b.rest.sameTicks > NO_POWER_TICKS && b.energy !== 0) {
                b.noPowerUntil = t + NO_POWER_COOLDOWN;
                stop = true;
            }
        } else if (!stop) {
            stop = true;
        }
        if (stop) {
            b.rest = null;
            b.mover.stop();
            // fully charged at home: a good stretch before going back to work
            if (home && b.energyFraction >= CHARGED && distSq(b.e.location, { x: home.x + 0.5, y: home.y, z: home.z + 0.5 }) <= 9) {
                b.playGesture(Gesture.STRETCH);
                b.voice("bubie.charge", 0.6);
            }
            return false;
        }
    }
    if (!home) return false;
    const r = b.rest;
    r.ticks += dt;
    const dist = distSq(b.e.location, { x: home.x + 0.5, y: home.y, z: home.z + 0.5 });
    if (dist > 1.85 * 1.85) {
        b.setStatus(Status.GOING_HOME);
        if (!b.mover.busy && t >= b.restPlanAt) {
            b.restPlanAt = t + 20;
            b.mover.moveTo(home, 1, 1);
        }
        if (r.ticks > 400 && cfg.teleportWhenStuck) {
            b.teleportNear(home);
            r.ticks = 0;
        }
        return true;
    }
    if (b.mover.busy) b.mover.stop();
    b.lookAtBlock(home);
    if (b.energy !== r.lastEnergy) {
        r.sameTicks = 0;
        r.lastEnergy = b.energy;
    } else {
        r.sameTicks += dt;
    }
    if (lowBattery(CHARGED)) {
        // a Station without power: say so instead of sleeping forever
        b.setStatus(b.energy === 0 && r.sameTicks > NO_POWER_TICKS ? Status.NO_ENERGY : Status.CHARGING);
    } else {
        b.setStatus(Status.RESTING);
    }
    return true;
}

// ------------------------------------------------------------------------------------------------- follow
/**
 * FOLLOW mode: keeps close to the owner and teleports to them when left far behind, like a pet.
 * @param {import("./bubie.js").Bubie} b
 * @param {number} t
 */
function follow(b, t) {
    b.setStatus(Status.FOLLOWING);
    const owner = b.ownerPlayer;
    if (!owner || !owner.isValid || owner.dimension.id !== b.e.dimension.id || safe(() => owner.getGameMode() === "Spectator", false)) {
        b.following = false;
        if (b.mover.busy) b.mover.stop();
        return;
    }
    const at = owner.location;
    const d2 = distSq(b.e.location, at);
    if (b.following) {
        if (d2 <= FOLLOW_STOP * FOLLOW_STOP) {
            b.following = false;
            b.mover.stop();
        }
    } else if (d2 >= FOLLOW_START * FOLLOW_START) {
        b.following = true;
        b.followGoalAt = 0;
        b.torchAt = 0;
    }
    if (!b.following) return;
    if (!b.mover.busy) b.lookAt({ x: at.x, y: at.y + 1.2, z: at.z });
    if (t >= b.torchAt) b.torchAt = t + (leaveTorch(b, blockOf(at)) ? 60 : 20);
    if (t < b.followGoalAt) return;
    b.followGoalAt = t + 10;
    if (d2 > FOLLOW_TELEPORT * FOLLOW_TELEPORT) {
        if (owner.isOnGround) b.teleportNear(blockOf(at));
    } else {
        b.mover.moveTo(blockOf(at), 1, 1.25);
        if (b.mover.state === Move.FAILED) b.followGoalAt = t + 30; // no way there right now: don't ask every half second
    }
}

/**
 * Puts a torch down when it is dark, it has one and the spot is free: following its owner through a cave leaves a
 * trail of light behind.
 * @param {import("./bubie.js").Bubie} b
 * @param {import("@minecraft/server").Vector3} fallback
 */
function leaveTorch(b, fallback) {
    if (!b.hasEnergy || b.count("minecraft:torch") <= 0) return false;
    const dim = b.e.dimension;
    /** @param {import("@minecraft/server").Vector3} pos */
    const dark = (pos) => {
        const block = blockAt(dim, pos);
        if (!block || !block.isAir) return false;
        const below = block.below();
        if (!below || classOf(below) !== C.SOLID) return false;
        return safe(() => dim.getLightLevel(pos), 15) <= 5;
    };
    const own = blockOf(b.e.location);
    const target = dark(own) ? own : dark(fallback) ? fallback : null;
    if (!target) return false;
    /** @param {string} id */
    const one = b.takeOne((id) => id === "minecraft:torch");
    if (!one) return false;
    const block = blockAt(dim, target);
    if (!block || !placeTorch(block)) {
        b.give(one);
        return false;
    }
    sound(dim, "dig.wood", { x: target.x + 0.5, y: target.y + 0.5, z: target.z + 0.5 }, 0.5, 1.1);
    b.spendEnergy(10);
    b.showMood(Face.HAPPY, 20);
    return true;
}

// ------------------------------------------------------------------------------------------------- once a second
/** @param {import("./bubie.js").Bubie} b */
export function slow(b) {
    const t = now();
    if (b.d.off) return;
    b.burnFuel();
    b.saveEnergy();
    if (b.d.xp !== b.xpSaved) {
        // experience from the ores it mined since the last look: written down, so unloading does not lose it
        b.xpSaved = b.d.xp;
        b.save();
    }
    tidyCargo(b);
    b.refreshHand();
    // a Bubie mends itself slowly; a Dummy always stands at full health
    b.healTick = (b.healTick + 1) % 5;
    if (b.healTick === 0 || b.isDummy) b.heal(b.isDummy ? HEALTH : 1);
    if (b.djPlaying && t >= b.djPlaying.until) b.playDj(); // the disc ended: from the top
    if (b.djPlaying && (!b.d.disc || !b.hasEnergy)) b.stopDj();
    watchForMonsters(b, t);
    if (b.d.mode !== Mode.STAY) vacuum(b);
    handOverXp(b);
    if (!b.watched) {
        b.ambient = 0;
        b.saver = false;
        return;
    }
    // everything below is for show: it only runs while a player is near enough to see it
    const st = b.status;
    const moving = b.mover.busy;
    if (b.djPlaying && t % 40 < 20) b.puff("minecraft:note_particle", 1, 1.3, 0.1);
    if (b.problem && t % 40 < 20) b.puff("minecraft:basic_smoke_particle", 2, 1.05, 0.15);
    b.hearsMusic = b.d.mode === Mode.STAY && st !== Status.NO_ENERGY && djNearby(b);
    environment(b, st, moving);
    fidget(b, st, moving, t);
    // the screensaver: a while with nothing to do and nothing going on
    const still = !moving && !b.working && !b.seq && t >= b.hurtUntil && t - b.lastGesture > 40 && b.ambient === 0
        && st !== Status.CHARGING && !b.dancing && b.face === Face.IDLE;
    if (still && b.playerDistSq > 3 * 3) {
        b.idleTicks += 20;
        b.saver = b.idleTicks >= b.personality.saverTicks;
    } else {
        b.idleTicks = 0;
        b.saver = false;
    }
    if (t >= b.social.nextCheck) {
        b.social.nextCheck = t + 40;
        social(b, st, t);
    }
}

/**
 * Items that ended up past the slots its drive opens go back into the cargo, or to the ground.
 * @param {import("./bubie.js").Bubie} b
 */
function tidyCargo(b) {
    const inv = b.inv;
    if (!inv) return;
    for (let i = b.cap; i < b.toolSlot; i++) {
        const stack = inv.getItem(i);
        if (!stack) continue;
        inv.setItem(i, undefined);
        b.give(stack);
    }
}

/**
 * Picks up what lies within reach: a block around it, five with a Magnet Chip.
 * @param {import("./bubie.js").Bubie} b
 */
function vacuum(b) {
    const radius = b.chipCount("magnet") > 0 ? 5 : 1;
    const l = b.e.location;
    const items = safe(() => b.e.dimension.getEntities({ type: "minecraft:item", location: l, maxDistance: radius + 0.6 }), []);
    for (const item of items) {
        if (!item.isValid) continue;
        const p = item.location;
        if (Math.abs(p.x - l.x) > radius + 0.3 || Math.abs(p.z - l.z) > radius + 0.3 || p.y - l.y > 1.4 || p.y - l.y < -0.5) continue;
        b.collect(item);
    }
}

/**
 * A Bubie that fell out of the world is brought back: to its owner, else onto its Station, else to whoever is
 * around. A Bubie does not die, so the void would never end it: without this it would fall for ever.
 * @param {import("./bubie.js").Bubie} b
 * @returns {boolean} true when it was below the world
 */
export function rescueFromVoid(b) {
    const e = b.e;
    const here = e.location, dim = e.dimension;
    const floor = safe(() => dim.heightRange.min, -64);
    if (here.y >= floor - 2) return false;
    const owner = b.ownerPlayer;
    const home = b.homeHere ? b.home : null;
    /** @type {{at: import("@minecraft/server").Vector3, dim: import("@minecraft/server").Dimension} | null} */
    let to = null;
    const ownerFloor = owner && owner.isValid ? safe(() => owner.dimension.heightRange.min, -64) : 0;
    if (owner && owner.isValid && owner.location.y >= ownerFloor) to = { at: owner.location, dim: owner.dimension };
    else if (home) to = { at: { x: home.x + 0.5, y: home.y + 1, z: home.z + 0.5 }, dim };
    else {
        const near = safe(() => dim.getPlayers({ location: here, closest: 1 })[0]);
        if (near) to = { at: near.location, dim };
    }
    if (!to) return true; // nobody and nowhere to go back to: the next look tries again
    const target = to;
    b.mover.stop();
    b.runner.reset();
    safe(() => e.teleport(target.at, { dimension: target.dim }));
    safe(() => e.clearVelocity());
    b.heal(HEALTH);
    sound(target.dim, "mob.endermen.portal", target.at, 0.3, 1.6);
    return true;
}

/**
 * The experience from the ores it mined goes to its owner when they come by.
 * @param {import("./bubie.js").Bubie} b
 */
function handOverXp(b) {
    if (!b.d.xp || b.playerDistSq > 4 * 4) return;
    const owner = b.ownerPlayer;
    if (!owner || owner.dimension.id !== b.e.dimension.id || distSq(owner.location, b.e.location) > 4 * 4) return;
    const xp = b.d.xp;
    b.d.xp = 0;
    b.save();
    safe(() => owner.addExperience(xp));
    safe(() => owner.playSound("random.orb", { volume: 0.4, pitch: 1 }));
}

/** @param {import("./bubie.js").Bubie} b */
function djNearby(b) {
    const here = b.e.location;
    for (const other of bubies.values()) {
        if (other === b || !other.djPlaying || !other.e.isValid || other.e.dimension.id !== b.e.dimension.id) continue;
        if (distSq(other.e.location, here) <= 10 * 10) return true;
    }
    return false;
}

/**
 * Rain on its screen makes it worry; a lit campfire or furnace close by makes it cosy.
 * @param {import("./bubie.js").Bubie} b
 * @param {number} st
 * @param {boolean} moving
 */
function environment(b, st, moving) {
    const calm = !b.seq && st !== Status.WORKING && st !== Status.COLLECTING && st !== Status.FLEEING
        && st !== Status.GOING_HOME && st !== Status.CHARGING && st !== Status.NO_ENERGY;
    if (!calm) {
        b.ambient = 0;
        return;
    }
    if (exposedToRain(b)) {
        b.ambient = 1;
        if (chance(3)) b.puff("minecraft:electric_spark_particle", 2, 0.98, 0.2);
        return;
    }
    b.ambient = 0;
    if (moving || !(b.d.mode === Mode.STAY || st === Status.IDLE || st === Status.DONE || st === Status.NOTHING_TO_DO || st === Status.RESTING)) return;
    const warm = nearbyWarmth(b);
    if (warm) {
        b.ambient = 2;
        b.lookAtBlock(warm);
    }
}

/** @param {import("./bubie.js").Bubie} b */
function nearbyWarmth(b) {
    const c = blockOf(b.e.location);
    const dim = b.e.dimension;
    /** @type {import("@minecraft/server").Vector3 | null} */
    let best = null;
    let bestD = Infinity;
    try {
        const found = dim.getBlocks(new BlockVolume({ x: c.x - 3, y: c.y - 1, z: c.z - 3 }, { x: c.x + 3, y: c.y + 1, z: c.z + 3 }), { includeTypes: WARM_TYPES }, true);
        for (const p of found.getBlockLocationIterator()) {
            const block = blockAt(dim, p);
            if (!block || !isLitWarmth(block.typeId)) continue;
            if (/campfire$/.test(block.typeId) && safe(() => block.permutation.getState("extinguished"), false) === true) continue;
            const d = distSq(p, c);
            if (d < bestD) {
                bestD = d;
                best = { x: p.x, y: p.y, z: p.z };
            }
        }
    } catch {
        return null;
    }
    return best;
}

/**
 * Now and then an idle Bubie fidgets, according to its Firmware.
 * @param {import("./bubie.js").Bubie} b
 * @param {number} st
 * @param {boolean} moving
 * @param {number} t
 */
function fidget(b, st, moving, t) {
    if (t - b.lastGesture < 200 || b.face !== Face.IDLE || moving || b.saver) return;
    const idle = st === Status.IDLE || st === Status.STAYING || st === Status.FOLLOWING || st === Status.NOTHING_TO_DO || st === Status.DONE;
    if (!idle) return;
    const p = b.personality.id;
    if (!chance(p === "energetic" ? 9 : p === "curious" ? 10 : 13)) return;
    let pick = Gesture.LOOK_AROUND;
    if (p === "cozy" && chance(2)) pick = Gesture.STRETCH;
    else if (p === "energetic" && chance(3)) pick = Gesture.CELEBRATE;
    b.playGesture(pick);
    if (chance(2)) b.voice("bubie.chirp_idle", 0.35);
}

// ------------------------------------------------------------------------------------------------- social
/** @param {import("./bubie.js").Bubie} b @param {number} st */
function isIdle(b, st) {
    return b.d.mode === Mode.STAY || st === Status.DONE || st === Status.NOTHING_TO_DO || st === Status.RESTING;
}

/**
 * Little gestures when there is nothing to do: a greeting when its owner comes close, a two-turn beep chat with
 * another idle Bubie, an alert for a Creeper, admiring a cat or a parrot, a glance at its Station.
 * @param {import("./bubie.js").Bubie} b
 * @param {number} st
 * @param {number} t
 */
function social(b, st, t) {
    const idle = isIdle(b, st);
    if (!idle && !(b.d.mode === Mode.FOLLOW && st === Status.FOLLOWING)) return;
    const s = b.social;
    const dim = b.e.dimension;
    const here = b.e.location;
    // a Creeper nearby: face it, ALERT eyes and a crisp radar beep
    if (st !== Status.NO_ENERGY && t - s.lastAlert >= 120) {
        const creeper = safe(() => dim.getEntities({ type: "minecraft:creeper", location: here, maxDistance: 7, closest: 1 }), [])[0];
        if (creeper) {
            s.lastAlert = t;
            lookFor(b, creeper, 35, t);
            b.showMood(Face.ALERT, 40);
            b.voice("bubie.alert", 0.65);
            return;
        }
    }
    if (!idle) return;
    // its owner came close: turn to them, a happy face and a soft chirp
    const owner = b.ownerPlayer;
    if (owner && owner.dimension.id === dim.id && t - s.lastGreet >= 400 && distSq(owner.location, here) <= 5 * 5) {
        s.lastGreet = t;
        lookFor(b, owner, 25, t);
        b.showMood(Face.HAPPY, 40);
        b.voice("bubie.chirp_happy", 0.45);
        return;
    }
    // another Bubie with nothing to do: a glance, and now and then a chat
    /** @type {import("./bubie.js").Bubie | null} */ let other = null;
    let otherD = 6 * 6;
    for (const o of bubies.values()) {
        if (o === b || o.d.off || !o.e.isValid || o.e.dimension.id !== dim.id) continue;
        if (o.status === Status.WORKING || o.status === Status.COLLECTING || o.status === Status.NO_ENERGY) continue;
        const d = distSq(o.e.location, here);
        if (d < otherD) {
            otherD = d;
            other = o;
        }
    }
    if (other) {
        lookFor(b, other.e, 45, t);
        if (t - s.lastChat >= 500 && canStartChat(b) && canStartChat(other)) {
            s.lastChat = t;
            startChat(b, other, t);
        }
        return;
    }
    // a cat or a parrot: heart eyes
    if (t - s.lastAdore >= 260) {
        const pet = safe(() => dim.getEntities({ location: here, maxDistance: 5, closest: 1, families: ["cat"] }), [])[0]
            ?? safe(() => dim.getEntities({ location: here, maxDistance: 5, closest: 1, type: "minecraft:parrot" }), [])[0];
        if (pet) {
            s.lastAdore = t;
            lookFor(b, pet, 40, t);
            b.showMood(Face.ADORE, 45);
            b.puff("minecraft:heart_particle", 1, 1.05, 0.15);
            return;
        }
    }
    // resting at its Station: a glance at home
    const home = b.home;
    if (st === Status.RESTING && home && distSq({ x: home.x + 0.5, y: home.y + 0.5, z: home.z + 0.5 }, here) <= 6 * 6) b.lookAtBlock(home);
}

/**
 * @param {import("./bubie.js").Bubie} b
 * @param {import("@minecraft/server").Entity} entity
 * @param {number} ticks
 * @param {number} t
 */
function lookFor(b, entity, ticks, t) {
    b.social.look = entity;
    b.social.lookUntil = t + ticks;
    b.saver = false;
    b.idleTicks = 0;
}

/** @param {import("./bubie.js").Bubie} b */
function canStartChat(b) {
    return !b.chat && !b.seq && !b.d.off && !b.djPlaying && b.status !== Status.NO_ENERGY;
}

/**
 * A cheerful two-turn beep conversation with another idle Bubie.
 * @param {import("./bubie.js").Bubie} b
 * @param {import("./bubie.js").Bubie} other
 * @param {number} t
 */
function startChat(b, other, t) {
    b.chat = { partner: other.id, phase: 2, at: t + 36 };
    lookFor(b, other.e, 60, t);
    b.playGesture(Gesture.CHAT_NOD);
    b.voice("bubie.chat", 0.55, 1.06);
    b.puff("minecraft:note_particle", 1, 1.1, 0.15);
    other.chat = { partner: b.id, phase: 1, at: t + 18 };
    lookFor(other, b.e, 60, t);
}

/** @param {import("./bubie.js").Bubie} b @param {number} t */
function chatStep(b, t) {
    const c = b.chat;
    if (!c) return;
    const partner = bubies.get(c.partner);
    if (!partner || !partner.e.isValid || distSq(partner.e.location, b.e.location) > 64) {
        b.chat = null;
        return;
    }
    if (c.phase === 1) {
        // the answer, in a slightly lower voice; then the shared giggle
        b.playGesture(Gesture.CHAT_NOD);
        b.voice("bubie.chat", 0.55, 0.92);
        b.puff("minecraft:note_particle", 1, 1.1, 0.15);
        c.phase = 2;
        c.at = t + 16;
        return;
    }
    b.showMood(Face.HAPPY, 35);
    b.voice("bubie.chirp_happy", 0.42);
    b.puff("minecraft:heart_particle", 1, 1.08, 0.15);
    b.chat = null;
}

// ------------------------------------------------------------------------------------------------- reactions
/** @param {import("./bubie.js").Bubie} b */
function canReactToGreeting(b) {
    const st = b.status;
    return st !== Status.WORKING && st !== Status.COLLECTING && st !== Status.FLEEING && st !== Status.GOING_HOME;
}

/**
 * Its owner crouched: two quick crouches within 7 blocks get a wave back.
 * @param {import("./bubie.js").Bubie} b @param {import("@minecraft/server").Player} player
 * @returns {boolean} whether it waved
 */
export function ownerCrouched(b, player) {
    if (b.d.off || b.seq || b.status === Status.NO_ENERGY || !canReactToGreeting(b)) return false;
    const t = now();
    const c = b.crouch;
    if (distSq(player.location, b.e.location) > 7 * 7) {
        c.count = 0;
        return false;
    }
    c.count = t - c.last <= 35 ? c.count + 1 : 1;
    c.last = t;
    if (c.count < 2 || t - c.lastWave < 60) return false;
    c.count = 0;
    c.lastWave = t;
    const at = player.location;
    b.lookAt({ x: at.x, y: at.y + 1.2, z: at.z });
    b.playGesture(Gesture.WAVE_BACK);
    b.voice("bubie.chirp_happy", 0.7);
    b.puff("minecraft:heart_particle", 3, 1.05, 0.25);
    return true;
}

/**
 * Petted by its owner (a feather, or the menu): purrs, tilts its head, pops hearts and mends a little.
 * @param {import("./bubie.js").Bubie} b @param {import("@minecraft/server").Player} player
 */
export function pet(b, player) {
    if (b.d.off || b.seq || distSq(player.location, b.e.location) > 25) return false;
    const t = now();
    if (t - b.lastPet < 25) return false;
    b.lastPet = t;
    const at = player.location;
    b.lookAt({ x: at.x, y: at.y + 1.2, z: at.z });
    b.playGesture(Gesture.PETTED);
    b.heal(b.personality.petHeal);
    b.voice("bubie.purr", 0.75, 1);
    b.puff("minecraft:heart_particle", 4, 1.05, 0.28);
    return true;
}

/** Startled by lightning close by: a hop, static on the screen and a squeak. @param {import("./bubie.js").Bubie} b */
export function startle(b) {
    if (b.d.off || b.seq || b.status === Status.NO_ENERGY) return;
    b.playGesture(Gesture.STARTLE);
    b.voice("bubie.startle", 0.7);
    b.puff("minecraft:electric_spark_particle", 5, 0.95, 0.25);
}

/**
 * Redstone from its owner's hand: straight into the battery.
 * @param {import("./bubie.js").Bubie} b @param {number} value the energy of one item
 * @returns {boolean} false when the battery is full already
 */
export function snack(b, value) {
    if (b.energy >= b.maxEnergy) return false;
    b.setEnergy(b.energy + value);
    b.saveEnergy();
    b.playGesture(Gesture.SNACK);
    b.showMood(Face.HAPPY, 45);
    b.voice("bubie.charge", 0.75);
    b.puff("minecraft:electric_spark_particle", 8, 0.75, 0.3);
    b.puff("minecraft:heart_particle", 2, 1.05, 0.2);
    return true;
}
