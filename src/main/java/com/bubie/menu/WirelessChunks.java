package com.bubie.menu;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps a far-away Station's chunk loaded while a player refuels it from the Wireless Station, so what goes into the
 * slot is saved with the Station. One chunk per player, let go when the menu closes or the player leaves. Tickets left
 * over from before a restart are dropped by {@link com.bubie.block.StationChunks}'s load callback (one per mod).
 */
public final class WirelessChunks {
    /** Not saved with the world: no menu survives a restart. */
    private static final TicketType<UUID> TICKET = TicketType.create("bubie_wireless_fuel", UUID::compareTo);

    private record Held(ServerLevel level, ChunkPos chunk) {
    }

    private static final Map<UUID, Held> HELD = new ConcurrentHashMap<>();

    private WirelessChunks() {
    }

    /** Loads the Station's chunk now and keeps it loaded for this player. */
    public static void hold(Player player, ServerLevel level, BlockPos station) {
        release(player);
        ChunkPos chunk = new ChunkPos(station);
        level.getChunkSource().addRegionTicket(TICKET, chunk, 2, player.getUUID());
        HELD.put(player.getUUID(), new Held(level, chunk));
        level.getChunk(chunk.x, chunk.z); // there now, not a few ticks later
    }

    public static void release(Player player) {
        Held held = HELD.remove(player.getUUID());
        if (held != null) held.level().getChunkSource().removeRegionTicket(TICKET, held.chunk(), 2, player.getUUID());
    }

    /** Whether a player is holding a Station's chunk open (for the tests). */
    public static boolean holding(Player player) {
        return HELD.containsKey(player.getUUID());
    }
}
