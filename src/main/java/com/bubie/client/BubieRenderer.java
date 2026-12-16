package com.bubie.client;

import com.bubie.entity.BubieEntity;
import com.bubie.entity.Dj;
import com.bubie.entity.Face;
import com.bubie.entity.Status;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;


public class BubieRenderer extends MobRenderer<BubieEntity, BubieModel> {

    public BubieRenderer(EntityRendererProvider.Context context) {
        super(context, new BubieModel(context.bakeLayer(BubieModel.LAYER)), 0.35F);
        addLayer(new OutfitLayer(this, new BubieOutfitModel(context.bakeLayer(BubieOutfitModel.LAYER)),
                new BubieJobHatModel(context.bakeLayer(BubieJobHatModel.LAYER)),
                new BubieHeadphonesModel(context.bakeLayer(BubieHeadphonesModel.LAYER))));
        addLayer(new FaceLayer(this));
        addLayer(new ToolLayer(this, context.getItemInHandRenderer()));
    }

    @Override
    public ResourceLocation getTextureLocation(BubieEntity bubie) {
        return LookTextures.body(bubie.getLook());
    }

    @Override
    public void render(BubieEntity bubie, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        // At 0 health a Bubie powers down instead of tipping over red: the death ticks drive the screen going off
        // (FaceLayer) and the droop (BubieModel); vanilla's flip and red tint only see deathTime, so hide it from them.
        int deathTime = bubie.deathTime, hurtTime = bubie.hurtTime;
        bubie.shutdownTicks = deathTime > 0 ? deathTime + partialTick : -1.0F;
        bubie.deathTime = 0;
        if (deathTime > 0) bubie.hurtTime = 0; // powering down, not bleeding
        try {
            super.render(bubie, yaw, partialTick, pose, buffers, light);
        } finally {
            bubie.deathTime = deathTime;
            bubie.hurtTime = hurtTime;
        }
        Status status = bubie.getStatus();
        if (status.problem && entityRenderDispatcher.distanceToSqr(bubie) < 24 * 24) {
            // a balloon with the problem, so you know why it stopped without opening the menu
            pose.pushPose();
            if (shouldShowName(bubie)) pose.translate(0.0, 0.28, 0.0);
            Component text = Component.literal("⚠ ").append(bubie.statusText()).withStyle(ChatFormatting.GOLD);
            renderNameTag(bubie, text, pose, buffers, light, partialTick);
            pose.popPose();
        } else if (entityRenderDispatcher.distanceToSqr(bubie) < 16 * 16) {
            Dj.Track track = bubie.getDjTrack();
            if (!track.isNone()) {
                pose.pushPose();
                if (shouldShowName(bubie)) pose.translate(0.0, 0.28, 0.0);
                renderNameTag(bubie, Component.literal("♪ " + track.title()).withStyle(ChatFormatting.AQUA), pose, buffers, light, partialTick);
                pose.popPose();
            }
        }
    }

    /** The face on the screen glows (an emissive layer), so you can see your Bubie at night. */
    static class FaceLayer extends RenderLayer<BubieEntity, BubieModel> {
        FaceLayer(RenderLayerParent<BubieEntity, BubieModel> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, BubieEntity bubie, float limbSwing,
                           float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
            if (bubie.isInvisible()) return;
            boolean editing = bubie.previewLook != null;
            int crt = editing ? -2 : bubie.crtFrame(partialTick);
            if (crt == -1) return; // the screen is dark
            if (crt >= 0) {
                getParentModel().renderToBuffer(pose, buffers.getBuffer(RenderType.eyes(
                        LookTextures.crt(bubie.getLook(), crt))), 0xF00000, OverlayTexture.NO_OVERLAY);
                return;
            }
            Face face = editing ? Face.IDLE : bubie.getFace();
            ResourceLocation texture;
            if (!editing && (bubie.hurtTime >= 5 || bubie.isStartleGlitch())) {
                texture = LookTextures.glitch(bubie.getLook(), bubie.tickCount);
            } else if (!editing && face == Face.MUSIC) {
                texture = LookTextures.music(bubie.getLook(), (bubie.tickCount + bubie.getId()) / 3);
            } else if (!editing && bubie.getStatus() == Status.CHARGING) {
                texture = LookTextures.charging(bubie.getLook(), Math.round(bubie.energyFraction() * 100),
                        (bubie.tickCount + bubie.getId()) / 8);
            } else if (!editing && bubie.isScreensaverActive()) {
                texture = LookTextures.screensaver(bubie.getLook(), (bubie.tickCount + bubie.getId() * 5) / 3);
            } else {
                // organic blink rhythm with an occasional quick double-blink
                int cycle = (bubie.tickCount + bubie.getId() * 13) % 110;
                boolean doubleBlink = ((bubie.tickCount + bubie.getId() * 13) / 110) % 3 == 0;
                boolean blink = !editing && face == Face.IDLE && (cycle < 3 || (doubleBlink && cycle >= 6 && cycle < 9));
                int gazeX = 0, gazeY = 0;
                if (!editing && !blink && (face == Face.IDLE || face == Face.WORK)) {
                    int[] gaze = computeGaze(bubie, netHeadYaw, headPitch);
                    gazeX = gaze[0];
                    gazeY = gaze[1];
                }
                texture = LookTextures.face(bubie.getLook(), face, blink, gazeX, gazeY);
            }
            getParentModel().renderToBuffer(pose, buffers.getBuffer(RenderType.eyes(texture)), 0xF00000,
                    OverlayTexture.NO_OVERLAY);
        }

