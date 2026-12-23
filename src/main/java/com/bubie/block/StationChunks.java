package com.bubie.block;

import com.bubie.Bubie;
import com.bubie.BubieConfig;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Optional chunk loading for stations (config stationLoadsChunks): the 3×3 chunks around each one. Fabric has no
 * ticket controller, so which stations load chunks is saved per dimension here and taken up again as the server starts.
 */
public final class StationChunks {
    private static final TicketType<BlockPos> TICKET = TicketType.create("bubie_station", (a, b) -> a.compareTo(b));
    /** As for a chunk from /forceload: entities and block entities in it run. */
    private static final int TICKING = 2;
    /** A player this close (in blocks, to the chunk's middle) makes the game grow crops there by itself. */
    private static final double PLAYER_NEAR = 128;

    private StationChunks() {
    }

    public static void register() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            for (ServerLevel level : server.getAllLevels()) {
                for (long packed : Stations.get(level).positions.toLongArray()) {
                    BlockPos station = BlockPos.of(packed);
                    boolean there = level.getBlockState(station).is(Bubie.STATION.get());
                    if (there && BubieConfig.STATION_LOADS_CHUNKS.get()) tickets(level, station, true);
                    else set(level, station, false);
                }
            }
        });
        ServerTickEvents.END_WORLD_TICK.register(StationChunks::tick);
    }

    public static void set(ServerLevel level, BlockPos station, boolean load) {
        Stations stations = Stations.get(level);
        boolean changed = load ? stations.positions.add(station.asLong()) : stations.positions.remove(station.asLong());
        if (!changed) return;
        stations.setDirty();
        tickets(level, station.immutable(), load);
    }

    private static void tickets(ServerLevel level, BlockPos station, boolean load) {
        ChunkPos middle = new ChunkPos(station);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                ChunkPos chunk = new ChunkPos(middle.x + dx, middle.z + dz);
                if (load) level.getChunkSource().addRegionTicket(TICKET, chunk, TICKING, station);
                else level.getChunkSource().removeRegionTicket(TICKET, chunk, TICKING, station);
            }
        }
    }

    /**
     * With nobody around, the game stops a dimension's entities after 15 seconds and grows no crops: a loaded station
     * keeps both going, so its Bubies have something to do.
     */
    private static void tick(ServerLevel level) {
        LongSet positions = Stations.get(level).positions;
        if (positions.isEmpty()) return;
        level.resetEmptyTime();
        int speed = level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING);
        if (speed <= 0 || !level.tickRateManager().runsNormally()) return;
        LongSet chunks = new LongOpenHashSet();
        for (long packed : positions.toLongArray()) {
            ChunkPos middle = new ChunkPos(BlockPos.of(packed));
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) chunks.add(ChunkPos.asLong(middle.x + dx, middle.z + dz));
            }
        }
        for (long packed : chunks.toLongArray()) {
            ChunkPos pos = new ChunkPos(packed);
            if (!level.shouldTickBlocksAt(packed) || playerNear(level, pos)) continue;
            LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
            if (chunk != null) level.tickChunk(chunk, speed);
        }
    }

    private static boolean playerNear(ServerLevel level, ChunkPos chunk) {
        for (ServerPlayer player : level.players()) {
            double dx = chunk.getMiddleBlockX() - player.getX(), dz = chunk.getMiddleBlockZ() - player.getZ();
            if (!player.isSpectator() && dx * dx + dz * dz < PLAYER_NEAR * PLAYER_NEAR) return true;
        }
        return false;
    }

    /** The stations of one dimension that keep their chunks loaded. */
    private static final class Stations extends SavedData {
        private final LongSet positions = new LongOpenHashSet();

        static Stations get(ServerLevel level) {
            return level.getDataStorage().computeIfAbsent(new Factory<>(Stations::new, Stations::load, null), "bubie_station_chunks");
        }

        private static Stations load(CompoundTag tag, HolderLookup.Provider registries) {
            Stations stations = new Stations();
            for (long packed : tag.getLongArray("Stations")) stations.positions.add(packed);
            return stations;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putLongArray("Stations", positions.toLongArray());
            return tag;
        }
    }
}
