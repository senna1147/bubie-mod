package com.bubie.network;

import com.bubie.Bubie;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Server to client, on joining and after {@code /reload}: the server's config, so menus and tooltips on the client use
 * the same numbers (what counts as fuel, how large an area may be).
 */
public record ConfigSyncPayload(Map<String, String> values) implements CustomPacketPayload {
    public static final Type<ConfigSyncPayload> TYPE = new Type<>(Bubie.id("config"));
    public static final StreamCodec<FriendlyByteBuf, ConfigSyncPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeVarInt(payload.values().size());
                payload.values().forEach((key, value) -> {
                    buf.writeUtf(key);
                    buf.writeUtf(value);
                });
            },
            buf -> {
                int n = buf.readVarInt();
                Map<String, String> values = new LinkedHashMap<>();
                for (int i = 0; i < n; i++) values.put(buf.readUtf(), buf.readUtf());
                return new ConfigSyncPayload(values);
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
