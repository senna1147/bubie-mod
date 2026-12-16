package com.bubie;

import com.bubie.entity.BubieBackpack;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.Face;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.EntityItemPickupEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;

/** World and player event hooks for Bubie environmental reactions and backpack companion sync/perks. */
public final class BubieEvents {
    private static final double THUNDER_RADIUS = 24.0;

    private BubieEvents() {
    }

    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof LightningBolt bolt)) return;
        AABB area = bolt.getBoundingBox().inflate(THUNDER_RADIUS);
        for (BubieEntity bubie : event.getLevel().getEntitiesOfClass(BubieEntity.class, area)) {
            bubie.startleFromThunder();
        }
    }

    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.player instanceof ServerPlayer player) {
            BubieBackpack.tickCompanion(player);
        }
    }

    public static void onPlayerClone(PlayerEvent.Clone event) {
        CompoundTag old = BubieBackpack.getTag(event.getOriginal());
        if (!old.isEmpty()) {
            BubieBackpack.setTag(event.getEntity(), old.copy());
        }
    }

    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof ServerPlayer carrier
                && BubieBackpack.has(carrier)) {
            BubieBackpack.syncTo(carrier, viewer, Face.IDLE);
        }
    }

    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && BubieBackpack.has(player)) {
            BubieBackpack.syncToAll(player, Face.IDLE);
        }
    }

    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && BubieBackpack.has(player)) {
            BubieBackpack.syncToAll(player, Face.IDLE);
        }
    }

    public static void onPlayerChangeDim(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && BubieBackpack.has(player)) {
            BubieBackpack.syncToAll(player, Face.IDLE);
        }
    }

    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            BubieBackpack.clearPlayerState(player);
        }
    }

    public static void onItemPickup(EntityItemPickupEvent event) {
        if (event.isCanceled()) return;
        if (event.getEntity() instanceof ServerPlayer player && BubieBackpack.has(player)) {
            if (BubieBackpack.tryStoreOverflow(player, event.getItem()) && !event.getItem().isAlive()) {
                event.setCanceled(true);
            }
        }
    }
}
