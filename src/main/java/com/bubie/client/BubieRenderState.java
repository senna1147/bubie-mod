package com.bubie.client;

import com.bubie.entity.Face;
import com.bubie.entity.JobType;
import com.bubie.entity.Look;
import com.bubie.entity.Mode;
import com.bubie.entity.Gesture;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** What a frame of a Bubie needs, copied from the entity before it is drawn. */
public class BubieRenderState extends ArmedEntityRenderState {
    public Look look = Look.DEFAULT;
    public Face face = Face.IDLE;
    public Mode mode = Mode.FOLLOW;
    /** Its job, for the profession hat. */
    public JobType job = JobType.LUMBERJACK;
    /** The glowing face texture for this frame (blinking and the music animation already picked). */
    @Nullable
    public Identifier faceTexture;
    /** The balloon over its head: the problem it has, or the song it is playing. */
    @Nullable
    public Component balloon;
    @Nullable
    public Vec3 balloonAttachment;
    /** It is showing a carried item in its hand instead of a tool (drawn a little smaller). */
    public boolean carriedInHand;
    /** The short gestures (copied from the entity's), and whether one is playing. */
    public final AnimationState[] gestures = new AnimationState[Gesture.values().length];
    public boolean gesturing;
    /** Ticks since it powered down at 0 health (the droop and the screen going off), or -1. */
    public float shutdownTicks = -1;
    /** The CRT frame its screen shows: -1 dark, -2 the face, 0+ a frame of the power on/off. */
    public int crt = -2;
    /** The job hat goes over the outfit (its head pieces are hidden then). */
    public boolean bareHead;
    /** The pose the body model gave the head and torso this frame, for the outfit and the hat drawn over them. */
    @Nullable
    public PartPose headPose, torsoPose;
    /** Secondary physics, ambient reactions, docking, and DJ headphones state. */
    public float headLagX, headLagZ, landSquash;
    public boolean screensaver, exposedToRain, warmingHands, dockedAtStation, djPlaying;
    public int entityId;

    {
        for (int i = 0; i < gestures.length; i++) gestures[i] = new AnimationState();
    }
}
