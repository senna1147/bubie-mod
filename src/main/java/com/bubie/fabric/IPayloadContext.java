package com.bubie.fabric;

import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;

/** Who a packet came from (server side) or arrived at (client side). Fabric already runs handlers on the game's thread. */
public record IPayloadContext(@Nullable Player player) {
    public void enqueueWork(Runnable work) {
        work.run();
    }
}
