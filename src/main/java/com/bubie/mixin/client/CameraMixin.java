package com.bubie.mixin.client;

import com.bubie.client.OrbitCamera;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The "Show in world" camera sets its own field of view. */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void bubie$fov(float partialTick, CallbackInfoReturnable<Float> cir) {
        if (OrbitCamera.isActive()) cir.setReturnValue(OrbitCamera.fov(cir.getReturnValueF()));
    }
}
