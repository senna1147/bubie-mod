package com.bubie.network;

import com.bubie.Bubie;
import com.bubie.entity.BubieEntity;
import com.bubie.fabric.IPayloadContext;
import com.bubie.job.WorldTargets;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/** A block clicked in the 3D "Show in world" view: it becomes the Bubie's chest ({@code kind} 0) or home (1). */
public record PickTargetPayload(int entityId, int kind, BlockPos pos) implements CustomPacketPayload {
    public static final Type<PickTargetPayload> TYPE = new Type<>(Bubie.id("pick_target"));
    public static final StreamCodec<ByteBuf, PickTargetPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PickTargetPayload::entityId,
            ByteBufCodecs.VAR_INT, PickTargetPayload::kind,
            BlockPos.STREAM_CODEC, PickTargetPayload::pos,
            PickTargetPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(PickTargetPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            if (player.level().getEntity(payload.entityId()) instanceof BubieEntity bubie) {
                WorldTargets.apply(player, bubie, payload.kind(), payload.pos());
            }
        });
    }
}
