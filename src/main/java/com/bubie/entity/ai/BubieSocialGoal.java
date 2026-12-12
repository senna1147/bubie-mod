package com.bubie.entity.ai;

import com.bubie.entity.BubieEntity;
import com.bubie.entity.Face;
import com.bubie.entity.Mode;
import com.bubie.entity.Status;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Little gestures when there is nothing to do: a greeting when its owner comes close, a look at another idle Bubie,
 * a glance at its Station. It takes no control flags, so it never interrupts a working goal (the goal system only
 * blocks goals that share a flag), and it looks around at most once a second: no cost worth measuring.
 */
public class BubieSocialGoal extends Goal {
    /** How often it considers doing something, in ticks. */
    private static final int CHECK_EVERY = 60;
    /** A greeting is not repeated for this long. */
    private static final int GREET_COOLDOWN = 400;
    private static final double OWNER_RANGE = 5.0;
    private static final double OTHER_RANGE = 6.0;
    private static final double STATION_RANGE = 6.0;
    /** How long it holds a look at another Bubie. */
    private static final int LOOK_TICKS = 40;

    private final BubieEntity bubie;
    private int lookTicks;
    private long lastGreetTick = -GREET_COOLDOWN;
    private LivingEntity lookEntity;
    private BlockPos lookBlock;

    public BubieSocialGoal(BubieEntity bubie) {
        this.bubie = bubie;
        // no flags on purpose: see the class comment
    }

    /** Standing still with nothing to do: Stay mode, or a worker between jobs. */
    private boolean idle() {
        if (bubie.getMode() == Mode.STAY) return true;
        Status status = bubie.getStatus();
        return status == Status.DONE || status == Status.NOTHING_TO_DO || status == Status.RESTING;
    }

    @Override
    public boolean canUse() {
        return !bubie.level().isClientSide() && bubie.tickCount % CHECK_EVERY == 0 && idle();
    }

    @Override
    public boolean canContinueToUse() {
        return lookTicks > 0 && idle();
    }

    @Override
    public void start() {
        lookTicks = 0;
        lookEntity = null;
        lookBlock = null;
        if (!greetOwner()) lookAtOtherBubie();
        if (lookTicks == 0) lookAtStation();
    }

    @Override
    public void tick() {
        if (lookTicks > 0) lookTicks--;
        if (lookEntity != null && !lookEntity.isRemoved()) {
            bubie.getLookControl().setLookAt(lookEntity, 10.0F, 30.0F);
        } else if (lookBlock != null) {
            bubie.lookAtBlock(lookBlock);
        }
    }

    @Override
    public void stop() {
        lookTicks = 0;
        lookEntity = null;
        lookBlock = null;
    }

    /** Its owner came close: turn to them, show a happy face and chirp (quietly, high). */
    private boolean greetOwner() {
        LivingEntity owner = bubie.getOwner();
        if (owner == null || owner.isRemoved()) return false;
        if (bubie.distanceToSqr(owner) > OWNER_RANGE * OWNER_RANGE) return false;
        long now = bubie.level().getGameTime();
        if (now - lastGreetTick < GREET_COOLDOWN) return false;
        lastGreetTick = now;
        lookEntity = owner;
        bubie.getLookControl().setLookAt(owner, 30.0F, 30.0F);
        bubie.showMood(Face.HAPPY, 40);
        if (bubie.level() instanceof ServerLevel server) {
            server.playSound(null, bubie.blockPosition(), SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.NEUTRAL, 0.25F, 1.9F);
        }
        lookTicks = 20;
        return true;
    }

    /** Another Bubie is idle nearby: the two look at each other for a moment. */
    private void lookAtOtherBubie() {
        AABB around = bubie.getBoundingBox().inflate(OTHER_RANGE);
        BubieEntity other = bubie.level().getEntitiesOfClass(BubieEntity.class, around,
                        b -> b != bubie && b.getStatus() != Status.WORKING && b.getStatus() != Status.MINING_ON_THE_WAY
                                && b.getStatus() != Status.COLLECTING)
                .stream().min(java.util.Comparator.comparingDouble(bubie::distanceToSqr)).orElse(null);
        if (other == null) return;
        lookEntity = other;
        bubie.getLookControl().setLookAt(other, 10.0F, 30.0F);
        lookTicks = LOOK_TICKS;
    }

    /** Resting at its Station: a glance at home. */
    private void lookAtStation() {
        if (bubie.getStatus() != Status.RESTING) return;
        BlockPos home = bubie.getHome();
        if (home == null) return;
        if (bubie.distanceToSqr(Vec3.atCenterOf(home)) > STATION_RANGE * STATION_RANGE) return;
        lookBlock = home;
        bubie.lookAtBlock(home);
        lookTicks = 20;
    }
}
