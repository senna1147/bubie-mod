package com.bubie.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.GLFW;

/** Bubie's keys, as the Controls screen lists them. */
public final class ClientSetup {
    /**
     * Hold to see your Bubies through walls (an amber outline), up to 128 blocks away. Alt+B: B alone is often a
     * minimap's key, and Ctrl+B is the game's narrator (the Alt part is in {@link Keys}).
     */
    public static final KeyMapping HIGHLIGHT = new KeyMapping("key.bubie.highlight",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, Keys.CATEGORY);

    /** Press while looking at your Bubie to pet it (works empty-handed, without opening its menu). */
    public static final KeyMapping PET = new KeyMapping("key.bubie.pet",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_P, Keys.CATEGORY);

    /** Press while looking at your Bubie to carry it on your back, or press again to set it down. */
    public static final KeyMapping CARRY = new KeyMapping("key.bubie.carry",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, Keys.CATEGORY);

    private ClientSetup() {
    }
}
