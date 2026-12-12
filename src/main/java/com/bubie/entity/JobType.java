package com.bubie.entity;

/** The job a Bubie does in WORK mode, or {@link #NONE} for a Bubie that only follows or stays. */
public enum JobType {
    /**
     * DIGGER is gone: the Quarry took its filters (shown as the Digger). It stays in the list only because saves keep
     * the job by its position; an old Digger loads as a Quarry with its filters (BubieEntity).
     */
    LUMBERJACK, DIGGER, QUARRY, FARMER, MINER, COLLECTOR,
    /** Builds a Base Blueprint plan block by block (needs the Base Blueprint mod). */
    BUILDER,
    /** Carries what is in the containers of its area to its chest (feeds a builder only what its plan needs). */
    COURIER,
    /** Fights the monsters that come into its area, with the weapon in its tool slot; stays out at night. */
    GUARD,
    /** Cares for the animals of its area: shears sheep, milks cows, feeds pairs to breed and collects the drops. */
    RANCHER,
    /** A training dummy: stands still, takes every hit (players' too) without losing health and logs the damage. */
    DUMMY,
    /**
     * No job: the Bubie only follows or stays, and the menu offers no Work mode. A new Bubie starts with it. Last in
     * the list because saves keep the job by its position; the menu shows it first ({@link #step}).
     */
    NONE;

    /** The order of the menu's arrows: no job first, then the jobs as they were always listed (the old Digger left out). */
    private static final JobType[] MENU_ORDER;

    static {
        java.util.List<JobType> order = new java.util.ArrayList<>();
        order.add(NONE);
        for (JobType job : values()) if (job != NONE && job != DIGGER) order.add(job);
        MENU_ORDER = order.toArray(new JobType[0]);
    }

    /**
     * Whether a Bubie with this job can be set to work in an area. The Miner can't: it works while it follows its owner,
     * mining the ores it sees on the way (EscortMineGoal), and has no area of its own.
     */
    public boolean works() {
        return this != NONE && this != MINER && this != DIGGER;
    }

    /** The job {@code dir} steps away from this one in the menu's order, going round at the ends. */
    public JobType step(int dir) {
        for (int i = 0; i < MENU_ORDER.length; i++) {
            if (MENU_ORDER[i] == this) return MENU_ORDER[Math.floorMod(i + dir, MENU_ORDER.length)];
        }
        return this;
    }

    /** Jobs that need a Program Chip when the server turns on advancedJobsNeedChip (the Miner only follows: it needs none). */
    public boolean advanced() {
        return this == BUILDER || this == COURIER || this == GUARD;
    }

    public static JobType byId(int id) {
        JobType[] values = values();
        return values[Math.floorMod(id, values.length)];
    }

    public String key() {
        return "bubie.job." + name().toLowerCase();
    }

    public String descriptionKey() {
        return key() + ".desc";
    }
}
