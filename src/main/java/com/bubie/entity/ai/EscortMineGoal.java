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
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * A Miner that follows its owner (no area needed) takes the ores it sees around them, lights the dark with the torches
 * it carries (the same rule as following), and goes back to following. Ores only, and only the ones its pickaxe can
 * harvest, so it can never dig up a base. "Sees" is meant: an ore is only taken when a line from the Bubie's eyes
 * reaches one of its open faces, so an ore that only touches a hidden pocket of air inside the wall is left alone.
 * Once it starts on a vein it finishes it: the ores the last one uncovered come next, nearest first, before it looks
 * anywhere else, and it goes from one to the next without stopping (one stretch of work, not a trip per ore). The job
 * runner is not involved.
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
    /** The ores the ones it mined uncovered: the rest of the vein it is on, taken before anything else. */
    private final Set<BlockPos> vein = new LinkedHashSet<>();
    /** Where its owner stands (an ore must be near it); a test sets it, having no owner. */
    private BlockPos anchor = BlockPos.ZERO;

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
        anchor = owner.blockPosition();
        vein.clear();
        target = find(bubie, anchor);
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
        vein.clear();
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
        LivingEntity owner = bubie.getOwner();
        if (owner != null) anchor = owner.blockPosition();
        ticks++;
        bubie.escorting = true;
        bubie.setStatus(Status.MINING_ON_THE_WAY);
        if (bubie.canReach(target)) {
            bubie.getNavigation().stop();
            mine(bubie, target);
        } else {
            walk();
        }
    }

    /** One tick of the work: a torch if it is dark here, else the next bit of mining. Static so a game test can drive it. */
    private void mine(BubieEntity b, BlockPos pos) {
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
            b.swingForAttack(InteractionHand.MAIN_HAND);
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
        // what this ore was hiding is the rest of its vein: straight on to the next one, without a pause
        for (Direction dir : Direction.values()) {
            BlockPos next = pos.relative(dir);
            if (isMinable(b, next)) vein.add(next.immutable());
        }
        target = next();
        ticks = 0;
        searchCooldown = 20;
    }

    /** The nearest ore left of the vein it is on, or else the nearest one it can see; null when there is none. */
    @Nullable
    private BlockPos next() {
        BlockPos from = bubie.blockPosition();
        vein.removeIf(p -> !isMinable(bubie, p) || p.distSqr(anchor) > LEASH * LEASH);
        BlockPos best = null;
        for (BlockPos p : vein) {
            if (best == null || p.distSqr(from) < best.distSqr(from)) best = p;
        }
        if (best != null) {
            vein.remove(best);
            return best;
        }
        return find(bubie, anchor);
    }

    private void walk() {
        // a new path at once when the last one ended short, else twice a second while it walks
        if (ticks % 10 != 1 && !bubie.getNavigation().isDone()) return;
        Path path = bubie.getNavigation().createPath(target, 1);
        if (path != null && !(path.isDone() || path.getNodeCount() <= 1 && !path.canReach())) {
            bubie.getNavigation().moveTo(path, 1.2);
        } else {
            target = next(); // out of reach from here: the next one
            ticks = 0;
        }
    }

    private void clearCrack() {
        if (target != null && lastStage >= 0 && bubie.level() instanceof ServerLevel level) {
            level.destroyBlockProgress(bubie.getId(), target, -1);
        }
        lastStage = -1;
        progress = 0;
    }

    // ------------------------------------------------------------------ what it takes

    /** A Miner that follows, with room for what it mines (a full one would leave the ores on the ground). */
    public static boolean applies(BubieEntity bubie) {
        return BubieConfig.ESCORT_MINING.get() && bubie.getJob() == JobType.MINER
                && bubie.getMode() == Mode.FOLLOW && bubie.hasEnergy() && bubie.hasFreeSlot() && !bubie.runner().isDelivering() && bubie.getStatus() != Status.FLEEING;
    }

    /**
     * The nearest ore near the Bubie and the anchor (the owner) that its pickaxe can harvest and that it can see. The
     * box holds a handful of ores at most, so the sight lines (one per open face, nearest ore first, stopping at the
     * first one in view) cost next to nothing, and the search runs once a second.
     */
    @Nullable
    public static BlockPos find(BubieEntity bubie, BlockPos anchor) {
        BlockPos from = bubie.blockPosition();
        List<BlockPos> ores = new ArrayList<>();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -SIDE; dx <= SIDE; dx++) {
            for (int dz = -SIDE; dz <= SIDE; dz++) {
                for (int dy = -DOWN; dy <= UP; dy++) {
                    m.set(from.getX() + dx, from.getY() + dy, from.getZ() + dz);
                    if (m.distSqr(anchor) > LEASH * LEASH || !isMinable(bubie, m)) continue;
                    ores.add(m.immutable());
                }
            }
        }
        ores.sort(Comparator.comparingDouble(p -> p.distSqr(from)));
        for (BlockPos ore : ores) {
            if (canSee(bubie, ore)) return ore;
        }
        return null;
    }

    /** Whether a line from the Bubie's eyes reaches one of the ore's open faces without a block in between. */
    public static boolean canSee(BubieEntity bubie, BlockPos pos) {
        ServerLevel level = (ServerLevel) bubie.level();
        Vec3 eye = bubie.getEyePosition();
        Vec3 center = Vec3.atCenterOf(pos);
        for (Direction dir : Direction.values()) {
            BlockState side = level.getBlockState(pos.relative(dir));
            if (!side.isAir() && side.getFluidState().isEmpty()) continue;
            // the middle of that face, a hair inside the ore, so the line ends on the ore itself
            Vec3 face = center.add(dir.getStepX() * 0.45, dir.getStepY() * 0.45, dir.getStepZ() * 0.45);
            // a face turned away from the Bubie cannot be seen from where it stands
            if (eye.subtract(face).dot(Vec3.atLowerCornerOf(dir.getUnitVec3i())) <= 0) continue;
            BlockHitResult hit = level.clip(new ClipContext(eye, face, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, bubie));
            if (hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos)) return true;
        }
        return false;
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

    /** For the game test: a tick of the goal as it runs, around {@code owner} (a test world has no player to follow). */
    public void tickForTest(BlockPos owner) {
        anchor = owner;
        if (target == null) target = find(bubie, owner);
        if (target != null && !isMinable(bubie, target)) target = next();
        if (target == null) return;
        ticks++;
        if (bubie.canReach(target)) mine(bubie, target);
        else walk();
    }

    /** For the game test: the ore it is on now. */
    @Nullable
    public BlockPos targetForTest() {
        return target;
    }
}
