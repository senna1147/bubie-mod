package com.bubie.entity.ai;

import com.bubie.BubieSounds;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.Face;
import com.bubie.entity.Mode;
import com.bubie.entity.Status;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.phys.AABB;

import java.util.Comparator;

/**
 * Little gestures when there is nothing to do: a greeting when its owner comes close, a two-turn beep chat with
 * another idle Bubie, alerting on nearby Creepers, admiring nearby cats/parrots, or glancing at its Station.
 * It takes no control flags, so it never interrupts a working goal, and checks rarely so server cost stays negligible.
 */
public class BubieSocialGoal extends Goal {
    /** How often it considers doing something, in ticks. */
    private static final int CHECK_EVERY = 40;
    private static final int GREET_COOLDOWN = 400;
    private static final int CHAT_COOLDOWN = 500;
    private static final int ALERT_COOLDOWN = 120;
    private static final int ADORE_COOLDOWN = 260;
    private static final double OWNER_RANGE = 5.0;
    private static final double OTHER_RANGE = 6.0;
    private static final double STATION_RANGE = 6.0;
    private static final double CREEPER_RANGE = 7.0;
    private static final double CUTE_PET_RANGE = 5.0;
    private static final int LOOK_TICKS = 45;

    private final BubieEntity bubie;
    private int lookTicks;
    private long nextCheckTick;
    private long lastGreetTick = -GREET_COOLDOWN;
    private long lastChatTick = -CHAT_COOLDOWN;
    private long lastAlertTick = -ALERT_COOLDOWN;
    private long lastAdoreTick = -ADORE_COOLDOWN;
    private LivingEntity lookEntity;
    private BlockPos lookBlock;

    public BubieSocialGoal(BubieEntity bubie) {
        this.bubie = bubie;
        // no flags on purpose: never blocks work or follow goals
    }

    /** Standing still with nothing to do: Stay mode, or a worker between jobs. */
    private boolean idle() {
        if (bubie.getMode() == Mode.STAY) return true;
        Status status = bubie.getStatus();
        return status == Status.DONE || status == Status.NOTHING_TO_DO || status == Status.RESTING;
    }

    /** Allowed to react to nearby mobs (idle or casually following owner, never while working/fleeing). */
    private boolean canWatchMobs() {
        if (idle()) return true;
        return bubie.getMode() == Mode.FOLLOW && bubie.getStatus() == Status.FOLLOWING;
    }

    @Override
    public boolean canUse() {
        if (bubie.level().isClientSide() || !canWatchMobs()) return false;
        long now = bubie.level().getGameTime();
        if (now < nextCheckTick) return false;
        nextCheckTick = now + CHECK_EVERY;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return lookTicks > 0 && canWatchMobs();
    }

    @Override
    public void start() {
        lookTicks = 0;
        lookEntity = null;
        lookBlock = null;
        if (alertOnCreeper()) return;
        if (!idle()) return;
        if (greetOwner()) return;
        if (chatWithOtherBubie()) return;
        if (admireCutePet()) return;
        lookAtStation();
    }

    @Override
    public void tick() {
        if (lookTicks > 0) lookTicks--;
        if (lookEntity != null && !lookEntity.isRemoved()) {
            bubie.getLookControl().setLookAt(lookEntity, 12.0F, 30.0F);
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

    /** Spots a Creeper nearby: turns to face it, flashes ALERT eyes and sounds a crisp radar beep. */
    private boolean alertOnCreeper() {
        if (bubie.getStatus() == Status.NO_ENERGY) return false;
        long now = bubie.level().getGameTime();
        if (now - lastAlertTick < ALERT_COOLDOWN) return false;
        AABB around = bubie.getBoundingBox().inflate(CREEPER_RANGE);
        Creeper creeper = bubie.level().getEntitiesOfClass(Creeper.class, around, LivingEntity::isAlive)
                .stream().min(Comparator.comparingDouble(bubie::distanceToSqr)).orElse(null);
        if (creeper == null || !bubie.hasLineOfSight(creeper)) return false;
        lastAlertTick = now;
        lookEntity = creeper;
        bubie.getLookControl().setLookAt(creeper, 30.0F, 30.0F);
        bubie.showMood(Face.ALERT, 40);
        if (bubie.level() instanceof ServerLevel server) {
            server.playSound(null, bubie.blockPosition(), BubieSounds.ALERT.get(), SoundSource.NEUTRAL, 0.65F, 1.0F);
        }
        lookTicks = 35;
        return true;
    }

    /** Its owner came close: turn to them, show a happy face and chirp softly. */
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
            server.playSound(null, bubie.blockPosition(), BubieSounds.CHIRP_HAPPY.get(), SoundSource.NEUTRAL,
                    0.45F, 0.95F + bubie.getRandom().nextFloat() * 0.12F);
        }
        lookTicks = 25;
        return true;
    }

    /** Another Bubie is idle nearby: initiate a cute two-turn beep chat, or simply glance at each other. */
    private boolean chatWithOtherBubie() {
        AABB around = bubie.getBoundingBox().inflate(OTHER_RANGE);
        BubieEntity other = bubie.level().getEntitiesOfClass(BubieEntity.class, around,
                        b -> b != bubie && b.getStatus() != Status.WORKING && b.getStatus() != Status.COLLECTING
                                && b.getStatus() != Status.NO_ENERGY)
                .stream().min(Comparator.comparingDouble(bubie::distanceToSqr)).orElse(null);
        if (other == null) return false;
        lookEntity = other;
        bubie.getLookControl().setLookAt(other, 14.0F, 30.0F);
        lookTicks = LOOK_TICKS;
        long now = bubie.level().getGameTime();
        if (now - lastChatTick >= CHAT_COOLDOWN && bubie.canStartChat() && other.canStartChat()) {
            lastChatTick = now;
            bubie.startChatWith(other);
        }
        return true;
    }

    /** Admires a nearby cat or parrot with heart eyes and a floating heart particle. */
    private boolean admireCutePet() {
        long now = bubie.level().getGameTime();
        if (now - lastAdoreTick < ADORE_COOLDOWN) return false;
        AABB around = bubie.getBoundingBox().inflate(CUTE_PET_RANGE);
        LivingEntity pet = bubie.level().getEntitiesOfClass(LivingEntity.class, around,
                        e -> e.isAlive() && (e instanceof Cat || e instanceof Parrot))
                .stream().min(Comparator.comparingDouble(bubie::distanceToSqr)).orElse(null);
        if (pet == null) return false;
        lastAdoreTick = now;
        lookEntity = pet;
        bubie.getLookControl().setLookAt(pet, 16.0F, 30.0F);
        bubie.showMood(Face.ADORE, 45);
        if (bubie.level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.HEART, bubie.getX(), bubie.getY() + 1.05, bubie.getZ(), 1, 0.15, 0.1, 0.15, 0.01);
        }
        lookTicks = 40;
        return true;
    }

    /** Resting at its Station: a glance at home. */
    private void lookAtStation() {
        if (bubie.getStatus() != Status.RESTING) return;
        BlockPos home = bubie.getHome();
        if (home == null) return;
        if (bubie.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(home)) > STATION_RANGE * STATION_RANGE) return;
        lookBlock = home;
        bubie.lookAtBlock(home);
        lookTicks = 20;
    }
}
