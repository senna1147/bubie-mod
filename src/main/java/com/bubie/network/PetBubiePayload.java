package com.bubie.network;

import com.bubie.Bubie;
import com.bubie.entity.BubieEntity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client to server: player pressed the Pet key while looking at a nearby Bubie. */
public record PetBubiePayload(int entityId) {
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(entityId);
    }

    public static PetBubiePayload read(FriendlyByteBuf buf) {
        return new PetBubiePayload(buf.readVarInt());
    }

    public void send() {
        Bubie.CHANNEL.sendToServer(this);
    }

    public static void handle(PetBubiePayload payload, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context ctx = supplier.get();
        ctx.setPacketHandled(true);
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null) return;
            Entity target = player.level().getEntity(payload.entityId);
            if (target instanceof BubieEntity bubie && !bubie.isRemoved()) {
                bubie.pet(player);
            }
        });
    }
}
