package com.bubie.network;

import com.bubie.entity.BubieBackpack;
import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client: updates the 3D Bubie rendered on a player's back. */
public record BackpackSyncPayload(int playerId, boolean present, int packedLook, int faceId) {
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(playerId);
        buf.writeBoolean(present);
        buf.writeInt(packedLook);
        buf.writeVarInt(faceId);
    }

    public static BackpackSyncPayload read(FriendlyByteBuf buf) {
        return new BackpackSyncPayload(buf.readVarInt(), buf.readBoolean(), buf.readInt(), buf.readVarInt());
    }

    public static void handle(BackpackSyncPayload payload, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context ctx = supplier.get();
        ctx.setPacketHandled(true);
        ctx.enqueueWork(() -> {
            long now = Minecraft.getInstance().level != null ? Minecraft.getInstance().level.getGameTime() : 0L;
            BubieBackpack.applyClientSync(payload.playerId, payload.present, payload.packedLook, payload.faceId, now);
        });
    }
}
