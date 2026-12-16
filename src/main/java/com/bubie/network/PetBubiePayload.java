package com.bubie.network;

import com.bubie.Bubie;
import com.bubie.entity.BubieEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client to server: player pressed the Pet key while looking at a nearby Bubie. */
public record PetBubiePayload(int entityId) implements CustomPacketPayload {
    public static final Type<PetBubiePayload> TYPE = new Type<>(Bubie.id("pet_bubie"));
    public static final StreamCodec<ByteBuf, PetBubiePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PetBubiePayload::entityId, PetBubiePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(PetBubiePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            Entity target = player.level().getEntity(payload.entityId);
            if (target instanceof BubieEntity bubie && !bubie.isRemoved()) {
                bubie.pet(player);
            }
        });
    }
}
