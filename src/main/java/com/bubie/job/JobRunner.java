package com.bubie.job;

import com.bubie.BubieConfig;
import com.bubie.compat.BlueprintCompat;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.CourierMode;
import com.bubie.entity.Face;
import com.bubie.entity.JobType;
import com.bubie.entity.Status;
import com.bubie.entity.WorkArea;
import com.bubie.item.ChipType;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * The work loop of one Bubie: SEEK a target → MOVE next to it → WORK on it (mining progress, cracks, energy) →
 * back to SEEK; DEPOSIT at the chest (or station) whenever storage fills up, and IDLE when there is nothing left.
 */
public class JobRunner {
    /** Returned by {@link Job#next} when there is no work right now. */
    public static final BlockPos NOTHING = new BlockPos(Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE);

    private enum State { SEEK, MOVE, WORK, DEPOSIT, FETCH, FETCH_TOOL, RETURN, RESTORE, IDLE }

    private final BubieEntity bubie;
    private State state = State.SEEK;
    /** Ticks between two moves along a way it makes (a block dug, filled or walked): about the time a block's walk takes. */
    private static final int STEP_TICKS = 5;
    @Nullable
    private Job job;
    @Nullable
    private WorkArea jobArea;
    private JobType jobType;
    private CourierMode jobCourierMode;
    private int jobFilter;

    @Nullable
    private BlockPos target;
    @Nullable
    private ItemEntity itemTarget;
    /** The bank a floating {@link #itemTarget} is reached from. */
    private ItemEntity shoreFor;
    @Nullable
    private BlockPos shore;
    private float progress, effort;
    private int stateTicks, lastStage = -1;
    private boolean fluidsChecked;
    private long idleUntil;
    private boolean finishedAnnounced;
    private final Map<BlockPos, Long> blacklist = new HashMap<>();
    /** Drops it gave up walking to, by entity id, until the game time stored: tried again later, not never. */
    private final Map<Integer, Long> skippedItems = new HashMap<>();
    /** How long a drop it could not get to is left alone (30 s). */
    private static final int ITEM_RETRY_TICKS = 600;

    private final AreaScanner scanner = new AreaScanner();

    // deposit
    @Nullable
    private BlockPos depositPos;
    private long closeChestAt = -1;
    @Nullable
    private BlockPos chestToClose;

    // a worn tool it went to swap at its chest
    private long lastToolFetch = Long.MIN_VALUE / 2;
    @Nullable
    private BlockState toolWantedState;
    @Nullable
    private Status toolWhy;

    // cached best-tool selection: avoids re-scanning storage while mining runs of the same block
    @Nullable
    private Block lastToolBlock;
    private int lastStorageVersion = -1;
    private ItemStack lastToolStack = ItemStack.EMPTY;
    private boolean toolSelected;

    // pathfinding backoff: retries get further apart when there is no way at all
    private int pathInterval = 10;
    private long nextPathTick;
    @Nullable
    private BlockPos lastPathGoal;
    private int movePathInterval = 20;
    private long nextMovePathTick;

    /** Makes a way where none is (dig a step, cut stairs, bridge a gap) and closes it again afterwards. */
    private final Access access;
    /** Went back to its chest or home after finishing (so it does not head there again until there is new work). */
    private boolean returned;
    /** A one-shot trip home to unload, done while not working (the "deliver" button in the menu). */
    private boolean delivering;

    public JobRunner(BubieEntity bubie) {
        this.bubie = bubie;
        this.access = new Access(bubie);
    }

    // ------------------------------------------------------------------ lifecycle

    public void reset() {
        enemy = null;
        clearCrack();
        unclaim();
        stuckChecks = 0;
        moveFails = 0;
        access.reset();
        returned = false;
        bubie.setNeed(ItemStack.EMPTY);
        job = null;
        jobArea = null;
        state = State.SEEK;
        target = null;
        itemTarget = null;
        blacklist.clear();
        skippedItems.clear();
        scanner.reset();
        finishedAnnounced = false;
        idleUntil = 0;
        toolWantedState = null;
        toolWhy = null;
        lastToolBlock = null;
        lastStorageVersion = -1;
        lastToolStack = ItemStack.EMPTY;
        toolSelected = false;
        resetPaths();
    }

    /** Forgets any path it was waiting to plan again. */
    private void resetPaths() {
        pathInterval = 10;
        nextPathTick = 0;
        lastPathGoal = null;
        movePathInterval = 20;
        nextMovePathTick = 0;
    }

    /** Another goal (fleeing, resting) took over: drop the current step but remember the job. */
    public void pause() {
        clearCrack();
        progress = 0;
        if (state == State.WORK || state == State.MOVE) {
            state = State.SEEK;
            target = null;
            itemTarget = null;
        }
        bubie.getNavigation().stop();
    }

    public void release() {
        clearCrack();
        unclaim();
    }

    public void saveScars(CompoundTag tag) {
        access.saveScars(tag);
    }

    public void loadScars(CompoundTag tag, HolderLookup.Provider registries) {
        access.loadScars(tag, registries);
    }

    /** The job being done, or null before the first tick (a courier reads its builder's shopping list). */
    @Nullable
    public Job job() {
        return job;
    }

    private void unclaim() {
        if (bubie.level() instanceof ServerLevel level) Claims.release(level, bubie.getId());
    }

    @Nullable
    public BlockPos currentTarget() {
        return target;
    }

    public boolean isFinished() {
        return scanner.isFinished();
    }

    private ServerLevel level() {
        return (ServerLevel) bubie.level();
    }

    private long now() {
        return bubie.level().getGameTime();
    }

    private Job buildJob(WorkArea area) {
        return switch (bubie.getJob()) {
            case LUMBERJACK -> new LumberJob(bubie, area);
            case QUARRY -> new QuarryJob(bubie, area, bubie.getDigFilter());
            case FARMER -> new FarmJob(bubie, area);
            case COLLECTOR -> new CollectJob(bubie, area);
            case BUILDER -> new BuilderJob(bubie, area);
            case COURIER -> new CourierJob(bubie, area);
            case GUARD -> new GuardJob(bubie, area);
            case RANCHER -> new RancherJob(bubie, area);
            // never built: a Dummy stands still before any job is made (see tick); no job, the Miner and the old Digger never work
            case MINER, DIGGER, DUMMY, NONE -> new Job(bubie, area) {
                @Override
                public boolean isTarget(ServerLevel level, BlockPos pos, BlockState state) {
                    return false;
                }
            };
        };
    }

    // ------------------------------------------------------------------ tick

