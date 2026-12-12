package com.bubie.network;

import com.bubie.entity.BubieEntity;
import com.bubie.job.WorldTargets;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * A work area drawn in the 3D "Show in world" view (Shift + drag and its depth): two opposite corners of the box.
 */
public record PickAreaPayload(int entityId, BlockPos a, BlockPos b) {
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(entityId);
        buf.writeBlockPos(a);
        buf.writeBlockPos(b);
    }

    public static PickAreaPayload read(FriendlyByteBuf buf) {
        return new PickAreaPayload(buf.readVarInt(), buf.readBlockPos(), buf.readBlockPos());
    }

    public static void handle(PickAreaPayload payload, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.setPacketHandled(true);
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player == null) return;
            if (player.level().getEntity(payload.entityId()) instanceof BubieEntity bubie) {
                WorldTargets.applyArea(player, bubie, payload.a(), payload.b());
            }
        });
    }
}
