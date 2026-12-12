package com.bubie.entity;

import com.bubie.Bubie;
import com.bubie.BubieConfig;
import com.bubie.compat.BlueprintCompat;
import com.bubie.compat.Teams;
import com.bubie.data.BubieRegistry;
import com.bubie.data.Inv;
import com.bubie.data.Nbt;
import com.bubie.entity.ai.BubieFleeGoal;
import com.bubie.entity.ai.BubieSocialGoal;
import com.bubie.entity.ai.FollowOwnerGoal;
import com.bubie.entity.ai.RestGoal;
import com.bubie.entity.ai.WorkGoal;
import com.bubie.item.BubieItem;
import com.bubie.item.ChipItem;
import com.bubie.item.ChipType;
import com.bubie.item.ClipboardItem;
import com.bubie.job.JobRunner;
import com.bubie.menu.BubieMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.util.FakePlayer;

import javax.annotation.Nullable;
import java.lang.management.ManagementFactory;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The Bubie robot. Everything the client needs to draw it, its menu and its area preview is in synced entity data;
 * the work itself runs on the server in {@link JobRunner}, driven by {@link WorkGoal}.
 */
public class BubieEntity extends PathfinderMob implements OwnableEntity {
    public static final int STORAGE_SLOTS = 36;
    public static final int BASE_STORAGE = 18;
    /** Extra container: slot 0 is fuel, 1-4 are upgrade chips. */
    public static final int FUEL_SLOT = 0;
    public static final int CHIP_SLOTS = 4;

