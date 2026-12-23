package com.bubie.fabric;

import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;

/** What a packet's handler gets, under the names the Forge branch uses. Handlers already run on the game's thread. */
public final class NetworkEvent {
    private NetworkEvent() {
    }

    /** @param sender the player who sent it, null on the client */
    public record Context(@Nullable ServerPlayer sender) {
        @Nullable
        public ServerPlayer getSender() {
            return sender;
        }

        public void enqueueWork(Runnable work) {
            work.run();
        }

        public void setPacketHandled(boolean handled) {
        }
    }
}
