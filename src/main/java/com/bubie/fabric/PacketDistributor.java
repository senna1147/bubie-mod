package com.bubie.fabric;

import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

/** Who a packet goes to, under the names the Forge branch uses. */
public final class PacketDistributor<T> {
    public static final PacketDistributor<ServerPlayer> PLAYER = new PacketDistributor<>(Set::of);
    public static final PacketDistributor<Entity> TRACKING_ENTITY_AND_SELF = new PacketDistributor<>(entity -> {
        Set<ServerPlayer> players = new LinkedHashSet<>(PlayerLookup.tracking(entity));
        if (entity instanceof ServerPlayer self) players.add(self);
        return players;
    });

    private final Function<T, Set<ServerPlayer>> players;

    private PacketDistributor(Function<T, Set<ServerPlayer>> players) {
        this.players = players;
    }

    public Target with(Supplier<? extends T> who) {
        return new Target(players.apply(who.get()));
    }

    public record Target(Set<ServerPlayer> players) {
    }
}
