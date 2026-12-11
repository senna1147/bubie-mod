package com.bubie.entity.ai;

import com.bubie.BubieConfig;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.JobType;
import com.bubie.entity.Mode;
import com.bubie.entity.Status;
import com.bubie.job.BlockBreaker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.neoforged.neoforge.common.Tags;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * A Miner that follows its owner (no area needed) takes the ores it sees open to the air around them, lights the dark
 * with the torches it carries (the same rule as following), and goes back to following. Ores only, and only the ones
 * its pickaxe can harvest, so it can never dig up a base. The job runner is not involved: this is a short walk, a few
 * ticks of mining and a return.
 */
public class EscortMineGoal extends Goal {
    /** How far around the Bubie it looks for an ore, and how far from the owner an ore may be. */
    private static final int SIDE = 5, UP = 3, DOWN = 2;
    private static final double LEASH = 10.0, OWNER_FAR = 16.0;
    private static final int GIVE_UP = 240;

    private final BubieEntity bubie;
    @Nullable
    private BlockPos target;
    private float progress;
    private int ticks, torchCooldown, searchCooldown;
    private int lastStage = -1;

    public EscortMineGoal(BubieEntity bubie) {
        this.bubie = bubie;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!applies(bubie)) return false;
        if (--searchCooldown > 0) return false;
        searchCooldown = 20;
        LivingEntity owner = bubie.getOwner();
        if (owner == null || !owner.isAlive() || owner.level() != bubie.level()
                || bubie.distanceToSqr(owner) > OWNER_FAR * OWNER_FAR) return false;
        target = find(bubie, owner.blockPosition());
        return target != null;
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity owner = bubie.getOwner();
        return target != null && applies(bubie) && ticks < GIVE_UP && owner != null && owner.isAlive()
                && bubie.distanceToSqr(owner) <= OWNER_FAR * OWNER_FAR && isMinable(bubie, target);
    }

    @Override
    public void start() {
        ticks = 0;
        progress = 0;
        lastStage = -1;
    }

    @Override
    public void stop() {
        clearCrack();
        target = null;
        bubie.getNavigation().stop();
        bubie.escorting = false;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (target == null) return;
        ticks++;
        bubie.escorting = true;
        if (bubie.canReach(target)) {
            bubie.getNavigation().stop();
            mine(bubie, target);
        } else {
            walk();
        }
    }

    /** One tick of the work: a torch if it is dark here, else the next bit of mining. Static so a game test can drive it. */
    private void mine(BubieEntity b, BlockPos pos) {
        bubie.setStatus(Status.WORKING);
        if (torchCooldown > 0) torchCooldown--;
        else torchCooldown = FollowOwnerGoal.placeTorch(b, null) ? 60 : 40;
        ServerLevel level = (ServerLevel) b.level();
        BlockState state = level.getBlockState(pos);
        b.lookAtBlock(pos);
        ItemStack tool = b.getTool();
        float perTick = BlockBreaker.progressPerTick(b, pos, state, tool);
        if (perTick <= 0) {
            target = null;
            return;
        }
        progress += (float) (perTick * BubieConfig.BREAK_SPEED.get());
        b.spendEnergy(1.0);
        if (ticks % 6 == 1) {
            b.swing(InteractionHand.MAIN_HAND);
            var sound = state.getSoundType(level, pos, b);
            level.playSound(null, pos, sound.getHitSound(), SoundSource.NEUTRAL, sound.getVolume() * 0.4F, sound.getPitch() * 0.6F);
        }
        int stage = Math.min(9, (int) (progress * 10));
        if (stage != lastStage) {
            level.destroyBlockProgress(b.getId(), pos, stage);
            lastStage = stage;
        }
        if (progress < 1.0F) return;
        clearCrack();
        BlockBreaker.breakBlock(b, pos, tool);
        target = null; // the next ore (often the one the last one uncovered) is looked for at once
        searchCooldown = 0;
    }

    private void walk() {
        if (ticks % 10 != 1) return;
        Path path = bubie.getNavigation().createPath(target, 1);
        if (path != null) bubie.getNavigation().moveTo(path, 1.2);
        else target = null;
    }

    private void clearCrack() {
        if (target != null && lastStage >= 0 && bubie.level() instanceof ServerLevel level) {
            level.destroyBlockProgress(bubie.getId(), target, -1);
        }
        lastStage = -1;
        progress = 0;
    }

    // ------------------------------------------------------------------ what it takes

    /** A Miner that follows: the only thing this goal does. */
    public static boolean applies(BubieEntity bubie) {
        return BubieConfig.ESCORT_MINING.get() && bubie.getJob() == JobType.MINER && bubie.getMode() == Mode.FOLLOW
                && bubie.hasEnergy() && !bubie.runner().isDelivering() && bubie.getStatus() != Status.FLEEING;
    }

    /** The nearest ore open to the air near the Bubie and the anchor (the owner), that its pickaxe can harvest. */
    @Nullable
    public static BlockPos find(BubieEntity bubie, BlockPos anchor) {
        ServerLevel level = (ServerLevel) bubie.level();
        BlockPos from = bubie.blockPosition();
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -SIDE; dx <= SIDE; dx++) {
            for (int dz = -SIDE; dz <= SIDE; dz++) {
                for (int dy = -DOWN; dy <= UP; dy++) {
                    m.set(from.getX() + dx, from.getY() + dy, from.getZ() + dz);
                    if (m.distSqr(anchor) > LEASH * LEASH || !isMinable(bubie, m)) continue;
                    double d = m.distSqr(from);
                    if (d < bestDistance) {
                        bestDistance = d;
                        best = m.immutable();
                    }
                }
            }
        }
        return best;
    }

    /** An ore with air or fluid beside it, not claimed by another Bubie, that the Bubie's tool can break and harvest. */
    public static boolean isMinable(BubieEntity bubie, BlockPos pos) {
        ServerLevel level = (ServerLevel) bubie.level();
        BlockState state = level.getBlockState(pos);
        if (!state.is(Tags.Blocks.ORES) || state.getDestroySpeed(level, pos) < 0) return false;
        ItemStack tool = bubie.getTool();
        if (state.requiresCorrectToolForDrops() && (tool.isEmpty() || !tool.isCorrectToolForDrops(state))) return false;
        for (Direction dir : Direction.values()) {
            BlockState side = level.getBlockState(pos.relative(dir));
            if (side.isAir() || !side.getFluidState().isEmpty()) return true;
        }
        return false;
    }

    /** For the game test: the goal's work on a spot, without a real player to follow. */
    public void mineForTest(BlockPos pos) {
        target = pos;
        ticks++;
        if (bubie.canReach(pos)) mine(bubie, pos);
        else {
            bubie.getNavigation().moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 1.2);
        }
    }
}
