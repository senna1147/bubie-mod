package com.bubie.mixin.client;

import com.bubie.client.Keys;
import com.bubie.client.OrbitCamera;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The "Show in world" camera moves every frame and sets its own field of view. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void bubie$frame(DeltaTracker delta, boolean renderLevel, CallbackInfo ci) {
        Keys.poll();
        OrbitCamera.onFrame(delta);
    }

    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void bubie$fov(Camera camera, float partialTick, boolean useFovSetting, CallbackInfoReturnable<Double> cir) {
        if (OrbitCamera.isActive()) cir.setReturnValue(OrbitCamera.fov(cir.getReturnValueD()));
    }
}
