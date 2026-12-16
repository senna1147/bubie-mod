package com.bubie.client;

import com.bubie.Bubie;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/** 3D studio DJ headphones worn automatically while a Bubie is playing a music disc (MC 26.3). */
public class BubieHeadphonesModel extends EntityModel<BubieRenderState> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(Bubie.id("bubie_dj_headphones"), "main");

    private final ModelPart head, bandTop, bandR, bandL, cupR, cupL, glowR, glowL;
    private final boolean glowOnly;

    public BubieHeadphonesModel(ModelPart root, boolean glowOnly) {
        super(root);
        this.glowOnly = glowOnly;
        head = root.getChild("head");
        bandTop = head.getChild("band_top");
        bandR = head.getChild("band_r");
        bandL = head.getChild("band_l");
        cupR = head.getChild("cup_r");
        cupL = head.getChild("cup_l");
        glowR = head.getChild("glow_r");
        glowL = head.getChild("glow_l");
    }

    public static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition head = mesh.getRoot().addOrReplaceChild("head", CubeListBuilder.create(),
                PartPose.offset(0.0F, 16.0F, 0.0F));
        head.addOrReplaceChild("band_top",
                CubeListBuilder.create().texOffs(0, 0).addBox(-7.0F, -9.5F, -1.5F, 14, 1, 3), PartPose.ZERO);
        head.addOrReplaceChild("band_r",
                CubeListBuilder.create().texOffs(0, 6).addBox(-7.5F, -8.5F, -1.0F, 1, 3, 2), PartPose.ZERO);
        head.addOrReplaceChild("band_l",
                CubeListBuilder.create().texOffs(8, 6).addBox(6.5F, -8.5F, -1.0F, 1, 3, 2), PartPose.ZERO);
        head.addOrReplaceChild("cup_r",
                CubeListBuilder.create().texOffs(0, 14).addBox(-8.0F, -6.0F, -2.0F, 2, 4, 4), PartPose.ZERO);
        head.addOrReplaceChild("cup_l",
                CubeListBuilder.create().texOffs(16, 14).addBox(6.0F, -6.0F, -2.0F, 2, 4, 4), PartPose.ZERO);
        head.addOrReplaceChild("glow_r",
                CubeListBuilder.create().texOffs(0, 24).addBox(-8.5F, -5.0F, -1.0F, 1, 2, 2), PartPose.ZERO);
        head.addOrReplaceChild("glow_l",
                CubeListBuilder.create().texOffs(8, 24).addBox(7.5F, -5.0F, -1.0F, 1, 2, 2), PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64);
    }

    @Override
    public void setupAnim(BubieRenderState state) {
        super.setupAnim(state);
        if (state.headPose != null) head.loadPose(state.headPose);
        else BubieOutfitModel.poseHead(head, state);
        boolean base = !glowOnly;
        bandTop.visible = bandR.visible = bandL.visible = cupR.visible = cupL.visible = base;
        glowR.visible = glowL.visible = true;
    }
}
