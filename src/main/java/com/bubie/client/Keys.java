package com.bubie.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.Map;

/**
 * Bubie's keys, read straight from the keyboard. Without NeoForge, the game gives each key to only one mapping: ours
 * would take B away from a minimap or P from the game's own Social Interactions (or never fire at all). So they stay
 * out of that table (KeyMappingMixin) and share the key instead, as on the other loaders.
 */
public final class Keys {
    public static final String CATEGORY = "key.categories.bubie";

    private static final Map<KeyMapping, Boolean> HELD = new HashMap<>();
    private static final Map<KeyMapping, Boolean> CLICKED = new HashMap<>();

    private Keys() {
    }

    /** Whether the key is down now. The highlight key also needs Alt, while it is on the key it came with. */
    static boolean isDown(KeyMapping mapping) {
        InputConstants.Key key = KeyBindingHelper.getBoundKeyOf(mapping);
        if (key.equals(InputConstants.UNKNOWN)) return false;
        if (mapping == ClientSetup.HIGHLIGHT && mapping.isDefault() && !Screen.hasAltDown()) return false;
        long window = Minecraft.getInstance().getWindow().getWindow();
        return switch (key.getType()) {
            case KEYSYM -> InputConstants.isKeyDown(window, key.getValue());
            case MOUSE -> GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
            case SCANCODE -> false;
        };
    }

    /** Every frame, so a quick tap between two ticks is not missed. */
    public static void poll() {
        boolean playing = Minecraft.getInstance().screen == null;
        for (KeyMapping mapping : new KeyMapping[]{ClientSetup.PET, ClientSetup.CARRY}) {
            boolean down = isDown(mapping);
            boolean was = Boolean.TRUE.equals(HELD.put(mapping, down));
            if (down && !was && playing) CLICKED.put(mapping, true);
        }
    }

    static boolean consumeClick(KeyMapping mapping) {
        return Boolean.TRUE.equals(CLICKED.remove(mapping));
    }
}
