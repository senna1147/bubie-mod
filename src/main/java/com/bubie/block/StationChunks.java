package com.bubie.block;

import com.bubie.Bubie;
import com.bubie.BubieConfig;
import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * Optional chunk loading for stations (config stationLoadsChunks): the 3×3 chunks around each one. Fabric has no
 * ticket controller, so which stations load chunks is saved per dimension here and taken up again as the server starts.
 */
public final class StationChunks {
    /** Loads the chunk, runs what is in it (crops included) and keeps the dimension going with nobody in it. */
    private static final TicketType TICKET = Registry.register(BuiltInRegistries.TICKET_TYPE, Bubie.id("station"),
            new TicketType(TicketType.NO_TIMEOUT, TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION | TicketType.FLAG_KEEP_DIMENSION_ACTIVE));
    /** As for a chunk from /forceload: entities and block entities in it run. */
    private static final int TICKING = 2;

    private StationChunks() {
    }

    public static void register() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            for (ServerLevel level : server.getAllLevels()) {
                for (long packed : Stations.get(level).positions.toLongArray()) {
                    BlockPos station = BlockPos.of(packed);
                    boolean there = level.getBlockState(station).is(Bubie.STATION.get());
                    if (there && BubieConfig.STATION_LOADS_CHUNKS.get()) hold(level, station);
                    else set(level, station, false);
                }
            }
        });
    }

    public static void set(ServerLevel level, BlockPos station, boolean load) {
        Stations stations = Stations.get(level);
        boolean changed = load ? stations.positions.add(station.asLong()) : stations.positions.remove(station.asLong());
        if (!changed) return;
        stations.setDirty();
        if (load) {
            hold(level, station);
            return;
        }
        // a chunk holds one ticket of this kind however many stations ask for it: let go, then the others take theirs again
        forEachChunk(station, chunk -> level.getChunkSource().removeTicketWithRadius(TICKET, chunk, TICKING));
        for (long packed : stations.positions.toLongArray()) hold(level, BlockPos.of(packed));
    }

    private static void hold(ServerLevel level, BlockPos station) {
        forEachChunk(station, chunk -> level.getChunkSource().addTicketWithRadius(TICKET, chunk, TICKING));
    }

    private static void forEachChunk(BlockPos station, java.util.function.Consumer<ChunkPos> action) {
        int cx = station.getX() >> 4, cz = station.getZ() >> 4;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) action.accept(new ChunkPos(cx + dx, cz + dz));
        }
    }

    /** The stations of one dimension that keep their chunks loaded. */
    private static final class Stations extends SavedData {
        private static final Codec<Stations> CODEC = Codec.LONG.listOf().xmap(list -> {
            Stations stations = new Stations();
            list.forEach(packed -> stations.positions.add(packed.longValue()));
            return stations;
        }, stations -> java.util.List.copyOf(stations.positions)).fieldOf("Stations").codec();
        private static final SavedDataType<Stations> TYPE =
                new SavedDataType<>(Bubie.id("station_chunks"), Stations::new, CODEC, null);

        private final LongSet positions = new LongOpenHashSet();

        static Stations get(ServerLevel level) {
            return level.getDataStorage().computeIfAbsent(TYPE);
        }
    }
}
