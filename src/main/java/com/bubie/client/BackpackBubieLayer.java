package com.bubie.client;

import com.bubie.entity.BubieBackpack;
import com.bubie.entity.Face;
import com.bubie.entity.Look;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;

/**
 * Draws the carried Bubie clinging cozily to a player's back in third-person and multiplayer,
 * complete with its custom casing/hoodie colours and live glowing CRT screen.
 */
public class BackpackBubieLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    private final BackpackModel bubieModel;

    public BackpackBubieLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent, EntityModelSet models) {
        super(parent);
        this.bubieModel = new BackpackModel(models.bakeLayer(BubieModel.LAYER));
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state,
                       float yRot, float xRot) {
        if (state.isInvisible) return;
        BubieBackpack.ClientView view = BubieBackpack.clientView(state.id);
        if (view == null) return;

        Look look = view.look();
        Minecraft mc = Minecraft.getInstance();
        long gameTime = mc.level != null ? mc.level.getGameTime() : 0L;
        Face face = view.activeFace(gameTime);
        boolean blink = face == Face.IDLE && ((int) state.ageInTicks + state.id * 11) % 100 < 3;

        pose.pushPose();
        getParentModel().body.translateAndRotate(pose);
        // perched high on the player's back, facing outward so friends behind see its glowing screen
        float bob = Mth.sin(state.ageInTicks * 0.12F) * 0.015F;
        pose.translate(0.0F, -0.34F + bob, 0.34F);
        pose.rotateDegrees(Axis.YP, 180.0F);
        pose.scale(0.62F, 0.62F, 0.62F);

        collector.order(1).submitModel(bubieModel, state, pose, bubieModel.renderType(LookTextures.body(look)),
                light, OverlayTexture.NO_OVERLAY, state.outlineColor);
        collector.order(2).submitModel(bubieModel, state, pose, RenderTypes.eyes(LookTextures.face(look, face, blink)),
                0xF00000, OverlayTexture.NO_OVERLAY, state.outlineColor);
        pose.popPose();
    }

    private static final class BackpackModel extends EntityModel<AvatarRenderState> {
        private final ModelPart head, hood, rightArm, leftArm, rightLeg, leftLeg;

        BackpackModel(ModelPart root) {
            super(root);
            this.head = root.getChild("head");
            this.hood = root.getChild("torso").getChild("hood");
            this.rightArm = root.getChild("right_arm");
            this.leftArm = root.getChild("left_arm");
            this.rightLeg = root.getChild("right_leg");
            this.leftLeg = root.getChild("left_leg");
        }

        @Override
        public void setupAnim(AvatarRenderState state) {
            super.setupAnim(state);
            BubieBackpack.ClientView view = BubieBackpack.clientView(state.id);
            hood.visible = view == null || !view.look().outfitType().hidesHood();
            head.zRot = Mth.sin(state.ageInTicks * 0.08F) * 0.05F;
            rightArm.xRot = -0.85F;
            leftArm.xRot = -0.85F;
            rightLeg.xRot = 0.25F;
            leftLeg.xRot = 0.25F;
        }
    }
}
