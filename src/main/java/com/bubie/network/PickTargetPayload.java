package com.bubie.network;

import com.bubie.entity.BubieEntity;
import com.bubie.job.WorldTargets;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import com.bubie.fabric.NetworkEvent;

import java.util.function.Supplier;

/** A block clicked in the 3D "Show in world" view: it becomes the Bubie's chest ({@code kind} 0) or home (1). */
public record PickTargetPayload(int entityId, int kind, BlockPos pos) {
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(entityId);
        buf.writeVarInt(kind);
        buf.writeBlockPos(pos);
    }

    public static PickTargetPayload read(FriendlyByteBuf buf) {
        return new PickTargetPayload(buf.readVarInt(), buf.readVarInt(), buf.readBlockPos());
    }

    public static void handle(PickTargetPayload payload, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.setPacketHandled(true);
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player == null) return;
            if (player.level().getEntity(payload.entityId()) instanceof BubieEntity bubie) {
                WorldTargets.apply(player, bubie, payload.kind(), payload.pos());
            }
        });
    }
}
