package com.bubie.network;

import com.bubie.Bubie;
import com.bubie.entity.DamageLog;
import com.bubie.fabric.IPayloadContext;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

/**
 * Server to client, while a Dummy Bubie's menu is open and its log changed: the hits it took, newest first. The
 * screen reads {@link #latest} (kept per entity id, so a menu opened on another Bubie never shows this one's hits).
 */
public record DummyLogPayload(int entityId, List<DamageLog.Hit> hits) implements CustomPacketPayload {
    public static final Type<DummyLogPayload> TYPE = new Type<>(Bubie.id("dummy_log"));
    public static final StreamCodec<FriendlyByteBuf, DummyLogPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeVarInt(payload.entityId());
                DamageLog.write(buf, payload.hits());
            },
            buf -> new DummyLogPayload(buf.readVarInt(), DamageLog.read(buf)));

    /** The last log received, on the client. */
    public static DummyLogPayload latest = new DummyLogPayload(-1, List.of());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** The hits of this Bubie, if the last log received was its own. */
    public static List<DamageLog.Hit> hitsOf(int entityId) {
        return latest.entityId() == entityId ? latest.hits() : List.of();
    }

    public static void handle(DummyLogPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> latest = payload);
    }
}
