// Bubie for Minecraft Bedrock: the entry point. It wires the game's events to the Bubies and runs the one tick loop
// they all share (each Bubie thinks every 4 ticks and looks after itself once a second, on its own turn, so many of
// them together never land on the same tick).
import { ButtonState, CommandPermissionLevel, CustomCommandStatus, InputButton, InputMode, system, world } from "@minecraft/server";
import { onHurt, ownerCrouched, rescueFromVoid, setRaining, slow, startle, think } from "./behavior.js";
import { adopt, bubies } from "./bubie.js";
import { release, sweepClaims } from "./claims.js";
import { loadConfig } from "./config.js";
import { ENTITY, HEALTH, HEALTH_RESERVE, ITEM } from "./const.js";
import { addHit, formatDamage, streak } from "./damagelog.js";
import { balloon, camActive, clearViews, forgetPlayer, say, stopCam, tickHud } from "./hud.js";
import {
    clearClipboard, clipboardOnBlock, heldItem, isCreative, linkTracker, makeBubieItem, placeBubie, readLink, useItemOn,
} from "./items.js";
import { grant } from "./journal.js";
import { isPlain, setPlain } from "./plain.js";
import { flushRegistry, forget, report } from "./registry.js";
import { runScheduler } from "./sched.js";
import { dismantle, ensureStation, stationPlaced, tickStations, trackCore } from "./station.js";
import { openBubieMenu } from "./menu.js";
import { configForm, journalMenu, moreMenu, openStationMenu, openTracker } from "./ui.js";
import { distSq, now, safe, sound, text, tr } from "./util.js";

/** @typedef {import("@minecraft/server").Player} Player */

/** The players online, refreshed once a second. @type {Player[]} */
let players = [];
/** When each player last tapped something of ours: one tap, one action. @type {Map<string, number>} */
const lastTap = new Map();
/** When the game itself last opened a Station's storage for them. @type {Map<string, number>} */
const lastStorage = new Map();
let errors = 0;

/** @param {string} where @param {any} err */
function complain(where, err) {
    if (errors++ < 8) console.warn("[Bubie] " + where + ": " + err + (err && err.stack ? "\n" + err.stack : ""));
}

/** True when this tap should be acted on (holding the button down repeats the event). @param {Player} player */
function firstTap(player) {
    const t = now();
    const last = lastTap.get(player.id) ?? -100;
    lastTap.set(player.id, t);
    return t - last >= 6;
}

// ------------------------------------------------------------------------------------------------- the tick loop
function tick() {
    const t = now();
    if (t % 20 === 0 || players.length === 0) players = safe(() => world.getAllPlayers(), []);
    for (const [id, b] of bubies) {
        const e = b.e;
        if (!e.isValid) {
            bubies.delete(id); // unloaded with its chunk (it comes back with it), or gone
            continue;
        }
        try {
            if (b.seq) b.stepSeq();
            const k = t + b.phase;
            if (k % 20 === 0 && rescueFromVoid(b)) continue; // on or off, it does not stay below the world
            if (b.d.off) {
                if (k % 200 === 0) report(b);
                continue;
            }
            b.mover.tick();
            if (k % 4 === 0) think(b, 4);
            if (k % 20 === 0) {
                // how far the nearest player is: sounds, particles and gestures are only made for an audience
                let near = Infinity;
                const l = e.location, dim = e.dimension.id;
                for (const p of players) {
                    if (!p.isValid || p.dimension.id !== dim) continue;
                    const d = distSq(p.location, l);
                    if (d < near) near = d;
                }
                b.playerDistSq = near;
                slow(b);
                balloon(b);
                if (k % 40 === 0) report(b);
            }
        } catch (err) {
            complain("tick", err);
        }
    }
    try {
        tickStations();
        runScheduler();
        tickHud(players);
        if (t % 100 === 0) {
            flushRegistry();
            sweepClaims();
        }
    } catch (err) {
        complain("world tick", err);
    }
}

/** @param {import("@minecraft/server").Entity} entity */
function meet(entity) {
    try {
        if (!entity.isValid) return;
        if (entity.typeId === ENTITY.BUBIE) adopt(entity);
        else if (entity.typeId === ENTITY.CORE) trackCore(entity);
    } catch (err) {
        complain("meet", err);
    }
}

