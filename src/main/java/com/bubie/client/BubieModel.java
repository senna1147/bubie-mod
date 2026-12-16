package com.bubie.client;

import com.bubie.Bubie;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.Gesture;
import com.bubie.entity.JobType;
import com.bubie.entity.Face;
import com.bubie.entity.Mode;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;

/**
 * The mascot from bubie.gg in blocks, one block tall: a cream CRT monitor for a head (wider than the body, with the
 * tube sticking out the back), a black hoodie with its hood down, and short cream arms and legs.
 * Texture layout: see tools/gen_textures.py.
 */
public class BubieModel extends HierarchicalModel<BubieEntity> implements ArmedModel {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(Bubie.id("bubie"), "main");

    private final ModelPart root, head, torso, hood, rightArm, leftArm, rightLeg, leftLeg;

    public BubieModel(ModelPart root) {
        this.root = root;
        head = root.getChild("head");
        torso = root.getChild("torso");
        hood = torso.getChild("hood");
        rightArm = root.getChild("right_arm");
        leftArm = root.getChild("left_arm");
        rightLeg = root.getChild("right_leg");
        leftLeg = root.getChild("left_leg");
    }

    public static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition parts = mesh.getRoot();
        PartDefinition head = parts.addOrReplaceChild("head",
                CubeListBuilder.create().texOffs(0, 0).addBox(-6.0F, -8.0F, -4.0F, 12, 8, 8),
                PartPose.offset(0.0F, 16.0F, 0.0F));
        head.addOrReplaceChild("tube",
                CubeListBuilder.create().texOffs(0, 16).addBox(-4.0F, -7.0F, 4.0F, 8, 6, 3),
                PartPose.ZERO);
        PartDefinition torso = parts.addOrReplaceChild("torso",
                CubeListBuilder.create().texOffs(0, 26).addBox(-3.0F, -5.0F, -2.0F, 6, 5, 4),
                PartPose.offset(0.0F, 21.0F, 0.0F));
        torso.addOrReplaceChild("hood",
                CubeListBuilder.create().texOffs(24, 26).addBox(-2.5F, -5.0F, 2.0F, 5, 2, 2),
                PartPose.ZERO);
        parts.addOrReplaceChild("right_arm",
                CubeListBuilder.create().texOffs(42, 0).addBox(-1.0F, -1.0F, -1.0F, 2, 5, 2),
                PartPose.offset(-4.0F, 17.0F, 0.0F));
        parts.addOrReplaceChild("left_arm",
                CubeListBuilder.create().texOffs(42, 8).addBox(-1.0F, -1.0F, -1.0F, 2, 5, 2),
                PartPose.offset(4.0F, 17.0F, 0.0F));
        parts.addOrReplaceChild("right_leg",
                CubeListBuilder.create().texOffs(52, 0).addBox(-1.0F, 0.0F, -1.0F, 2, 3, 2),
                PartPose.offset(-1.5F, 21.0F, 0.0F));
        parts.addOrReplaceChild("left_leg",
                CubeListBuilder.create().texOffs(52, 6).addBox(-1.0F, 0.0F, -1.0F, 2, 3, 2),
                PartPose.offset(1.5F, 21.0F, 0.0F));
        return LayerDefinition.create(mesh, 64, 64);
    }

    @Override
    public ModelPart root() {
        return root;
    }

    @Override
    public void setupAnim(BubieEntity bubie, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
        root.getAllParts().forEach(ModelPart::resetPose);
        hood.visible = !bubie.getLook().outfitType().hidesHood();
        Face face = bubie.getFace();

        // a heavy head: turns fully, nods only halfway, with damped secondary inertia from movement and turns
        float partial = Mth.clamp(ageInTicks - bubie.tickCount, 0.0F, 1.0F);
        float lagX = Mth.lerp(partial, bubie.prevHeadLagX, bubie.headLagX);
        float lagZ = Mth.lerp(partial, bubie.prevHeadLagZ, bubie.headLagZ);
        float squash = Mth.lerp(partial, bubie.prevLandSquash, bubie.landSquash);

        head.yRot = netHeadYaw * Mth.DEG_TO_RAD;
        head.xRot = headPitch * Mth.DEG_TO_RAD * 0.5F + lagX;
        head.zRot = lagZ;
        torso.zRot = lagZ * 0.25F;
        head.y += (Mth.sin(ageInTicks * 0.08F) + 1.0F) * 0.15F; // idle bob, down only: a rising head opens a gap

        float walk = limbSwing * 0.9F;
        float swing = Math.min(1.0F, limbSwingAmount * 1.4F);
        rightLeg.xRot = Mth.cos(walk) * 1.2F * swing;
        leftLeg.xRot = Mth.cos(walk + Mth.PI) * 1.2F * swing;
        rightArm.xRot = Mth.cos(walk + Mth.PI) * 0.9F * swing;
        leftArm.xRot = Mth.cos(walk) * 0.9F * swing;
        rightArm.zRot = 0.08F;
        leftArm.zRot = -0.08F;

        boolean seated = bubie.getMode() == Mode.STAY || (bubie.isDockedAtStation() && limbSwingAmount < 0.08F);
        if (seated) {
            // sitting: everything drops by a leg's length, legs stick out in front
            for (ModelPart part : new ModelPart[]{head, torso, rightArm, leftArm, rightLeg, leftLeg}) part.y += 3.0F;
            rightLeg.xRot = -Mth.HALF_PI;
            leftLeg.xRot = -Mth.HALF_PI;
            rightLeg.yRot = 0.15F;
            leftLeg.yRot = -0.15F;
            rightArm.xRot = -0.35F;
            leftArm.xRot = -0.35F;
            // occasional cozy foot-dangling while sitting awake (not while docked and charging)
            if (bubie.getMode() == Mode.STAY && !bubie.isScreensaverActive() && face != Face.SLEEP && face != Face.MUSIC) {
                float cycle = (ageInTicks + bubie.getId() * 19.0F) % 150.0F;
                if (cycle < 36.0F) {
                    float kick = Mth.sin(cycle * 0.35F) * Mth.sin(cycle / 36.0F * Mth.PI) * 0.24F;
                    rightLeg.xRot += kick;
                    leftLeg.xRot -= kick;
                }
            }
        }

        boolean gesturing = false;
        for (Gesture g : Gesture.values()) gesturing |= bubie.gestureState(g).isStarted();
        if (gesturing) {
            // the gesture poses the body; the face alone follows its mood (no wave or droop on top)
        } else if (face == Face.SLEEP || bubie.isScreensaverActive()) {
            // dozing / screensaver: heavy CRT monitor gently droops with a slow breathing sway
            head.xRot += 0.26F + Mth.sin(ageInTicks * 0.045F) * 0.04F;
            head.y += 0.45F;
        } else if (face == Face.ALERT && attackTime <= 0.0F) {
            // spotting a Creeper: stiffens up and points toward the danger
            rightArm.xRot = -1.45F;
            rightArm.zRot = 0.1F;
            leftArm.zRot = -0.42F;
            head.xRot -= 0.08F;
        } else if (bubie.isExposedToRain() && attackTime <= 0.0F) {
            // shielding the CRT screen from rain with both little arms
            rightArm.xRot = -2.35F;
            leftArm.xRot = -2.35F;
            rightArm.zRot = 0.55F;
            leftArm.zRot = -0.55F;
            head.xRot += 0.16F;
            head.y += 0.45F;
        } else if (bubie.isWarmingHands() && attackTime <= 0.0F) {
            // warming hands gently toward a campfire or lit furnace
            float rub = Mth.sin(ageInTicks * 0.22F) * 0.14F;
            rightArm.xRot = -1.15F + rub;
            leftArm.xRot = -1.15F - rub;
            rightArm.zRot = -0.18F;
            leftArm.zRot = 0.18F;
            torso.xRot = 0.10F;
        } else if (face == Face.HAPPY) {
            leftArm.zRot = -2.5F + Mth.sin(ageInTicks * 0.6F) * 0.35F; // wave
            leftArm.xRot = 0.0F;
        } else if (face == Face.MUSIC) {
            // dancing to the beat (about 120 bpm): head nods and sways, arms pump; walking still moves the legs
            float beat = ageInTicks * Mth.PI / 5.0F;
            head.zRot += Mth.sin(beat * 0.5F) * 0.12F;
            head.y += Math.abs(Mth.sin(beat)) * 0.6F; // nods down on the beat (up would lift it off the hoodie)
            torso.zRot += Mth.sin(beat * 0.5F) * 0.05F;
            if (limbSwingAmount < 0.1F && attackTime <= 0.0F) {
                rightArm.zRot = 0.5F + Mth.sin(beat) * 0.35F;
                leftArm.zRot = -0.5F - Mth.sin(beat) * 0.35F;
                rightArm.xRot = -0.4F;
                leftArm.xRot = -0.4F;
            }
        }

        // elastic landing squash: upper body sinks slightly into the legs, arms flare out
        if (squash > 0.01F && !seated) {
            for (ModelPart part : new ModelPart[]{head, torso, rightArm, leftArm}) part.y += 1.15F * squash;
            rightArm.zRot += 0.22F * squash;
            leftArm.zRot -= 0.22F * squash;
        }

        if (attackTime > 0.0F) {
            jobSwing(bubie.getJob(), attackTime);
        } else if (!bubie.getMainHandItem().isEmpty() && limbSwingAmount < 0.1F && bubie.getMode() != Mode.STAY) {
            rightArm.xRot = -0.35F; // holding the tool out a little
        }

        if (bubie.shutdownTicks >= 0.0F) {
            // powering down: the head droops and the arms fall, like a robot with its plug pulled
            float f = Math.min(1.0F, bubie.shutdownTicks / 14.0F);
            f = f * f * (3.0F - 2.0F * f);
            head.xRot += 0.22F * f;
            head.y += 1.8F * f;
            torso.y += 0.6F * f;
            for (ModelPart arm : new ModelPart[]{rightArm, leftArm}) {
                arm.xRot = Mth.lerp(f, arm.xRot, 0.25F);
                arm.zRot *= 1.0F - f;
                arm.y += 0.6F * f;
            }
        }

        // short gestures (keyframes) on top of everything above
        for (Gesture g : Gesture.values()) animate(bubie.gestureState(g), BubieAnimations.of(g), ageInTicks);
    }

    /**
     * The tool swing of each job, over one swing (attackTime 0..1). DEMO: a first pass to see the difference between
     * jobs; the timing follows the vanilla swing (6 ticks).
     */
    private void jobSwing(JobType job, float a) {
        switch (job) {
            case LUMBERJACK -> {
                // two hands on the axe: up over the head, then a hard chop
                // a diagonal chop: wound up over the right shoulder (visible beside the head), down across the body
                float arms = curve(a, 0.0F, 0.0F, 0.35F, -2.6F, 0.55F, -0.5F, 1.0F, -0.2F);
                float side = curve(a, 0.0F, 0.0F, 0.35F, 0.75F, 0.55F, -0.3F, 1.0F, 0.0F);
                rightArm.xRot = arms;
                leftArm.xRot = arms;
                rightArm.zRot = side;
                leftArm.zRot = side * 0.6F + 0.2F;
                float twist = curve(a, 0.0F, 0.0F, 0.35F, -0.35F, 0.55F, 0.25F, 1.0F, 0.0F);
                torso.yRot = twist;
                head.yRot += twist * 0.5F;
                torso.xRot = curve(a, 0.0F, 0.0F, 0.35F, -0.12F, 0.55F, 0.28F, 1.0F, 0.0F);
                head.xRot += curve(a, 0.0F, 0.0F, 0.35F, -0.15F, 0.55F, 0.25F, 1.0F, 0.0F);
            }
            case MINER, QUARRY -> {
                // a quick, short peck with the pickaxe
                rightArm.xRot = curve(a, 0.0F, -0.35F, 0.3F, -2.0F, 0.5F, -0.8F, 1.0F, -0.35F);
                rightArm.zRot = curve(a, 0.0F, 0.08F, 0.3F, 1.0F, 0.5F, 0.15F, 1.0F, 0.08F); // out to the side
                rightArm.yRot = -0.15F;
                torso.yRot = curve(a, 0.0F, 0.0F, 0.3F, -0.25F, 0.5F, 0.15F, 1.0F, 0.0F);
                head.yRot += curve(a, 0.0F, 0.0F, 0.3F, -0.12F, 0.5F, 0.08F, 1.0F, 0.0F);
                torso.xRot = curve(a, 0.0F, 0.0F, 0.5F, 0.15F, 1.0F, 0.0F);
            }
            case DIGGER -> {
                // scoop low, then toss it up over the shoulder
                float arms = curve(a, 0.0F, 0.0F, 0.4F, -0.5F, 0.7F, -1.8F, 1.0F, 0.0F);
                rightArm.xRot = arms;
                leftArm.xRot = arms * 0.8F;
                // the toss goes over the right shoulder, turning the body with it
                rightArm.zRot = curve(a, 0.0F, 0.08F, 0.4F, 0.0F, 0.7F, 0.6F, 1.0F, 0.08F);
                float twist = curve(a, 0.0F, 0.0F, 0.4F, 0.2F, 0.7F, -0.3F, 1.0F, 0.0F);
                torso.yRot = twist;
                head.yRot += twist * 0.5F;
                torso.xRot = curve(a, 0.0F, 0.0F, 0.4F, 0.4F, 0.7F, -0.15F, 1.0F, 0.0F);
                head.xRot += curve(a, 0.0F, 0.0F, 0.4F, 0.3F, 0.7F, -0.2F, 1.0F, 0.0F);
            }
            case FARMER -> {
                // crouch down and pick the crop with both hands
                float down = curve(a, 0.0F, 0.0F, 0.35F, 1.0F, 0.7F, 1.0F, 1.0F, 0.0F);
                for (ModelPart part : new ModelPart[]{head, torso, rightArm, leftArm}) part.y += 1.6F * down;
                torso.xRot = 0.45F * down;
                head.xRot += 0.35F * down;
                rightArm.xRot = -1.0F * down + curve(a, 0.0F, 0.0F, 0.5F, 0.0F, 0.6F, -0.5F, 0.7F, 0.0F);
                leftArm.xRot = -1.0F * down;
            }
            case RANCHER -> {
                // lean in and snip
                float lean = curve(a, 0.0F, 0.0F, 0.25F, 1.0F, 0.8F, 1.0F, 1.0F, 0.0F);
                torso.xRot = 0.3F * lean;
                head.xRot += 0.2F * lean;
                rightArm.xRot = -1.25F * lean;
                rightArm.yRot = Mth.sin(a * Mth.TWO_PI * 2.0F) * 0.5F * lean;
                leftArm.xRot = -0.8F * lean;
            }
            default -> {
                // the all-purpose swing
                float t = Mth.sin(Mth.sqrt(a) * Mth.PI);
                rightArm.xRot = -1.9F + t * 1.2F;
                rightArm.yRot = -0.2F;
                torso.yRot = Mth.sin(a * Mth.PI) * 0.15F;
            }
        }
    }

    /** Smoothly through (time, value) pairs, time 0..1. */
    private static float curve(float a, float... tv) {
        if (a <= tv[0]) return tv[1];
        for (int i = 2; i < tv.length; i += 2) {
            if (a <= tv[i]) {
                float f = (a - tv[i - 2]) / Math.max(1.0E-4F, tv[i] - tv[i - 2]);
                f = f * f * (3.0F - 2.0F * f);
                return Mth.lerp(f, tv[i - 1], tv[i + 1]);
            }
        }
        return tv[tv.length - 1];
    }

    ModelPart head() {
        return head;
    }

    ModelPart torso() {
        return torso;
    }

    @Override
    public void translateToHand(HumanoidArm arm, PoseStack pose) {
        (arm == HumanoidArm.RIGHT ? rightArm : leftArm).translateAndRotate(pose);
    }
}
