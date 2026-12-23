package com.bubie.mixin.client;

import com.bubie.client.OrbitCamera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The "Show in world" camera moves every frame, before the game looks where its camera is. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "update", at = @At("HEAD"))
    private void bubie$frame(DeltaTracker delta, CallbackInfo ci) {
        OrbitCamera.onFrame(delta);
    }
}
