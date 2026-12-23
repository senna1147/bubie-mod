package com.bubie;

import com.bubie.entity.BubieBackpack;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.Face;
import com.bubie.fabric.PacketDistributor;
import com.bubie.menu.WirelessChunks;
import com.bubie.network.ConfigSyncPayload;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.util.TriState;

/** World and player event hooks for Bubie environmental reactions and backpack companion sync/perks. */
public final class BubieEvents {
    private static final double THUNDER_RADIUS = 24.0;

    private BubieEvents() {
    }

    static void register() {
        ServerLifecycleEvents.SERVER_STARTING.register(server -> BubieConfig.load());
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
            BubieConfig.load();
            for (ServerPlayer player : server.getPlayerList().getPlayers()) sendConfig(player);
        });
        ServerEntityEvents.ENTITY_LOAD.register(BubieEvents::onEntityJoin);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) BubieBackpack.tickCompanion(player);
        });
        EntityTrackingEvents.START_TRACKING.register(BubieEvents::onStartTracking);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            sendConfig(handler.player);
            syncBackpack(handler.player);
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> syncBackpack(newPlayer));
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, origin, destination) -> syncBackpack(player));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            WirelessChunks.release(handler.player);
            BubieBackpack.clearPlayerState(handler.player);
        });
    }

    private static void sendConfig(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new ConfigSyncPayload(BubieConfig.SPEC.export()));
    }

    private static void onEntityJoin(Entity entity, ServerLevel level) {
        if (!(entity instanceof LightningBolt bolt)) return;
        AABB area = bolt.getBoundingBox().inflate(THUNDER_RADIUS);
        for (BubieEntity bubie : level.getEntitiesOfClass(BubieEntity.class, area)) {
            bubie.startleFromThunder();
        }
    }

    private static void onStartTracking(Entity target, ServerPlayer viewer) {
        if (target instanceof ServerPlayer carrier && BubieBackpack.has(carrier)) {
            BubieBackpack.syncTo(carrier, viewer, Face.IDLE);
        }
    }

    private static void syncBackpack(ServerPlayer player) {
        if (BubieBackpack.has(player)) BubieBackpack.syncToAll(player, Face.IDLE);
    }

    /**
     * A player touches an item on the ground (ItemEntityMixin): with a full inventory it may go to the Bubie on their
     * back. True when the Bubie took all of it, so there is nothing left to pick up.
     */
    public static boolean onItemPickup(ItemEntity item, Player player) {
        return player instanceof ServerPlayer server && BubieBackpack.has(server)
                && BubieBackpack.tryStoreOverflow(server, item) && !item.isAlive();
    }
}
