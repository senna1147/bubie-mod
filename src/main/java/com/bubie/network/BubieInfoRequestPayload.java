package com.bubie.network;

import com.bubie.Bubie;
import com.bubie.data.BubieRegistry;
import com.bubie.entity.BubieEntity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import com.bubie.fabric.NetworkEvent;
import com.bubie.fabric.PacketDistributor;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Client to server: request a read-only info snapshot (vitals, equipment, storage) for a specific Bubie from the
 * Station or Wireless Station tracker. Never force-loads chunks: falls back to the last registry sighting when offline.
 */
public record BubieInfoRequestPayload(UUID bubieUuid) {
    public void write(FriendlyByteBuf buf) {
        buf.writeLong(bubieUuid.getMostSignificantBits());
        buf.writeLong(bubieUuid.getLeastSignificantBits());
    }

    public static BubieInfoRequestPayload read(FriendlyByteBuf buf) {
        return new BubieInfoRequestPayload(new UUID(buf.readLong(), buf.readLong()));
    }

    public void send() {
        Bubie.CHANNEL.sendToServer(this);
    }

    public static void handle(BubieInfoRequestPayload payload, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.setPacketHandled(true);
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player == null) return;
            for (ServerLevel level : player.server.getAllLevels()) {
                Entity e = level.getEntity(payload.bubieUuid());
                if (e instanceof BubieEntity bubie && !bubie.isRemoved()) {
                    if (!bubie.canCommand(player) && !player.isCreative()) return;
                    Bubie.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), BubieInfoPayload.fromEntity(bubie));
                    return;
                }
            }
            BubieRegistry.Sighting sighting = BubieRegistry.get(player.server).sighting(payload.bubieUuid());
            if (sighting != null) {
                Bubie.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                        BubieInfoPayload.fromSighting(payload.bubieUuid(), sighting));
            }
        });
    }
}
