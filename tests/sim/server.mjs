// A small stand-in for @minecraft/server, enough of the game for the Bubie scripts to run in Node: a block world,
// entities that fall and collide, containers, items, events and a tick clock. The tests load the real scripts against
// it and play whole scenes (a Lumberjack clearing a grove, thirty Bubies in one quarry...).
//
// It is strict on purpose: touching a member the game's API objects do not have here is recorded in sim.problems,
// and so is changing the world from inside a "before" event, an entity property outside the range the behavior pack
// declares, an animation, sound or particle the packs do not define, or text without a line in the language file.
import { readFileSync, readdirSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { C, classOfType } from "../../packs/Bubie_BP/scripts/blocks.js";

const ROOT = join(dirname(fileURLToPath(import.meta.url)), "..", "..");
const json = (...p) => JSON.parse(readFileSync(join(ROOT, ...p), "utf8"));

// ------------------------------------------------------------------------------------------------- what the packs define
const ENTITY_DEFS = {};
for (const f of readdirSync(join(ROOT, "packs/Bubie_BP/entities"))) {
    const e = json("packs/Bubie_BP/entities", f)["minecraft:entity"];
    ENTITY_DEFS[e.description.identifier] = e;
}
const ITEM_DEFS = {};
for (const f of readdirSync(join(ROOT, "packs/Bubie_BP/items"))) {
    const it = json("packs/Bubie_BP/items", f)["minecraft:item"];
    ITEM_DEFS[it.description.identifier] = it.components;
}
const ANIMATIONS = new Set(Object.keys(json("packs/Bubie_RP/animations/bubie.animation.json").animations));
const SOUNDS = new Set(Object.keys(json("packs/Bubie_RP/sounds/sound_definitions.json").sound_definitions));
const PARTICLES = new Set();
try {
    for (const f of readdirSync(join(ROOT, "packs/Bubie_RP/particles"))) PARTICLES.add(json("packs/Bubie_RP/particles", f).particle_effect.description.identifier);
} catch {
    // not built yet
}
const LANG = new Set();
try {
    for (const line of readFileSync(join(ROOT, "packs/Bubie_RP/texts/en_US.lang"), "utf8").split("\n")) {
        const i = line.indexOf("=");
        if (i > 0) LANG.add(line.slice(0, i));
    }
} catch {
    // not built yet
}
const VANILLA_BLOCKS = [...new Set([...readFileSync(join(ROOT, "node_modules/@minecraft/vanilla-data/lib/mojang-block.d.ts"), "utf8")
    .matchAll(/= "(minecraft:[a-z0-9_]+)"/g)].map((m) => m[1]))];
const VANILLA_ITEMS = new Set([...readFileSync(join(ROOT, "node_modules/@minecraft/vanilla-data/lib/mojang-item.d.ts"), "utf8")
    .matchAll(/= "(minecraft:[a-z0-9_]+)"/g)].map((m) => m[1]));
const KNOWN_VANILLA_SOUNDS = /^(dig|hit)\.(wood|stone|grass|gravel|sand|snow|cloth)$|^random\.(break|door_open|door_close|chestopen|chestclosed|pop|eat|orb|levelup)$|^mob\.(endermen\.portal|sheep\.shear|cow\.milk)$|^block\.(sweet_berry_bush\.pick|barrel\.(open|close)|copper_chest\.((weathered|oxidized)\.)?(open|closed))$|^item\.book\.page_turn$|^record\.[a-z0-9_]+$/;
const KNOWN_VANILLA_PARTICLES = new Set(["minecraft:heart_particle", "minecraft:electric_spark_particle", "minecraft:basic_smoke_particle", "minecraft:note_particle"]);

// ------------------------------------------------------------------------------------------------- strictness
export const sim = {
    /** Everything that would be an error in the game, as text. */
    problems: [],
    restricted: false,
    early: true,
    tick: 0,
    /** true plays a game that does not honour the `min` of minecraft:health (what the official docs leave open) */
    ignoreMinHealth: false,
    played: { sounds: new Set(), particles: new Set(), animations: new Set(), text: new Set(), commands: [] },
    /** @type {(player: any, form: any) => any} */
    onForm: null,
    forms: [],
    opened: [],
    light: 15,
    /** @type {((x: number, z: number) => boolean) | null} which columns are loaded (all of them when null) */
    loaded: null,
    /** How often the scripts asked the game for something expensive, and how long the scripts themselves ran (ms). */
    stats: { getBlocks: 0, getBlock: 0, getEntities: 0, apiMs: 0, scriptMs: 0 },
};

function problem(text) {
    if (sim.problems.length < 200) sim.problems.push(text);
}

const PASS = new Set(["then", "toJSON", "constructor", "inspect", "nodeType", "asymmetricMatch", "$$typeof", "catch"]);
/** The object, but reading a member it does not have is a recorded problem (and throws, as the game would). */
function strict(target, name) {
    return new Proxy(target, {
        get(t, prop, receiver) {
            if (typeof prop === "symbol" || prop in t || PASS.has(prop)) return Reflect.get(t, prop, receiver);
            problem(`${name}.${String(prop)} does not exist`);
            throw new TypeError(`sim: ${name}.${String(prop)} does not exist`);
        },
        set(t, prop, value, receiver) {
            if (!(prop in t) && !t._open && !String(prop).startsWith("_")) {
                problem(`${name}.${String(prop)} cannot be set`);
                throw new TypeError(`sim: ${name}.${String(prop)} cannot be set`);
            }
            return Reflect.set(t, prop, value, receiver);
        },
    });
}

/** While the scripts are still loading, the game refuses nearly everything but subscribing to events. */
function notEarly(what) {
    if (sim.early) {
        problem(`${what} used while the scripts are loading (before the world is ready)`);
        throw new Error(`sim: ${what} is not available yet`);
    }
}

function mutating(what) {
    if (sim.restricted) {
        problem(`${what} called inside a before event`);
        throw new Error(`sim: ${what} is not allowed in a before event`);
    }
}

/** Checks a RawMessage the way the game reads it, and notes every translation key it shows. */
export function checkText(msg, where) {
    if (typeof msg === "string") return;
    if (msg === null || typeof msg !== "object") return problem(`${where}: text is ${msg}`);
    for (const k of Object.keys(msg)) if (!["text", "translate", "with", "rawtext", "score", "selector"].includes(k)) problem(`${where}: unknown text field ${k}`);
    if (msg.text !== undefined && typeof msg.text !== "string") problem(`${where}: text is not a string (${typeof msg.text})`);
    if (msg.translate !== undefined) {
        if (typeof msg.translate !== "string") problem(`${where}: translate is not a string`);
        else {
            sim.played.text.add(msg.translate);
            if (LANG.size && !LANG.has(msg.translate) && !/^(item|tile|entity)\.minecraft|^item\.[a-z_]+\.name$|^tile\./.test(msg.translate)) problem(`${where}: no text for "${msg.translate}"`);
        }
    }
    if (msg.with !== undefined) {
        if (Array.isArray(msg.with)) {
            for (const w of msg.with) if (typeof w !== "string") problem(`${where}: "with" holds a ${typeof w}, not a string`);
        } else checkText(msg.with, where);
    }
    if (msg.rawtext !== undefined) {
        if (!Array.isArray(msg.rawtext)) problem(`${where}: rawtext is not a list`);
        else for (const part of msg.rawtext) checkText(part, where);
    }
}

// ------------------------------------------------------------------------------------------------- enums
export const EquipmentSlot = { Mainhand: "Mainhand", Offhand: "Offhand", Head: "Head" };
export const EasingType = { Linear: "Linear" };
export const ButtonState = { Pressed: "Pressed", Released: "Released" };
export const InputButton = { Jump: "Jump", Sneak: "Sneak" };
export const CommandPermissionLevel = { Any: 0, GameDirectors: 1, Admin: 2, Host: 3, Owner: 4 };
export const CustomCommandStatus = { Success: 0, Failure: 1 };

// ------------------------------------------------------------------------------------------------- items
const TOOL_USES = { wooden: 59, golden: 32, stone: 131, copper: 190, iron: 250, diamond: 1561, netherite: 2031 };

function maxStack(typeId) {
    const def = ITEM_DEFS[typeId];
    if (def) return def["minecraft:max_stack_size"] ?? 64;
    if (/_(pickaxe|axe|shovel|hoe|sword)$|^minecraft:(shears|music_disc_.*|milk_bucket|mushroom_stew|trident|mace|bow)$/.test(typeId)) return 1;
    if (/^minecraft:(bucket|snowball|egg|ender_pearl|.*_sign)$/.test(typeId)) return 16;
    return 64;
}

export class ItemStack {
    constructor(typeId, amount = 1) {
        notEarly("new ItemStack");
        if (typeof typeId !== "string") throw new TypeError("sim: ItemStack needs a type id");
        if (!typeId.includes(":")) typeId = "minecraft:" + typeId;
        const block = typeId === "bubie:bubie_station" || VANILLA_BLOCKS.includes(typeId);
        if (!ITEM_DEFS[typeId] && !VANILLA_ITEMS.has(typeId) && !block) {
            problem(`ItemStack: no such item ${typeId}`);
            throw new Error("sim: no such item " + typeId);
        }
        this.typeId = typeId;
        this.maxAmount = maxStack(typeId);
        this._amount = 1;
        this.nameTag = undefined;
        this._lore = [];
        this._props = new Map();
        this._damage = 0;
        this.lockMode = "none";
        const self = strict(this, "ItemStack");
        self.amount = amount;
        return self;
    }

    get amount() { return this._amount; }
    set amount(n) {
        if (!Number.isInteger(n) || n < 1 || n > this.maxAmount) {
            problem(`ItemStack(${this.typeId}).amount = ${n} (max ${this.maxAmount})`);
            throw new RangeError(`sim: amount ${n} out of range for ${this.typeId}`);
        }
        this._amount = n;
    }

    get isStackable() { return this.maxAmount > 1; }
    get localizationKey() { return "item." + this.typeId.replace("minecraft:", "") + ".name"; }

    clone() {
        const c = new ItemStack(this.typeId, this._amount);
        c.nameTag = this.nameTag;
        c._lore = [...this._lore];
        c._props = new Map(this._props);
        c._damage = this._damage;
        c.lockMode = this.lockMode;
        return c;
    }

    isStackableWith(other) {
        return other.typeId === this.typeId && this.maxAmount > 1 && other.nameTag === this.nameTag && this._props.size === 0 && other._props.size === 0;
    }

    getComponent(id) {
        if (id === "minecraft:durability") {
            const m = /^minecraft:(wooden|golden|stone|copper|iron|diamond|netherite)_/.exec(this.typeId);
            const max = m ? TOOL_USES[m[1]] : this.typeId === "minecraft:shears" ? 238 : 0;
            if (!max) return undefined;
            const stack = this;
            return strict({
                maxDurability: max,
                get damage() { return stack._damage; },
                set damage(v) {
                    if (v < 0 || v > max) throw new RangeError("sim: durability damage out of range");
                    stack._damage = v;
                },
            }, "ItemDurabilityComponent");
        }
        if (id === "minecraft:enchantable") return strict({ getEnchantment: () => undefined }, "ItemEnchantableComponent");
        return undefined;
    }

    setDynamicProperty(key, value) {
        if (this.maxAmount > 1) {
            problem(`setDynamicProperty on stackable item ${this.typeId}`);
            throw new Error("sim: dynamic properties need a non-stackable item");
        }
        if (value === undefined) this._props.delete(key);
        else this._props.set(key, value);
    }

    getDynamicProperty(key) { return this._props.get(key); }
    setLore(lore) {
        if (lore && (lore.length > 20 || lore.some((l) => typeof l !== "string" || l.length > 50))) problem("setLore: too many or too long lines");
        this._lore = lore ? [...lore] : [];
    }
    getLore() { return [...this._lore]; }
}

export class Container {
    constructor(size) {
        this.size = size;
        this._slots = new Array(size).fill(undefined);
        this.isValid = true;
        return strict(this, "Container");
    }

    _check(slot) {
        if (!Number.isInteger(slot) || slot < 0 || slot >= this.size) {
            problem(`Container slot ${slot} of ${this.size}`);
            throw new RangeError("sim: container slot out of range");
        }
    }

    get emptySlotsCount() { return this._slots.filter((s) => !s).length; }
    getItem(slot) {
        this._check(slot);
        return this._slots[slot]?.clone();
    }
    setItem(slot, stack) {
        mutating("Container.setItem");
        this._check(slot);
        if (stack !== undefined && !(stack instanceof ItemStack)) {
            problem("Container.setItem: not an ItemStack");
            throw new TypeError("sim: not an ItemStack");
        }
        this._slots[slot] = stack ? stack.clone() : undefined;
    }
    addItem(stack) {
        mutating("Container.addItem");
        let left = stack.amount;
        if (stack.maxAmount > 1) {
            for (const s of this._slots) {
                if (!s || left <= 0 || !s.isStackableWith(stack) || s.amount >= s.maxAmount) continue;
                const add = Math.min(left, s.maxAmount - s.amount);
                s._amount += add;
                left -= add;
            }
        }
        for (let i = 0; i < this.size && left > 0; i++) {
            if (this._slots[i]) continue;
            const put = stack.clone();
            put._amount = Math.min(left, stack.maxAmount);
            this._slots[i] = put;
            left -= put._amount;
        }
        if (left <= 0) return undefined;
        const rest = stack.clone();
        rest._amount = left;
        return rest;
    }
    swapItems(slot, otherSlot, other) {
        mutating("Container.swapItems");
        this._check(slot);
        other._check(otherSlot);
        const a = this._slots[slot];
        this._slots[slot] = other._slots[otherSlot];
        other._slots[otherSlot] = a;
    }
    count(typeId) { return this._slots.reduce((n, s) => n + (s && s.typeId === typeId ? s.amount : 0), 0); }
    total() { return this._slots.reduce((n, s) => n + (s ? s.amount : 0), 0); }
}

// ------------------------------------------------------------------------------------------------- blocks
const CONTAINER_SIZE = { "minecraft:chest": 27, "minecraft:trapped_chest": 27, "minecraft:barrel": 27, "minecraft:hopper": 5,
    "minecraft:furnace": 3, "minecraft:lit_furnace": 3, "minecraft:blast_furnace": 3, "minecraft:smoker": 3, "minecraft:dropper": 9,
    "minecraft:dispenser": 9 };
const AIR = "minecraft:air";
const key = (x, y, z) => x + "," + y + "," + z;

export class BlockPermutation {
    constructor(typeId, states = {}) {
        this.type = { id: typeId };
        this._states = { ...states };
        return strict(this, "BlockPermutation");
    }
    static resolve(typeId, states = {}) {
        notEarly("BlockPermutation.resolve");
        if (!VANILLA_BLOCKS.includes(typeId) && typeId !== "bubie:bubie_station") {
            problem(`BlockPermutation.resolve: no such block ${typeId}`);
            throw new Error("sim: no such block " + typeId);
        }
        return new BlockPermutation(typeId, states);
    }
    getState(name) { return this._states[name]; }
    getAllStates() { return { ...this._states }; }
    withState(name, value) {
        return new BlockPermutation(this.type.id, { ...this._states, [name]: value });
    }
    matches(typeId, states) {
        if (typeId !== this.type.id) return false;
        for (const [k, v] of Object.entries(states ?? {})) if (this._states[k] !== v) return false;
        return true;
    }
}

export class BlockVolume {
    constructor(from, to) {
        this.from = { ...from };
        this.to = { ...to };
    }
}

export const BlockTypes = {
    getAll() {
        notEarly("BlockTypes.getAll");
        return VANILLA_BLOCKS.map((id) => ({ id }));
    },
};

class Block {
    constructor(dim, x, y, z) {
        this.dimension = dim;
        this.x = x;
        this.y = y;
        this.z = z;
        this.isValid = true;
        return strict(this, "Block");
    }
    get location() { return { x: this.x, y: this.y, z: this.z }; }
    get _cell() { return this.dimension._get(this.x, this.y, this.z); }
    get typeId() { return this._cell.type; }
    get isAir() { return this.typeId === AIR; }
    get isLiquid() { return /^minecraft:(flowing_)?(water|lava)$/.test(this.typeId); }
    get permutation() { return new BlockPermutation(this._cell.type, this._cell.states); }
    setPermutation(perm) {
        mutating("Block.setPermutation");
        this.dimension._set(this.x, this.y, this.z, perm.type.id, perm._states);
    }
    setType(typeId) {
        mutating("Block.setType");
        if (!VANILLA_BLOCKS.includes(typeId) && typeId !== "bubie:bubie_station") {
            problem(`Block.setType: no such block ${typeId}`);
            throw new Error("sim: no such block " + typeId);
        }
        this.dimension._set(this.x, this.y, this.z, typeId, {});
    }
    above(n = 1) { return this.dimension.getBlock({ x: this.x, y: this.y + n, z: this.z }); }
    below(n = 1) { return this.dimension.getBlock({ x: this.x, y: this.y - n, z: this.z }); }
    getComponent(id) {
        if (id !== "minecraft:inventory") return undefined;
        const size = CONTAINER_SIZE[this.typeId];
        if (!size) return undefined;
        return strict({ container: this.dimension._container(this.x, this.y, this.z, size) }, "BlockInventoryComponent");
    }
    getItemStack(amount = 1) { return new ItemStack(this.typeId, amount); }
}

// ------------------------------------------------------------------------------------------------- loot
function lootFor(typeId, states, tool) {
    const pick = !!tool && /_pickaxe$/.test(tool.typeId);
    const n = typeId.replace("minecraft:", "");
    const one = (id, count = 1) => [new ItemStack(id, count)];
    if (/^(stone)$/.test(n)) return pick ? one("minecraft:cobblestone") : [];
    if (n === "deepslate") return pick ? one("minecraft:cobbled_deepslate") : [];
    if (/_ore$/.test(n)) {
        if (!pick) return [];
        const m = { coal_ore: "coal", iron_ore: "raw_iron", copper_ore: "raw_copper", gold_ore: "raw_gold", diamond_ore: "diamond",
            redstone_ore: "redstone", lit_redstone_ore: "redstone", lapis_ore: "lapis_lazuli", emerald_ore: "emerald" }[n.replace("deepslate_", "")];
        return m ? one("minecraft:" + m, m === "redstone" ? 4 : 1) : one(typeId);
    }
    if (/_leaves$/.test(n)) return Math.random() < 0.3 ? one("minecraft:" + n.replace("_leaves", "_sapling")) : [];
    if (n === "wheat") return states.growth >= 7 ? [new ItemStack("minecraft:wheat", 1), new ItemStack("minecraft:wheat_seeds", 2)] : one("minecraft:wheat_seeds");
    if (n === "carrots") return one("minecraft:carrot", states.growth >= 7 ? 3 : 1);
    if (n === "potatoes") return one("minecraft:potato", states.growth >= 7 ? 3 : 1);
    if (n === "beetroot") return states.growth >= 7 ? [new ItemStack("minecraft:beetroot", 1), new ItemStack("minecraft:beetroot_seeds", 2)] : one("minecraft:beetroot_seeds");
    if (n === "reeds") return one("minecraft:sugar_cane");
    if (n === "grass_block" || n === "farmland" || n === "grass_path") return one("minecraft:dirt");
    if (n === "melon_block") return one("minecraft:melon_slice", 4);
    if (n === "gravel") return one("minecraft:gravel");
    if (/^(short_grass|tall_grass|fern|torch|air)$/.test(n)) return [];
    return one(typeId);
}

// ------------------------------------------------------------------------------------------------- entities
const FAMILIES = {
    "bubie:bubie": ["bubie", "mob"], "bubie:station_core": ["bubie_station", "inanimate"], "minecraft:player": ["player"],
    "minecraft:zombie": ["zombie", "undead", "monster", "mob"], "minecraft:skeleton": ["skeleton", "undead", "monster", "mob"],
    "minecraft:creeper": ["creeper", "monster", "mob"], "minecraft:cat": ["cat", "mob"], "minecraft:sheep": ["sheep", "mob"],
    "minecraft:cow": ["cow", "mob"], "minecraft:chicken": ["chicken", "mob"], "minecraft:pig": ["pig", "mob"],
};
let nextId = 1;

export class Entity {
    constructor(dim, typeId, location) {
        this.typeId = typeId;
        this.id = String(-(4294967296 + nextId++));
        this.dimension = dim;
        this._loc = { ...location };
        this._vel = { x: 0, y: 0, z: 0 };
        this._rot = { x: 0, y: 0 };
        this.isValid = true;
        this.isOnGround = false;
        this.isSneaking = false;
        this.nameTag = "";
        this._props = new Map();
        this._properties = {};
        this._groups = new Set();
        this._def = ENTITY_DEFS[typeId];
        this._tags = new Set();
        this._open = typeId === "minecraft:player"; // the Player constructor still has fields to add
        const comps = this._def?.components ?? {};
        const box = comps["minecraft:collision_box"] ?? { width: 0.6, height: typeId === "minecraft:item" ? 0.25 : 1.8 };
        this._w = box.width;
        this._h = box.height;
        this._physics = this._def ? "minecraft:physics" in comps : typeId !== "minecraft:lightning_bolt";
        const health = comps["minecraft:health"] ?? { value: 20, max: 20 };
        this._health = health.value;
        this._maxHealth = health.max;
        this._minHealth = health.min ?? 0;
        this._inv = comps["minecraft:inventory"] ? new Container(comps["minecraft:inventory"].inventory_size) : null;
        this._equip = {};
        this._item = null;
        this._baby = false;
        this._sheared = false;
        this._color = 0;
        for (const [name, p] of Object.entries(this._def?.description?.properties ?? {})) this._properties[name] = p.default;
        return strict(this, typeId === "minecraft:player" ? "Player" : "Entity");
    }

    get location() { return { ...this._loc }; }
    getVelocity() { return { ...this._vel }; }
    applyImpulse(v) {
        mutating("Entity.applyImpulse");
        if (![v.x, v.y, v.z].every(Number.isFinite)) {
            problem(`applyImpulse(${JSON.stringify(v)})`);
            throw new Error("sim: impulse is not a number");
        }
        this._vel.x += v.x;
        this._vel.y += v.y;
        this._vel.z += v.z;
    }
    getRotation() { return { ...this._rot }; }
    setRotation(r) {
        mutating("Entity.setRotation");
        if (!Number.isFinite(r.x) || !Number.isFinite(r.y)) {
            problem(`setRotation(${JSON.stringify(r)})`);
            throw new Error("sim: rotation is not a number");
        }
        this._rot = { x: r.x, y: r.y };
    }
    lookAt(p) {
        mutating("Entity.lookAt");
        if (![p.x, p.y, p.z].every(Number.isFinite)) {
            problem(`lookAt(${JSON.stringify(p)})`);
            throw new Error("sim: lookAt target is not a position");
        }
        this._rot.y = (Math.atan2(-(p.x - this._loc.x), p.z - this._loc.z) * 180) / Math.PI;
    }
    teleport(loc, options) {
        mutating("Entity.teleport");
        this._loc = { x: loc.x, y: loc.y, z: loc.z };
        this._vel = { x: 0, y: 0, z: 0 };
        if (options?.dimension && options.dimension !== this.dimension) {
            this.dimension._entities.delete(this);
            this.dimension = options.dimension;
            this.dimension._entities.add(this);
        }
    }
    tryTeleport(loc, options) {
        this.teleport(loc, options);
        return true;
    }
    clearVelocity() {
        mutating("Entity.clearVelocity");
        this._vel = { x: 0, y: 0, z: 0 };
    }
    getComponent(id) {
        const e = this;
        switch (id) {
            case "minecraft:health":
                return strict({
                    get currentValue() { return e._health; },
                    get effectiveMax() { return e._maxHealth; },
                    get effectiveMin() { return e._minHealth; },
                    setCurrentValue(v) {
                        mutating("health.setCurrentValue");
                        if (!Number.isFinite(v)) throw new Error("sim: health is not a number");
                        e._health = Math.max(e._minHealth, Math.min(e._maxHealth, v));
                        return true;
                    },
                    resetToMaxValue() {
                        mutating("health.resetToMaxValue");
                        e._health = e._maxHealth;
                    },
                }, "EntityHealthComponent");
            case "minecraft:inventory":
                return this._inv ? strict({ container: this._inv, inventorySize: this._inv.size }, "EntityInventoryComponent") : undefined;
            case "minecraft:equippable":
                if (this.typeId !== "minecraft:player") return undefined; // only players have it in the game
                return strict({
                    setEquipment(slot, stack) {
                        mutating("equippable.setEquipment");
                        e._equip[slot] = stack?.clone();
                        return true;
                    },
                    getEquipment: (slot) => e._equip[slot]?.clone(),
                }, "EntityEquippableComponent");
            case "minecraft:item":
                return this._item ? strict({ itemStack: this._item.clone() }, "EntityItemComponent") : undefined;
            case "minecraft:color":
                return this.typeId === "minecraft:sheep" ? strict({ value: this._color }, "EntityColorComponent") : undefined;
            default:
                return undefined;
        }
    }
    hasComponent(id) {
        if (id === "minecraft:is_baby") return this._baby;
        if (id === "minecraft:is_sheared") return this._sheared;
        return this.getComponent(id) !== undefined;
    }
    getDynamicProperty(k) { return this._props.get(k); }
    setDynamicProperty(k, v) {
        mutating("Entity.setDynamicProperty");
        if (v !== undefined && !["string", "number", "boolean"].includes(typeof v)) {
            problem(`setDynamicProperty(${k}) with a ${typeof v}`);
            throw new TypeError("sim: bad dynamic property value");
        }
        if (typeof v === "string" && v.length > 32767) problem(`dynamic property ${k} is ${v.length} characters long`);
        if (v === undefined) this._props.delete(k);
        else this._props.set(k, v);
    }
    setProperty(name, value) {
        mutating("Entity.setProperty");
        const p = this._def?.description?.properties?.[name];
        if (!p) {
            problem(`${this.typeId} has no property ${name}`);
            throw new Error("sim: no such property " + name);
        }
        const ok = p.type === "bool" ? typeof value === "boolean"
            : p.type === "int" ? Number.isInteger(value) && value >= p.range[0] && value <= p.range[1]
            : typeof value === "number" && value >= p.range[0] && value <= p.range[1];
        if (!ok) {
            problem(`${name} = ${JSON.stringify(value)} is outside what the behavior pack declares (${p.type} ${JSON.stringify(p.range ?? "")})`);
            throw new Error("sim: property value out of range");
        }
        this._properties[name] = value;
    }
    getProperty(name) { return this._properties[name]; }
    triggerEvent(name) {
        mutating("Entity.triggerEvent");
        const ev = this._def?.events?.[name];
        if (!ev && !/^minecraft:/.test(name)) {
            problem(`${this.typeId} has no event ${name}`);
            throw new Error("sim: no such event " + name);
        }
        if (name === "minecraft:on_sheared") this._sheared = true;
        for (const g of ev?.remove?.component_groups ?? []) this._groups.delete(g);
        for (const g of ev?.add?.component_groups ?? []) {
            if (!this._def.component_groups?.[g]) problem(`${this.typeId}: event ${name} adds unknown group ${g}`);
            this._groups.add(g);
        }
    }
    playAnimation(name) {
        if (!ANIMATIONS.has(name)) problem(`playAnimation: the resource pack has no ${name}`);
        sim.played.animations.add(name);
    }
    runCommand(cmd) {
        mutating("Entity.runCommand");
        sim.played.commands.push(cmd);
        return { successCount: 1 };
    }
    remove() {
        mutating("Entity.remove");
        this._gone();
    }
    kill() {
        mutating("Entity.kill");
        this._gone();
        fire(world.afterEvents.entityDie, { deadEntity: this, damageSource: { cause: "none" } });
        return true;
    }
    _gone() {
        this.isValid = false;
        this.dimension._entities.delete(this);
    }
    /** What stops this damage, as the behavior pack's damage sensor says. */
    _immune(cause, attacker) {
        const sensors = [];
        const base = this._def?.components?.["minecraft:damage_sensor"];
        if (base) sensors.push(base);
        for (const g of this._groups) {
            const s = this._def?.component_groups?.[g]?.["minecraft:damage_sensor"];
            if (s) sensors.push(s);
        }
        for (const s of sensors) {
            for (const t of [].concat(s.triggers)) {
                if (t.cause && t.cause !== "all" && t.cause !== cause) continue;
                const f = t.on_damage?.filters;
                if (f && !(f.test === "is_family" && attacker && (FAMILIES[attacker.typeId] ?? []).includes(f.value))) continue;
                if (t.deals_damage === false || t.deals_damage === "no") return true;
            }
        }
        return false;
    }
    applyDamage(amount, options) {
        mutating("Entity.applyDamage");
        if (!this.isValid) return false;
        const cause = options?.cause ?? "none";
        const attacker = options?.damagingEntity;
        const sensorCause = { entityAttack: "entity_attack", fall: "fall", fire: "fire", lava: "lava" }[cause] ?? cause;
        if (this._immune(sensorCause, attacker)) return false;
        this._health = Math.max(sim.ignoreMinHealth ? 0 : this._minHealth, this._health - amount);
        fire(world.afterEvents.entityHurt, { hurtEntity: this, damage: amount, damageSource: { cause, damagingEntity: attacker } });
        if (this._health <= 0 && this.isValid) {
            this._gone();
            fire(world.afterEvents.entityDie, { deadEntity: this, damageSource: { cause, damagingEntity: attacker } });
        }
        return true;
    }
    getEntitiesFromViewDirection(options) {
        const out = [];
        const yaw = (this._rot.y * Math.PI) / 180;
        const dir = { x: -Math.sin(yaw), z: Math.cos(yaw) };
        for (const e of this.dimension._entities) {
            if (e === this || !e.isValid) continue;
            if (options?.families && !options.families.every((f) => (FAMILIES[e.typeId] ?? []).includes(f))) continue;
            const dx = e._loc.x - this._loc.x, dz = e._loc.z - this._loc.z;
            const d = Math.hypot(dx, dz);
            if (d > (options?.maxDistance ?? 8) || d < 0.01) continue;
            if ((dx * dir.x + dz * dir.z) / d > 0.95) out.push({ entity: e, distance: d });
        }
        return out.sort((a, b) => a.distance - b.distance);
    }
}

export class Player extends Entity {
    constructor(dim, name, location) {
        super(dim, "minecraft:player", location);
        this.name = name;
        this.selectedSlotIndex = 0;
        this._inv = new Container(36);
        this._mode = "Survival";
        this._inputMode = "KeyboardAndMouse";
        this.commandPermissionLevel = 0;
        this.actionbar = null;
        this.title = null;
        this.subtitle = null;
        this.messages = [];
        this.xp = 0;
        this._camera = null;
        const player = this;
        this.onScreenDisplay = strict({
            setActionBar(msg) {
                checkText(msg, "actionbar");
                player.actionbar = msg;
            },
            setTitle(msg, options) {
                checkText(msg, "title");
                if (!options || ![options.fadeInDuration, options.stayDuration, options.fadeOutDuration].every((n) => Number.isInteger(n) && n >= 0)) problem("title without its times");
                player.title = msg;
                player.subtitle = options.subtitle ?? "";
            },
        }, "ScreenDisplay");
        this.camera = strict({
            isValid: true,
            setCamera(preset, options) {
                mutating("camera.setCamera");
                if (preset !== "minecraft:free") problem("camera preset " + preset);
                if (!options?.location || ![options.location.x, options.location.y, options.location.z].every(Number.isFinite)) problem("camera location is not a position");
                player._camera = { preset, options };
            },
            clear() {
                mutating("camera.clear");
                player._camera = null;
            },
        }, "Camera");
        this._open = false;
    }
    getGameMode() { return this._mode; }
    get inputInfo() { return { lastInputModeUsed: this._inputMode }; }
    sendMessage(msg) {
        checkText(msg, "chat");
        this.messages.push(msg);
    }
    playSound(id) { noteSound(id); }
    spawnParticle(id, loc, vars) { noteParticle(id, loc, vars); }
    addExperience(n) {
        mutating("Player.addExperience");
        this.xp += n;
        return this.xp;
    }
    /** Test helper: the stack in hand. */
    hold(stack) { this._inv._slots[this.selectedSlotIndex] = stack; }
}

function noteSound(id) {
    sim.played.sounds.add(id);
    if (id.startsWith("bubie.") ? !SOUNDS.has(id) : !KNOWN_VANILLA_SOUNDS.test(id)) problem(`sound ${id} is not defined`);
}

function noteParticle(id, loc, vars) {
    sim.played.particles.add(id);
    if (!loc || ![loc.x, loc.y, loc.z].every(Number.isFinite)) problem(`particle ${id} at ${JSON.stringify(loc)}`);
    if (id.startsWith("bubie:") ? (PARTICLES.size > 0 && !PARTICLES.has(id)) : !KNOWN_VANILLA_PARTICLES.has(id)) problem(`particle ${id} is not defined`);
    if (vars !== undefined && !(vars instanceof MolangVariableMap)) problem(`particle ${id}: variables are not a MolangVariableMap`);
}

export class MolangVariableMap {
    constructor() {
        notEarly("new MolangVariableMap");
        this._v = {};
        return strict(this, "MolangVariableMap");
    }
    setFloat(name, value) {
        if (!Number.isFinite(value)) problem(`MolangVariableMap.setFloat(${name}, ${value})`);
        this._v[name] = value;
    }
    setColorRGB(name, c) {
        if (![c?.red, c?.green, c?.blue].every(Number.isFinite)) problem(`MolangVariableMap.setColorRGB(${name}, ${JSON.stringify(c)})`);
        this._v[name] = c;
    }
}

// ------------------------------------------------------------------------------------------------- dimension
class Dimension {
    constructor(id) {
        this.id = id;
        this.heightRange = { min: -64, max: 320 };
        this._blocks = new Map();
        this._containers = new Map();
        this._entities = new Set();
        /** What the untouched world is made of: flat stone ground with grass on top by default. */
        this._terrain = (x, y, z) => (y < 63 ? "minecraft:stone" : y === 63 ? "minecraft:grass_block" : AIR);
        return strict(this, "Dimension");
    }
    _get(x, y, z) {
        if (y < this.heightRange.min || y >= this.heightRange.max) return { type: "minecraft:air", states: {} }; // outside the world there is nothing
        const c = this._blocks.get(key(x, y, z));
        return c ?? { type: this._terrain(x, y, z), states: {} };
    }
    _set(x, y, z, type, states = {}) {
        this._blocks.set(key(x, y, z), { type, states: { ...states } });
        if (!CONTAINER_SIZE[type]) this._containers.delete(key(x, y, z));
    }
    _container(x, y, z, size) {
        const k = key(x, y, z);
        let c = this._containers.get(k);
        if (!c || c.size !== size) this._containers.set(k, (c = new Container(size)));
        return c;
    }
    getBlock(p) {
        sim.stats.getBlock++;
        if (![p.x, p.y, p.z].every(Number.isFinite)) {
            problem(`getBlock(${JSON.stringify(p)})`);
            throw new Error("sim: getBlock needs a position");
        }
        const y = Math.floor(p.y);
        if (y < this.heightRange.min || y >= this.heightRange.max) return undefined;
        if (sim.loaded && !sim.loaded(Math.floor(p.x), Math.floor(p.z))) return undefined; // a chunk that is not loaded
        return new Block(this, Math.floor(p.x), y, Math.floor(p.z));
    }
    getBlocks(volume, filter) {
        const t0 = performance.now();
        try {
            sim.stats.getBlocks++;
            return this._getBlocks(volume, filter);
        } finally {
            sim.stats.apiMs += performance.now() - t0;
        }
    }
    _getBlocks(volume, filter) {
        if (!(volume instanceof BlockVolume)) problem("getBlocks: not a BlockVolume");
        for (const k of Object.keys(filter ?? {})) {
            if (!["includeTypes", "excludeTypes", "includePermutations", "excludePermutations", "includeTags", "excludeTags"].includes(k)) problem(`getBlocks: filter field ${k} is not in this API version`);
        }
        const a = volume.from, b = volume.to;
        const x0 = Math.min(a.x, b.x), x1 = Math.max(a.x, b.x), y0 = Math.min(a.y, b.y), y1 = Math.max(a.y, b.y), z0 = Math.min(a.z, b.z), z1 = Math.max(a.z, b.z);
        if (y0 < this.heightRange.min || y1 >= this.heightRange.max) {
            problem(`getBlocks outside the world's height (${y0}..${y1})`);
            throw new Error("sim: volume outside the world");
        }
        if ((x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1) > 32768) problem(`getBlocks over ${(x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1)} blocks`);
        const out = [];
        const inc = filter?.includeTypes ? new Set(filter.includeTypes) : null;
        const exc = filter?.excludeTypes ? new Set(filter.excludeTypes) : null;
        for (let y = y0; y <= y1; y++) {
            for (let x = x0; x <= x1; x++) {
                for (let z = z0; z <= z1; z++) {
                    if (sim.loaded && !sim.loaded(x, z)) continue;
                    const c = this._get(x, y, z);
                    if (inc && !inc.has(c.type)) continue;
                    if (exc && exc.has(c.type)) continue;
                    if (filter?.includePermutations && !filter.includePermutations.some((p) => p.matches(c.type, {}) && Object.entries(p._states).every(([k, v]) => c.states[k] === v))) continue;
                    out.push({ x, y, z });
                }
            }
        }
        return { getBlockLocationIterator: () => out[Symbol.iterator](), getCapacity: () => out.length };
    }
    getPlayers(q = {}) {
        return this.getEntities({ ...q, type: "minecraft:player" });
    }
    getEntities(q = {}) {
        sim.stats.getEntities++;
        for (const k of Object.keys(q)) {
            if (!["type", "families", "excludeTypes", "location", "maxDistance", "closest", "excludeFamilies", "tags"].includes(k)) problem(`getEntities: unknown option ${k}`);
        }
        if (q.closest !== undefined && !q.location) problem("getEntities: closest needs a location");
        let list = [];
        for (const e of this._entities) {
            if (!e.isValid) continue;
            if (q.type && e.typeId !== q.type) continue;
            if (q.excludeTypes && q.excludeTypes.includes(e.typeId)) continue;
            if (q.families && !q.families.every((f) => (FAMILIES[e.typeId] ?? []).includes(f))) continue;
            if (q.location && q.maxDistance !== undefined) {
                const dx = e._loc.x - q.location.x, dy = e._loc.y - q.location.y, dz = e._loc.z - q.location.z;
                if (dx * dx + dy * dy + dz * dz > q.maxDistance * q.maxDistance) continue;
            }
            list.push(e);
        }
        if (q.location) {
            const d = (e) => (e._loc.x - q.location.x) ** 2 + (e._loc.y - q.location.y) ** 2 + (e._loc.z - q.location.z) ** 2;
            list.sort((a, b) => d(a) - d(b));
        }
        if (q.closest !== undefined) list = list.slice(0, q.closest);
        return list;
    }
    spawnEntity(typeId, location, options) {
        mutating("Dimension.spawnEntity");
        if (![location.x, location.y, location.z].every(Number.isFinite)) {
            problem(`spawnEntity at ${JSON.stringify(location)}`);
            throw new Error("sim: spawnEntity needs a position");
        }
        if (!FAMILIES[typeId] && typeId !== "minecraft:lightning_bolt") {
            problem(`spawnEntity: the sim does not know ${typeId}`);
            throw new Error("sim: unknown entity " + typeId);
        }
        const e = new Entity(this, typeId, location);
        this._entities.add(e);
        if (options?.spawnEvent === "minecraft:entity_born") e._baby = true;
        const spawn = e._def?.events?.["minecraft:entity_spawned"];
        for (const g of spawn?.add?.component_groups ?? []) e._groups.add(g);
        fire(world.afterEvents.entitySpawn, { entity: e, cause: "Spawned" });
        return e;
    }
    spawnItem(stack, location) {
        mutating("Dimension.spawnItem");
        if (!(stack instanceof ItemStack)) {
            problem("spawnItem: not an ItemStack");
            throw new TypeError("sim: not an ItemStack");
        }
        const e = new Entity(this, "minecraft:item", location);
        e._item = stack.clone();
        this._entities.add(e);
        return e;
    }
    spawnParticle(id, loc, vars) { noteParticle(id, loc, vars); }
    playSound(id, loc, options) {
        noteSound(id);
        if (!loc || ![loc.x, loc.y, loc.z].every(Number.isFinite)) problem(`sound ${id} at ${JSON.stringify(loc)}`);
        if (options && (!Number.isFinite(options.volume ?? 1) || !Number.isFinite(options.pitch ?? 1))) problem(`sound ${id}: volume or pitch is not a number`);
    }
    getTopmostBlock(xz) {
        for (let y = 319; y >= -64; y--) {
            if (this._get(Math.floor(xz.x), y, Math.floor(xz.z)).type !== AIR) return new Block(this, Math.floor(xz.x), y, Math.floor(xz.z));
        }
        return undefined;
    }
    getLightLevel() { return sim.light; }

    // ---- physics, one tick
    _solid(x, y, z) {
        const cell = this._get(Math.floor(x), Math.floor(y), Math.floor(z));
        const cls = classOfType(cell.type);
        if (cls === C.DOOR) return !cell.states.open_bit;
        if (cell.type === "bubie:bubie_station") return true;
        return cls === C.SOLID || cls === C.TALL || cls === C.HOT || cls === C.BLOCKED || cls === C.GATE;
    }
    _hits(e, x, y, z) {
        const r = e._w / 2 - 0.001;
        for (const dx of [-r, r]) {
            for (const dz of [-r, r]) {
                for (let dy = 0; dy < e._h; dy += 0.45) if (this._solid(x + dx, y + dy, z + dz)) return true;
                if (this._solid(x + dx, y + e._h - 0.01, z + dz)) return true;
            }
        }
        return false;
    }
    _step() {
        for (const e of [...this._entities]) {
            if (!e.isValid || !e._physics || e.typeId === "minecraft:player") continue;
            const v = e._vel, p = e._loc;
            v.y = (v.y - 0.08) * 0.98;
            // sideways, one axis at a time, stepping up a block when walking into one
            for (const axis of ["x", "z"]) {
                if (v[axis] === 0) continue;
                const nx = axis === "x" ? p.x + v.x : p.x, nz = axis === "z" ? p.z + v.z : p.z;
                if (!this._hits(e, nx, p.y, nz)) {
                    p.x = nx;
                    p.z = nz;
                } else if (e.isOnGround && e.typeId !== "minecraft:item" && !this._hits(e, nx, p.y + 1.0, nz) && !this._hits(e, p.x, p.y + 1.0, p.z)) {
                    p.x = nx;
                    p.z = nz;
                    p.y = Math.floor(p.y + 1.0001);
                } else {
                    v[axis] = 0;
                }
            }
            const ny = p.y + v.y;
            if (!this._hits(e, p.x, ny, p.z)) {
                p.y = ny;
                e.isOnGround = false;
            } else {
                if (v.y < 0) {
                    p.y = Math.floor(p.y + 0.0001); // stands on the block below
                    if (this._hits(e, p.x, p.y, p.z)) p.y += 1;
                    e.isOnGround = true;
                }
                v.y = 0;
            }
            const f = e.isOnGround ? 0.546 : 0.91;
            v.x *= f;
            v.z *= f;
            if (Math.abs(v.x) < 1e-5) v.x = 0;
            if (Math.abs(v.z) < 1e-5) v.z = 0;
            if (p.y < -70) {
                // the void: what can die is gone; what cannot (health with a floor) is hurt and keeps falling
                if (e._minHealth >= 1 && !sim.ignoreMinHealth) {
                    if (sim.tick % 10 === 0) e.applyDamage(4, { cause: "void" });
                } else if (e._def && e._health > 0) {
                    e.applyDamage(1000, { cause: "void" });
                    if (e.isValid) e._gone();
                } else {
                    e._gone();
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------- events
class Signal {
    constructor(name, before = false) {
        this.name = name;
        this.before = before;
        this.subs = [];
    }
    subscribe(fn) {
        this.subs.push(fn);
        return fn;
    }
    unsubscribe(fn) { this.subs = this.subs.filter((s) => s !== fn); }
}

function fire(signal, ev) {
    const was = sim.restricted;
    sim.restricted = signal.before;
    try {
        for (const fn of signal.subs) {
            try {
                fn(ev);
            } catch (err) {
                problem(`${signal.name} handler threw: ${err && err.stack ? err.stack : err}`);
            }
        }
    } finally {
        sim.restricted = was;
    }
    return ev;
}

const signals = (names, before) => Object.fromEntries(names.map((n) => [n, new Signal(n, before)]));

// ------------------------------------------------------------------------------------------------- world, system
const dims = {};
const worldProps = new Map();
const players = new Set();

export const world = strict({
    beforeEvents: strict(signals(["playerInteractWithEntity", "playerInteractWithBlock", "entityRemove", "playerLeave", "itemUse", "playerBreakBlock"], true), "world.beforeEvents"),
    afterEvents: strict(signals(["itemUse", "playerPlaceBlock", "entityHurt", "entityHitEntity", "entityDie", "entitySpawn", "entityLoad", "weatherChange",
        "playerButtonInput", "playerLeave", "worldLoad", "playerSpawn", "dataDrivenEntityTrigger", "playerInteractWithEntity", "playerInteractWithBlock"], false), "world.afterEvents"),
    getDimension(id) {
        notEarly("world.getDimension");
        const full = id.includes(":") ? id : "minecraft:" + id;
        if (!["minecraft:overworld", "minecraft:nether", "minecraft:the_end"].includes(full)) throw new Error("sim: no dimension " + id);
        return (dims[full] ??= new Dimension(full));
    },
    getAllPlayers: () => [...players].filter((p) => p.isValid),
    getPlayers: () => [...players].filter((p) => p.isValid),
    getEntity(id) {
        for (const d of Object.values(dims)) for (const e of d._entities) if (e.id === id && e.isValid) return e;
        return undefined;
    },
    getDynamicProperty(k) {
        notEarly("world.getDynamicProperty");
        return worldProps.get(k);
    },
    setDynamicProperty(k, v) {
        mutating("world.setDynamicProperty");
        if (typeof v === "string" && v.length > 32767) {
            problem(`world dynamic property ${k} is ${v.length} characters long`);
            throw new Error("sim: dynamic property too long");
        }
        if (v === undefined) worldProps.delete(k);
        else worldProps.set(k, v);
    },
    getAbsoluteTime: () => sim.tick,
    getTimeOfDay: () => sim.tick % 24000,
    getLootTableManager: () => strict({
        generateLootFromBlock(block, tool) {
            if (!(block instanceof Block)) problem("generateLootFromBlock: not a Block");
            if (tool !== undefined && !(tool instanceof ItemStack)) problem("generateLootFromBlock: tool is not an ItemStack");
            return lootFor(block.typeId, block._cell.states, tool);
        },
    }, "LootTableManager"),
}, "world");

const queue = [];
const intervals = [];
const waiters = [];
const commands = {};

export const system = strict({
    get currentTick() { return sim.tick; },
    run(fn) {
        queue.push(fn);
        return queue.length;
    },
    runTimeout(fn, ticks = 0) {
        waiters.push({ at: sim.tick + Math.max(1, ticks), fn });
        return waiters.length;
    },
    runInterval(fn, every = 1) {
        intervals.push({ fn, every, next: sim.tick + every });
        return intervals.length;
    },
    waitTicks(n) {
        return new Promise((resolve) => waiters.push({ at: sim.tick + Math.max(1, n), fn: resolve }));
    },
    beforeEvents: strict({ startup: new Signal("startup", true) }, "system.beforeEvents"),
}, "system");

// ------------------------------------------------------------------------------------------------- driving it
const settle = async () => {
    for (let i = 0; i < 12; i++) await null;
};

Object.assign(sim, {
    overworld: () => world.getDimension("minecraft:overworld"),
    commands,
    /** Runs the scripts' startup and world-load handlers, once. */
    start() {
        sim.early = false;
        const registry = strict({
            registerCommand(cmd, cb) {
                if (!/^[a-z0-9_]+:[a-z0-9_]+$/.test(cmd.name)) problem(`command name ${cmd.name}`);
                commands[cmd.name] = { cmd, cb };
            },
        }, "CustomCommandRegistry");
        sim.restricted = false;
        sim.early = true; // startup handlers run before the world exists
        for (const fn of system.beforeEvents.startup.subs) fn(strict({ customCommandRegistry: registry }, "StartupEvent"));
        sim.early = false;
        fire(world.afterEvents.worldLoad, {});
    },
    /** Advances the world n ticks. */
    async run(n = 1) {
        for (let i = 0; i < n; i++) {
            sim.tick++;
            for (const d of Object.values(dims)) d._step();
            const now = queue.splice(0);
            for (const fn of now) {
                try {
                    fn();
                } catch (err) {
                    problem(`system.run callback threw: ${err && err.stack ? err.stack : err}`);
                }
            }
            for (const it of intervals) {
                if (sim.tick < it.next) continue;
                it.next = sim.tick + it.every;
                const t0 = performance.now();
                try {
                    it.fn();
                } catch (err) {
                    problem(`interval threw: ${err && err.stack ? err.stack : err}`);
                }
                sim.stats.scriptMs += performance.now() - t0;
            }
            for (let k = waiters.length - 1; k >= 0; k--) {
                if (waiters[k].at > sim.tick) continue;
                const w = waiters.splice(k, 1)[0];
                try {
                    w.fn();
                } catch (err) {
                    problem(`timeout threw: ${err && err.stack ? err.stack : err}`);
                }
            }
            await settle();
        }
    },
    addPlayer(name, location) {
        const p = new Player(sim.overworld(), name, location);
        sim.overworld()._entities.add(p);
        players.add(p);
        return p;
    },
    removePlayer(p) {
        p._gone();
        players.delete(p);
        fire(world.afterEvents.playerLeave, { playerId: p.id, playerName: p.name });
    },
    setBlock(x, y, z, type, states) { sim.overworld()._set(x, y, z, type, states); },
    fill(x0, y0, z0, x1, y1, z1, type, states) {
        for (let x = x0; x <= x1; x++) for (let y = y0; y <= y1; y++) for (let z = z0; z <= z1; z++) sim.overworld()._set(x, y, z, type, states);
    },
    block: (x, y, z) => sim.overworld()._get(x, y, z).type,
    container: (x, y, z) => sim.overworld().getBlock({ x, y, z }).getComponent("minecraft:inventory").container,
    spawn(typeId, location) {
        return sim.overworld().spawnEntity(typeId, location);
    },
    /** The chunk an entity is in unloads: the scripts' handle to it goes dead. Returns what reload() needs. */
    unload(e) {
        e.isValid = false;
        e.dimension._entities.delete(e);
        return e;
    },
    /** The chunk loads again: the same entity (same id, same saved data) as a new object, as in the game. */
    reload(old) {
        const e = new Entity(old.dimension, old.typeId, old._loc);
        for (const k of ["id", "_props", "_properties", "_groups", "_inv", "_health", "nameTag", "_rot"]) e[k] = old[k];
        e.dimension._entities.add(e);
        fire(world.afterEvents.entityLoad, { entity: e });
        return e;
    },
    /** A player taps an entity. Returns true when the game would go on to its own behaviour (opening a container). */
    async tapEntity(player, target) {
        const ev = fire(world.beforeEvents.playerInteractWithEntity, { player, target, itemStack: player._inv.getItem(player.selectedSlotIndex), cancel: false });
        if (!ev.cancel && target._inv) sim.opened.push(target);
        await settle();
        return !ev.cancel;
    },
    async tapBlock(player, x, y, z, face = "Up") {
        const block = sim.overworld().getBlock({ x, y, z });
        const ev = fire(world.beforeEvents.playerInteractWithBlock, { player, block, blockFace: face, faceLocation: { x: 0.5, y: 1, z: 0.5 },
            itemStack: player._inv.getItem(player.selectedSlotIndex), isFirstEvent: true, cancel: false });
        await settle();
        return !ev.cancel;
    },
    useItem(player) {
        const stack = player._inv.getItem(player.selectedSlotIndex);
        if (stack) fire(world.afterEvents.itemUse, { source: player, itemStack: stack });
    },
    placeBlock(player, x, y, z, type) {
        sim.setBlock(x, y, z, type, {});
        fire(world.afterEvents.playerPlaceBlock, { player, block: sim.overworld().getBlock({ x, y, z }), dimension: sim.overworld() });
    },
    hit(attacker, target) {
        fire(world.afterEvents.entityHitEntity, { damagingEntity: attacker, hitEntity: target });
    },
    press(player, button) {
        fire(world.afterEvents.playerButtonInput, { player, button, newButtonState: ButtonState.Pressed });
    },
    weather(newWeather) {
        fire(world.afterEvents.weatherChange, { dimension: "minecraft:overworld", newWeather, previousWeather: "Clear" });
    },
    fire,
    world,
});

export const InputMode = Object.freeze({ Gamepad: "Gamepad", KeyboardAndMouse: "KeyboardAndMouse", MotionController: "MotionController", Touch: "Touch" });
