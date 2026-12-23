package com.bubie.network;

import com.bubie.BubieConfig;
import com.bubie.fabric.NetworkEvent;
import net.minecraft.network.FriendlyByteBuf;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Server to client, on joining and after {@code /reload}: the server's config, so menus and tooltips on the client use
 * the same numbers (what counts as fuel, how large an area may be).
 */
public record ConfigSyncPayload(Map<String, String> values) {
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(values.size());
        values.forEach((key, value) -> {
            buf.writeUtf(key);
            buf.writeUtf(value);
        });
    }

    public static ConfigSyncPayload read(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        Map<String, String> values = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) values.put(buf.readUtf(), buf.readUtf());
        return new ConfigSyncPayload(values);
    }

    public static void handle(ConfigSyncPayload payload, Supplier<NetworkEvent.Context> supplier) {
        // in your own world the server is this same game, reading the same values
        if (!net.minecraft.client.Minecraft.getInstance().hasSingleplayerServer()) BubieConfig.SPEC.useRemote(payload.values());
    }
}
