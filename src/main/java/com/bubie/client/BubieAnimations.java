package com.bubie.client;

import com.bubie.entity.Gesture;
import net.minecraft.client.animation.AnimationChannel;
import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.animation.Keyframe;
import net.minecraft.client.animation.KeyframeAnimations;

import java.util.EnumMap;
import java.util.Map;

/**
 * The keyframes of each {@link Gesture}, added on top of the pose BubieModel computes (walking, sitting, the idle bob).
 * Every channel starts and ends at zero, so a gesture never pops in or out. Parts never rise apart from each other
 * (a raised torso or head opens a gap over the legs or under the monitor): only the whole body moves up, in a hop;
 * otherwise a part may only sink into the one below it. Bones: head, torso, right_arm, left_arm,
 * right_leg, left_leg. Rotations in degrees (x+ tips forward/down, an arm's x- raises it in front; right_arm z+ and
 * left_arm z- raise it sideways), positions in model pixels (y+ is up).
 * <p>
 * DEMO: written by hand to try the gestures out; the final ones can be posed in Blockbench (Java Entity Animation
 * export) with the sources in art-src/.
 */
public final class BubieAnimations {
    private static final Map<Gesture, AnimationDefinition> ALL = new EnumMap<>(Gesture.class);
    private static final String[] BODY = {"head", "torso", "right_arm", "left_arm", "right_leg", "left_leg"};

    private BubieAnimations() {
    }

    public static AnimationDefinition of(Gesture g) {
        return ALL.get(g);
    }

