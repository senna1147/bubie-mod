package com.bubie.fabric;

import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.server.level.ServerLevel;

public final class FakePlayerFactory {
    private FakePlayerFactory() {
    }

    public static FakePlayer get(ServerLevel level, GameProfile profile) {
        return FakePlayer.get(level, profile);
    }

    public static FakePlayer getMinecraft(ServerLevel level) {
        return FakePlayer.get(level);
    }
}
