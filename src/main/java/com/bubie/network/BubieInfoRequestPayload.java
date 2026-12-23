package com.bubie.network;

import com.bubie.Bubie;
import com.bubie.data.BubieRegistry;
import com.bubie.entity.BubieEntity;
import com.bubie.fabric.IPayloadContext;
import com.bubie.fabric.PacketDistributor;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.UUID;

/**
 * Client to server: request a read-only info snapshot (vitals, equipment, storage) for a specific Bubie from the
 * Station or Wireless Station tracker. Never force-loads chunks: falls back to the last registry sighting when offline.
 */
public record BubieInfoRequestPayload(UUID bubieUuid) implements CustomPacketPayload {
    public static final Type<BubieInfoRequestPayload> TYPE = new Type<>(Bubie.id("bubie_info_request"));
    public static final StreamCodec<ByteBuf, BubieInfoRequestPayload> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeLong(p.bubieUuid.getMostSignificantBits());
                buf.writeLong(p.bubieUuid.getLeastSignificantBits());
            },
            buf -> new BubieInfoRequestPayload(new UUID(buf.readLong(), buf.readLong())));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(BubieInfoRequestPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            for (ServerLevel level : player.level().getServer().getAllLevels()) {
                Entity e = level.getEntity(payload.bubieUuid);
                if (e instanceof BubieEntity bubie && !bubie.isRemoved()) {
                    if (!bubie.canCommand(player) && !player.isCreative()) return;
                    PacketDistributor.sendToPlayer(player, BubieInfoPayload.fromEntity(bubie));
                    return;
                }
            }
            BubieRegistry.Sighting sighting = BubieRegistry.get(player.level().getServer()).sighting(payload.bubieUuid);
            if (sighting != null) {
                PacketDistributor.sendToPlayer(player, BubieInfoPayload.fromSighting(payload.bubieUuid, sighting));
            }
        });
    }
}
