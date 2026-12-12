package com.bubie.entity;

/**
 * What the Digger (the QUARRY job) takes, stored as a bit mask. EVERYTHING digs out every natural block and leaves a
 * staircase down the walls; without it only the materials turned on are dug. New Bubies start with everything.
 */
public enum DigFilter {
    // the order is the bit each one is saved with: the materials came first, EVERYTHING was added after them
    SAND, GRAVEL, DIRT, CLAY, EVERYTHING;

    /** The four materials. */
    public static final int MATERIALS = (1 << EVERYTHING.ordinal()) - 1;
    public static final int ALL = (1 << values().length) - 1;
    /** A new Bubie: everything (and every material, should it turn that off). */
    public static final int DEFAULT = ALL;

    public int bit() {
        return 1 << ordinal();
    }

    public String key() {
        return "bubie.filter." + name().toLowerCase();
    }

    /**
     * The mask after a click on {@code f}: EVERYTHING turns on; a material picked while everything is on becomes the only
     * one; otherwise it switches on or off, and with no material left it goes back to everything.
     */
    public static int click(int mask, DigFilter f) {
        if (f == EVERYTHING) return mask | EVERYTHING.bit();
        if ((mask & EVERYTHING.bit()) != 0) return f.bit();
        int next = mask ^ f.bit();
        return (next & MATERIALS) == 0 ? EVERYTHING.bit() | MATERIALS : next;
    }
}