// ------------------------------------------------------------------------------------------------- taps
/** @param {Player} player @param {import("@minecraft/server").Entity} entity */
function bubieTapped(player, entity) {
    if (!entity.isValid || !player.isValid) return;
    const b = adopt(entity);
    if (!b.owner) b.setOwner(player); // one that was summoned: it takes to whoever finds it
    if (!b.canCommand(player)) return say(player, tr("bubie.message.not_yours"));
    if (b.seq) return;
    if (useItemOn(b, player, heldItem(player), say, grant)) return;
    openBubieMenu(player, b).catch((err) => complain("menu", err));
}

/**
 * A tap on a Station's core that is ours to answer: an item of ours does its thing, anything else opens the menu.
 * @param {Player} player @param {import("@minecraft/server").Entity} target
 */
function stationTapped(player, target) {
    if (!target.isValid || !player.isValid) return;
    const held = heldItem(player)?.typeId;
    const s = trackCore(target);
    const block = safe(() => target.dimension.getBlock(s.pos));
    if (held === ITEM.CLIPBOARD && block) clipboardOnBlock(player, block, say);
    else if (held === ITEM.TRACKER) linkTracker(player, target.dimension.id, s.pos, say);
    else if (held === ITEM.BUBIE && block) {
        const msg = placeBubie(player, block, "Up");
        if (msg) say(player, msg);
        else grant(player, "root");
    } else openStationMenu(player, s).catch((err) => complain("station menu", err));
}

world.beforeEvents.playerInteractWithEntity.subscribe((ev) => {
    const target = ev.target, player = ev.player;
    const type = target.typeId;
    if (type === ENTITY.BUBIE) {
        const b = bubies.get(target.id);
        const mine = !!b && b.canCommand(player);
        const held = ev.itemStack?.typeId;
        if (mine && held === "minecraft:name_tag") return; // named the usual way
        const more = mine && player.isSneaking && held !== ITEM.CLIPBOARD;
        ev.cancel = true;
        if (!firstTap(player)) return;
        system.run(() => {
            try {
                if (more && b && b.e.isValid && !b.seq) moreMenu(player, b).catch((err) => complain("more", err));
                else bubieTapped(player, target);
            } catch (err) {
                complain("tap", err);
            }
        });
    } else if (type === ENTITY.CORE) {
        const held = ev.itemStack?.typeId;
        const special = held === ITEM.CLIPBOARD || held === ITEM.TRACKER || held === ITEM.BUBIE;
        if (!special && !player.isSneaking) {
            lastStorage.set(player.id, now());
            return; // the game opens the Station's storage
        }
        ev.cancel = true;
        if (!firstTap(player)) return;
        system.run(() => {
            try {
                stationTapped(player, target);
            } catch (err) {
                complain("station tap", err);
            }
        });
    }
});

world.beforeEvents.playerInteractWithBlock.subscribe((ev) => {
    const held = ev.itemStack?.typeId;
    const block = ev.block, player = ev.player;
    const ours = held === ITEM.BUBIE || held === ITEM.CLIPBOARD || held === ITEM.TRACKER;
    // a Station block without its core (moved by a piston, say): the tap gives it one and opens its menu
    const bareStation = !ours && block.typeId === ITEM.STATION;
    if (!ours && !bareStation) return;
    ev.cancel = true;
    if (!ev.isFirstEvent || !firstTap(player)) return;
    const face = String(ev.blockFace);
    system.run(() => {
        try {
            if (!player.isValid || !block.isValid) return;
            if (held === ITEM.BUBIE) {
                const msg = placeBubie(player, block, face);
                if (msg) say(player, msg);
                else grant(player, "root");
            } else if (held === ITEM.CLIPBOARD) {
                clipboardOnBlock(player, block, say);
            } else if (held === ITEM.TRACKER && block.typeId !== ITEM.STATION) {
                // a tap on any block with the Wireless Station is the same as using it in the air
                openTracker(player, readLink(heldItem(player))).catch((err) => complain("tracker", err));
            } else {
                const s = ensureStation(block.dimension, block.location);
                if (!s) return;
                if (held === ITEM.TRACKER) linkTracker(player, block.dimension.id, s.pos, say);
                else openStationMenu(player, s).catch((err) => complain("station menu", err));
            }
        } catch (err) {
            complain("block tap", err);
        }
    });
});

