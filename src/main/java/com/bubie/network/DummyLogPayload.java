package com.bubie.network;

import com.bubie.entity.DamageLog;
import net.minecraft.network.FriendlyByteBuf;
import com.bubie.fabric.NetworkEvent;

import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client, while a Dummy Bubie's menu is open and its log changed: the hits it took, newest first. The
 * screen reads {@link #latest} (kept per entity id, so a menu opened on another Bubie never shows this one's hits).
 */
public record DummyLogPayload(int entityId, List<DamageLog.Hit> hits) {

    /** The last log received, on the client. */
    public static volatile DummyLogPayload latest = new DummyLogPayload(-1, List.of());

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(entityId);
        DamageLog.write(buf, hits);
    }

    public static DummyLogPayload read(FriendlyByteBuf buf) {
        return new DummyLogPayload(buf.readVarInt(), DamageLog.read(buf));
    }

    /** The hits of this Bubie, if the last log received was its own. */
    public static List<DamageLog.Hit> hitsOf(int entityId) {
        DummyLogPayload log = latest;
        return log.entityId() == entityId ? log.hits() : List.of();
    }

    public static void handle(DummyLogPayload payload, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.setPacketHandled(true);
        context.enqueueWork(() -> latest = payload);
    }
}