    static {
        // ------------------------------------------------------------ BOOT: slumped and dark, then powers on
        {
            var b = AnimationDefinition.Builder.withLength(1.7F);
            b.addAnimation("head", rot(k(0, 14, 0, 0), k(0.5F, 14, 0, 0), k(0.65F, -10, 0, 0), k(0.8F, 5, 0, 0),
                    k(0.95F, 0, 0, 0), k(1.2F, 0, 0, -6), k(1.45F, 0, 0, 6), k(1.7F, 0, 0, 0)));
            b.addAnimation("head", pos(lin(0, 0, -1.6F, 0), lin(0.5F, 0, -1.6F, 0), lin(0.62F, 0, 0, 0),
                    lin(0.78F, 0, 0, 0), lin(1.7F, 0, 0, 0)));
            b.addAnimation("torso", pos(lin(0, 0, -0.6F, 0), lin(0.5F, 0, -0.6F, 0), lin(0.62F, 0, 0, 0),
                    lin(0.78F, 0, 0, 0), lin(1.7F, 0, 0, 0)));
            b.addAnimation("right_arm", rot(k(0, 18, 0, -6), k(0.5F, 18, 0, -6), k(0.68F, -35, 0, 30),
                    k(0.85F, 6, 0, 0), k(1.0F, 0, 0, 0), k(1.7F, 0, 0, 0)));
            b.addAnimation("left_arm", rot(k(0, 18, 0, 6), k(0.5F, 18, 0, 6), k(0.68F, -35, 0, -30),
                    k(0.85F, 6, 0, 0), k(1.0F, 0, 0, 0), k(1.7F, 0, 0, 0)));
            ALL.put(Gesture.BOOT, b.build());
        }
        // ------------------------------------------------------------ CELEBRATE: two hops, arms up
        {
            var b = AnimationDefinition.Builder.withLength(1.3F);
            // a crouch before each hop and a squash on each landing: the upper body sinks into the legs, then the
            // whole body leaves the ground together
            for (String bone : BODY) {
                boolean leg = bone.endsWith("_leg");
                float crouch = leg ? 0 : -1.3F, squash = leg ? 0 : -0.9F;
                b.addAnimation(bone, pos(lin(0, 0, 0, 0), lin(0.1F, 0, crouch, 0), lin(0.24F, 0, 3.4F, 0),
                        lin(0.4F, 0, 0, 0), lin(0.46F, 0, squash, 0), lin(0.6F, 0, 2.6F, 0), lin(0.76F, 0, 0, 0),
                        lin(0.84F, 0, squash, 0), lin(0.96F, 0, 0, 0), lin(1.3F, 0, 0, 0)));
            }
            b.addAnimation("right_arm", rot(k(0, 0, 0, 0), k(0.1F, 10, 0, 20), k(0.2F, -20, 0, 120), k(0.3F, -20, 0, 100), k(0.45F, -20, 0, 125),
                    k(0.6F, -20, 0, 100), k(0.8F, -20, 0, 125), k(1.0F, -20, 0, 115), k(1.3F, 0, 0, 0)));
            b.addAnimation("left_arm", rot(k(0, 0, 0, 0), k(0.1F, 10, 0, -20), k(0.2F, -20, 0, -120), k(0.3F, -20, 0, -100), k(0.45F, -20, 0, -125),
                    k(0.6F, -20, 0, -100), k(0.8F, -20, 0, -125), k(1.0F, -20, 0, -115), k(1.3F, 0, 0, 0)));
            b.addAnimation("head", rot(k(0, 0, 0, 0), k(0.15F, -14, 0, 0), k(0.55F, -10, 0, 8), k(0.9F, -8, 0, -8),
                    k(1.3F, 0, 0, 0)));
            b.addAnimation("right_leg", rot(k(0, 0, 0, 0), k(0.1F, 0, 0, 0), k(0.24F, -28, 0, 0), k(0.4F, 0, 0, 0),
                    k(0.6F, -22, 0, 0), k(0.76F, 0, 0, 0), k(1.3F, 0, 0, 0)));
            b.addAnimation("left_leg", rot(k(0, 0, 0, 0), k(0.1F, 0, 0, 0), k(0.24F, -28, 0, 0), k(0.4F, 0, 0, 0),
                    k(0.6F, -22, 0, 0), k(0.76F, 0, 0, 0), k(1.3F, 0, 0, 0)));
            ALL.put(Gesture.CELEBRATE, b.build());
        }
        // ------------------------------------------------------------ SHRUG: shoulders up, head tilted
        {
            var b = AnimationDefinition.Builder.withLength(1.1F);
            b.addAnimation("right_arm", rot(k(0, 0, 0, 0), k(0.22F, -20, 0, 40), k(0.75F, -20, 0, 40), k(1.1F, 0, 0, 0)));
            b.addAnimation("left_arm", rot(k(0, 0, 0, 0), k(0.22F, -20, 0, -40), k(0.75F, -20, 0, -40), k(1.1F, 0, 0, 0)));
            for (String bone : new String[]{"right_arm", "left_arm"}) {
                b.addAnimation(bone, pos(k(0, 0, 0, 0), k(0.22F, 0, 1.0F, 0), k(0.75F, 0, 1.0F, 0), k(1.1F, 0, 0, 0)));
            }
            b.addAnimation("head", pos(k(0, 0, 0, 0), k(0.22F, 0, -0.8F, 0), k(0.75F, 0, -0.8F, 0), k(1.1F, 0, 0, 0)));
            b.addAnimation("head", rot(k(0, 0, 0, 0), k(0.25F, 4, 0, 16), k(0.75F, 4, 0, 16), k(1.1F, 0, 0, 0)));
            ALL.put(Gesture.SHRUG, b.build());
        }
        // ------------------------------------------------------------ STRETCH: arms over the head, leaning back
        {
            var b = AnimationDefinition.Builder.withLength(1.7F);
            b.addAnimation("right_arm", rot(k(0, 0, 0, 0), k(0.4F, -25, 0, 140), k(1.15F, -25, 0, 148), k(1.7F, 0, 0, 0)));
            b.addAnimation("left_arm", rot(k(0, 0, 0, 0), k(0.4F, -25, 0, -140), k(1.15F, -25, 0, -148), k(1.7F, 0, 0, 0)));
            b.addAnimation("torso", rot(k(0, 0, 0, 0), k(0.4F, -9, 0, 0), k(1.15F, -9, 0, 0), k(1.7F, 0, 0, 0)));
            b.addAnimation("head", rot(k(0, 0, 0, 0), k(0.4F, -20, 0, 0), k(0.8F, -20, 0, 5), k(1.15F, -20, 0, -5),
                    k(1.7F, 0, 0, 0)));
            ALL.put(Gesture.STRETCH, b.build());
        }
        // ------------------------------------------------------------ LOOK_AROUND: left, right, back
        {
            var b = AnimationDefinition.Builder.withLength(2.1F);
            b.addAnimation("head", rot(k(0, 0, 0, 0), k(0.4F, 0, 48, 5), k(0.95F, 0, 48, 5), k(1.4F, 0, -48, -5),
                    k(1.8F, 0, -48, -5), k(2.1F, 0, 0, 0)));
            b.addAnimation("torso", rot(k(0, 0, 0, 0), k(0.45F, 0, 10, 0), k(0.95F, 0, 10, 0), k(1.45F, 0, -10, 0),
                    k(1.8F, 0, -10, 0), k(2.1F, 0, 0, 0)));
            ALL.put(Gesture.LOOK_AROUND, b.build());
        }
        // ------------------------------------------------------------ WAVE_BACK: happy hop + enthusiastic wave
        {
            var b = AnimationDefinition.Builder.withLength(1.3F);
            for (String bone : BODY) {
                boolean leg = bone.endsWith("_leg");
                float crouch = leg ? 0 : -1.1F, squash = leg ? 0 : -0.7F;
                b.addAnimation(bone, pos(lin(0, 0, 0, 0), lin(0.1F, 0, crouch, 0), lin(0.26F, 0, 2.8F, 0),
                        lin(0.42F, 0, 0, 0), lin(0.5F, 0, squash, 0), lin(0.62F, 0, 0, 0), lin(1.3F, 0, 0, 0)));
            }
            b.addAnimation("left_arm", rot(k(0, 0, 0, 0), k(0.18F, -15, 0, -140), k(0.38F, -15, 0, -110),
                    k(0.58F, -15, 0, -145), k(0.78F, -15, 0, -110), k(0.98F, -15, 0, -140), k(1.3F, 0, 0, 0)));
            b.addAnimation("right_arm", rot(k(0, 0, 0, 0), k(0.2F, 8, 0, 28), k(0.85F, 8, 0, 22), k(1.3F, 0, 0, 0)));
            b.addAnimation("head", rot(k(0, 0, 0, 0), k(0.22F, -10, 0, -10), k(0.65F, -8, 0, 10),
                    k(1.0F, -5, 0, -6), k(1.3F, 0, 0, 0)));
            ALL.put(Gesture.WAVE_BACK, b.build());
        }
        // ------------------------------------------------------------ SNACK: energized little power-up hop
        {
            var b = AnimationDefinition.Builder.withLength(1.1F);
            for (String bone : BODY) {
                boolean leg = bone.endsWith("_leg");
                float crouch = leg ? 0 : -1.2F, squash = leg ? 0 : -0.8F;
                b.addAnimation(bone, pos(lin(0, 0, 0, 0), lin(0.12F, 0, crouch, 0), lin(0.28F, 0, 3.0F, 0),
                        lin(0.46F, 0, 0, 0), lin(0.54F, 0, squash, 0), lin(0.68F, 0, 0, 0), lin(1.1F, 0, 0, 0)));
            }
            b.addAnimation("head", rot(k(0, 0, 0, 0), k(0.12F, 12, 0, 0), k(0.32F, -16, 0, 0),
                    k(0.6F, 4, 0, 8), k(0.85F, 0, 0, -6), k(1.1F, 0, 0, 0)));
            b.addAnimation("right_arm", rot(k(0, 0, 0, 0), k(0.12F, -25, 0, 15), k(0.32F, -35, 0, 105),
                    k(0.7F, -15, 0, 45), k(1.1F, 0, 0, 0)));
            b.addAnimation("left_arm", rot(k(0, 0, 0, 0), k(0.12F, -25, 0, -15), k(0.32F, -35, 0, -105),
                    k(0.7F, -15, 0, -45), k(1.1F, 0, 0, 0)));
            ALL.put(Gesture.SNACK, b.build());
        }
        // ------------------------------------------------------------ PETTED: cozy head tilt and delighted wiggle
        {
            var b = AnimationDefinition.Builder.withLength(1.4F);
            b.addAnimation("head", pos(k(0, 0, 0, 0), k(0.25F, 0, -0.8F, 0), k(1.0F, 0, -0.8F, 0), k(1.4F, 0, 0, 0)));
            b.addAnimation("head", rot(k(0, 0, 0, 0), k(0.25F, -8, 0, 14), k(0.6F, -6, 0, -12),
                    k(0.95F, -8, 0, 12), k(1.4F, 0, 0, 0)));
            b.addAnimation("torso", rot(k(0, 0, 0, 0), k(0.3F, 0, 0, 6), k(0.65F, 0, 0, -6),
                    k(1.0F, 0, 0, 5), k(1.4F, 0, 0, 0)));
            b.addAnimation("right_arm", rot(k(0, 0, 0, 0), k(0.25F, -28, 0, 32), k(0.6F, -18, 0, 46),
                    k(0.95F, -28, 0, 32), k(1.4F, 0, 0, 0)));
            b.addAnimation("left_arm", rot(k(0, 0, 0, 0), k(0.25F, -28, 0, -32), k(0.6F, -18, 0, -46),
                    k(0.95F, -28, 0, -32), k(1.4F, 0, 0, 0)));
            ALL.put(Gesture.PETTED, b.build());
        }
        // ------------------------------------------------------------ STARTLE: surprised vertical hop on thunder
        {
            var b = AnimationDefinition.Builder.withLength(0.9F);
            for (String bone : BODY) {
                boolean leg = bone.endsWith("_leg");
                float squash = leg ? 0 : -1.0F;
                b.addAnimation(bone, pos(lin(0, 0, 0, 0), lin(0.14F, 0, 3.2F, 0), lin(0.34F, 0, 0, 0),
                        lin(0.44F, 0, squash, 0), lin(0.62F, 0, 0, 0), lin(0.9F, 0, 0, 0)));
            }
            b.addAnimation("head", rot(k(0, 0, 0, 0), k(0.14F, -14, 12, -8), k(0.3F, -6, -12, 8),
                    k(0.5F, 6, 8, -4), k(0.9F, 0, 0, 0)));
            b.addAnimation("right_arm", rot(k(0, 0, 0, 0), k(0.14F, -25, 0, 110), k(0.45F, -15, 0, 65), k(0.9F, 0, 0, 0)));
            b.addAnimation("left_arm", rot(k(0, 0, 0, 0), k(0.14F, -25, 0, -110), k(0.45F, -15, 0, -65), k(0.9F, 0, 0, 0)));
            ALL.put(Gesture.STARTLE, b.build());
        }
        // ------------------------------------------------------------ CHAT_NOD: expressive conversational bob & gesture
        {
            var b = AnimationDefinition.Builder.withLength(1.1F);
            b.addAnimation("head", rot(k(0, 0, 0, 0), k(0.18F, 14, 0, 8), k(0.38F, -8, 0, -6),
                    k(0.62F, 12, 0, 6), k(0.85F, -4, 0, -4), k(1.1F, 0, 0, 0)));
            b.addAnimation("right_arm", rot(k(0, 0, 0, 0), k(0.2F, -42, 0, 22), k(0.55F, -26, 0, 36),
                    k(0.8F, -36, 0, 18), k(1.1F, 0, 0, 0)));
            b.addAnimation("left_arm", rot(k(0, 0, 0, 0), k(0.35F, -18, 0, -16), k(0.75F, -14, 0, -24), k(1.1F, 0, 0, 0)));
            ALL.put(Gesture.CHAT_NOD, b.build());
        }
    }

