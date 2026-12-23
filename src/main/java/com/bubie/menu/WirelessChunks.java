package com.bubie.menu;

import com.bubie.Bubie;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps a far-away Station's chunk loaded while a player refuels it from the Wireless Station, so what goes into the
 * slot is saved with the Station. One chunk per player, let go when the menu closes or the player leaves.
 */
public final class WirelessChunks {
    /** Not saved with the world: no menu survives a restart. */
    private static final TicketType TICKET = Registry.register(BuiltInRegistries.TICKET_TYPE, Bubie.id("wireless_fuel"),
            new TicketType(TicketType.NO_TIMEOUT, TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION));

    private record Held(ServerLevel level, ChunkPos chunk) {
    }

    private static final Map<UUID, Held> HELD = new ConcurrentHashMap<>();

    private WirelessChunks() {
    }

    /** Loads this class, which registers the ticket, while mods are being set up. */
    public static void register() {
    }

    /** Loads the Station's chunk now and keeps it loaded for this player. */
    public static void hold(Player player, ServerLevel level, BlockPos station) {
        release(player);
        ChunkPos chunk = new ChunkPos(station.getX() >> 4, station.getZ() >> 4);
        level.getChunkSource().addTicketWithRadius(TICKET, chunk, 2);
        HELD.put(player.getUUID(), new Held(level, chunk));
        level.getChunk(station); // there now, not a few ticks later
    }

    public static void release(Player player) {
        Held held = HELD.remove(player.getUUID());
        // a chunk holds one ticket of this kind: another player may still be at the same Station
        if (held != null && !HELD.containsValue(held)) held.level().getChunkSource().removeTicketWithRadius(TICKET, held.chunk(), 2);
    }

    /** Whether a player is holding a Station's chunk open (for the tests). */
    public static boolean holding(Player player) {
        return HELD.containsKey(player.getUUID());
    }
}