world.afterEvents.itemUse.subscribe((ev) => {
    const player = ev.source;
    const id = ev.itemStack?.typeId;
    if (id !== ITEM.TRACKER && id !== ITEM.CLIPBOARD) return;
    if (now() - (lastTap.get(player.id) ?? -100) < 4) return; // that use was a tap on a block or a Bubie
    try {
        if (id === ITEM.TRACKER) openTracker(player, readLink(heldItem(player))).catch((err) => complain("tracker", err));
        else if (player.isSneaking) clearClipboard(player, say);
    } catch (err) {
        complain("item use", err);
    }
});

world.afterEvents.playerPlaceBlock.subscribe((ev) => {
    if (ev.block.typeId !== ITEM.STATION) return;
    try {
        stationPlaced(ev.player, ev.block);
    } catch (err) {
        complain("station placed", err);
    }
});

// ------------------------------------------------------------------------------------------------- hits
world.afterEvents.entityHurt.subscribe((ev) => {
    const e = ev.hurtEntity;
    if (e.typeId !== ENTITY.BUBIE || !e.isValid) return;
    const b = bubies.get(e.id);
    if (!b || b.d.off) return;
    try {
        const attacker = ev.damageSource.damagingEntity;
        const health = e.getComponent("minecraft:health");
        // a hit that went through its own 20 and the whole reserve at once: entityDie folds it into its item
        if (health && health.currentValue <= 0) return;
        if (String(ev.damageSource.cause) === "void" && rescueFromVoid(b)) return;
        if (b.isDummy) {
            // a Dummy takes the hit, logs it and keeps all its health
            b.heal(HEALTH);
            const isPlayer = !!attacker && attacker.typeId === "minecraft:player";
            const player = isPlayer ? /** @type {Player} */ (attacker) : undefined;
            const weapon = player ? heldItem(player)?.typeId : undefined;
            addHit(b.hits, {
                time: now(), attacker: player ? player.name : attacker ? attacker.typeId.replace(/^minecraft:/, "") : "",
                weapon: weapon ? weapon.replace(/^minecraft:/, "") : "", type: String(ev.damageSource.cause), amount: Math.max(0, ev.damage),
            });
            b.hurtUntil = now() + 6;
            if (player) {
                const st = streak(b.hits, now());
                say(player, tr("bubie.dummy.hit", formatDamage(Math.max(0, ev.damage)), formatDamage(st.total), formatDamage(st.dps)));
            }
            return;
        }
        onHurt(b, attacker);
        // it never dies: with its own 20 gone (the reserve untouched or not) it powers down where it stands
        if (health && health.currentValue <= HEALTH_RESERVE + 0.01) b.shutDown();
    } catch (err) {
        complain("hurt", err);
    }
});

world.afterEvents.entityHitEntity.subscribe((ev) => {
    const hit = ev.hitEntity, by = ev.damagingEntity;
    if (!hit || hit.typeId !== ENTITY.CORE || !by || by.typeId !== "minecraft:player") return;
    try {
        const player = /** @type {Player} */ (by);
        const mode = safe(() => player.inputInfo.lastInputModeUsed);
        if (mode !== InputMode.KeyboardAndMouse && mode !== InputMode.Gamepad) {
            // on a touch screen a tap on an entity IS a hit: it opens the Station, and only its menu picks it up
            if (firstTap(player) && now() - (lastStorage.get(player.id) ?? -100) >= 6) stationTapped(player, hit);
            return;
        }
        const creative = isCreative(player);
        // a Station is picked up with a pickaxe (its core takes the hit in place of the block)
        if (!creative && !/_pickaxe$/.test(heldItem(player)?.typeId ?? "")) return say(player, tr("bubie.be.station.need_pickaxe"));
        dismantle(trackCore(hit), true, !creative);
    } catch (err) {
        complain("station hit", err);
    }
});

world.afterEvents.entityDie.subscribe((ev) => {
    const e = ev.deadEntity;
    if (!e || e.typeId !== ENTITY.BUBIE) return;
    const b = bubies.get(e.id);
    if (!b) return;
    bubies.delete(e.id);
    // A Bubie switches itself off with a whole reserve of health left, and switched off nothing hurts it, so this
    // should only happen to /kill. Even then it is not lost: it folds into its item where it stood (its cargo
    // drops beside it, as any mob's does).
    try {
        const at = e.location;
        e.dimension.spawnItem(makeBubieItem(b), at);
        sound(e.dimension, "bubie.shutdown", at, 0.8, 1);
    } catch (err) {
        complain("die", err);
    }
    safe(() => forget(b.owner, b.uid));
    safe(() => release(e.dimension.id, b.id));
});

