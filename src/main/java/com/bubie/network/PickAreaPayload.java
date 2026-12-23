package com.bubie.network;

import com.bubie.entity.BubieEntity;
import com.bubie.job.WorldTargets;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import com.bubie.fabric.NetworkEvent;

import java.util.function.Supplier;

/**
 * An area drawn in the 3D "Show in world" view (two opposite corners), and for a Miner's tunnel the way it was drawn
 * ({@code tunnelDir}: a horizontal Direction's 3D value, or -1).
 */
public record PickAreaPayload(int entityId, BlockPos a, BlockPos b, byte tunnelDir) {
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(entityId);
        buf.writeBlockPos(a);
        buf.writeBlockPos(b);
        buf.writeByte(tunnelDir);
    }

    public static PickAreaPayload read(FriendlyByteBuf buf) {
        return new PickAreaPayload(buf.readVarInt(), buf.readBlockPos(), buf.readBlockPos(), buf.readByte());
    }

    public static void handle(PickAreaPayload payload, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.setPacketHandled(true);
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player == null) return;
            if (player.level().getEntity(payload.entityId()) instanceof BubieEntity bubie) {
                int d = payload.tunnelDir();
                WorldTargets.applyArea(player, bubie, payload.a(), payload.b(),
                        d >= 2 && d <= 5 ? net.minecraft.core.Direction.from3DDataValue(d) : null);
            }
        });
    }
}
