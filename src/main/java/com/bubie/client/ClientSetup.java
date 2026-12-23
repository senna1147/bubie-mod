package com.bubie.client;

import com.bubie.Bubie;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/** Bubie's keys, as the Controls screen lists them. */
public final class ClientSetup {
    /** Bubie's own group in Controls. */
    public static final KeyMapping.Category KEYS = KeyMapping.Category.register(Bubie.id("bubie"));

    /**
     * Hold to see your Bubies through walls (an amber outline), up to 128 blocks away. Alt+B: B alone is often a
     * minimap's key, and Ctrl+B is the game's narrator (the Alt part is in {@link #highlighting}).
     */
    public static final KeyMapping HIGHLIGHT = new KeyMapping("key.bubie.highlight",
            InputConstants.Type.KEYBOARD, InputConstants.KEY_B, KEYS);

    /** Press while looking at your Bubie to pet it (works empty-handed, without opening its menu). */
    public static final KeyMapping PET = new KeyMapping("key.bubie.pet",
            InputConstants.Type.KEYBOARD, InputConstants.KEY_P, KEYS);

    /** Press while looking at your Bubie to carry it on your back, or press again to set it down. */
    public static final KeyMapping CARRY = new KeyMapping("key.bubie.carry",
            InputConstants.Type.KEYBOARD, InputConstants.KEY_V, KEYS);

    private ClientSetup() {
    }

    /** Whether the highlight key is held. It also needs Alt, while it is on the key it came with. */
    static boolean highlighting() {
        return HIGHLIGHT.isDown() && (!HIGHLIGHT.isDefault() || Minecraft.getInstance().hasAltDown());
    }
}