        /**
         * Computes screen-space eye offset (-2..2 horizontally, -1..1 vertically).
         * If the local player is nearby and in front of the Bubie's monitor, the eyes subtly track the player;
         * otherwise they glance in the direction the head is turning or nodding.
         */
        private static int[] computeGaze(BubieEntity bubie, float netHeadYaw, float headPitch) {
            float yawDeg = netHeadYaw;
            float pitchDeg = headPitch;
            Player viewer = Minecraft.getInstance().player;
            if (viewer != null && viewer.level() == bubie.level() && !viewer.isSpectator()) {
                double dx = viewer.getX() - bubie.getX();
                double dz = viewer.getZ() - bubie.getZ();
                double distSq = dx * dx + dz * dz;
                if (distSq > 0.16 && distSq < 64.0) {
                    float toPlayerYaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
                    float relYaw = Mth.wrapDegrees(toPlayerYaw - bubie.yHeadRot);
                    if (Math.abs(relYaw) < 60.0F) {
                        // player is in front of the screen: eyes dart smoothly toward them
                        double dy = viewer.getEyeY() - (bubie.getY() + 0.72);
                        float relPitch = (float) (-Mth.atan2(dy, Math.sqrt(distSq)) * Mth.RAD_TO_DEG) - bubie.getXRot() * 0.5F;
                        yawDeg = relYaw * 1.4F;
                        pitchDeg = relPitch;
                    }
                }
            }
            // Note: on the front face of the head, +X in texture goes right when facing the Bubie, which corresponds
            // to the Bubie looking to its own left (negative yaw). Negate yaw so eyes look toward the target.
            int gx = Math.round(Mth.clamp(-yawDeg / 18.0F, -2.0F, 2.0F));
            int gy = Math.round(Mth.clamp(pitchDeg / 22.0F, -1.0F, 1.0F));
            return new int[]{gx, gy};
        }
    }

    /** The tool in its right hand, scaled to its little arm. */
    static class ToolLayer extends RenderLayer<BubieEntity, BubieModel> {
        private final ItemInHandRenderer items;

        ToolLayer(RenderLayerParent<BubieEntity, BubieModel> parent, ItemInHandRenderer items) {
            super(parent);
            this.items = items;
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, BubieEntity bubie, float limbSwing,
                           float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
            ItemStack stack = bubie.getMainHandItem();
            // the tool wins; with an empty hand it shows what it is carrying (Courier, Collector, Builder)
            boolean carried = stack.isEmpty();
            if (carried) stack = bubie.getCarriedPreview();
            if (stack.isEmpty()) return;
            pose.pushPose();
            getParentModel().translateToHand(HumanoidArm.RIGHT, pose);
            pose.translate(0.0F, 0.2F, 0.0F);
            pose.mulPose(Axis.XP.rotationDegrees(-90.0F));
            pose.mulPose(Axis.YP.rotationDegrees(180.0F));
            float scale = carried ? 0.5F : 0.62F;
            pose.scale(scale, scale, scale);
            pose.translate(-1.0F / 16.0F, 0.05F, -0.12F);
            items.renderItem(bubie, stack, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, false, pose, buffers, light);
            pose.popPose();
        }
    }
}
