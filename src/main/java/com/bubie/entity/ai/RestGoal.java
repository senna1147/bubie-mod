package com.bubie.entity.ai;

import com.bubie.Bubie;
import com.bubie.BubieConfig;
import com.bubie.BubieSounds;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.Mode;
import com.bubie.entity.Status;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/**
 * A Bubie in Work mode with a station goes home only when its battery is almost empty (under 5%), whether it is busy
 * or has nothing left to do. It never stops for the time of day: a Bubie deep in a cave has no use for a bedtime. It
 * stays there until it is charged; the station does the charging.
 */
public class RestGoal extends Goal {
    /** Below this it stops working and comes home to charge. */
    private static final float COME_HOME = 0.05F;
    /** It is done charging at this. */
    private static final float CHARGED = 0.95F;
    /** A station that has not moved the needle for this long is out of fuel: let the Bubie go back to work. */
    private static final int NO_POWER_TICKS = 100;
    /** Cooldown before retrying an unpowered station for charging. */
    private static final int NO_POWER_COOLDOWN = 400;

    private final BubieEntity bubie;
    private BlockPos home;
    private int ticks, lastEnergy, sameEnergyTicks;
    private long noPowerUntil;

    public RestGoal(BubieEntity bubie) {
        this.bubie = bubie;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private boolean lowBattery(float below) {
        return BubieConfig.REQUIRE_ENERGY.get() && bubie.energyFraction() < below;
    }

    /** With a Station (in this world) to charge at. */
    private boolean homeExists() {
        BlockPos h = bubie.getHome();
        return h != null && bubie.isHomeInThisDimension() && bubie.level().isLoaded(h)
                && bubie.level().getBlockState(h).is(Bubie.STATION.get());
    }

    @Override
    public boolean canUse() {
        if (bubie.getMode() != Mode.WORK || !homeExists()) return false;
        if (bubie.level().getGameTime() < noPowerUntil) return false;
        return lowBattery(COME_HOME);
    }

    @Override
    public boolean canContinueToUse() {
        if (bubie.getMode() != Mode.WORK || !homeExists()) return false;
        if (bubie.energyFraction() < CHARGED) {
            // a station with no fuel can't charge it: back off before retrying instead of oscillating every tick
            if (sameEnergyTicks > NO_POWER_TICKS) {
                if (bubie.getEnergy() == 0) return true; // dead battery: stay here showing NO_ENERGY
                noPowerUntil = bubie.level().getGameTime() + NO_POWER_COOLDOWN;
                return false;
            }
            return true;
        }
        return false;
    }

    @Override
    public void start() {
        home = bubie.getHome();
        ticks = 0;
        sameEnergyTicks = 0;
        lastEnergy = bubie.getEnergy();
        bubie.runner().pause();
    }

    @Override
    public void stop() {
        bubie.getNavigation().stop();
        // fully charged at home: a good stretch before going back to work
        if (home != null && bubie.energyFraction() >= CHARGED
                && bubie.distanceToSqr(home.getX() + 0.5, home.getY(), home.getZ() + 0.5) <= 3 * 3) {
            bubie.playGesture(com.bubie.entity.Gesture.STRETCH);
            bubie.playSound(BubieSounds.CHARGE.get(), 0.6F, 1.0F);
        }
    }

    @Override
    public void tick() {
        ticks++;
        double dist = bubie.distanceToSqr(home.getX() + 0.5, home.getY(), home.getZ() + 0.5);
        if (dist > 1.85 * 1.85) {
            bubie.setStatus(Status.GOING_HOME);
            if (ticks % 20 == 1) bubie.getNavigation().moveTo(bubie.getNavigation().createPath(home, 1), 1.0);
            if (ticks > 400 && BubieConfig.TELEPORT_WHEN_STUCK.get()) {
                bubie.teleportNear(home);
                ticks = 0;
            }
            return;
        }
        bubie.getNavigation().stop();
        bubie.getLookControl().setLookAt(home.getX() + 0.5, home.getY() + 0.5, home.getZ() + 0.5);
        int energy = bubie.getEnergy();
        if (energy != lastEnergy) {
            sameEnergyTicks = 0;
            lastEnergy = energy;
        } else {
            sameEnergyTicks++;
        }
        if (lowBattery(CHARGED)) {
            // A station without power: say so instead of sleeping forever.
            bubie.setStatus(energy == 0 && sameEnergyTicks > NO_POWER_TICKS ? Status.NO_ENERGY : Status.CHARGING);
        } else {
            bubie.setStatus(Status.RESTING);
        }
    }
}
