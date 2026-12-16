package com.bubie.client;

import com.bubie.Bubie;
import com.bubie.entity.Face;
import com.bubie.entity.Mode;
import com.bubie.entity.Outfit;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

/**
 * The 3D pieces of the outfits (hats, pompom, bell, collar), drawn on top of the animated {@link BubieModel}.
 * Computes the same head/torso pose from {@link BubieRenderState} so deferred submission stays accurate even with
 * many Bubies in one frame.
 */
public class BubieOutfitModel extends EntityModel<BubieRenderState> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(Bubie.id("bubie_outfit"), "main");

    private final ModelPart head, torso;
    private final ModelPart santaHat, santaPompom, elfHat, elfBell, elfCollar;
    private final ModelPart maidBand, maidRibbonLeft, maidRibbonRight, maidSkirt, maidBow, maidBowTails;
    private final ModelPart wizardHat, wizardTip, wizardCollar;
    private final ModelPart astroGear, astroAntenna, astroPack;
    private final ModelPart catEars, catEarLeft, catEarRight, catTail;

    public BubieOutfitModel(ModelPart root) {
        super(root);
        head = root.getChild("head");
        torso = root.getChild("torso");
        santaHat = head.getChild("santa_hat");
        santaPompom = santaHat.getChild("tip").getChild("pompom");
        elfHat = head.getChild("elf_hat");
        elfBell = elfHat.getChild("tip").getChild("bell");
        elfCollar = torso.getChild("elf_collar");
        maidBand = head.getChild("maid_band");
        maidRibbonLeft = maidBand.getChild("ribbon_left");
        maidRibbonRight = maidBand.getChild("ribbon_right");
        maidSkirt = torso.getChild("maid_skirt");
        maidBow = torso.getChild("maid_bow");
        maidBowTails = maidBow.getChild("bow_tails");
        wizardHat = head.getChild("wizard_hat");
        wizardTip = wizardHat.getChild("cone_tip");
        wizardCollar = torso.getChild("wizard_collar");
        astroGear = head.getChild("astro_gear");
        astroAntenna = astroGear.getChild("antenna");
        astroPack = torso.getChild("astro_pack");
        catEars = head.getChild("cat_ears");
        catEarLeft = catEars.getChild("ear_left");
        catEarRight = catEars.getChild("ear_right");
        catTail = torso.getChild("cat_tail");
    }

    public static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition parts = mesh.getRoot();
        PartDefinition head = parts.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.offset(0.0F, 16.0F, 0.0F));
        PartDefinition torso = parts.addOrReplaceChild("torso", CubeListBuilder.create(), PartPose.offset(0.0F, 21.0F, 0.0F));

        // Santa: a white fur band around the monitor, a red hat in steps leaning right, a pompom on the tip.
        PartDefinition santa = head.addOrReplaceChild("santa_hat", CubeListBuilder.create(), PartPose.ZERO);
        santa.addOrReplaceChild("brim",
                CubeListBuilder.create().texOffs(0, 0).addBox(-6.5F, -9.5F, -4.5F, 13, 2, 9), PartPose.ZERO);
        santa.addOrReplaceChild("base",
                CubeListBuilder.create().texOffs(0, 12).addBox(-4.5F, -11.5F, -3.5F, 9, 2, 7), PartPose.ZERO);
        santa.addOrReplaceChild("middle",
                CubeListBuilder.create().texOffs(0, 22).addBox(-3.0F, -2.0F, -2.5F, 6, 2, 5),
                PartPose.offsetAndRotation(0.0F, -11.5F, 0.0F, 0.0F, 0.0F, 0.18F));
        PartDefinition santaTip = santa.addOrReplaceChild("tip",
                CubeListBuilder.create().texOffs(0, 30).addBox(-2.0F, -2.0F, -2.0F, 4, 2, 4),
                PartPose.offsetAndRotation(1.0F, -13.0F, 0.0F, 0.0F, 0.0F, 0.55F));
        santaTip.addOrReplaceChild("pompom",
                CubeListBuilder.create().texOffs(0, 37).addBox(-1.5F, -1.5F, -1.5F, 3, 3, 3),
                PartPose.offset(3.0F, -2.0F, 0.0F));

        // Elf: a red jagged band, a tall green hat leaning back, and a golden bell.
        PartDefinition elf = head.addOrReplaceChild("elf_hat", CubeListBuilder.create(), PartPose.ZERO);
        elf.addOrReplaceChild("brim",
                CubeListBuilder.create().texOffs(0, 0).addBox(-6.5F, -9.5F, -4.5F, 13, 2, 9), PartPose.ZERO);
        elf.addOrReplaceChild("base",
                CubeListBuilder.create().texOffs(0, 12).addBox(-4.5F, -11.5F, -3.5F, 9, 2, 7), PartPose.ZERO);
        elf.addOrReplaceChild("middle",
                CubeListBuilder.create().texOffs(0, 22).addBox(-3.0F, -3.0F, -2.5F, 6, 3, 5),
                PartPose.offsetAndRotation(0.0F, -11.5F, 0.0F, 0.0F, 0.0F, -0.12F));
        PartDefinition elfTip = elf.addOrReplaceChild("tip",
                CubeListBuilder.create().texOffs(0, 31).addBox(-1.5F, -3.0F, -1.5F, 3, 3, 3),
                PartPose.offsetAndRotation(0.0F, -14.5F, -0.5F, -0.12F, 0.0F, -0.30F));
        elfTip.addOrReplaceChild("bell",
                CubeListBuilder.create().texOffs(0, 38).addBox(-1.0F, -1.0F, -1.0F, 2, 2, 2),
                PartPose.offset(0.0F, -3.0F, 0.0F));

        // Maid: slim lace headband, tiered central frill crest, hanging side ribbons, pleated skirt hem, and back bow.
        PartDefinition maid = head.addOrReplaceChild("maid_band", CubeListBuilder.create(), PartPose.ZERO);
        maid.addOrReplaceChild("band",
                CubeListBuilder.create().texOffs(0, 0).addBox(-6.5F, -8.8F, -2.0F, 13, 1, 3), PartPose.ZERO);
        maid.addOrReplaceChild("frill_center",
                CubeListBuilder.create().texOffs(0, 6).addBox(-4.5F, -10.8F, -1.0F, 9, 2, 1), PartPose.ZERO);
        maid.addOrReplaceChild("frill_top",
                CubeListBuilder.create().texOffs(22, 6).addBox(-2.5F, -11.8F, -1.0F, 5, 1, 1), PartPose.ZERO);
        maid.addOrReplaceChild("ribbon_left",
                CubeListBuilder.create().texOffs(0, 12).addBox(-1.0F, 0.0F, -1.0F, 1, 3, 2),
                PartPose.offset(-6.0F, -8.3F, -0.5F));
        maid.addOrReplaceChild("ribbon_right",
                CubeListBuilder.create().texOffs(8, 12).addBox(0.0F, 0.0F, -1.0F, 1, 3, 2),
                PartPose.offset(6.0F, -8.3F, -0.5F));

        torso.addOrReplaceChild("elf_collar",
                CubeListBuilder.create().texOffs(0, 44).addBox(-3.5F, -4.5F, -2.5F, 7, 1, 5), PartPose.ZERO);
        torso.addOrReplaceChild("maid_skirt",
                CubeListBuilder.create().texOffs(0, 20).addBox(-3.5F, -1.0F, -2.5F, 7, 1, 5), PartPose.ZERO);
        PartDefinition bow = torso.addOrReplaceChild("maid_bow",
                CubeListBuilder.create().texOffs(0, 28).addBox(-2.0F, -3.5F, 2.0F, 4, 2, 1), PartPose.ZERO);
        bow.addOrReplaceChild("bow_tails",
                CubeListBuilder.create().texOffs(12, 28).addBox(-1.0F, 0.0F, -0.5F, 2, 2, 1),
                PartPose.offset(0.0F, -1.6F, 2.5F));

        PartDefinition wizard = head.addOrReplaceChild("wizard_hat", CubeListBuilder.create(), PartPose.ZERO);
        wizard.addOrReplaceChild("brim",
                CubeListBuilder.create().texOffs(0, 0).addBox(-8.0F, -9.0F, -6.0F, 16, 1, 12), PartPose.ZERO);
        wizard.addOrReplaceChild("cone_base",
                CubeListBuilder.create().texOffs(0, 14).addBox(-5.0F, -12.0F, -4.0F, 10, 3, 8), PartPose.ZERO);
        wizard.addOrReplaceChild("cone_mid",
                CubeListBuilder.create().texOffs(0, 26).addBox(-3.0F, -3.0F, -2.5F, 6, 3, 5),
                PartPose.offsetAndRotation(0.0F, -12.0F, 0.0F, 0.0F, 0.0F, -0.14F));
        wizard.addOrReplaceChild("cone_tip",
                CubeListBuilder.create().texOffs(24, 26).addBox(-1.5F, -3.0F, -1.5F, 3, 3, 3),
                PartPose.offsetAndRotation(-0.4F, -14.8F, 0.0F, 0.0F, 0.0F, -0.36F));
        torso.addOrReplaceChild("wizard_collar",
                CubeListBuilder.create().texOffs(0, 36).addBox(-3.5F, -4.8F, -2.5F, 7, 1, 5), PartPose.ZERO);

        PartDefinition astro = head.addOrReplaceChild("astro_gear", CubeListBuilder.create(), PartPose.ZERO);
        astro.addOrReplaceChild("band",
                CubeListBuilder.create().texOffs(0, 0).addBox(-6.5F, -9.0F, -4.5F, 13, 1, 9), PartPose.ZERO);
        PartDefinition antenna = astro.addOrReplaceChild("antenna",
                CubeListBuilder.create().texOffs(0, 12).addBox(-0.5F, -3.5F, -0.5F, 1, 4, 1),
                PartPose.offset(4.5F, -9.0F, 0.0F));
        antenna.addOrReplaceChild("tip",
                CubeListBuilder.create().texOffs(6, 12).addBox(-1.0F, -4.5F, -1.0F, 2, 1, 2), PartPose.ZERO);
        torso.addOrReplaceChild("astro_pack",
                CubeListBuilder.create().texOffs(0, 20).addBox(-2.5F, -4.5F, 2.0F, 5, 4, 2), PartPose.ZERO);

        PartDefinition cat = head.addOrReplaceChild("cat_ears", CubeListBuilder.create(), PartPose.ZERO);
        cat.addOrReplaceChild("ear_left",
                CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -3.0F, -1.0F, 3, 3, 2),
                PartPose.offset(-4.0F, -8.0F, -1.0F));
        cat.addOrReplaceChild("ear_right",
                CubeListBuilder.create().texOffs(12, 0).addBox(-1.5F, -3.0F, -1.0F, 3, 3, 2),
                PartPose.offset(4.0F, -8.0F, -1.0F));
        PartDefinition tail = torso.addOrReplaceChild("cat_tail",
                CubeListBuilder.create().texOffs(0, 8).addBox(-0.5F, -0.5F, 0.0F, 1, 1, 4),
                PartPose.offsetAndRotation(0.0F, -1.2F, 2.0F, 0.35F, 0.0F, 0.0F));
        tail.addOrReplaceChild("tail_tip",
                CubeListBuilder.create().texOffs(12, 8).addBox(-0.5F, -2.0F, 3.0F, 1, 2, 1), PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64);
    }

    @Override
    public void setupAnim(BubieRenderState state) {
        super.setupAnim(state);
        Outfit outfit = state.look.outfitType();
        // with the job hat over it, the outfit's head pieces stay hidden; its body pieces stay
        santaHat.visible = outfit == Outfit.SANTA && !state.bareHead;
        elfHat.visible = outfit == Outfit.ELF && !state.bareHead;
        elfCollar.visible = outfit == Outfit.ELF;
        maidBand.visible = outfit == Outfit.MAID && !state.bareHead;
        maidSkirt.visible = outfit == Outfit.MAID;
        maidBow.visible = outfit == Outfit.MAID;
        wizardHat.visible = outfit == Outfit.WIZARD && !state.bareHead;
        wizardCollar.visible = outfit == Outfit.WIZARD;
        astroGear.visible = outfit == Outfit.ASTRO && !state.bareHead;
        astroPack.visible = outfit == Outfit.ASTRO;
        catEars.visible = outfit == Outfit.CAT && !state.bareHead;
        catTail.visible = outfit == Outfit.CAT;

        // the head and torso where BubieModel put them this frame (gestures, swings and all)
        if (state.headPose != null && state.torsoPose != null) {
            head.loadPose(state.headPose);
            torso.loadPose(state.torsoPose);
        } else {
            poseHead(head, state);
            if (state.mode == Mode.STAY) torso.y += 3.0F;
            if (state.face == Face.MUSIC) torso.zRot = Mth.sin(state.ageInTicks * Mth.PI / 5.0F * 0.5F) * 0.05F;
            if (state.swingAnimation > 0.0F) {
                torso.yRot = Mth.sin(state.swingAnimation * Mth.PI) * 0.15F;
            }
        }

        float walk = Math.min(1.0F, state.walkAnimationSpeed * 1.4F);
        float sway = Mth.sin(state.ageInTicks * 0.12F) * 0.07F + Mth.cos(state.ageInTicks * 0.40F) * 0.05F * walk;
        if (outfit == Outfit.SANTA) {
            santaPompom.zRot = sway * 1.4F;
            santaPompom.xRot = sway * 0.8F;
        } else if (outfit == Outfit.ELF) {
            elfBell.zRot = -sway;
            elfBell.xRot = sway * 0.6F;
        } else if (outfit == Outfit.MAID) {
            maidRibbonLeft.zRot = 0.08F + sway * 1.2F;
            maidRibbonRight.zRot = -0.08F - sway * 1.2F;
            maidBowTails.xRot = 0.12F + Math.abs(sway) * 1.6F;
        } else if (outfit == Outfit.WIZARD) {
            wizardTip.zRot = -0.36F + sway * 1.1F;
        } else if (outfit == Outfit.ASTRO) {
            astroAntenna.zRot = sway * 1.5F;
            astroAntenna.xRot = sway * 0.9F;
        } else if (outfit == Outfit.CAT) {
            catTail.yRot = Mth.sin(state.ageInTicks * (0.16F + walk * 0.25F)) * (0.28F + walk * 0.22F);
            float earCycle = (state.ageInTicks + state.entityId * 17.0F) % 120.0F;
            if (earCycle < 8.0F) {
                catEarRight.zRot = Mth.sin(earCycle * 0.8F) * 0.22F;
            }
        }
    }

    /** The pose BubieModel gives its head (look, bob, sitting, sleeping, dancing), for models drawn on top of it. */
    static void poseHead(ModelPart head, BubieRenderState state) {
        head.yRot = state.yRot * Mth.DEG_TO_RAD;
        head.xRot = state.xRot * Mth.DEG_TO_RAD * 0.5F;
        head.y += Mth.sin(state.ageInTicks * 0.08F) * 0.25F;
        if (state.mode == Mode.STAY) head.y += 3.0F;
        if (state.face == Face.SLEEP) {
            head.xRot = 0.3F;
            head.y += 0.4F;
        } else if (state.face == Face.MUSIC) {
            float beat = state.ageInTicks * Mth.PI / 5.0F;
            head.zRot = Mth.sin(beat * 0.5F) * 0.12F;
            head.y += Math.abs(Mth.sin(beat)) * -0.6F;
        }
    }
}
