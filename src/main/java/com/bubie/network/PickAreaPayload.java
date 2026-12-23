package com.bubie.network;

import com.bubie.Bubie;
import com.bubie.entity.BubieEntity;
import com.bubie.fabric.IPayloadContext;
import com.bubie.job.WorldTargets;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/**
 * A work area drawn in the 3D "Show in world" view (Shift + drag and its depth): two opposite corners of the box, and
 * for a Miner's tunnel the way it goes (a Direction's 3D data value, or -1).
 */
public record PickAreaPayload(int entityId, BlockPos a, BlockPos b, byte tunnelDir) implements CustomPacketPayload {
    public static final Type<PickAreaPayload> TYPE = new Type<>(Bubie.id("pick_area"));
    public static final StreamCodec<ByteBuf, PickAreaPayload> STREAM_CODEC = StreamCodec.composite(
            net.minecraft.network.codec.ByteBufCodecs.VAR_INT, PickAreaPayload::entityId,
            BlockPos.STREAM_CODEC, PickAreaPayload::a,
            BlockPos.STREAM_CODEC, PickAreaPayload::b,
            net.minecraft.network.codec.ByteBufCodecs.BYTE, PickAreaPayload::tunnelDir,
            PickAreaPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(PickAreaPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            if (player.level().getEntity(payload.entityId()) instanceof BubieEntity bubie) {
                int d = payload.tunnelDir();
                WorldTargets.applyArea(player, bubie, payload.a(), payload.b(),
                        d >= 2 && d <= 5 ? net.minecraft.core.Direction.from3DDataValue(d) : null);
            }
        });
    }
}