    public void tick() {
        if (bubie.level().isClientSide) return;
        tickChestLid();
        if (delivering) {
            deliverStep();
            return;
        }
        if (bubie.getJob() == JobType.DUMMY) {
            // a training dummy: no area, chest or energy needed, it just stands there and takes the hits
            if (job != null) reset();
            idle(Status.TRAINING);
            return;
        }
        if (bubie.getJob() == JobType.BUILDER
                && (!BlueprintCompat.loaded() || bubie.getBuildPlan().isEmpty())) {
            idle(Status.NO_BLUEPRINT);
            return;
        }
        if (bubie.jobLocked()) {
            idle(Status.NEEDS_PROGRAM);
            return;
        }
        WorkArea area = bubie.getWorkArea();
        if (area == null) {
            idle(Status.NO_AREA);
            return;
        }
        if (area.largestSide() > bubie.maxAreaSide()) {
            idle(Status.AREA_TOO_BIG);
            return;
        }
        if (job == null || !area.equals(jobArea) || jobType != bubie.getJob()
                || jobFilter != bubie.getDigFilter() || jobCourierMode != bubie.getCourierMode()) {
            reset();
            job = buildJob(area);
            jobArea = area;
            jobType = bubie.getJob();
            jobCourierMode = bubie.getCourierMode();
            jobFilter = bubie.getDigFilter();
            scanner.start(area);
        }
        if (!bubie.hasEnergy()) {
            idle(Status.NO_ENERGY);
            return;
        }
        stateTicks++;
        if (target != null && (state == State.MOVE || state == State.WORK)) Claims.claim(level(), target, bubie.getId());
        watchStuck();
        switch (state) {
            case IDLE -> {
                if (now() >= idleUntil) setState(State.SEEK);
            }
            case SEEK -> seek();
            case MOVE -> move();
            case WORK -> work();
            case DEPOSIT -> deposit();
            case FETCH -> fetch();
            case FETCH_TOOL -> fetchTool();
            case RETURN -> goBack();
            case RESTORE -> restore();
        }
    }

    private void idle(Status status) {
        bubie.getNavigation().stop();
        bubie.setStatus(status);
        clearCrack();
    }

    private void setState(State next) {
        state = next;
        stateTicks = 0;
        wayFails = 0;
        toolSelected = false;
        resetPaths();
    }

    private void rest(Status status, int ticks) {
        bubie.setStatus(status);
        bubie.getNavigation().stop();
        idleUntil = now() + ticks;
        setState(State.IDLE);
    }

    // ------------------------------------------------------------------ stuck watchdog

    private static final int STUCK_CHECK = 100;
    private int stuckChecks, moveFails;
    @Nullable
    private Vec3 lastCheckPos;

    /**
     * Walking somewhere but not getting anywhere for 15 s (in a hole, behind a door): teleport next to where it is
     * going when the config allows it, else stop and show STUCK so the owner can come and help.
     */
    private void watchStuck() {
        // fighting means standing still a lot: that is not being stuck
        boolean walking = enemy == null && (state == State.MOVE || state == State.DEPOSIT || state == State.FETCH || state == State.FETCH_TOOL);
        // making a way (digging a step, filling a floor) means standing still too: that is not being stuck either
        if (!walking || access.busy()) {
            stuckChecks = 0;
            lastCheckPos = null;
            return;
        }
        if (bubie.tickCount % STUCK_CHECK != 0) return;
        Vec3 at = bubie.position();
        boolean still = lastCheckPos != null && at.distanceToSqr(lastCheckPos) < 0.5 * 0.5;
        lastCheckPos = at;
        stuckChecks = still ? stuckChecks + 1 : 0;
        if (stuckChecks < 3) return;
        stuckChecks = 0;
        // teleport only to its own chest or station (where its owner has been), never to a work target: that would
        // let it jump into places it could not get into (behind walls, into someone's base)
        if (state != State.MOVE && depositPos != null && BubieConfig.TELEPORT_WHEN_STUCK.get() && bubie.teleportNear(depositPos)) return;
        if (state == State.MOVE && target != null) blacklist.put(target.immutable(), now() + 1200);
        target = null;
        itemTarget = null;
        rest(Status.STUCK, 200);
    }

    private void fail(BlockPos pos, int ticks) {
        blacklist.put(pos.immutable(), now() + ticks);
        scanner.removeCandidate(pos);
        clearCrack();
        target = null;
        bubie.getNavigation().stop();
        setState(State.SEEK);
    }

    public boolean isBlacklisted(BlockPos pos) {
        return blacklisted(pos);
    }

