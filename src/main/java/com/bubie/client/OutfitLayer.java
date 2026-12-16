package com.bubie.client;

import com.bubie.Bubie;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.JobType;
import com.bubie.entity.Look;
import com.bubie.entity.Outfit;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * Draws the 3D pieces of the worn outfit, or with no outfit on, the hat of the Bubie's job. The empty head/torso of
 * those models copy the pose of the animated Bubie model, so hats sit on the monitor and collars on the body through
 * every pose, and the face screen below is never covered. An outfit wears its own hat unless the look editor puts the
 * job hat over it (then the outfit's head pieces are hidden, the two would clip, and its body stays); in the bare
 * hoodie the job hat shows unless turned off.
 */
public class OutfitLayer extends RenderLayer<BubieEntity, BubieModel> {
    /** Every profession hat lives in this one atlas (tools/gen_textures.py). */
    private static final ResourceLocation JOB_HATS = Bubie.id("textures/entity/outfit/job_hats.png");
    private static final ResourceLocation DJ_HEADPHONES = Bubie.id("textures/entity/outfit/dj_headphones.png");
    private final BubieOutfitModel model;
    private final BubieJobHatModel hats;
    private final BubieHeadphonesModel headphones;

    public OutfitLayer(RenderLayerParent<BubieEntity, BubieModel> parent, BubieOutfitModel model,
                       BubieJobHatModel hats, BubieHeadphonesModel headphones) {
        super(parent);
        this.model = model;
        this.hats = hats;
        this.headphones = headphones;
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, BubieEntity bubie, float limbSwing,
                       float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        if (bubie.isInvisible()) return;
        Look look = bubie.getLook();
        Outfit outfit = look.outfitType();
        JobType job = bubie.getJob();
        boolean djPlaying = !bubie.getDjTrack().isNone();
        // a job without a hat never leaves the head bare: the outfit keeps its own hat then; DJ headphones replace hats
        boolean jobHat = !djPlaying && look.showsJobHat() && BubieJobHatModel.hasHat(job);
        if (outfit != Outfit.NONE) {
            model.setup(bubie, limbSwingAmount, ageInTicks, jobHat || djPlaying);
            model.head().copyFrom(getParentModel().head());
            model.torso().copyFrom(getParentModel().torso());
            model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(outfit.texture3d())),
                    light, OverlayTexture.NO_OVERLAY);
        }
        int overlay = LivingEntityRenderer.getOverlayCoords(bubie, 0.0F);
        if (djPlaying) {
            headphones.showAll();
            headphones.head().copyFrom(getParentModel().head());
            headphones.renderToBuffer(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(DJ_HEADPHONES)), light, overlay);
            headphones.glowOnly();
            headphones.renderToBuffer(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(DJ_HEADPHONES)),
                    LightTexture.FULL_BRIGHT, overlay);
            return;
        }
        if (!jobHat) return;
        hats.setup(job);
        hats.head().copyFrom(getParentModel().head());
        // the hat flashes red with the Bubie when it is hit (a Dummy is hit a lot)
        hats.renderToBuffer(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(JOB_HATS)), light, overlay);
        if (job == JobType.MINER) {
            // the head lamp is lit: drawn again at full brightness, so it shines in a dark tunnel
            hats.lampOnly();
            hats.renderToBuffer(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(JOB_HATS)),
                    LightTexture.FULL_BRIGHT, overlay);
        }
    }
}