    private static final EntityDataAccessor<Optional<EntityReference<LivingEntity>>> DATA_OWNER =
            define(EntityDataSerializers.OPTIONAL_LIVING_ENTITY_REFERENCE);
    private static final EntityDataAccessor<Byte> DATA_MODE = define(EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> DATA_JOB = define(EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> DATA_COURIER_MODE = define(EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> DATA_FILTER = define(EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> DATA_FACE = define(EntityDataSerializers.BYTE);
    /** Just placed and powering on: players who see it start the BOOT gesture themselves (no event to miss). */
    private static final EntityDataAccessor<Boolean> DATA_BOOTING = define(EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Byte> DATA_STATUS = define(EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> DATA_UNLOCKED = define(EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> DATA_ENERGY = define(EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_MAX_ENERGY = define(EntityDataSerializers.INT);
    private static final EntityDataAccessor<Optional<BlockPos>> DATA_AREA_MIN = define(EntityDataSerializers.OPTIONAL_BLOCK_POS);
    private static final EntityDataAccessor<Optional<BlockPos>> DATA_AREA_MAX = define(EntityDataSerializers.OPTIONAL_BLOCK_POS);
    private static final EntityDataAccessor<Optional<BlockPos>> DATA_CHEST = define(EntityDataSerializers.OPTIONAL_BLOCK_POS);
    private static final EntityDataAccessor<Optional<BlockPos>> DATA_HOME = define(EntityDataSerializers.OPTIONAL_BLOCK_POS);
    private static final EntityDataAccessor<Integer> DATA_LOOK = define(EntityDataSerializers.INT);
    /** What a waiting Builder is missing (item and how many), for the balloon, the menu and Jade. */
    private static final EntityDataAccessor<ItemStack> DATA_NEED = define(EntityDataSerializers.ITEM_STACK);
    /** Builder progress: total blocks of the plan (high 16 bits) and blocks still to place (low 16 bits). */
    private static final EntityDataAccessor<Integer> DATA_BUILD = define(EntityDataSerializers.INT);
    /** The Builder's plan, for the client to draw the blocks still to place: the blueprint, where, the door side. */
    private static final EntityDataAccessor<ItemStack> DATA_PLAN = define(EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Optional<BlockPos>> DATA_PLAN_AT = define(EntityDataSerializers.OPTIONAL_BLOCK_POS);
    private static final EntityDataAccessor<Byte> DATA_PLAN_DOOR = define(EntityDataSerializers.BYTE);
    /** The DJ: the track playing ({@link Dj.Track#encode}) and the volume (0-100). */
    private static final EntityDataAccessor<String> DATA_DJ = define(EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Byte> DATA_DJ_VOLUME = define(EntityDataSerializers.BYTE);
    /** How far around its chest (or Station) it works when no area is marked. */
    private static final EntityDataAccessor<Byte> DATA_RADIUS = define(EntityDataSerializers.BYTE);
    /** One of the items it is carrying, shown in its hand when the hand is not holding a tool (Courier, Collector...). */
    private static final EntityDataAccessor<ItemStack> DATA_CARRYING = define(EntityDataSerializers.ITEM_STACK);

    private static <T> EntityDataAccessor<T> define(EntityDataSerializer<T> serializer) {
        return SynchedEntityData.defineId(BubieEntity.class, serializer);
    }

    private final BubieInventory inventory = new BubieInventory(this);
    private final JobRunner runner = new JobRunner(this);
    /** A following Miner is busy with an ore (see EscortMineGoal): it keeps its working look instead of FOLLOWING. */
    public boolean escorting;
    /** What it was hit with while working as a Dummy (not saved: a fresh log after a reload). */
    private final DamageLog damageLog = new DamageLog();
    private final Dj dj = new Dj(this);
    private double energyDebt;
    /** The dimension its Station is in, so a Bubie moved to another world does not walk to the same coordinates there. */
    @Nullable
    private String homeDimension;
    /** Builder: Bubie's own copy of the blueprint, where the base goes and which side gets the door. */
    private ItemStack buildPlan = ItemStack.EMPTY;
    @Nullable
    private BlockPos buildOrigin;
    private Direction buildDoor = Direction.SOUTH;
    private Face moodFace = Face.IDLE;
    private int moodTicks;
    /** Shows this Bubie's area to its owner for a while ("Show in world" in the menu); client only. */
    public long previewUntil;
    /** While the look editor is open, the look being tried on; client only. */
    @Nullable
    public Look previewLook;

    // ---------------------------------------------------------------- gestures (client: animation; server: timing)
    private final net.minecraft.world.entity.AnimationState[] gestureStates = new net.minecraft.world.entity.AnimationState[Gesture.values().length];
    {
        for (int i = 0; i < gestureStates.length; i++) gestureStates[i] = new net.minecraft.world.entity.AnimationState();
    }
    /** Client: the gesture playing now and the tick it started. */
    @Nullable
    private Gesture gesture;
    private int gestureStart;
    /** Server: when the last gesture was sent (reactions and fidgets don't pile up), and one waiting to be sent. */
    private int lastGestureTick = -1000;
    private int bootTicks;
    /** Client: this player already started the boot of this Bubie. */
    private boolean bootSeen;
    /** Client: ticks into shutting down (the vanilla death ticks), or -1; set by the renderer each frame. */
    public float shutdownTicks = -1;

    public BubieEntity(EntityType<? extends BubieEntity> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setCanPickUpLoot(false);
        setDropChance(EquipmentSlot.MAINHAND, 0);
        inventory.initDefaultDrive();
        openDoors();
        steerClearOfDanger();
    }

    /** Walks through wooden doors (and opens them on the way, see {@link OpenDoorGoal}) instead of giving up on a house. */
    private void openDoors() {
        if (getNavigation() instanceof GroundPathNavigation nav) {
            nav.setCanOpenDoors(true);
            nav.getNodeEvaluator().setCanPassDoors(true);
            nav.setCanFloat(true);
        }
    }

    /**
     * What the pathfinder treats as expensive and what it refuses outright, as a player would: fire and lava are never
     * stepped in, powder snow and cacti are a last resort, and dry land beats water.
     */
    private void steerClearOfDanger() {
        setPathfindingMalus(PathType.FIRE_IN_NEIGHBOR, 16.0F);
        setPathfindingMalus(PathType.FIRE, -1.0F);
        setPathfindingMalus(PathType.LAVA, -1.0F);
        setPathfindingMalus(PathType.DAMAGING, 8.0F);
        setPathfindingMalus(PathType.DAMAGING_IN_NEIGHBOR, 4.0F);
        setPathfindingMalus(PathType.ON_TOP_OF_POWDER_SNOW, 8.0F);
        setPathfindingMalus(PathType.WATER, 4.0F);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.28)
                .add(Attributes.FOLLOW_RANGE, 48.0)
                .add(Attributes.STEP_HEIGHT, 1.0)
                .add(Attributes.ATTACK_DAMAGE, 2.0) // the Guard; a weapon in the tool slot adds its own damage
                .add(Attributes.ATTACK_KNOCKBACK, 0.3);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_OWNER, Optional.empty());
        builder.define(DATA_MODE, (byte) Mode.FOLLOW.ordinal());
        builder.define(DATA_JOB, (byte) JobType.NONE.ordinal());
        builder.define(DATA_COURIER_MODE, (byte) CourierMode.GATHER.ordinal());
        builder.define(DATA_FILTER, (byte) DigFilter.DEFAULT);
        builder.define(DATA_FACE, (byte) Face.IDLE.ordinal());
        builder.define(DATA_BOOTING, false);
        builder.define(DATA_STATUS, (byte) Status.IDLE.ordinal());
        builder.define(DATA_UNLOCKED, (byte) BASE_STORAGE);
        builder.define(DATA_ENERGY, 0);
        builder.define(DATA_MAX_ENERGY, 48000);
        builder.define(DATA_AREA_MIN, Optional.empty());
        builder.define(DATA_AREA_MAX, Optional.empty());
        builder.define(DATA_CHEST, Optional.empty());
        builder.define(DATA_HOME, Optional.empty());
        builder.define(DATA_LOOK, Look.DEFAULT.pack());
        builder.define(DATA_NEED, ItemStack.EMPTY);
        builder.define(DATA_BUILD, 0);
        builder.define(DATA_PLAN, ItemStack.EMPTY);
        builder.define(DATA_PLAN_AT, Optional.empty());
        builder.define(DATA_PLAN_DOOR, (byte) Direction.SOUTH.get3DDataValue());
        builder.define(DATA_DJ, "");
        builder.define(DATA_DJ_VOLUME, (byte) 70);
        builder.define(DATA_RADIUS, (byte) 8);
        builder.define(DATA_CARRYING, ItemStack.EMPTY);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        // doors first: no flags, so it opens the way without taking it from the working goals below
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
        goalSelector.addGoal(2, new BubieFleeGoal(this));
        goalSelector.addGoal(3, new RestGoal(this));
        goalSelector.addGoal(4, new WorkGoal(this));
        goalSelector.addGoal(4, new com.bubie.entity.ai.EscortMineGoal(this)); // a following Miner takes the ores it passes
        goalSelector.addGoal(5, new FollowOwnerGoal(this));
        // also flagless: a greeting or a glance, never in the way of work
        goalSelector.addGoal(6, new BubieSocialGoal(this));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 6.0F));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
    }

    // ---------------------------------------------------------------- synced state

    @Nullable
    @Override
    public net.minecraft.world.entity.EntityReference<LivingEntity> getOwnerReference() {
        return entityData.get(DATA_OWNER).orElse(null);
    }

    @Nullable
    public UUID getOwnerUUID() {
        return entityData.get(DATA_OWNER).map(net.minecraft.world.entity.EntityReference::getUUID).orElse(null);
    }

    public void setOwnerUUID(@Nullable UUID owner) {
        entityData.set(DATA_OWNER, Optional.ofNullable(owner).map(net.minecraft.world.entity.EntityReference::<LivingEntity>of));
    }

    public boolean isOwnedBy(Player player) {
        return player.getUUID().equals(getOwnerUUID());
    }

    /** Longest name a Bubie takes (a name tag from an anvil allows 50; this fits its menu title). */
    public static final int MAX_NAME = 32;

    /**
     * A name from its menu: formatting codes stripped, trimmed, cut to {@link #MAX_NAME}. Empty clears it (plain
     * "Bubie" again). Shown over its head when you look at it, as a name tag does.
     */
    public void rename(String name) {
        String clean = net.minecraft.ChatFormatting.stripFormatting(name == null ? "" : name);
        clean = clean == null ? "" : clean.replaceAll("\\p{Cntrl}", "").trim();
        if (clean.length() > MAX_NAME) clean = clean.substring(0, MAX_NAME).trim();
        setCustomName(clean.isEmpty() ? null : Component.literal(clean));
        if (!clean.isEmpty()) {
            showMood(Face.HAPPY, 40);
            playSound(SoundEvents.NOTE_BLOCK_BIT.value(), 0.7F, 1.8F);
        }
        reportToTrackerNow();
    }

    /** Owners, their FTB Teams teammates, and operators in creative may give orders. */
    public boolean canCommand(Player player) {
        return isOwnedBy(player) || (player.isCreative() && player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                || (!level().isClientSide() && com.bubie.compat.Teams.sameTeam(getOwnerUUID(), player.getUUID()));
    }

    public Mode getMode() {
        return Mode.byId(entityData.get(DATA_MODE));
    }

    /** Whether the deliver button would do anything: a Station (in this world) and something to unload. */
    public boolean canDeliverHome() {
        return getHome() != null && isHomeInThisDimension() && hasStoredItems();
    }

    /**
     * The menu's "deliver" button: walks to its chest or Station, unloads everything it carries there and goes back to
     * what it was doing. Refuses when there is no Station in this world, nothing to carry, or the Station is so far
     * that the trip would be a pathfinding marathon.
     */
    public void deliverLootHome(@Nullable Player requester) {
        if (runner().isDelivering()) return;
        if (!canDeliverHome()) {
            if (requester != null) requester.sendOverlayMessage(Component.translatable("bubie.msg.no_home_or_empty"));
            return;
        }
        BlockPos home = getHome();
        if (home != null && blockPosition().distSqr(home) > 64 * 64) {
            if (requester != null) requester.sendOverlayMessage(Component.translatable("bubie.msg.home_too_far"));
            return;
        }
        runner().startOneShotDeposit();
    }

    /** The runner finished the delivery trip (unloaded, chest full, or no way there). */
    public void finishDelivering(boolean unloaded) {
        if (unloaded) {
            showMood(Face.HAPPY, 40);
            playSound(SoundEvents.NOTE_BLOCK_CHIME.value(), 0.6F, 1.6F);
        } else {
            showMood(Face.ERROR, 40);
        }
    }

    /** Work mode needs a job: a Bubie with {@link JobType#NONE} only follows or stays. */
    public void setMode(Mode mode) {
        if (mode == getMode() || (mode == Mode.WORK && !getJob().works())) return;
        entityData.set(DATA_MODE, (byte) mode.ordinal());
        getNavigation().stop();
        runner.reset();
    }

    public JobType getJob() {
        return JobType.byId(entityData.get(DATA_JOB));
    }

    public void setJob(JobType job) {
        if (job == JobType.DIGGER) job = JobType.QUARRY; // the Digger is the Quarry with its filters now
        if (job == getJob()) return;
        entityData.set(DATA_JOB, (byte) job.ordinal());
        updateCarriedPreview();
        runner.reset();
        // taking its job away while it works: it comes back to follow
        if (!job.works() && getMode() == Mode.WORK) setMode(Mode.FOLLOW);
    }

    public CourierMode getCourierMode() {
        return CourierMode.byId(entityData.get(DATA_COURIER_MODE));
    }

    public void setCourierMode(CourierMode mode) {
        if (mode == getCourierMode()) return;
        entityData.set(DATA_COURIER_MODE, (byte) mode.ordinal());
        runner.reset();
    }

    public int getDigFilter() {
        return entityData.get(DATA_FILTER);
    }

    public void setDigFilter(int mask) {
        entityData.set(DATA_FILTER, (byte) (mask & DigFilter.ALL));
        runner.reset();
    }

    /** Client-side display copies (logo renders) set their face directly. */
    public void setDisplayFace(Face face) {
        entityData.set(DATA_FACE, (byte) face.ordinal());
    }

    public Face getFace() {
        return Face.byId(entityData.get(DATA_FACE));
    }

    public Status getStatus() {
        return Status.byId(entityData.get(DATA_STATUS));
    }

    public void setStatus(Status status) {
        Status old = getStatus();
        entityData.set(DATA_STATUS, (byte) status.ordinal());
        if (old == status || level().isClientSide() || tickCount - lastGestureTick < 100) return;
        if (status == Status.DONE) playGesture(Gesture.CELEBRATE);
        else if (status.problem && !old.problem) playGesture(Gesture.SHRUG);
    }

    /**
     * The motion its swing shows: the job's, except that a Digger with a shovel in hand scoops like the old Digger did
     * (with a pickaxe it swings like a Quarry). Both sides know the job and the tool.
     */
    public JobType motion() {
        JobType job = getJob();
        return job == JobType.QUARRY && getTool().is(net.minecraft.tags.ItemTags.SHOVELS) ? JobType.DIGGER : job;
    }

    /** A tool swing long enough to read each job's motion (vanilla's is 6 ticks); both sides know the job. */
    public int getCurrentSwingDuration() {
        return switch (motion()) {
            case LUMBERJACK, FARMER, RANCHER -> 12;
            case DIGGER -> 10;
            case MINER, QUARRY -> 8;
            default -> net.minecraft.world.item.component.SwingAnimation.DEFAULT.duration();
        };
    }

    @Override
    public void swingForAttack(net.minecraft.world.InteractionHand hand) {
        net.minecraft.world.item.component.SwingAnimation item = getItemInHand(hand).getAttackAnimation();
        swing(hand, new net.minecraft.world.item.component.SwingAnimation(item.type(), getCurrentSwingDuration()), false);
    }

    /** Server: plays a gesture for every player around (a one-byte entity event). */
    public void playGesture(Gesture g) {
        if (level().isClientSide()) return;
        lastGestureTick = tickCount;
        level().broadcastEntityEvent(this, g.event());
        // the screen goes with the body: ^^ when celebrating, 404 on a shrug, eyes shut for a good stretch
        switch (g) {
            case CELEBRATE -> showMood(Face.HAPPY, g.ticks);
            case SHRUG -> showMood(Face.ERROR, g.ticks);
            case STRETCH -> showMood(Face.SLEEP, g.ticks);
            default -> {
            }
        }
    }

    /**
     * Server: just placed, it powers on. A flag rather than an event: the event would reach the players before they
     * have the Bubie; with the flag they start BOOT themselves the moment it appears, dark and slumped.
     */
    public void startBoot() {
        entityData.set(DATA_BOOTING, true);
        bootTicks = Gesture.BOOT.ticks + 10;
        lastGestureTick = tickCount;
    }

    public boolean isBooting() {
        return entityData.get(DATA_BOOTING);
    }

    /** Client: starts a gesture here only (for the boot flag). */
    private void startGestureLocally(Gesture g) {
        for (var state : gestureStates) state.stop();
        gestureStates[g.ordinal()].start(tickCount);
        gesture = g;
        gestureStart = tickCount;
    }

    @Override
    public void handleEntityEvent(byte id) {
        Gesture g = Gesture.byEvent(id);
        if (g == null) {
            super.handleEntityEvent(id);
            return;
        }
        startGestureLocally(g);
    }

    /** Client: the animation state of one gesture, for the model. */
    public net.minecraft.world.entity.AnimationState gestureState(Gesture g) {
        return gestureStates[g.ordinal()];
    }

    /**
     * Client: which picture the CRT screen shows while powering on or off. -2 = the normal face, -1 = dark, 0..6 = a
     * frame of LookTextures.crt (0 a dot, 2 a line, 4 a band of picture, 6 the picture with scanlines).
     */
    public int crtFrame(float partialTick) {
        if (shutdownTicks >= 0) {
            // the picture collapses to a line, the line to a dot, then dark
            int i = (int) (shutdownTicks / 2.0F);
            return i < CRT_OFF.length ? CRT_OFF[i] : -1;
        }
        if (isBooting() && !bootSeen) return -1; // placed, not started here yet: still dark
        if (gesture == Gesture.BOOT) {
            float t = tickCount - gestureStart + partialTick;
            if (t < 10) return -1;
            int i = (int) ((t - 10) / 2.0F);
            return i < CRT_ON.length ? CRT_ON[i] : -2;
        }
        return -2;
    }

    private static final int[] CRT_ON = {0, 1, 2, 3, 4, 5, 6};

    // ---------------------------------------------------------------- gesture sounds and particles (client only)

    /** Powering on: three rising beeps as the picture opens, and sparks at the flash. */
    private void bootEffects() {
        if (gesture != Gesture.BOOT) return;
        int t = tickCount - gestureStart;
        if (t == 10 || t == 13 || t == 16) beep(t == 10 ? 0.9F : t == 13 ? 1.2F : 1.6F);
        if (t == 20) {
            for (int i = 0; i < 8; i++) {
                level().addParticle(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK,
                        getX() + (random.nextDouble() - 0.5) * 0.8, getY() + 0.75 + random.nextDouble() * 0.3,
                        getZ() + (random.nextDouble() - 0.5) * 0.8, 0, 0.05, 0);
            }
        }
    }

    private void beep(float pitch) {
        level().playLocalSound(getX(), getY() + 0.7, getZ(), SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.NEUTRAL,
                0.5F, pitch, false);
    }

    /** Powering down: a falling "piu" with the picture, a wisp of smoke once it is dark. */
    @Override
    protected void tickDeath() {
        super.tickDeath();
        if (!level().isClientSide()) return;
        if (deathTime == 1 || deathTime == 4 || deathTime == 7) beep(deathTime == 1 ? 1.4F : deathTime == 4 ? 1.0F : 0.6F);
        if (deathTime == 14) {
            level().addParticle(net.minecraft.core.particles.ParticleTypes.SMOKE, getX(), getY() + 1.0, getZ(), 0, 0.03, 0);
        }
    }

    /** The moment of each job's swing where something flies: wood chips off the axe, dirt off the shovel. */
    private void swingEffects() {
        LivingEntity.SwingDescription swing = getCurrentSwing();
        if (swing == null) return;
        JobType job = motion();
        int at = job == JobType.LUMBERJACK ? 6 : job == JobType.DIGGER ? 7 : -1;
        if (at < 0 || Math.round(getSwingAnimation(1.0F) * swing.durationTicks()) != at) return;
        Direction facing = getDirection();
        BlockPos front = blockPosition().relative(facing);
        net.minecraft.world.level.block.state.BlockState state;
        if (job == JobType.LUMBERJACK) {
            state = level().getBlockState(front.above());
            if (!state.is(net.minecraft.tags.BlockTags.LOGS)) state = level().getBlockState(front);
            if (!state.is(net.minecraft.tags.BlockTags.LOGS)) state = net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState();
        } else {
            state = level().getBlockState(front.below());
            if (state.isAir()) state = level().getBlockState(blockPosition().below());
            if (state.isAir()) return;
        }
        var particle = new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK, state);
        double fx = getX() + facing.getStepX() * 0.5, fz = getZ() + facing.getStepZ() * 0.5;
        for (int i = 0; i < 6; i++) {
            // chips fly out from the blade; dirt is tossed back over the right shoulder
            double up = job == JobType.DIGGER ? 0.35 : 0.15;
            double back = job == JobType.DIGGER ? -0.25 : 0.1;
            level().addParticle(particle, fx, getY() + (job == JobType.DIGGER ? 0.3 : 0.6), fz,
                    facing.getStepX() * back + (random.nextDouble() - 0.5) * 0.2, up + random.nextDouble() * 0.1,
                    facing.getStepZ() * back + (random.nextDouble() - 0.5) * 0.2);
        }
    }
    private static final int[] CRT_OFF = {6, 5, 4, 3, 2, 1, 0};

    /** Server, once a second: now and then an idle Bubie looks around. */
    private void fidget() {
        if (tickCount % 20 != 0 || tickCount - lastGestureTick < 200 || getFace() != Face.IDLE) return;
        Status st = getStatus();
        boolean idle = st == Status.IDLE || st == Status.STAYING || st == Status.FOLLOWING || st == Status.NOTHING_TO_DO
                || st == Status.DONE;
        if (!idle || getNavigation().isInProgress() || getDeltaMovement().horizontalDistanceSqr() > 1.0E-4) return;
        if (random.nextInt(12) != 0) return;
        playGesture(Gesture.LOOK_AROUND);
    }

    public int getUnlockedSlots() {
        return entityData.get(DATA_UNLOCKED);
    }

    public int getEnergy() {
        return entityData.get(DATA_ENERGY);
    }

    public int getMaxEnergy() {
        return entityData.get(DATA_MAX_ENERGY);
    }

    public void setEnergy(int energy) {
        entityData.set(DATA_ENERGY, Math.max(0, Math.min(getMaxEnergy(), energy)));
    }

    public float energyFraction() {
        return getMaxEnergy() <= 0 ? 0 : (float) getEnergy() / getMaxEnergy();
    }

    public boolean hasEnergy() {
        return !BubieConfig.REQUIRE_ENERGY.get() || getEnergy() > 0;
    }

    /** Spends work energy; fractions add up so efficiency chips work at any rate. */
    public void spendEnergy(double amount) {
        if (!BubieConfig.REQUIRE_ENERGY.get()) return;
        energyDebt += amount * Math.pow(0.6, chipCount(ChipType.EFFICIENCY));
        if (energyDebt >= 1) {
            int whole = (int) energyDebt;
            energyDebt -= whole;
            setEnergy(getEnergy() - whole);
        }
    }

    @Nullable
    public WorkArea getMarkedArea() {
        Optional<BlockPos> min = entityData.get(DATA_AREA_MIN), max = entityData.get(DATA_AREA_MAX);
        return min.isPresent() && max.isPresent() ? new WorkArea(min.get(), max.get()) : null;
    }

    public void setArea(@Nullable WorkArea area) {
        entityData.set(DATA_AREA_MIN, area == null ? Optional.empty() : Optional.of(area.min()));
        entityData.set(DATA_AREA_MAX, area == null ? Optional.empty() : Optional.of(area.max()));
        runner.reset();
    }

    public void setBuildPlan(ItemStack plan, BlockPos origin, Direction door) {
        buildPlan = plan;
        buildOrigin = origin;
        buildDoor = door;
        syncBuildPlan();
        runner.reset();
    }

    private void syncBuildPlan() {
        entityData.set(DATA_PLAN, buildPlan.copy());
        entityData.set(DATA_PLAN_AT, Optional.ofNullable(buildOrigin));
        entityData.set(DATA_PLAN_DOOR, (byte) buildDoor.get3DDataValue());
    }

    /** A new plan of this many blocks: progress starts at zero. */
    public void setBuildTotal(int total) {
        int t = Math.min(0xFFFF, Math.max(0, total));
        entityData.set(DATA_BUILD, t << 16 | t);
    }

    public int getBuildTotal() {
        return entityData.get(DATA_BUILD) >>> 16;
    }

    public int getBuildLeft() {
        return entityData.get(DATA_BUILD) & 0xFFFF;
    }

    public void setBuildLeft(int left) {
        int l = Math.min(0xFFFF, Math.max(0, left));
        int total = Math.max(getBuildTotal(), l); // older saves had no total: the first count becomes it
        int packed = total << 16 | l;
        if (entityData.get(DATA_BUILD) != packed) entityData.set(DATA_BUILD, packed);
    }

    // ---------------------------------------------------------------- DJ

    public Dj dj() {
        return dj;
    }

    public Dj.Track getDjTrack() {
        return Dj.Track.decode(entityData.get(DATA_DJ));
    }

    void setDjTrack(Dj.Track track) {
        entityData.set(DATA_DJ, track.encode());
    }

    public int getDjVolume() {
        return entityData.get(DATA_DJ_VOLUME);
    }

    public void setDjVolume(int volume) {
        entityData.set(DATA_DJ_VOLUME, (byte) Math.max(0, Math.min(100, volume)));
    }

    public ItemStack getNeed() {
        return entityData.get(DATA_NEED);
    }

    public void setNeed(ItemStack need) {
        ItemStack now = entityData.get(DATA_NEED);
        if (!ItemStack.matches(now, need)) entityData.set(DATA_NEED, need.copy());
    }

    /** The status line, with what a waiting Builder is missing. */
    public Component statusText() {
        Status status = getStatus();
        ItemStack need = getNeed();
        if (status == Status.NO_MATERIAL && !need.isEmpty()) {
            return Component.translatable("bubie.status.no_material.item", need.getHoverName(), need.getCount());
        }
        return Component.translatable(status.key());
    }

    public ItemStack getBuildPlan() {
        return level().isClientSide() ? entityData.get(DATA_PLAN) : buildPlan;
    }

    @Nullable
    public BlockPos getBuildOrigin() {
        return level().isClientSide() ? entityData.get(DATA_PLAN_AT).orElse(null) : buildOrigin;
    }

    public Direction getBuildDoor() {
        return level().isClientSide() ? Direction.from3DDataValue(entityData.get(DATA_PLAN_DOOR)) : buildDoor;
    }

    /** How many of an item the Bubie carries. */
    public int count(Item item) {
        return inventory.count(item);
    }

    /** The marked area, or for surface jobs, the ground around the station. */
    @Nullable
    public WorkArea getWorkArea() {
        if (getJob() == JobType.BUILDER) {
            // the builder works around its plan; the area only feeds the outline and loose-item checks
            BlockPos origin = getBuildOrigin();
            return origin == null ? null : WorkArea.around(origin, 8, 1, 8);
        }
        WorkArea marked = getMarkedArea();
        if (marked != null) return marked;
        BlockPos center = getWorkCenter();
        return center == null ? null : areaAround(center, getWorkRadius(), getJob());
    }

    /** Where it works without a marked area: its chest, or else its Station. */
    @Nullable
    public BlockPos getWorkCenter() {
        return getChest() != null ? getChest() : getHome();
    }

    /**
     * The area a job covers around a centre. Jobs that only take what is theirs (trees, crops, ores, items, monsters,
     * containers) work all around it; the Quarry and the Digger take everything, so they open a pit in front of the
     * chest (the way it faces), from 2 blocks away, and never touch the ground the base stands on.
     */
    public WorkArea areaAround(BlockPos c, int r, JobType job) {
        return switch (job) {
            case LUMBERJACK -> WorkArea.around(c, r, 3, 24);
            case MINER -> WorkArea.around(c, r, 24, 4);
            case QUARRY -> pitInFront(c, r, 16, 1);
            default -> WorkArea.around(c, r, 3, 5);
        };
    }

    private WorkArea pitInFront(BlockPos c, int r, int down, int up) {
        BlockState chestState = level().getBlockState(c);
        Direction front = chestState
                .getOptionalValue(BlockStateProperties.HORIZONTAL_FACING)
                .or(() -> chestState.getOptionalValue(BlockStateProperties.FACING)
                        .filter(d -> d.getAxis().isHorizontal()))
                .orElse(Direction.NORTH);
        Direction side = front.getClockWise();
        BlockPos near = c.relative(front, 2).relative(side, -r), far = c.relative(front, 1 + 2 * r).relative(side, r);
        return WorkArea.of(near.below(down), far.above(up));
    }

    public int getWorkRadius() {
        return Math.min(entityData.get(DATA_RADIUS), maxWorkRadius());
    }

    public void setWorkRadius(int r) {
        entityData.set(DATA_RADIUS, (byte) Math.max(2, Math.min(maxWorkRadius(), r)));
        runner.reset();
    }

    /** The widest radius whose area still fits the size limit (Range Chips raise it). */
    public int maxWorkRadius() {
        return Math.max(2, Math.min(60, (maxAreaSide() - 1) / 2));
    }

    /** Whether this job is locked until a Program Chip is installed (server config). */
    public boolean jobLocked() {
        return getJob().advanced() && BubieConfig.ADVANCED_JOBS_NEED_CHIP.get() && chipCount(ChipType.PROGRAM) == 0;
    }

    public int maxAreaSide() {
        return BubieConfig.AREA_SIZE.get() * (1 + chipCount(ChipType.RANGE));
    }

    @Nullable
    public BlockPos getChest() {
        return entityData.get(DATA_CHEST).orElse(null);
    }

    public void setChest(@Nullable BlockPos pos) {
        entityData.set(DATA_CHEST, Optional.ofNullable(pos));
    }

    @Nullable
    public BlockPos getHome() {
        return entityData.get(DATA_HOME).orElse(null);
    }

    public void setHome(@Nullable BlockPos pos) {
        entityData.set(DATA_HOME, Optional.ofNullable(pos));
        homeDimension = pos == null ? null : level().dimension().identifier().toString();
        reportToTrackerNow();
    }

    public void setHome(@Nullable BlockPos pos, @Nullable String dimension) {
        entityData.set(DATA_HOME, Optional.ofNullable(pos));
        homeDimension = pos == null ? null : (dimension != null && !dimension.isEmpty() ? dimension : level().dimension().identifier().toString());
        reportToTrackerNow();
    }

    /** Whether the Station it calls home is in the world it is in now (a Bubie moved by a portal or a command is not). */
    public boolean isHomeInThisDimension() {
        if (getHome() == null) return false;
        String current = level().dimension().identifier().toString();
        return homeDimension == null || homeDimension.isEmpty() || homeDimension.equals(current);
    }

    /** The dimension the home Station was recorded in, for the tracker and the menu. */
    @Nullable
    public String getHomeDimension() {
        return homeDimension;
    }

    /** The look to draw: what the editor is trying on, else the saved one. */
    public Look getLook() {
        return previewLook != null ? previewLook : getSavedLook();
    }

    /**
     * Client only: dresses a Bubie that is never added to the world as the one folded into an item (its look, its job
     * for the hat, its tool), for the item's 3D icon. Sets the synced values directly, so no job logic runs.
     */
    public void showAsItem(Look look, JobType job, ItemStack tool) {
        previewLook = look;
        entityData.set(DATA_JOB, (byte) job.ordinal());
        setItemSlot(EquipmentSlot.MAINHAND, tool);
    }

    public Look getSavedLook() {
        return Look.unpack(entityData.get(DATA_LOOK));
    }

    public void setLook(Look look) {
        entityData.set(DATA_LOOK, look.pack());
    }

    // ---------------------------------------------------------------- inventory

    void setUnlockedSlots(int unlocked) {
        entityData.set(DATA_UNLOCKED, (byte) unlocked);
    }

    public SimpleContainer storage() {
        return inventory.storage();
    }

    public int storageVersion() {
        return inventory.storageVersion();
    }

    public SimpleContainer extra() {
        return inventory.extra();
    }

    public SimpleContainer disc() {
        return inventory.disc();
    }

    public SimpleContainer drive() {
        return inventory.drive();
    }

    public static boolean isDisc(ItemStack stack) {
        return stack.has(DataComponents.JUKEBOX_PLAYABLE);
    }

    public DamageLog damageLog() {
        return damageLog;
    }

    /** Working as a training Dummy: everyone may hit it, nothing takes its health, every hit is logged. */
    public boolean isDummy() {
        return getMode() == Mode.WORK && getJob() == JobType.DUMMY;
    }

    /** A hit the Dummy takes and logs: anything but what ends any entity (/kill, the void). */
    private boolean dummyHit(DamageSource source) {
        return isDummy() && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
    }

    public JobRunner runner() {
        return runner;
    }

    public ItemStack getTool() {
        return getMainHandItem();
    }

    @Override
    public void setItemSlot(EquipmentSlot slot, ItemStack stack) {
        super.setItemSlot(slot, stack);
        if (slot == EquipmentSlot.MAINHAND) updateCarriedPreview();
    }

    /** One of the items it is carrying, for the client to draw in its free hand; empty when the hand holds a tool. */
    public ItemStack getCarriedPreview() {
        return entityData.get(DATA_CARRYING);
    }

    /**
     * Keeps what the client draws in its hand up to date: one of the items it carries, unless a job needs its tool in
     * that hand (Miner, Lumberjack, Guard...). Called by the inventory whenever storage changes.
     */
    public void updateCarriedPreview() {
        if (level().isClientSide()) return;
        ItemStack show = ItemStack.EMPTY;
        JobType job = getJob();
        boolean handIsTool = !getTool().isEmpty();
        if (!handIsTool || job == JobType.COURIER || job == JobType.COLLECTOR || job == JobType.BUILDER) {
            for (int i = 0; i < STORAGE_SLOTS; i++) {
                ItemStack stack = storage().getItem(i);
                if (stack.isEmpty()) continue;
                show = stack.copyWithCount(1);
                break;
            }
        }
        if (!ItemStack.matches(getCarriedPreview(), show)) entityData.set(DATA_CARRYING, show);
    }

    public int chipCount(ChipType type) {
        return inventory.chipCount(type);
    }

    /** Puts a stack into the open storage slots; returns what did not fit. */
    public ItemStack insert(ItemStack stack) {
        return inventory.insert(stack);
    }

    public boolean hasFreeSlot() {
        return inventory.hasFreeSlot();
    }

    public boolean hasStoredItems() {
        return inventory.hasStoredItems();
    }

    /** Takes one item matching the test from storage, or EMPTY. */
    public ItemStack takeOne(Predicate<ItemStack> test) {
        return inventory.takeOne(test);
    }

    /** Bubie energy from one item of fuel: redstone dust, or a block of redstone (nine dusts). Coal is not fuel. */
    public static int fuelValue(ItemStack stack) {
        int dust = BubieConfig.REDSTONE_ENERGY.get();
        if (stack.is(Tags.Items.DUSTS_REDSTONE)) return dust;
        if (stack.is(Tags.BlockItems.STORAGE_BLOCKS_REDSTONE.item())) return dust * 9;
        return 0;
    }

    /** What the fuel slot takes: anything that burns, or any item that gives FE (batteries, pocket accumulators). */
    public static boolean isFuel(ItemStack stack) {
        if (fuelValue(stack) > 0) return true;
        return Inv.canGive(Inv.energy(stack));
    }

    /** What is left of a fuel item once burnt (a bucket for lava, for example). */
    public static ItemStack remainder(ItemStack stack) {
        var template = stack.getCraftingRemainder();
        return template == null ? ItemStack.EMPTY : template.create();
    }

    /** Bubie energy per second a battery in the fuel slot can give (as fast as the station). */
    private static final int BATTERY_RATE = 800;

    private void burnFuel() {
        if (!BubieConfig.REQUIRE_ENERGY.get()) return;
        ItemStack fuel = extra().getItem(FUEL_SLOT);
        var battery = Inv.energy(fuel);
        if (Inv.canGive(battery)) {
            int need = Math.min(BATTERY_RATE, getMaxEnergy() - getEnergy());
            int fePer = BubieConfig.FE_PER_ENERGY.get();
            if (need <= 0) return;
            if (fePer <= 0) {
                setEnergy(getEnergy() + need);
                return;
            }
            int fe = Inv.extractEnergy(battery, need * fePer, false);
            if (fe >= fePer) {
                setEnergy(getEnergy() + fe / fePer);
                extra().setChanged();
            }
            return;
        }
        int value = fuelValue(fuel);
        // a block of redstone holds more than a full battery: it goes in once half of it fits
        if (value > 0 && getMaxEnergy() - getEnergy() >= Math.min(value, getMaxEnergy() / 2)) {
            ItemStack remainder = remainder(fuel);
            fuel.shrink(1);
            if (fuel.isEmpty() && !remainder.isEmpty()) extra().setItem(FUEL_SLOT, remainder);
            extra().setChanged();
            setEnergy(getEnergy() + value);
        }
    }

    // ---------------------------------------------------------------- mood

    /** Shows a face for a moment (happy after a job is done, for example). */
    public void showMood(Face face, int ticks) {
        moodFace = face;
        moodTicks = ticks;
    }

    /**
     * A DJ plays within 10 blocks (checked once a second). Only a Bubie sitting in Stay mode dances along: one that
     * follows or works keeps at it, with its own face.
     */
    private boolean hearsMusic;

    private void listenForMusic() {
        if (tickCount % 20 != 0) return;
        hearsMusic = getMode() == Mode.STAY && getStatus() != Status.NO_ENERGY && !level().getEntitiesOfClass(BubieEntity.class,
                getBoundingBox().inflate(10), b -> b != this && !b.getDjTrack().isNone()).isEmpty();
    }

    private Face pickFace() {
        if (hurtTime > 0) return Face.HURT;
        if (moodTicks > 0) return moodFace;
        if (!getDjTrack().isNone() || (hearsMusic && getMode() == Mode.STAY)) return Face.MUSIC;
        Status status = getStatus();
        if (status == Status.NO_ENERGY || status == Status.CHARGING || status == Status.RESTING) return Face.SLEEP;
        if (status == Status.STUCK) return Face.LOST;
        if (status.problem) return Face.ERROR;
        if (status == Status.WORKING || status == Status.MINING_ON_THE_WAY) return Face.WORK;
        return Face.IDLE;
    }

    // ---------------------------------------------------------------- ticking

    /** Server CPU time spent ticking Bubies (AI, pathfinding, work), for the performance GameTest. */
    public static long profileNanos, profileTicks;

    /**
     * Client only: the player holding the "show my Bubies" key (null when nobody is). Their Bubies glow with an outline
     * that shows through walls; set by the key handler on the client, never on a server.
     */
    @Nullable
    public static volatile UUID highlightFor;
    private static final int HIGHLIGHT_RANGE = 128;

    @Override
    public boolean isCurrentlyGlowing() {
        if (level().isClientSide()) {
            UUID who = highlightFor;
            if (who != null && who.equals(getOwnerUUID())) {
                Player player = level().getPlayerByUUID(who);
                if (player != null && player.distanceToSqr(this) < HIGHLIGHT_RANGE * HIGHLIGHT_RANGE) return true;
            }
        }
        return super.isCurrentlyGlowing();
    }

    /** The outline is the amber of its screen light. */
    @Override
    public int getTeamColor() {
        return highlightFor != null && getTeam() == null ? 0xF4BF69 : super.getTeamColor();
    }
    /** Only the performance test's own Bubies are timed. */
    public boolean profiled;

    @Override
    public void tick() {
        if (level().isClientSide()) {
            super.tick();
            return;
        }
        if (!profiled) {
            super.tick();
            return;
        }
        // CPU time of this thread, not wall time: other processes and GC pauses don't count against the Bubie
        var threads = ManagementFactory.getThreadMXBean();
        long start = threads.getCurrentThreadCpuTime();
        super.tick();
        profileNanos += threads.getCurrentThreadCpuTime() - start;
        profileTicks++;
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (level().isClientSide()) {
            if (isBooting() && !bootSeen) {
                bootSeen = true;
                startGestureLocally(Gesture.BOOT);
            }
            bootEffects();
            swingEffects();
            if (gesture != null && tickCount - gestureStart > gesture.ticks) {
                gestureStates[gesture.ordinal()].stop();
                gesture = null;
            }
            return;
        }
        if (bootTicks > 0 && --bootTicks == 0) entityData.set(DATA_BOOTING, false);
        fidget();
        setAirSupply(getMaxAirSupply()); // no lungs
        if (moodTicks > 0) moodTicks--;
        dj.tick();
        listenForMusic();
        reportToTracker();
        entityData.set(DATA_FACE, (byte) pickFace().ordinal());
        if (getMaxEnergy() != BubieConfig.MAX_ENERGY.get()) entityData.set(DATA_MAX_ENERGY, BubieConfig.MAX_ENERGY.get());
        if (tickCount % 20 == 0) {
            burnFuel();
            if (getHealth() < getMaxHealth() && tickCount % 100 == 0) heal(1.0F);
        }
        if (tickCount % 4 == 0 && getMode() != Mode.STAY) vacuumItems();
        if (getMode() == Mode.STAY) {
            // a delivery is the one thing it does while staying: the runner is walking it home
            if (!runner.isDelivering()) {
                getNavigation().stop();
                setStatus(Status.STAYING);
            }
        } else if (getMode() == Mode.FOLLOW && getStatus() != Status.FLEEING && !runner.isDelivering() && !escorting) {
            setStatus(Status.FOLLOWING);
        }
        if (getStatus().problem && tickCount % 40 == 0 && level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.SMOKE, getX(), getY() + 1.05, getZ(), 2, 0.15, 0.05, 0.15, 0.01);
        }
    }

    /** Every two seconds a Bubie with a home tells the world's registry where it is and what it is doing. */
    private void reportToTracker() {
        if (tickCount % 40 != 0) return;
        reportToTrackerNow();
    }

    public void reportToTrackerNow() {
        if (!(level() instanceof ServerLevel server) || server.getEntity(getUUID()) != this) return;
        BubieRegistry registry = BubieRegistry.get(server.getServer());
        BlockPos home = getHome();
        if (home == null) {
            registry.forget(getUUID());
            return;
        }
        String dim = level().dimension().identifier().toString();
        String homeDim = homeDimension != null && !homeDimension.isEmpty() ? homeDimension : dim;
        registry.sight(getUUID(), new BubieRegistry.Sighting(getName().getString(), dim, homeDim,
                blockPosition().asLong(), home.asLong(), getMode() == Mode.WORK ? getJob().ordinal() : -1 - getMode().ordinal(),
                getStatus().ordinal(), getFace().ordinal(), Math.round(energyFraction() * 100), getLook().pack(), getId()));
    }

    private void vacuumItems() {
        double radius = chipCount(ChipType.MAGNET) > 0 ? 5.0 : 1.0;
        for (ItemEntity item : level().getEntitiesOfClass(ItemEntity.class, getBoundingBox().inflate(radius, 0.5, radius))) {
            if (!item.hasPickUpDelay()) collect(item);
        }
    }

    /** How far its little arms reach for a drop it walked to: a bit past the vacuum, a step up or down. */
    private static final double GRAB_REACH = 1.6;

    /** A drop it can take from where it stands, without another step. */
    public static boolean withinGrab(BubieEntity bubie, ItemEntity item) {
        if (item.hasPickUpDelay()) return false;
        double dx = item.getX() - bubie.getX(), dz = item.getZ() - bubie.getZ();
        double dy = item.getY() - bubie.getY();
        return dx * dx + dz * dz <= GRAB_REACH * GRAB_REACH && dy > -1.1 && dy < 1.6
                && bubie.hasLineOfSight(item);
    }

    /** Puts as much of the drop as fits into storage; true if it took any. */
    public boolean collect(ItemEntity item) {
        if (!item.isAlive()) return false;
        ItemStack stack = item.getItem();
        int before = stack.getCount();
        ItemStack rest = insert(stack);
        int taken = before - rest.getCount();
        if (taken <= 0) return false;
        take(item, taken);
        if (rest.isEmpty()) item.discard();
        else item.setItem(rest);
        return true;
    }

    // ---------------------------------------------------------------- interaction

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (!level().isClientSide() && !canCommand(player)) {
            player.sendOverlayMessage(Component.translatable("bubie.message.not_yours"));
            return InteractionResult.CONSUME;
        }
        if (level().isClientSide()) return InteractionResult.SUCCESS;

        if (held.getItem() instanceof ClipboardItem) {
            ClipboardItem.applyTo(held, this, player);
            return InteractionResult.CONSUME;
        }
        if (BlueprintCompat.isBlueprint(held) && BlueprintCompat.loaded()) {
            BlueprintCompat.handOver(this, player, held);
            return InteractionResult.CONSUME;
        }
        if (held.getItem() instanceof ChipItem) {
            if (inventory.installChip(held)) {
                showMood(Face.HAPPY, 40);
                playSound(SoundEvents.NOTE_BLOCK_CHIME.value(), 0.8F, 1.6F);
                return InteractionResult.CONSUME;
            }
            player.sendOverlayMessage(Component.translatable("bubie.message.chips_full"));
            return InteractionResult.CONSUME;
        }
        if (player.isShiftKeyDown() && held.isEmpty()) {
            packUp(player);
            return InteractionResult.CONSUME;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.openMenu(new SimpleMenuProvider(
                    (id, inv, p) -> new BubieMenu(id, inv, this), getDisplayName()), buf -> buf.writeVarInt(getId()));
        }
        return InteractionResult.CONSUME;
    }

    /** Shift + right-click with an empty hand: the Bubie folds into its item, keeping everything. */
    public void packUp(Player player) {
        ItemStack stack = BubieItem.capture(this);
        if (!player.getInventory().add(stack) && level() instanceof ServerLevel server) spawnAtLocation(server, stack);
        playSound(SoundEvents.NOTE_BLOCK_BIT.value(), 0.8F, 0.7F);
        discard();
    }

    // ---------------------------------------------------------------- life and death

    /** At 0 health a Bubie shuts down into its item, inventory and settings included. It never dies for good. */
    @Override
    public void die(DamageSource source) {
        if (!isRemoved() && !dead && level() instanceof ServerLevel server) {
            ItemStack stack = BubieItem.capture(this);
            ItemEntity drop = spawnAtLocation(server, stack, 0.5F);
            if (drop != null) {
                drop.setUnlimitedLifetime();
                drop.setPermanentlyInvulnerable(true);
            }
            server.playSound(null, blockPosition(), SoundEvents.BEACON_DEACTIVATE, SoundSource.NEUTRAL, 0.8F, 1.6F);
            LivingEntity owner = getOwner();
            if (owner instanceof Player player) {
                player.sendSystemMessage(Component.translatable("bubie.message.shut_down", getDisplayName(),
                        blockPosition().getX(), blockPosition().getY(), blockPosition().getZ()));
            }
        }
        super.die(source);
    }

    @Override
    protected void dropAllDeathLoot(ServerLevel level, DamageSource source) {
        // everything is inside the item made in die()
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide() && reason.shouldDestroy() && level() instanceof ServerLevel server) {
            BubieRegistry.get(server.getServer()).remove(getOwnerUUID(), getUUID());
            BubieRegistry.get(server.getServer()).forget(getUUID());
            runner.release();
        }
        super.remove(reason);
    }

    /** Machines that attack as fake players (mob crushers, deployers, turrets) leave Bubies alone. */
    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        // a Dummy is there to be hit, by players most of all
        if (dummyHit(source)) return super.hurtServer(level, source, amount);
        // nothing a player does hurts a Bubie: no more killing it by accident (sneak + empty hand picks it up)
        if (source.getEntity() instanceof Player || source.getDirectEntity() instanceof Player) return false;
        if (source.getEntity() instanceof FakePlayer) return false;
        // an arrow or a trident the player shot comes from a projectile, not from the player
        if (source.getDirectEntity() instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow arrow
                && arrow.getOwner() instanceof Player) return false;
        if (source.getEntity() instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow arrow
                && arrow.getOwner() instanceof Player) return false;
        return super.hurtServer(level, source, amount);
    }

    /**
     * A Dummy takes the hit as the game works it out (armor, enchantments, the moments of invulnerability after a hit,
     * other mods' damage events), logs what would have come off its health, and keeps all of it.
     */
    @Override
    protected void actuallyHurt(ServerLevel level, DamageSource source, float amount) {
        if (!dummyHit(source)) {
            super.actuallyHurt(level, source, amount);
            return;
        }
        float health = getHealth();
        super.actuallyHurt(level, source, amount);
        // the container has the full damage; health stops at 0, so a hit bigger than its health would read short
        float landed = damageContainers.isEmpty() ? health - getHealth() : damageContainers.peek().getNewDamage();
        setHealth(getMaxHealth());
        logHit(source, amount, Math.max(0.0F, landed));
    }

    private void logHit(DamageSource source, float raw, float landed) {
        Entity attacker = source.getEntity(), direct = source.getDirectEntity();
        String who = attacker != null ? attacker.getName().getString() : "";
        ItemStack weaponStack = source.getWeaponItem();
        String weapon = "";
        if (weaponStack != null && !weaponStack.isEmpty()) weapon = weaponStack.getHoverName().getString();
        else if (direct != null && direct != attacker) weapon = direct.getName().getString();
        damageLog.add(new DamageLog.Hit(level().getGameTime(), who, weapon, source.getMsgId(), landed, raw));
        if (attacker instanceof ServerPlayer player) {
            DamageLog.Streak streak = DamageLog.streak(damageLog.hits(), level().getGameTime());
            player.sendOverlayMessage(Component.translatable("bubie.dummy.hit", DamageLog.format(landed),
                    DamageLog.format(streak.total()), DamageLog.format(streak.dps())));
        }
    }

    /** A Dummy stays where it was put. */
    @Override
    public void knockback(double strength, double x, double z, DamageSource source, float damage, boolean fromEffect) {
        if (!isDummy()) super.knockback(strength, x, z, source, damage, fromEffect);
    }

    @Override
    public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
        return false;
    }

    /** It takes no fall damage, so it may drop into a pit a few blocks deep to get to work. */
    @Override
    public int getMaxFallDistance() {
        return 4;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean canBeLeashed() {
        return false;
    }

    // ---------------------------------------------------------------- sounds

    @Nullable
    @Override
    protected SoundEvent getAmbientSound() {
        return getStatus() == Status.CHARGING || getStatus() == Status.RESTING ? null : SoundEvents.NOTE_BLOCK_BIT.value();
    }

    @Override
    public int getAmbientSoundInterval() {
        return 400;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.NOTE_BLOCK_BASS.value();
    }

    @Override
    protected float getSoundVolume() {
        return 0.5F;
    }

    @Override
    public float getVoicePitch() {
        return 1.4F + random.nextFloat() * 0.6F;
    }

    // ---------------------------------------------------------------- save

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        CompoundTag tag = new CompoundTag();
        writeBubieData(tag);
        runner.saveScars(tag);
        Nbt.write(out, tag);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        CompoundTag tag = Nbt.read(in);
        readBubieData(tag);
        runner.loadScars(tag, registryAccess());
    }

    /** Settings and inventory: saved with the entity and carried by the Bubie item. */
    public void writeBubieData(CompoundTag tag) {
        UUID owner = getOwnerUUID();
        if (owner != null) tag.store("Owner", UUIDUtil.CODEC, owner);
        tag.putByte("Mode", (byte) getMode().ordinal());
        tag.putByte("Job", (byte) getJob().ordinal());
        tag.putByte("CourierMode", (byte) getCourierMode().ordinal());
        tag.putByte("DigFilter", (byte) getDigFilter());
        tag.putBoolean("DigEverything", true); // the filter has its EVERYTHING bit: no Quarry/Digger conversion on load
        tag.putByte("Radius", entityData.get(DATA_RADIUS));
        tag.putInt("Energy", getEnergy());
        tag.put("Look", getSavedLook().save());
        WorkArea area = getMarkedArea();
        if (area != null) tag.put("Area", area.save());
        if (getChest() != null) tag.putLong("Chest", getChest().asLong());
        if (getHome() != null) {
            tag.putLong("Home", getHome().asLong());
            if (homeDimension != null && !homeDimension.isEmpty()) tag.putString("HomeDim", homeDimension);
        }
        inventory.save(tag);
        if (!getTool().isEmpty()) tag.put("Tool", Nbt.saveStack(registryAccess(), getTool()));
        dj.save(tag);
        if (!buildPlan.isEmpty() && buildOrigin != null) {
            CompoundTag build = new CompoundTag();
            build.put("Blueprint", Nbt.saveStack(registryAccess(), buildPlan));
            build.putLong("Origin", buildOrigin.asLong());
            build.putByte("Door", (byte) buildDoor.get3DDataValue());
            build.putInt("Progress", entityData.get(DATA_BUILD));
            tag.put("Build", build);
        }
    }

    public void readBubieData(CompoundTag tag) {
        setOwnerUUID(tag.read("Owner", UUIDUtil.CODEC).orElse(null));
        entityData.set(DATA_MODE, tag.getByteOr("Mode", (byte) 0));
        entityData.set(DATA_JOB, tag.getByteOr("Job", (byte) 0));
        // saves from before the Courier had two modes (and before the Sorter existed) are GATHER
        entityData.set(DATA_COURIER_MODE, tag.getByteOr("CourierMode", (byte) 0));
        int filter = tag.contains("DigFilter") ? tag.getByteOr("DigFilter", (byte) 0) & DigFilter.ALL : DigFilter.MATERIALS;
        if (!tag.getBooleanOr("DigEverything", false)) {
            // saved before the Quarry and the Digger became one job: a Quarry digs everything, a Digger keeps its filters
            if (getJob() == JobType.DIGGER) {
                entityData.set(DATA_JOB, (byte) JobType.QUARRY.ordinal());
                filter &= DigFilter.MATERIALS;
                if (filter == 0) filter = DigFilter.MATERIALS; // never everything: an old Digger left stone alone
            } else {
                filter = DigFilter.EVERYTHING.bit() | (filter & DigFilter.MATERIALS);
            }
        }
        entityData.set(DATA_FILTER, (byte) filter);
        // a Miner saved working an area (the Vein and Tunnel modes are gone): it comes back to follow its owner
        if (getMode() == Mode.WORK && !getJob().works()) entityData.set(DATA_MODE, (byte) Mode.FOLLOW.ordinal());
        entityData.set(DATA_RADIUS, tag.contains("Radius") ? tag.getByteOr("Radius", (byte) 0)
                : (byte) (BubieConfig.SPEC.isLoaded() ? BubieConfig.HOME_RADIUS.get() : 8));
        entityData.set(DATA_ENERGY, tag.getIntOr("Energy", 0));
        setLook(tag.contains("Look") ? Look.load(tag.getCompoundOrEmpty("Look")) : Look.DEFAULT);
        entityData.set(DATA_MAX_ENERGY, BubieConfig.SPEC.isLoaded() ? BubieConfig.MAX_ENERGY.get() : 48000);
        WorkArea area = tag.contains("Area") ? WorkArea.load(tag.getCompoundOrEmpty("Area")) : null;
        entityData.set(DATA_AREA_MIN, area == null ? Optional.empty() : Optional.of(area.min()));
        entityData.set(DATA_AREA_MAX, area == null ? Optional.empty() : Optional.of(area.max()));
        setChest(tag.contains("Chest") ? BlockPos.of(tag.getLongOr("Chest", 0L)) : null);
        setHome(tag.contains("Home") ? BlockPos.of(tag.getLongOr("Home", 0L)) : null,
                tag.contains("HomeDim") ? tag.getStringOr("HomeDim", "") : null);
        inventory.load(tag);
        if (tag.contains("Tool")) {
            setItemSlot(EquipmentSlot.MAINHAND, Nbt.parseStack(registryAccess(), tag.getCompoundOrEmpty("Tool")));
        }
        if (tag.contains("Build")) {
            CompoundTag build = tag.getCompoundOrEmpty("Build");
            buildPlan = Nbt.parseStack(registryAccess(), build.getCompoundOrEmpty("Blueprint"));
            buildOrigin = BlockPos.of(build.getLongOr("Origin", 0L));
            buildDoor = Direction.from3DDataValue(build.getByteOr("Door", (byte) 0));
            entityData.set(DATA_BUILD, build.getIntOr("Progress", 0));
        } else {
            buildPlan = ItemStack.EMPTY;
            buildOrigin = null;
        }
        syncBuildPlan();
        dj.load(tag);
        setDjTrack(Dj.Track.NONE);
        updateCarriedPreview();
        runner.reset();
    }

    // ---------------------------------------------------------------- helpers for jobs

    public Vec3 workEyes() {
        return new Vec3(getX(), getY() + 0.6, getZ());
    }

    /** Within arm's reach of a block (robot arms reach a bit further than they look). */
    public boolean canReach(BlockPos pos) {
        return workEyes().distanceToSqr(Vec3.atCenterOf(pos)) <= 4.5 * 4.5;
    }

    public boolean isUnderFeet(BlockPos pos) {
        BlockPos feet = blockPosition();
        return pos.equals(feet.below()) || pos.equals(feet) || pos.equals(feet.above())
                || pos.equals(BlockPos.containing(getX(), getBoundingBox().minY - 0.2, getZ()));
    }

    public void lookAtBlock(BlockPos pos) {
        getLookControl().setLookAt(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
    }

    /** Moves to a free spot next to a block (used when stuck), with a little puff. */
    public boolean teleportNear(BlockPos target) {
        for (int r = 1; r <= 2; r++) {
            for (int dy = 0; dy >= -1; dy--) {
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                        BlockPos pos = target.offset(dx, dy, dz);
                        BlockState below = level().getBlockState(pos.below());
                        if (!below.isFaceSturdy(level(), pos.below(), Direction.UP)) continue;
                        double x = pos.getX() + 0.5, y = pos.getY(), z = pos.getZ() + 0.5;
                        if (!level().noCollision(this, getBoundingBox().move(x - getX(), y - getY(), z - getZ()))) continue;
                        if (level() instanceof ServerLevel server) {
                            server.sendParticles(ParticleTypes.PORTAL, getX(), getY() + 0.5, getZ(), 12, 0.2, 0.3, 0.2, 0.2);
                        }
                        getNavigation().stop();
                        teleportTo(x, y, z);
                        playSound(SoundEvents.CHORUS_FRUIT_TELEPORT, 0.4F, 1.6F);
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public BlockState stateAt(BlockPos pos) {
        return level().getBlockState(pos);
    }
}
