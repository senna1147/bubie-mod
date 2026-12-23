package com.bubie.mixin.client;

import com.bubie.client.OrbitCamera;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides the player's own body while the "Show in world" camera is still inside it. */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    @Inject(method = "submit", at = @At("HEAD"), cancellable = true)
    private void bubie$hide(EntityRenderState state, CameraRenderState camera, double x, double y, double z, PoseStack pose,
                            SubmitNodeCollector collector, CallbackInfo ci) {
        if (state instanceof AvatarRenderState avatar && OrbitCamera.hides(avatar)) ci.cancel();
    }
}
