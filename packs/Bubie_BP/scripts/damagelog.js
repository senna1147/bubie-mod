// What a Dummy Bubie was hit with (entity/DamageLog.java): the last hits, newest first, and the current streak
// (hits with no pause longer than STREAK_GAP ticks) for its total and damage per second. No game calls in here.

/** How many hits it remembers. */
export const MAX_HITS = 40;
/** A pause this long (5 s) ends a streak: the next hit starts a new one. */
export const STREAK_GAP = 100;

/**
 * One hit: when (game tick), who (a name, or "" for the world: fire, lava, a fall...), with what (an item id or ""),
 * the kind of damage as the game names it, and how much landed.
 * @typedef {{time: number, attacker: string, weapon: string, type: string, amount: number}} Hit
 */

/** Adds a hit at the front, forgetting the oldest. @param {Hit[]} hits @param {Hit} hit */
export function addHit(hits, hit) {
    hits.unshift(hit);
    if (hits.length > MAX_HITS) hits.length = MAX_HITS;
}

/** Damage as players read it: one decimal, no trailing ".0" ("7", "7.5"). @param {number} amount */
export function formatDamage(amount) {
    const rounded = Math.round(amount * 10) / 10;
    return rounded === Math.trunc(rounded) ? String(Math.trunc(rounded)) : String(rounded);
}

/**
 * The streak the newest hit belongs to, as of `now`: none once STREAK_GAP ticks have gone by since it. Its damage
 * per second counts from its first hit to its last (one second at least, so a single hit reads as its own damage).
 * @param {Hit[]} newestFirst @param {number} now
 */
export function streak(newestFirst, now) {
    const none = { hits: 0, total: 0, biggest: 0, dps: 0, seconds: 0 };
    if (newestFirst.length === 0 || now - newestFirst[0].time > STREAK_GAP) return none;
    let n = 0, total = 0, biggest = 0;
    const last = newestFirst[0].time;
    let first = last, previous = last;
    for (const hit of newestFirst) {
        if (previous - hit.time > STREAK_GAP) break;
        n++;
        total += hit.amount;
        biggest = Math.max(biggest, hit.amount);
        first = hit.time;
        previous = hit.time;
    }
    const seconds = Math.max(1, (last - first) / 20);
    return { hits: n, total, biggest, dps: total / seconds, seconds: (last - first) / 20 };
}
