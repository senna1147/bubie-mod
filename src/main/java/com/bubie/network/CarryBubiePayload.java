package com.bubie.network;

import com.bubie.Bubie;
import com.bubie.entity.BubieBackpack;
import com.bubie.entity.BubieEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client to server: pick up a Bubie onto the player's back (entityId >= 0) or put down the carried one (-1). */
public record CarryBubiePayload(int entityId) implements CustomPacketPayload {
    public static final Type<CarryBubiePayload> TYPE = new Type<>(Bubie.id("carry_bubie"));
    public static final StreamCodec<ByteBuf, CarryBubiePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, CarryBubiePayload::entityId, CarryBubiePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(CarryBubiePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            if (payload.entityId < 0) {
                BubieBackpack.putDown(player);
            } else {
                Entity target = player.level().getEntity(payload.entityId);
                if (target instanceof BubieEntity bubie && !bubie.isRemoved()) {
                    BubieBackpack.pickUp(player, bubie);
                }
            }
        });
    }
}
