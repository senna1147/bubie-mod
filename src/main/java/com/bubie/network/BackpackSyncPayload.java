package com.bubie.network;

import com.bubie.Bubie;
import com.bubie.entity.BubieBackpack;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Server to client: updates the 3D Bubie rendered on a player's back. */
public record BackpackSyncPayload(int playerId, boolean present, int packedLook, int faceId) implements CustomPacketPayload {
    public static final Type<BackpackSyncPayload> TYPE = new Type<>(Bubie.id("backpack_sync"));
    public static final StreamCodec<ByteBuf, BackpackSyncPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, BackpackSyncPayload::playerId,
            ByteBufCodecs.BOOL, BackpackSyncPayload::present,
            ByteBufCodecs.VAR_INT, BackpackSyncPayload::packedLook,
            ByteBufCodecs.VAR_INT, BackpackSyncPayload::faceId,
            BackpackSyncPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(BackpackSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            long now = context.player() != null ? context.player().level().getGameTime() : 0L;
            BubieBackpack.applyClientSync(payload.playerId, payload.present, payload.packedLook, payload.faceId, now);
        });
    }
}
