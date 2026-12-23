package com.bubie.mixin.client;

import com.bubie.client.Keys;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/** Keeps Bubie's keys from taking a key away from another mapping (see {@link Keys}). */
@Mixin(KeyMapping.class)
public abstract class KeyMappingMixin {
    @Shadow
    @Final
    private static Map<String, KeyMapping> ALL;
    @Shadow
    @Final
    private static Map<InputConstants.Key, KeyMapping> MAP;
    @Shadow
    private InputConstants.Key key;

    @Inject(method = "resetMapping", at = @At("TAIL"))
    private static void bubie$shareKeys(CallbackInfo ci) {
        MAP.values().removeIf(mapping -> mapping.getCategory().equals(Keys.CATEGORY));
        for (KeyMapping mapping : ALL.values()) {
            if (!mapping.getCategory().equals(Keys.CATEGORY)) MAP.putIfAbsent(((KeyMappingMixin) (Object) mapping).key, mapping);
        }
    }
}