    // ---------------------------------------------------------------- tiny builders

    private record K(float t, float x, float y, float z, boolean linear) {
    }

    /** A smooth (Catmull-Rom) keyframe. */
    private static K k(float t, float x, float y, float z) {
        return new K(t, x, y, z, false);
    }

    /** A linear keyframe: for hops, so a landing never dips through the ground. */
    private static K lin(float t, float x, float y, float z) {
        return new K(t, x, y, z, true);
    }

    private static AnimationChannel rot(K... keys) {
        Keyframe[] frames = new Keyframe[keys.length];
        for (int i = 0; i < keys.length; i++) {
            K k = keys[i];
            frames[i] = new Keyframe(k.t, KeyframeAnimations.degreeVec(k.x, k.y, k.z), interp(k));
        }
        return new AnimationChannel(AnimationChannel.Targets.ROTATION, frames);
    }

    private static AnimationChannel pos(K... keys) {
        Keyframe[] frames = new Keyframe[keys.length];
        for (int i = 0; i < keys.length; i++) {
            K k = keys[i];
            frames[i] = new Keyframe(k.t, KeyframeAnimations.posVec(k.x, k.y, k.z), interp(k));
        }
        return new AnimationChannel(AnimationChannel.Targets.POSITION, frames);
    }

    private static AnimationChannel.Interpolation interp(K k) {
        return k.linear ? AnimationChannel.Interpolations.LINEAR : AnimationChannel.Interpolations.CATMULLROM;
    }
}
