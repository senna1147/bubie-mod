package com.bubie.fabric;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** The mod's packets, declared as on the Forge branch and sent through Fabric's networking API. */
public final class SimpleChannel {
    private record Message<M>(ResourceLocation id, BiConsumer<M, FriendlyByteBuf> write, Function<FriendlyByteBuf, M> read,
                              BiConsumer<M, Supplier<NetworkEvent.Context>> handle) {
        void received(FriendlyByteBuf buf, ServerPlayer sender, java.util.concurrent.Executor game) {
            M message = read.apply(buf);
            game.execute(() -> handle.accept(message, () -> new NetworkEvent.Context(sender)));
        }
    }

    private final String namespace;
    private final Map<Class<?>, Message<?>> messages = new HashMap<>();
    private final List<Message<?>> toClient = new ArrayList<>();

    public SimpleChannel(String namespace) {
        this.namespace = namespace;
    }

    private <M> Message<M> add(String name, Class<M> type, BiConsumer<M, FriendlyByteBuf> write, Function<FriendlyByteBuf, M> read,
                               BiConsumer<M, Supplier<NetworkEvent.Context>> handle) {
        Message<M> message = new Message<>(new ResourceLocation(namespace, name), write, read, handle);
        messages.put(type, message);
        return message;
    }

    public <M> void toServer(String name, Class<M> type, BiConsumer<M, FriendlyByteBuf> write, Function<FriendlyByteBuf, M> read,
                             BiConsumer<M, Supplier<NetworkEvent.Context>> handle) {
        Message<M> message = add(name, type, write, read, handle);
        ServerPlayNetworking.registerGlobalReceiver(message.id,
                (server, player, listener, buf, reply) -> message.received(buf, player, server));
    }

    /** Handled on the client, once {@link #registerClient()} runs there. */
    public <M> void toClient(String name, Class<M> type, BiConsumer<M, FriendlyByteBuf> write, Function<FriendlyByteBuf, M> read,
                             BiConsumer<M, Supplier<NetworkEvent.Context>> handle) {
        toClient.add(add(name, type, write, read, handle));
    }

    /** Client side only. */
    public void registerClient() {
        for (Message<?> message : toClient) ClientOnly.receive(message);
    }

    @SuppressWarnings("unchecked")
    private <M> Message<M> of(M message) {
        return (Message<M>) messages.get(message.getClass());
    }

    private <M> FriendlyByteBuf bytes(Message<M> type, M message) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        type.write.accept(message, buf);
        return buf;
    }

    /** Client side only. */
    public <M> void sendToServer(M message) {
        Message<M> type = of(message);
        ClientOnly.send(type.id, bytes(type, message));
    }

    public <M> void send(PacketDistributor.Target target, M message) {
        Message<M> type = of(message);
        for (ServerPlayer player : target.players()) {
            // a stand-in player (the tests' and other mods') may have no connection to send to
            if (player.connection != null) ServerPlayNetworking.send(player, type.id, bytes(type, message));
        }
    }

    /** Apart, so a dedicated server never loads the client's networking class. */
    private static final class ClientOnly {
        static void send(ResourceLocation id, FriendlyByteBuf buf) {
            ClientPlayNetworking.send(id, buf);
        }

        static void receive(Message<?> message) {
            ClientPlayNetworking.registerGlobalReceiver(message.id,
                    (client, listener, buf, reply) -> message.received(buf, null, client));
        }
    }
}
