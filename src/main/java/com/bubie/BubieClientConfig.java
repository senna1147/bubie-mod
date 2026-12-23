package com.bubie;

import com.bubie.fabric.ModConfigSpec;
import net.fabricmc.loader.api.FabricLoader;

/** Client config (config/bubie-client.toml): choices of each player on their own computer. */
public final class BubieClientConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue BUILD_GHOSTS;
    public static final ModConfigSpec.BooleanValue WORLD_VIEW;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        BUILD_GHOSTS = b.comment("Show what a Bubie Builder still has to place as see-through blocks, so you can build along:",
                        "aim at one to see which block goes there. Off if it clashes with a shader pack.")
                .define("buildGhosts", true);
        WORLD_VIEW = b.comment("\"Show in world\" zooms the camera out into a 3D view around the Bubie, where a click picks its chest",
                        "or its Station. Off: it only outlines the area, chest and home for ten seconds.")
                .define("worldView", true);
        SPEC = b.build();
    }

    private BubieClientConfig() {
    }

    public static void load() {
        SPEC.load(FabricLoader.getInstance().getConfigDir().resolve("bubie-client.toml"));
    }
}
