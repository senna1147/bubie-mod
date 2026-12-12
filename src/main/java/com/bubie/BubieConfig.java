package com.bubie;

import net.minecraftforge.common.ForgeConfigSpec;

/** Server config (world/serverconfig/bubie-server.toml): balance and limits. */
public final class BubieConfig {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.IntValue MAX_PER_PLAYER;
    public static final ForgeConfigSpec.IntValue MAX_PER_PLAYER_SINGLEPLAYER;
    public static final ForgeConfigSpec.BooleanValue REQUIRE_ENERGY;
    public static final ForgeConfigSpec.IntValue MAX_ENERGY;
    public static final ForgeConfigSpec.IntValue REDSTONE_ENERGY;
    public static final ForgeConfigSpec.IntValue FE_PER_ENERGY;
    public static final ForgeConfigSpec.DoubleValue BREAK_SPEED;
    public static final ForgeConfigSpec.IntValue AREA_SIZE;
    public static final ForgeConfigSpec.IntValue SCAN_PER_TICK;
    public static final ForgeConfigSpec.BooleanValue STATION_LOADS_CHUNKS;
    public static final ForgeConfigSpec.BooleanValue TELEPORT_WHEN_STUCK;
    public static final ForgeConfigSpec.BooleanValue ESCORT_MINING;
    public static final ForgeConfigSpec.IntValue HOME_RADIUS;
    public static final ForgeConfigSpec.BooleanValue ADVANCED_JOBS_NEED_CHIP;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        MAX_PER_PLAYER = b.comment("How many Bubies each player can have placed in the world at once, on a dedicated server.")
                .defineInRange("maxPerPlayer", 3, 1, 64);
        MAX_PER_PLAYER_SINGLEPLAYER = b.comment("The same limit in a singleplayer world (also while it is open to LAN),",
                        "where the computer only has your own Bubies to run.")
                .defineInRange("maxPerPlayerSingleplayer", 12, 1, 64);
        REQUIRE_ENERGY = b.comment("Bubies spend energy while working and stop when it runs out. Off: they work forever.")
                .define("requireEnergy", true);
        MAX_ENERGY = b.comment("Battery size, in ticks of work (20 ticks = 1 second).")
                .defineInRange("maxEnergy", 48000, 1000, 10_000_000);
        REDSTONE_ENERGY = b.comment("Bubies run on redstone or FE, not on coal. Energy from one redstone dust in the fuel slot",
                        "(a block of redstone gives 9 times this). 6000 = 5 minutes of work.")
                .defineInRange("redstoneEnergy", 6000, 1, 1_000_000);
        FE_PER_ENERGY = b.comment("FE the Bubie Station spends per unit of Bubie energy.")
                .defineInRange("fePerEnergy", 4, 0, 10_000);
        BREAK_SPEED = b.comment("Mining speed compared with a player using the same tool (1.0 = same speed).")
                .defineInRange("breakSpeed", 0.75, 0.05, 10.0);
        AREA_SIZE = b.comment("Largest work area side, in blocks, without Range Chips. Each chip adds this much again.")
                .defineInRange("areaSize", 32, 4, 256);
        SCAN_PER_TICK = b.comment("Blocks each Bubie may inspect per tick while looking for work (performance).")
                .defineInRange("scanPerTick", 512, 16, 65536);
        STATION_LOADS_CHUNKS = b.comment("A Bubie Station keeps the 3x3 chunks around it loaded, so Bubies work while you are away.")
                .define("stationLoadsChunks", false);
        TELEPORT_WHEN_STUCK = b.comment("A Bubie that cannot walk back to its chest or station (e.g. from the bottom of a sand pit) teleports there.")
                .define("teleportWhenStuck", true);
        ESCORT_MINING = b.comment("The Miner follows its owner and mines the ores it sees on the way, lighting the dark with its torches.",
                        "Turned off, a Miner only follows.")
                .define("escortMining", true);
        HOME_RADIUS = b.comment("Without a marked area, a new Bubie works this many blocks around its chest (or Station).",
                        "Each Bubie can change it in its menu.")
                .defineInRange("homeRadius", 8, 2, 64);
        ADVANCED_JOBS_NEED_CHIP = b.comment("The Builder, Courier and Guard jobs need a Program Chip installed.",
                        "Off: every job is open from the start. Packs can turn it on to pace progression.")
                .define("advancedJobsNeedChip", false);
        SPEC = b.build();
    }

    private BubieConfig() {
    }

    /** How many Bubies one player may have switched on in this world. */
    public static int maxPerPlayer(net.minecraft.server.MinecraftServer server) {
        return server.isDedicatedServer() ? MAX_PER_PLAYER.get() : MAX_PER_PLAYER_SINGLEPLAYER.get();
    }
}
