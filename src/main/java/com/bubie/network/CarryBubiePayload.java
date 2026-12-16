package com.bubie.network;

import com.bubie.Bubie;
import com.bubie.entity.BubieBackpack;
import com.bubie.entity.BubieEntity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client to server: pick up a Bubie onto the player's back (entityId >= 0) or put down the carried one (-1). */
public record CarryBubiePayload(int entityId) {
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(entityId);
    }

    public static CarryBubiePayload read(FriendlyByteBuf buf) {
        return new CarryBubiePayload(buf.readVarInt());
    }

    public void send() {
        Bubie.CHANNEL.sendToServer(this);
    }

    public static void handle(CarryBubiePayload payload, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context ctx = supplier.get();
        ctx.setPacketHandled(true);
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null) return;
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
