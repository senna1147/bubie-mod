package com.bubie.fabric;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

public final class PacketDistributor {
    private PacketDistributor() {
    }

    /** Client side only. */
    public static void sendToServer(CustomPacketPayload payload) {
        ClientOnly.send(payload);
    }

    public static void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        ServerPlayNetworking.send(player, payload);
    }

    public static void sendToPlayersTrackingEntityAndSelf(Entity entity, CustomPacketPayload payload) {
        for (ServerPlayer viewer : PlayerLookup.tracking(entity)) if (viewer != entity) sendToPlayer(viewer, payload);
        if (entity instanceof ServerPlayer self) sendToPlayer(self, payload);
    }

    /** Apart, so a dedicated server never loads the client's networking class. */
    private static final class ClientOnly {
        static void send(CustomPacketPayload payload) {
            ClientPlayNetworking.send(payload);
        }
    }
}