// ------------------------------------------------------------------------------------------------- the world
world.afterEvents.entitySpawn.subscribe((ev) => {
    const e = ev.entity;
    if (!e || !e.isValid) return;
    if (e.typeId === "minecraft:lightning_bolt") {
        // thunder close by makes them jump
        const at = e.location, dim = e.dimension.id;
        for (const b of bubies.values()) {
            if (b.e.isValid && b.e.dimension.id === dim && distSq(b.e.location, at) <= 24 * 24) safe(() => startle(b));
        }
        return;
    }
    meet(e);
});

world.afterEvents.entityLoad.subscribe((ev) => meet(ev.entity));

world.afterEvents.weatherChange.subscribe((ev) => {
    const id = String(ev.dimension);
    setRaining(id.includes(":") ? id : "minecraft:" + id, String(ev.newWeather) !== "Clear");
});

world.afterEvents.playerButtonInput.subscribe((ev) => {
    if (ev.newButtonState !== ButtonState.Pressed) return;
    const player = ev.player;
    if (camActive(player) && (ev.button === InputButton.Sneak || ev.button === InputButton.Jump)) {
        stopCam(player);
        return;
    }
    if (ev.button !== InputButton.Sneak) return;
    // two quick crouches near one of your Bubies: it waves back
    for (const b of bubies.values()) {
        if (b.owner !== player.id || !b.e.isValid || b.e.dimension.id !== player.dimension.id) continue;
        if (safe(() => ownerCrouched(b, player), false)) grant(player, "shift_friends");
    }
});

// Joining, respawning, changing dimension: whatever camera was showing, the player gets their own eyes back.
world.afterEvents.playerSpawn.subscribe((ev) => {
    safe(() => clearViews(ev.player));
});

world.afterEvents.playerLeave.subscribe((ev) => {
    forgetPlayer(ev.playerId);
    lastTap.delete(ev.playerId);
    lastStorage.delete(ev.playerId);
    players = players.filter((p) => p.isValid && p.id !== ev.playerId);
});

// ------------------------------------------------------------------------------------------------- start
system.beforeEvents.startup.subscribe((ev) => {
    /**
     * @param {import("@minecraft/server").CustomCommandOrigin} origin
     * @param {(player: Player) => Promise<void>} open
     */
    const forPlayer = (origin, open) => {
        const source = origin.sourceEntity;
        if (!source || source.typeId !== "minecraft:player") return { status: CustomCommandStatus.Failure, message: "Bubie: only a player can open this." };
        const player = /** @type {Player} */ (source);
        system.run(() => open(player).catch((err) => complain("command", err)));
        return { status: CustomCommandStatus.Success };
    };
    ev.customCommandRegistry.registerCommand(
        { name: "bubie:config", description: "Bubie: world settings (operators)", permissionLevel: CommandPermissionLevel.GameDirectors, cheatsRequired: false },
        (origin) => forPlayer(origin, (player) => configForm(player)),
    );
    ev.customCommandRegistry.registerCommand(
        { name: "bubie:journal", description: "Bubie: your journal", permissionLevel: CommandPermissionLevel.Any, cheatsRequired: false },
        (origin) => forPlayer(origin, (player) => journalMenu(player)),
    );
    ev.customCommandRegistry.registerCommand(
        { name: "bubie:menu", description: "Bubie: simple menu on or off", permissionLevel: CommandPermissionLevel.Any, cheatsRequired: false },
        (origin) => forPlayer(origin, async (player) => {
            setPlain(player, !isPlain(player));
            say(player, text(tr("bubie.m.l.plain"), isPlain(player) ? ": §aON" : ": §cOFF"));
        }),
    );
});

world.afterEvents.worldLoad.subscribe(() => {
    loadConfig();
    // the Bubies and Stations already in the world when the scripts start (after /reload, say)
    for (const id of ["minecraft:overworld", "minecraft:nether", "minecraft:the_end"]) {
        const dim = safe(() => world.getDimension(id));
        if (!dim) continue;
        for (const e of safe(() => dim.getEntities({ type: ENTITY.BUBIE }), [])) meet(e);
        for (const e of safe(() => dim.getEntities({ type: ENTITY.CORE }), [])) meet(e);
    }
    // nobody starts out looking through a camera left over from before the scripts were (re)loaded
    for (const p of safe(() => world.getAllPlayers(), [])) safe(() => clearViews(p));
    system.runInterval(tick, 1);
});


