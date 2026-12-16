package com.bubie.entity;

import net.minecraft.util.RandomSource;

/**
 * A Bubie's personality ("Firmware"): shapes its voice pitch, how quickly it enters screensaver mode,
 * which idle fidgets it favors, and small behavioral quirks. Saved by name so new entries never shift old saves.
 */
public enum Personality {
    /** Alert and inquisitive: glances around often, normal voice pitch, wakes easily. */
    CURIOUS("curious", 1.00F, 180, 2.0F),
    /** Sleepy and homey: lower calmer voice, enters screensaver faster, stretches often. */
    COZY("cozy", 0.90F, 120, 2.0F),
    /** Bouncy and upbeat: brighter voice, stays awake longer, celebrates and hops more. */
    ENERGETIC("energetic", 1.12F, 240, 2.0F),
    /** Gentle and sensitive: soft slightly higher voice, loves petting (heals more). */
    SHY("shy", 1.05F, 160, 3.0F);

    private final String id;
    /** Base pitch multiplier for this Bubie's custom CRT voice sounds. */
    public final float pitch;
    /** Client ticks motionless before switching to the bouncing CRT screensaver. */
    public final int screensaverTicks;
    /** Health restored when petted by its owner. */
    public final float petHeal;

    Personality(String id, float pitch, int screensaverTicks, float petHeal) {
        this.id = id;
        this.pitch = pitch;
        this.screensaverTicks = screensaverTicks;
        this.petHeal = petHeal;
    }

    public String id() {
        return id;
    }

    public String key() {
        return "bubie.firmware." + id;
    }

    public String descKey() {
        return "bubie.firmware." + id + ".desc";
    }

    public static Personality byIndex(int index) {
        Personality[] all = values();
        return index >= 0 && index < all.length ? all[index] : CURIOUS;
    }

    public static Personality byId(String id) {
        if (id != null) {
            for (Personality p : values()) if (p.id.equals(id)) return p;
        }
        return CURIOUS;
    }

    public static Personality random(RandomSource rand) {
        Personality[] all = values();
        return all[rand.nextInt(all.length)];
    }
}
