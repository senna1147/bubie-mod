package com.bubie.client;

import com.bubie.entity.BubieBackpack;
import com.bubie.entity.Face;
import com.bubie.entity.Look;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;

/**
 * Draws the carried Bubie clinging cozily to a player's back in third-person and multiplayer,
 * complete with its custom casing/hoodie colours and live glowing CRT screen.
 */
public class BackpackBubieLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private final BubieModel bubieModel;

    public BackpackBubieLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent,
                              EntityModelSet models) {
        super(parent);
        this.bubieModel = new BubieModel(models.bakeLayer(BubieModel.LAYER));
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
                       float netHeadYaw, float headPitch) {
        if (player.isInvisible()) return;
        BubieBackpack.ClientView view = BubieBackpack.clientView(player.getId());
        if (view == null) return;

        Look look = view.look();
        Face face = view.activeFace(player.level().getGameTime());
        boolean blink = face == Face.IDLE && (player.tickCount + player.getId() * 11) % 100 < 3;

        pose.pushPose();
        getParentModel().body.translateAndRotate(pose);
        // perched high on the player's back, facing outward so friends behind see its glowing screen
        float bob = Mth.sin(ageInTicks * 0.12F) * 0.015F;
        pose.translate(0.0F, -0.34F + bob, 0.34F);
        pose.mulPose(Axis.YP.rotationDegrees(180.0F));
        pose.scale(0.62F, 0.62F, 0.62F);

        bubieModel.root().getAllParts().forEach(p -> p.resetPose());
        bubieModel.head().zRot = Mth.sin(ageInTicks * 0.08F) * 0.05F;
        // little arms reaching forward around the player's shoulders
        bubieModel.root().getChild("right_arm").xRot = -0.85F;
        bubieModel.root().getChild("left_arm").xRot = -0.85F;
        bubieModel.root().getChild("right_leg").xRot = 0.25F;
        bubieModel.root().getChild("left_leg").xRot = 0.25F;

        bubieModel.renderToBuffer(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(LookTextures.body(look))),
                light, OverlayTexture.NO_OVERLAY);
        bubieModel.renderToBuffer(pose, buffers.getBuffer(RenderType.eyes(LookTextures.face(look, face, blink))),
                0xF00000, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
}