    private boolean blacklisted(BlockPos pos) {
        Long until = blacklist.get(pos);
        if (until == null) return false;
        if (until <= now()) {
            blacklist.remove(pos);
            return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ DELIVER (one trip home)

    /** Whether it is on the one-shot trip home that the menu's deliver button starts. */
    public boolean isDelivering() {
        return delivering;
    }

    /** Empties its storage at the chest (or Station) and then gives the Bubie back to its mode. */
    public void startOneShotDeposit() {
        reset();
        depositPos = resolveDeposit();
        delivering = true;
        stateTicks = 0;
        if (depositPos == null) {
            finishDeliver(false);
            return;
        }
        bubie.setStatus(Status.DEPOSITING);
        setState(State.DEPOSIT);
    }

    /** Walks home, unloads and ends the trip; the storage stays full only when the container is too. */
    private void deliverStep() {
        stateTicks++;
        bubie.setStatus(Status.DEPOSITING);
        if (depositPos == null) {
            finishDeliver(false);
            return;
        }
        if (!bubie.hasStoredItems()) {
            finishDeliver(true);
            return;
        }
        if (bubie.distanceToSqr(Vec3.atCenterOf(depositPos)) > 2.8 * 2.8) {
            // a delivery only walks: it does not dig its way across the base for a load of logs
            if (stateTicks % 10 == 1) {
                Path path = bubie.getNavigation().createPath(depositPos, 1);
                if (path != null) bubie.getNavigation().moveTo(path, 1.1);
            }
            // a Station on the other side of the world is not worth a pathfinding marathon
            if (stateTicks > 1200) finishDeliver(false);
            return;
        }
        boolean chestFull = depositInto(depositPos, true);
        if (chestFull || !bubie.hasStoredItems()) finishDeliver(true);
    }

    private void finishDeliver(boolean unloaded) {
        delivering = false;
        depositPos = null;
        clearCrack();
        bubie.getNavigation().stop();
        bubie.finishDelivering(unloaded);
        reset();
    }

    // ------------------------------------------------------------------ SEEK

    private void seek() {
        if (job instanceof GuardJob guard) {
            LivingEntity enemy = guard.findEnemy();
            if (enemy != null) {
                this.enemy = enemy;
                bubie.setStatus(Status.GUARDING);
                setState(State.MOVE);
                return;
            }
        }
        // A sorting Courier handles its own trips: its chest is the source to take from, never a place to dump back.
        boolean sorting = job instanceof CourierJob courier && courier.isSorting();
        if (!sorting && !bubie.hasFreeSlot() && depositableItems()) {
            startDeposit(true);
            return;
        }
        if (job.collectsItems()) {
            // carrying wood already: only the drops right next to it, not a trip across the area for a stick
            double reach = job instanceof LumberJob && bubie.hasStoredItems() ? 8.0 : Double.MAX_VALUE;
            ItemEntity item = nearestLooseItem(reach * reach);
            if (item != null) {
                itemTarget = item;
                target = null;
                bubie.setStatus(Status.COLLECTING);
                setState(State.MOVE);
                return;
            }
        }
        BlockPos next = job.next(this);
        if (job instanceof BuilderJob builder) bubie.setBuildLeft(builder.remaining());
        if (next == null) {
            bubie.setStatus(Status.WORKING);
            return; // still scanning
        }
        if (next == NOTHING) {
            if (sorting) {
                // a Sorter with a full load and nowhere to put it: say so instead of walking in circles
                rest(bubie.hasStoredItems() ? Status.CHEST_FULL : Status.NOTHING_TO_DO, 100);
                return;
            }
            if (bubie.hasStoredItems() && resolveDeposit() != null && depositableItems()) {
                startDeposit(false);
                return;
            }
            boolean finished = job.layered() && scanner.isFinished() || job.isDone();
            if (finished && !returned) {
                // done: back to its chest or home (out of the pit it dug, if it has to make a way)
                BlockPos home = resolveDeposit();
                if (home != null && bubie.distanceToSqr(Vec3.atCenterOf(home)) > 6 * 6) {
                    setState(State.RETURN);
                    return;
                }
                returned = true;
            }
            if (access.hasScars()) {
                setState(State.RESTORE);
                return;
            }
            if (finished) {
                if (!finishedAnnounced) {
                    finishedAnnounced = true;
                    bubie.showMood(Face.HAPPY, 60);
                    bubie.playSound(SoundEvents.NOTE_BLOCK_CHIME.value(), 0.8F, 1.4F);
                }
                rest(Status.DONE, 200);
            } else {
                rest(job instanceof GuardJob ? Status.ON_GUARD : Status.NOTHING_TO_DO, job instanceof GuardJob ? 10 : 100);
            }
            return;
        }
        // material first: a trip to the chest if the Bubie has none of what this spot takes
        Item needed = job.requiredItem(next);
        if (needed != null && bubie.count(needed) == 0) {
            startFetch(needed);
            return;
        }
        if (Claims.takenByOther(level(), next, bubie.getId(), job.claimRadius())) {
            blacklist.put(next.immutable(), now() + 100); // another Bubie is on it: pick something else
            return;
        }
        Claims.claim(level(), next, bubie.getId());
        returned = false;
        target = next;
        itemTarget = null;
        progress = 0;
        fluidsChecked = false;
        bubie.setStatus(Status.WORKING);
        setState(State.MOVE);
    }

    @Nullable
    private ItemEntity nearestLooseItem(double maxDistanceSqr) {
        ItemEntity best = null;
        double bestDist = maxDistanceSqr;
        for (ItemEntity item : level().getEntitiesOfClass(ItemEntity.class, jobArea.box().inflate(1.0, 2.0, 1.0))) {
            if (!item.isAlive() || item.hasPickUpDelay() || skipped(item)) continue;
            if (outOfReachDrop(item)) continue;
            double d = item.distanceToSqr(bubie);
            if (d < bestDist) {
                bestDist = d;
                best = item;
            }
        }
        return best;
    }

    /** The dry, walkable block closest to the Bubie from which it can reach a drop floating in water. */
    @Nullable
    private BlockPos shoreNear(ItemEntity item) {
        BlockPos center = item.blockPosition();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-2, -2, -2), center.offset(2, 1, 2))) {
            double dx = pos.getX() + 0.5 - item.getX(), dz = pos.getZ() + 0.5 - item.getZ();
            if (dx * dx + dz * dz > 1.5 * 1.5) continue; // close enough for the arms (see BubieEntity.withinGrab)
            if (!level().getFluidState(pos).isEmpty() || !level().getFluidState(pos.above()).isEmpty()) continue;
            if (!level().getBlockState(pos).getCollisionShape(level(), pos).isEmpty()
                    || !level().getBlockState(pos.above()).getCollisionShape(level(), pos.above()).isEmpty()) continue;
            BlockPos below = pos.below();
            if (level().getBlockState(below).getCollisionShape(level(), below).isEmpty()
                    || !level().getFluidState(below).isEmpty()) continue;
            double d = pos.distSqr(bubie.blockPosition());
            if (d < bestDist) {
                bestDist = d;
                best = pos.immutable();
            }
        }
        return best;
    }

    private boolean skipped(ItemEntity item) {
        Long until = skippedItems.get(item.getId());
        if (until == null) return false;
        if (until > now()) return true;
        skippedItems.remove(item.getId());
        return false;
    }

    /**
     * A drop still high above the ground (a canopy letting go as the tree comes down) is not worth a climb: it falls
     * on its own and is picked up then.
     */
    private boolean outOfReachDrop(ItemEntity item) {
        if (item.getY() - bubie.getY() > 2.2) return true;
        if (item.onGround() || item.isInWater()) return false; // a drop floating on water stays there
        BlockPos below = item.blockPosition().below();
        for (int i = 0; i < 2; i++) {
            if (!level().getBlockState(below).getCollisionShape(level(), below).isEmpty()) return false;
            below = below.below();
        }
        return true;
    }

    /** Scans the area a slice at a time for the job's targets; picks the nearest found one. */
    @Nullable
    public BlockPos scanNext() {
        return scanner.next(level(), job, jobArea, bubie, this::blacklisted);
    }

    // ------------------------------------------------------------------ MOVE

    // ------------------------------------------------------------------ GUARD

    @Nullable
    private LivingEntity enemy;
    private int attackCooldown;

    /** Chase the monster and hit it with the tool-slot weapon; back to watching when it is gone. */
    private boolean fight() {
        if (enemy == null) return false;
        if (!enemy.isAlive() || !(job instanceof GuardJob guard) || !guard.isEnemy(enemy) || stateTicks > 600) {
            enemy = null;
            bubie.getNavigation().stop();
            setState(State.SEEK);
            return true;
        }
        bubie.setStatus(Status.GUARDING);
        bubie.getLookControl().setLookAt(enemy, 30F, 30F);
        if (attackCooldown > 0) attackCooldown--;
        double reach = bubie.getBbWidth() * 2 + enemy.getBbWidth() + 0.8;
        if (bubie.distanceToSqr(enemy) <= reach * reach) {
            bubie.getNavigation().stop();
            if (attackCooldown <= 0) {
                bubie.swing(InteractionHand.MAIN_HAND);
                if (bubie.doHurtTarget(enemy)) {
                    ItemStack weapon = bubie.getTool();
                    if (weapon.isDamageableItem()) weapon.hurtAndBreak(1, bubie, EquipmentSlot.MAINHAND);
                }
                bubie.spendEnergy(5.0);
                attackCooldown = 12;
            }
        } else if (stateTicks % 10 == 1 || bubie.getNavigation().isDone()) {
            bubie.getNavigation().moveTo(enemy, 1.25);
        }
        return true;
    }

    private void move() {
        if (fight()) return;
        if (itemTarget != null) {
            if (!itemTarget.isAlive()) {
                itemTarget = null;
                setState(State.SEEK);
                return;
            }
            bubie.setStatus(Status.COLLECTING);
            if (BubieEntity.withinGrab(bubie, itemTarget)) {
                // close enough to reach: take it now instead of waiting for the walk to bring it into the vacuum
                boolean took = bubie.collect(itemTarget);
                if (!took) skippedItems.put(itemTarget.getId(), now() + ITEM_RETRY_TICKS); // no room for it
                itemTarget = null;
                bubie.getNavigation().stop();
                setState(State.SEEK);
                return;
            }
            double dx = itemTarget.getX() - bubie.getX(), dz = itemTarget.getZ() - bubie.getZ();
            boolean near = dx * dx + dz * dz < 3.0 * 3.0 && Math.abs(itemTarget.getY() - bubie.getY()) < 1.5;
            if (itemTarget.isInWater()) {
                // it will not wade in after a floating drop: go to the shore it can reach it from
                if (shoreFor != itemTarget || stateTicks % 20 == 1) {
                    shoreFor = itemTarget;
                    shore = shoreNear(itemTarget);
                }
                if (shore != null) {
                    double sx = shore.getX() + 0.5, sz = shore.getZ() + 0.5;
                    double sdx = sx - bubie.getX(), sdz = sz - bubie.getZ();
                    if (bubie.getNavigation().isDone() && sdx * sdx + sdz * sdz < 3.0 * 3.0) {
                        bubie.getMoveControl().setWantedPosition(sx, shore.getY(), sz, 1.0); // the path stops short of it
                    } else if (stateTicks % 10 == 1) {
                        bubie.getNavigation().moveTo(sx, shore.getY(), sz, 1.1);
                    }
                }
            } else if (near && bubie.getNavigation().isDone()) {
                // the path to an entity ends up to a block short of it: walk the last steps straight at the drop
                bubie.getMoveControl().setWantedPosition(itemTarget.getX(), itemTarget.getY(), itemTarget.getZ(), 1.0);
            } else if (stateTicks % 10 == 1) {
                bubie.getNavigation().moveTo(itemTarget, 1.1);
            }
            if (stateTicks > 200) {
                skippedItems.put(itemTarget.getId(), now() + ITEM_RETRY_TICKS);
                itemTarget = null;
                setState(State.SEEK);
            }
            return;
        }
        if (target == null) {
            setState(State.SEEK);
            return;
        }
        bubie.setStatus(Status.WORKING);
        if (bubie.canReach(target)) {
            bubie.getNavigation().stop();
            setState(State.WORK);
            effort = Math.max(1.0F, job.effort(level(), target));
            return;
        }
        if (access.following(target)) {
            // on a way it is making: a move every quarter of a second (about what a block's walk takes), no pathfinding in between
            if (stateTicks % STEP_TICKS == 0 && !access.step(level(), target, job, 4.3, true)) fail(target, 1200);
            if (stateTicks > 400 + access.stepsTaken(target) * 40) fail(target, 1200);
            return;
        }
        if ((stateTicks == 1 || bubie.getNavigation().isDone()) && now() >= nextMovePathTick) {
            Path path = bubie.getNavigation().createPath(target, 2);
            // a path that only gets part of the way is normal; no path at all asks again later and later (up to 3 s)
            movePathInterval = path != null && path.canReach() ? 20 : Math.min(60, movePathInterval + 20);
            nextMovePathTick = now() + movePathInterval;
            if (path != null && !path.canReach() && !endsNear(path, target) && !endsHere(path)) {
                // part of the way can be walked: walk it, then see
                moveFails = 0;
                bubie.getNavigation().moveTo(path, 1.0);
                return;
            }
            if (path == null || !path.canReach() && (!endsNear(path, target) || endsHere(path))) {
                // no way there: make one, a block at a time
                if (access.step(level(), target, job, 4.3, true)) {
                    moveFails = 0;
                    return;
                }
                // nowhere it can walk to, many times in a row: it is boxed in
                if (++moveFails >= 12) {
                    moveFails = 0;
                    fail(target, 1200);
                    rest(Status.STUCK, 200);
                    return;
                }
                fail(target, 1200);
                return;
            }
            moveFails = 0;
            bubie.getNavigation().moveTo(path, 1.0);
        }
        if (stateTicks > 400 + access.stepsTaken(target) * 40) fail(target, 1200);
    }

    /** The best the path can do is where the Bubie already stands. */
    private boolean endsHere(Path path) {
        Node end = path.getEndNode();
        return end != null && end.asBlockPos().distManhattan(bubie.blockPosition()) <= 1;
    }

    private static boolean endsNear(Path path, BlockPos target) {
        Node end = path.getEndNode();
        return end != null && end.asBlockPos().distSqr(target) <= 16;
    }

    // ------------------------------------------------------------------ WORK

    private void work() {
        if (job.instant()) {
            workInstant();
            return;
        }
        if (job.placesBlocks()) {
            workPlace();
            return;
        }
        ServerLevel level = level();
        BlockState state = level.getBlockState(target);
        if (!job.isTarget(level, target, state)) {
            clearCrack();
            target = null;
            setState(State.SEEK);
            return;
        }
        if (!bubie.canReach(target)) {
            setState(State.MOVE);
            return;
        }
        bubie.lookAtBlock(target);
        bubie.setStatus(Status.WORKING);

        boolean harvest = job.isHarvest(state);
        // in a pit with nowhere to step aside, it digs down like a player: the block right under it, onto a floor
        boolean digDown = stateTicks > 40 && target.equals(bubie.blockPosition().below()) && Access.safeDrop(level, target);
        if (!harvest && bubie.isUnderFeet(target) && !digDown) {
            // standing on it: step aside first
            if (stateTicks % 20 == 1) {
                Vec3 spot = LandRandomPos.getPos(bubie, 3, 2);
                if (spot != null) bubie.getNavigation().moveTo(spot.x, spot.y, spot.z, 1.0);
            }
            if (stateTicks > 80) fail(target, 200);
            return;
        }
        if (!harvest && !fluidsChecked && job.plugsFluids()) {
            if (!plugFluids(target)) {
                bubie.setStatus(Status.NEED_FILLER);
                fail(target, 600);
                rest(Status.NEED_FILLER, 60);
                return;
            }
            fluidsChecked = true;
        }

        ItemStack tool = ItemStack.EMPTY;
        if (!harvest) {
            if (!toolSelected || bubie.getTool() != lastToolStack || bubie.storageVersion() != lastStorageVersion) {
                selectBestTool(state);
            }
            ItemStack own = bubie.getTool();
            boolean worn = own.isDamageableItem() && own.getMaxDamage() - own.getDamageValue() <= 2;
            boolean usable = !own.isEmpty() && !worn;
            if (state.requiresCorrectToolForDrops() && (!usable || !own.isCorrectToolForDrops(state))) {
                Status why = worn ? Status.TOOL_LOW : Status.NO_TOOL;
                // first try the chest for a better one; only when there is none does it wait for the owner
                if (tryFetchTool(state, why)) return;
                fail(target, 600);
                // Jobs that must dig everything wait for a tool; the others skip this block.
                if (job.layered()) rest(why, 100);
                else bubie.setStatus(why);
                return;
            }
            if (usable) tool = own;
        }

        float perTick = harvest ? 1.0F : BlockBreaker.progressPerTick(bubie, target, state, tool);
        if (perTick <= 0 && !tool.isEmpty() && BlockBreaker.progressPerTick(bubie, target, state, ItemStack.EMPTY) > 0) {
            // the tool does nothing here although the block can be broken: an electric tool with an empty battery
            // (Atomic Disassembler, Powah or Flux tools...). Say so instead of "working" while skipping every block.
            Status why = BlockBreaker.outOfEnergy(tool) ? Status.TOOL_NO_ENERGY : Status.NO_TOOL;
            if (job.layered()) rest(why, 100);
            else bubie.setStatus(why);
            return;
        }
        if (perTick <= 0) {
            fail(target, 6000); // unbreakable
            return;
        }
        double speed = BubieConfig.BREAK_SPEED.get() * (1 + 0.5 * bubie.chipCount(ChipType.SPEED));
        progress += (float) (perTick * speed / effort);
        bubie.spendEnergy(1.0);
        if (stateTicks % 6 == 1) {
            bubie.swing(InteractionHand.MAIN_HAND);
            if (!harvest) {
                var sound = state.getSoundType(level, target, bubie);
                level.playSound(null, target, sound.getHitSound(), SoundSource.NEUTRAL, sound.getVolume() * 0.4F, sound.getPitch() * 0.6F);
            }
        }
        int stage = Math.min(9, (int) (progress * 10));
        if (!harvest && stage != lastStage) {
            level.destroyBlockProgress(bubie.getId(), target, stage);
            lastStage = stage;
        }
        if (progress < 1.0F) return;

        clearCrack();
        BlockPos done = target;
        boolean ok = job.perform(level, done, state, tool);
        progress = 0;
        target = null;
        if (!ok) {
            fail(done, 2400);
            return;
        }
        scanner.removeCandidate(done);
        setState(State.SEEK);
    }

    /** Before digging next to water or lava, plug it with a filler block. False if there is nothing to plug it with. */
    private boolean plugFluids(BlockPos pos) {
        ServerLevel level = level();
        for (Direction dir : Direction.values()) {
            BlockPos side = pos.relative(dir);
            if (level.getFluidState(side).isEmpty()) continue;
            ItemStack filler = bubie.takeOne(Job::isFiller);
            if (filler.isEmpty()) return false;
            if (!BlockBreaker.place(bubie, side, filler)) return false;
        }
        return true;
    }

    private void clearCrack() {
        if (lastStage >= 0 && target != null && bubie.level() instanceof ServerLevel level) {
            level.destroyBlockProgress(bubie.getId(), target, -1);
        }
        lastStage = -1;
    }

    // ------------------------------------------------------------------ PLACE (builder)

    private void workPlace() {
        ServerLevel level = level();
        BlockState state = level.getBlockState(target);
        if (!job.isTarget(level, target, state)) {
            target = null;
            setState(State.SEEK);
            return;
        }
        if (!bubie.canReach(target)) {
            setState(State.MOVE);
            return;
        }
        AABB spot = new AABB(target);
        if (bubie.getBoundingBox().intersects(spot)) {
            // standing where the block goes: step aside first
            if (stateTicks % 20 == 1) {
                Vec3 away = LandRandomPos.getPos(bubie, 3, 2);
                if (away != null) bubie.getNavigation().moveTo(away.x, away.y, away.z, 1.0);
            }
            if (stateTicks > 80) fail(target, 200);
            return;
        }
        if (!level.getEntitiesOfClass(LivingEntity.class, spot).isEmpty()) {
            if (stateTicks > 100) fail(target, 200); // something else stands there: come back to it later
            return;
        }
        bubie.getNavigation().stop();
        bubie.lookAtBlock(target);
        bubie.setStatus(Status.WORKING);
        progress += (float) ((1 + 0.5 * bubie.chipCount(ChipType.SPEED)) / 6.0);
        bubie.spendEnergy(1.0);
        if (stateTicks % 6 == 1) bubie.swing(InteractionHand.MAIN_HAND);
        if (progress < 1.0F) return;
        BlockPos done = target;
        progress = 0;
        target = null;
        if (!job.perform(level, done, state, ItemStack.EMPTY)) {
            fail(done, 600);
            return;
        }
        setState(State.SEEK);
    }

    // ------------------------------------------------------------------ TAKE (courier)

    private void workInstant() {
        ServerLevel level = level();
        BlockState state = level.getBlockState(target);
        if (!job.isTarget(level, target, state)) {
            target = null;
            setState(State.SEEK);
            return;
        }
        if (!bubie.canReach(target)) {
            setState(State.MOVE);
            return;
        }
        bubie.getNavigation().stop();
        bubie.lookAtBlock(target);
        bubie.setStatus(Status.CARRYING);
        if (stateTicks < 8) return; // a moment at the container, so it reads as work
        BlockPos done = target;
        target = null;
        bubie.swing(InteractionHand.MAIN_HAND);
        if (!job.perform(level, done, state, ItemStack.EMPTY)) {
            fail(done, 200);
            return;
        }
        openChestLid(done);
        setState(State.SEEK);
    }

    // ------------------------------------------------------------------ FETCH (builder)

    @Nullable
    private Item fetchFor;

    private void startFetch(Item item) {
        depositPos = resolveDeposit();
        if (depositPos == null) {
            rest(Status.NO_CHEST, 100);
            return;
        }
        fetchFor = item;
        bubie.setStatus(Status.FETCHING);
        setState(State.FETCH);
    }

    /** Heads for a container; when no path leads there, makes a way (a step at a time). */
    private void walkOrDig(BlockPos pos) {
        long now = now();
        if (!pos.equals(lastPathGoal)) {
            lastPathGoal = pos.immutable();
            pathInterval = 10;
            nextPathTick = 0;
        }
        if (now < nextPathTick) return;
        boolean onWay = access.following(pos);
        // still walking the path it took there: let it finish (asked again now, the navigation hands back that same path,
        // which by its end looks like a dead end; the navigation drops a path it is stuck on by itself)
        if (!onWay && !bubie.getNavigation().isDone()) {
            nextPathTick = now + 10;
            return;
        }
        // a way it planned goes a block every half second: once a second, see whether it can simply walk instead
        if (!onWay || now >= nextWalkCheck) {
            nextWalkCheck = now + 20;
            Path path = bubie.getNavigation().createPath(pos, 1);
            if (path != null && (path.canReach() || !endsHere(path) && path.getEndNode() != null
                    && (path.getEndNode().asBlockPos().distSqr(pos) <= 4 || getsCloser(path, pos)))) {
                // all the way, or part of it (a long trip out of a pit or a cave): walk that, then see again
                if (onWay) access.dropPlan();
                bubie.getNavigation().moveTo(path, 1.1);
                wayFails = 0;
                pathInterval = 10;
                nextPathTick = now + pathInterval;
                return;
            }
        }
        if (access.step(level(), pos, job, 2.5, false)) {
            wayFails = 0;
            pathInterval = 10;
            nextPathTick = now + STEP_TICKS;
        } else {
            wayFails++;
            backOff(now);
        }
    }

    /** When it may next try plain walking while it follows a way it planned. */
    private long nextWalkCheck;

    /** The path ends at least two blocks nearer the goal than the Bubie stands: worth walking even if it stops short. */
    private boolean getsCloser(Path path, BlockPos goal) {
        Node end = path.getEndNode();
        if (end == null) return false;
        double from = Math.sqrt(bubie.blockPosition().distSqr(goal)), to = Math.sqrt(end.asBlockPos().distSqr(goal));
        return to <= from - 2.0;
    }

    /**
     * No way at all this time: ask again later, and later still (10, 20, 40, 80...), so a wall between a Bubie and
     * its chest is not re-planned every half second by every Bubie that has one.
     */
    private void backOff(long now) {
        pathInterval = Math.min(80, pathInterval * 2);
        nextPathTick = now + pathInterval;
    }

    /** For the backoff GameTest: how many ticks it waits between attempts to plan a way. */
    public int pathIntervalTicks() {
        return pathInterval;
    }

    /** Times in a row it could neither walk toward where it is going nor make a way there. */
    private int wayFails;

    // ------------------------------------------------------------------ RETURN

    private void goBack() {
        bubie.setStatus(Status.WORKING);
        BlockPos home = resolveDeposit();
        if (home == null || bubie.distanceToSqr(Vec3.atCenterOf(home)) <= 3 * 3) {
            bubie.getNavigation().stop();
            returned = true;
            setState(State.SEEK);
            return;
        }
        if (wayFails >= 6 || stateTicks > 1200 + access.stepsTaken(home) * 40 && !access.busy()) {
            // no way back it can find or make: its own chest or station is the one place it may teleport to;
            // else it says so (a question mark on its screen) instead of standing there done
            LogUtils.getLogger().info("Bubie {}: no way back to {} ({})", bubie.getId(), home, access.lastFailure());
            wayFails = 0;
            returned = true;
            if (BubieConfig.TELEPORT_WHEN_STUCK.get() && bubie.teleportNear(home)) {
                setState(State.SEEK);
                return;
            }
            rest(Status.STUCK, 600);
            return;
        }
        walkOrDig(home);
    }

    // ------------------------------------------------------------------ RESTORE

    /** The job is out of work: close the holes it had to make on the way, then look for work again. */
    private void restore() {
        bubie.setStatus(Status.WORKING);
        if (!access.restore(level(), resolveDeposit())) setState(State.SEEK);
    }

    /**
     * A container it can neither walk nor make a way to: only then, as a last resort, it teleports there (when the
     * config allows it), else it says it has no chest. Never while it is still making its way: that only takes time.
     */
    private void cannotGetTo(BlockPos pos) {
        boolean gaveUp = wayFails >= 6 || stateTicks > 600 && !access.busy() && !bubie.getNavigation().isInProgress();
        if (!gaveUp) return;
        wayFails = 0;
        LogUtils.getLogger().info("Bubie {}: no way to its chest {} ({})", bubie.getId(), pos, access.lastFailure());
        if (BubieConfig.TELEPORT_WHEN_STUCK.get() && bubie.teleportNear(pos)) {
            stateTicks = 0;
            return;
        }
        rest(Status.NO_CHEST, 200);
    }

    /** Walks next to a container; true once it is there. */
    private boolean approach(BlockPos pos) {
        if (bubie.distanceToSqr(Vec3.atCenterOf(pos)) <= 2.8 * 2.8) {
            bubie.getNavigation().stop();
            bubie.lookAtBlock(pos);
            return true;
        }
        walkOrDig(pos);
        cannotGetTo(pos);
        return false;
    }

    /** Takes what the job still needs from the chest (as much as fits), then back to work. */
    private void fetch() {
        bubie.setStatus(Status.FETCHING);
        if (depositPos == null || fetchFor == null) {
            setState(State.SEEK);
            return;
        }
        if (!approach(depositPos)) return;
        IItemHandler source = handler(depositPos);
        if (source == null) {
            rest(Status.NO_CHEST, 100);
            return;
        }
        boolean took = false;
        for (Map.Entry<Item, Integer> want : job.shoppingList().entrySet()) {
            int need = want.getValue() - bubie.count(want.getKey());
            for (int slot = 0; slot < source.getSlots() && need > 0; slot++) {
                if (!source.getStackInSlot(slot).is(want.getKey())) continue;
                ItemStack got = source.extractItem(slot, Math.min(need, 64), false);
                if (got.isEmpty()) continue;
                ItemStack rest = bubie.insert(got);
                int taken = got.getCount() - rest.getCount();
                need -= taken;
                if (taken > 0) took = true;
                if (!rest.isEmpty()) {
                    ItemHandlerHelper.insertItemStacked(source, rest, false); // full: put the rest back
                    need = 0;
                }
            }
        }
        if (took) openChestLid(depositPos);
        if (bubie.count(fetchFor) == 0) {
            // another Bubie (or the owner) can fill the chest meanwhile; the balloon says what is missing
            int missing = job.shoppingList().getOrDefault(fetchFor, 1);
            bubie.setNeed(new ItemStack(fetchFor, Math.max(1, missing)));
            rest(Status.NO_MATERIAL, 100);
            return;
        }
        bubie.setNeed(ItemStack.EMPTY);
        setState(State.SEEK);
    }

    // ------------------------------------------------------------------ FETCH TOOL

    /**
     * A block needs a tool the Bubie does not have (or its tool is worn out): head for the chest to swap it, instead
     * of standing there asking the owner. True when the trip started.
     */
    private boolean tryFetchTool(BlockState wanted, Status why) {
        if (now() - lastToolFetch < 200) return false; // just tried: don't run back and forth every block
        BlockPos pos = resolveDeposit();
        if (pos == null) return false;
        lastToolFetch = now();
        depositPos = pos;
        toolWantedState = wanted;
        toolWhy = why;
        clearCrack();
        target = null;
        bubie.getNavigation().stop();
        bubie.setStatus(Status.FETCHING);
        setState(State.FETCH_TOOL);
        return true;
    }

    /** At the chest: takes a tool that breaks the block it gave up on, and leaves the worn one behind. */
    private void fetchTool() {
        bubie.setStatus(Status.FETCHING);
        if (depositPos == null || toolWantedState == null) {
            toolWantedState = null;
            setState(State.SEEK);
            return;
        }
        if (!approach(depositPos)) return;
        IItemHandler source = handler(depositPos);
        if (source == null) {
            toolWantedState = null;
            rest(Status.NO_CHEST, 100);
            return;
        }
        int slot = findTool(source, toolWantedState);
        if (slot < 0) {
            // nothing in the chest fits: show why and wait a while instead of fetching again at every block
            Status why = toolWhy != null ? toolWhy : Status.NO_TOOL;
            toolWantedState = null;
            rest(why, 200);
            return;
        }
        ItemStack fresh = source.extractItem(slot, 1, false);
        if (fresh.isEmpty()) {
            toolWantedState = null;
            rest(Status.NO_TOOL, 200);
            return;
        }
        ItemStack old = bubie.getTool().copy();
        bubie.setItemSlot(EquipmentSlot.MAINHAND, fresh);
        if (!old.isEmpty()) {
            ItemStack rest = ItemHandlerHelper.insertItemStacked(source, old, false);
            if (!rest.isEmpty()) {
                ItemStack back = bubie.insert(rest);
                if (!back.isEmpty()) bubie.spawnAtLocation(back);
            }
        }
        openChestLid(depositPos);
        bubie.showMood(Face.HAPPY, 30);
        toolWantedState = null;
        setState(State.SEEK);
    }

    /**
     * Picks the best tool for {@code state} from the Bubie's hand and open storage slots, swapping it into MAINHAND.
     * Cached on {@code (block, storageVersion, handStack)} so runs of identical blocks return in O(1).
     */
    private void selectBestTool(BlockState state) {
        ItemStack own = bubie.getTool();
        int ver = bubie.storageVersion();
        Block block = state.getBlock();
        if (block == lastToolBlock && ver == lastStorageVersion && own == lastToolStack
                && (own.isEmpty() || isUsableTool(own))) {
            toolSelected = true;
            return;
        }
        equipBestTool(bubie, state);
        lastToolBlock = block;
        lastStorageVersion = bubie.storageVersion();
        lastToolStack = bubie.getTool();
        toolSelected = true;
    }

    /** Swaps a strictly better tool from open storage into MAINHAND for {@code state}; true when a swap happened. */
    static boolean equipBestTool(BubieEntity bubie, BlockState state) {
        ItemStack own = bubie.getTool();
        float bestScore = toolScore(own, state);
        int bestSlot = -1;
        int slots = bubie.getUnlockedSlots();
        var storage = bubie.storage();
        for (int i = 0; i < slots; i++) {
            float score = toolScore(storage.getItem(i), state);
            if (score > bestScore) {
                bestScore = score;
                bestSlot = i;
            }
        }
        if (bestSlot < 0) return false;
        ItemStack chosen = storage.getItem(bestSlot);
        storage.setItem(bestSlot, own);
        bubie.setItemSlot(EquipmentSlot.MAINHAND, chosen);
        return true;
    }

    /** True when the stack is a digging/mining tool with durability and energy left. */
    static boolean isUsableTool(ItemStack stack) {
        if (stack.isEmpty() || stack.getMaxStackSize() > 1) return false;
        if (!stack.has(DataComponents.TOOL) && stack.getCapability(Capabilities.EnergyStorage.ITEM) == null) return false;
        if (stack.isDamageableItem() && stack.getMaxDamage() - stack.getDamageValue() <= 2) return false;
        return !BlockBreaker.outOfEnergy(stack);
    }

    /**
     * Lightweight, FakePlayer-free score for how well {@code stack} breaks {@code state}; negative when unusable or
     * no better than bare hands. Prefers harvest-matching tools, then higher break speed (including Efficiency).
     */
    static float toolScore(ItemStack stack, BlockState state) {
        if (!isUsableTool(stack)) return -1.0F;
        boolean correct = stack.isCorrectToolForDrops(state);
        if (state.requiresCorrectToolForDrops() && !correct) return -1.0F;
        float speed = stack.getDestroySpeed(state);
        if (!correct && speed <= 1.0F) return -1.0F;
        int eff = 0;
        var enchants = stack.get(DataComponents.ENCHANTMENTS);
        if (enchants != null && !enchants.isEmpty()) {
            for (var entry : enchants.entrySet()) {
                if (entry.getKey().is(Enchantments.EFFICIENCY)) {
                    eff = entry.getIntValue();
                    break;
                }
            }
        }
        float effective = eff > 0 && speed > 1.0F ? speed + eff * eff + 1.0F : speed;
        return (correct ? 1000.0F : 0.0F) + effective;
    }

    /** The chest slot with the best usable tool that breaks this block; -1 if there is none. */
    private int findTool(IItemHandler source, BlockState wanted) {
        int bestSlot = -1;
        float bestScore = -1.0F;
        for (int slot = 0; slot < source.getSlots(); slot++) {
            ItemStack stack = source.getStackInSlot(slot);
            if (stack.isEmpty() || !stack.isCorrectToolForDrops(wanted)) continue;
            float score = toolScore(stack, wanted);
            if (score <= bestScore) continue;
            if (source.extractItem(slot, 1, true).isEmpty()) continue;
            bestScore = score;
            bestSlot = slot;
        }
        return bestSlot;
    }

    // ------------------------------------------------------------------ DEPOSIT

    @Nullable
    private BlockPos resolveDeposit() {
        BlockPos chest = bubie.getChest();
        if (chest != null && level().isLoaded(chest) && handler(chest) != null) return chest;
        BlockPos home = bubie.getHome();
        // a home Station in another world is not a place it can walk to
        if (home != null && bubie.isHomeInThisDimension() && level().isLoaded(home) && handler(home) != null) return home;
        return null;
    }

    @Nullable
    private IItemHandler handler(BlockPos pos) {
        // The face toward the Bubie first: some blocks (Mekanism bins, sided machines) give nothing for "no side".
        Vec3 from = bubie.position().subtract(Vec3.atCenterOf(pos));
        Direction facing = Direction.getNearest(from.x, from.y, from.z);
        IItemHandler handler = level().getCapability(Capabilities.ItemHandler.BLOCK, pos, facing);
        if (handler == null) handler = level().getCapability(Capabilities.ItemHandler.BLOCK, pos, null);
        for (Direction dir : Direction.values()) {
            if (handler != null) break;
            handler = level().getCapability(Capabilities.ItemHandler.BLOCK, pos, dir);
        }
        return handler;
    }

    /** Anything beyond what the job keeps (seeds, saplings, cobblestone)? */
    /** What the job keeps of an item, plus enough filler to close the holes it still has to close. */
    private int keep(ItemStack stack) {
        int keep = job.keep(stack);
        if (job.keepsTools() && isUsableTool(stack)) keep = Math.max(keep, BubieEntity.STORAGE_SLOTS);
        if (Job.isFiller(stack)) keep = Math.max(keep, access.scarCount());
        return keep;
    }

    private boolean depositableItems() {
        Map<Item, Integer> kept = new HashMap<>();
        for (int i = 0; i < BubieEntity.STORAGE_SLOTS; i++) {
            ItemStack stack = bubie.storage().getItem(i);
            if (stack.isEmpty()) continue;
            int keepLeft = keep(stack) - kept.getOrDefault(stack.getItem(), 0);
            if (stack.getCount() > keepLeft) return true;
            kept.merge(stack.getItem(), stack.getCount(), Integer::sum);
        }
        return false;
    }

    private void startDeposit(boolean full) {
        depositPos = resolveDeposit();
        if (depositPos == null) {
            rest(full ? Status.NO_CHEST : Status.NOTHING_TO_DO, 100);
            return;
        }
        bubie.setStatus(Status.DEPOSITING);
        setState(State.DEPOSIT);
    }

    private void deposit() {
        bubie.setStatus(Status.DEPOSITING);
        if (depositPos == null) {
            setState(State.SEEK);
            return;
        }
        if (bubie.distanceToSqr(Vec3.atCenterOf(depositPos)) > 2.8 * 2.8) {
            walkOrDig(depositPos);
            cannotGetTo(depositPos);
            return;
        }
        if (depositInto(depositPos, false)) {
            rest(Status.CHEST_FULL, 200);
            return;
        }
        setState(State.SEEK);
    }

    /**
     * Puts what it carries into the container at {@code pos}. With {@code everything} it keeps nothing back (the
     * deliver button unloads the whole storage). True when the container is too full to take the rest.
     */
    private boolean depositInto(BlockPos pos, boolean everything) {
        bubie.getNavigation().stop();
        bubie.lookAtBlock(pos);
        IItemHandler target = handler(pos);
        if (target == null) return true;
        boolean moved = false, leftover = false;
        Map<Item, Integer> kept = new HashMap<>();
        for (int i = 0; i < BubieEntity.STORAGE_SLOTS; i++) {
            ItemStack stack = bubie.storage().getItem(i);
            if (stack.isEmpty()) continue;
            // redstone it found tops up its own fuel slot (up to 16); the rest goes to the chest
            if (BubieConfig.REQUIRE_ENERGY.get() && stack.is(Tags.Items.DUSTS_REDSTONE)) {
                ItemStack fuel = bubie.extra().getItem(BubieEntity.FUEL_SLOT);
                if (fuel.isEmpty()) {
                    bubie.extra().setItem(BubieEntity.FUEL_SLOT, stack.split(Math.min(16, stack.getCount())));
                } else if (ItemStack.isSameItemSameComponents(fuel, stack) && fuel.getCount() < 16) {
                    int n = Math.min(stack.getCount(), 16 - fuel.getCount());
                    fuel.grow(n);
                    stack.shrink(n);
                }
                if (stack.isEmpty()) continue;
            }
            int keepLeft = everything ? 0 : Math.max(0, keep(stack) - kept.getOrDefault(stack.getItem(), 0));
            int keepHere = Math.min(keepLeft, stack.getCount());
            if (!everything) kept.merge(stack.getItem(), keepHere, Integer::sum);
            if (stack.getCount() <= keepHere) continue;
            ItemStack out = stack.copyWithCount(stack.getCount() - keepHere);
            ItemStack rest = ItemHandlerHelper.insertItemStacked(target, out, false);
            int sent = out.getCount() - rest.getCount();
            if (sent > 0) {
                stack.shrink(sent);
                moved = true;
            }
            if (!rest.isEmpty()) leftover = true;
        }
        bubie.storage().setChanged();
        bubie.extra().setChanged();
        if (moved) {
            bubie.showMood(Face.HAPPY, 30);
            openChestLid(pos);
        }
        return leftover && (!moved || !bubie.hasFreeSlot());
    }

    private void openChestLid(BlockPos pos) {
        Block block = level().getBlockState(pos).getBlock();
        if (!(block instanceof ChestBlock)) {
            level().playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.4F, 1.2F);
            return;
        }
        level().blockEvent(pos, block, 1, 1);
        level().playSound(null, pos, SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 0.4F, 1.1F);
        chestToClose = pos;
        closeChestAt = now() + 15;
    }

    private void tickChestLid() {
        if (chestToClose == null || now() < closeChestAt) return;
        BlockState state = level().getBlockState(chestToClose);
        if (state.getBlock() instanceof ChestBlock) {
            level().blockEvent(chestToClose, state.getBlock(), 1, 0);
            level().playSound(null, chestToClose, SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, 0.4F, 1.1F);
        }
        chestToClose = null;
    }
}
