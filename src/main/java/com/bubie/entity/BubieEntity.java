package com.bubie.entity;

import com.bubie.Bubie;
import com.bubie.BubieConfig;
import com.bubie.BubieSounds;
import com.bubie.BubieTriggers;
import com.bubie.compat.BlueprintCompat;
import com.bubie.compat.Teams;
import com.bubie.data.BubieRegistry;
import com.bubie.entity.ai.BubieFleeGoal;
import com.bubie.entity.ai.BubieSocialGoal;
import com.bubie.entity.ai.FollowOwnerGoal;
import com.bubie.entity.ai.RestGoal;
import com.bubie.entity.ai.WorkGoal;
import com.bubie.fabric.Capabilities;
import com.bubie.fabric.Menus;
import com.bubie.fabric.Tags;
import com.bubie.item.BubieItem;
import com.bubie.item.ChipItem;
import com.bubie.item.ChipType;
import com.bubie.item.ClipboardItem;
import com.bubie.job.JobRunner;
import com.bubie.menu.BubieMenu;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.Vec3;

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

    private static final EntityDataAccessor<Optional<UUID>> DATA_OWNER = define(EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Byte> DATA_MODE = define(EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> DATA_JOB = define(EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> DATA_MINE_MODE = define(EntityDataSerializers.BYTE);
    /** The way the Miner's tunnel goes (a Direction's 3D data value), or -1: along the area's long side. */
    private static final EntityDataAccessor<Byte> DATA_TUNNEL_DIR = define(EntityDataSerializers.BYTE);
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
    /** Ambient environmental flags synced to client for poses: bit 1 = exposed to rain, bit 2 = warming hands by fire. */
    private static final EntityDataAccessor<Byte> DATA_AMBIENT = define(EntityDataSerializers.BYTE);
    /** Personality ("Firmware") ordinal, synced to client for screensaver timing and UI. */
    private static final EntityDataAccessor<Byte> DATA_PERSONALITY = define(EntityDataSerializers.BYTE);
    public static final byte AMBIENT_RAIN = 1;
    public static final byte AMBIENT_WARM = 2;

    private static <T> EntityDataAccessor<T> define(EntityDataSerializer<T> serializer) {
        return SynchedEntityData.defineId(BubieEntity.class, serializer);
    }

    private final BubieInventory inventory = new BubieInventory(this);
    private final JobRunner runner = new JobRunner(this);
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

    // ---------------------------------------------------------------- client secondary physics & screensaver
    public float headLagX, headLagZ, prevHeadLagX, prevHeadLagZ;
    public float landSquash, prevLandSquash;
    private float headLagVelX, headLagVelZ;
    private double prevClientVx, prevClientVy, prevClientVz;
    private float prevClientBodyYaw;
    private boolean clientMotionInit, prevClientOnGround;
    /** Client ticks spent motionless and idle; after 180 ticks (9s) the CRT switches to its bouncing screensaver. */
    public int clientIdleTicks;

    // ---------------------------------------------------------------- server shift-spam, petting & chat state
    private boolean ownerWasCrouching;
    private long lastOwnerCrouchTick = -1000;
    private int ownerCrouchCount;
    private long lastWaveBackTick = -1000;
    private long lastPetTick = -1000;
    @Nullable
    private BubieEntity chatPartner;
    private int chatPhase;
    private int chatTimer;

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
            nav.setCanPassDoors(true);
            nav.setCanFloat(true);
        }
    }

    /**
     * What the pathfinder treats as expensive and what it refuses outright, as a player would: fire and lava are never
     * stepped in, powder snow and cacti are a last resort, and dry land beats water.
     */
    private void steerClearOfDanger() {
        setPathfindingMalus(PathType.DANGER_FIRE, 16.0F);
        setPathfindingMalus(PathType.DAMAGE_FIRE, -1.0F);
        setPathfindingMalus(PathType.LAVA, -1.0F);
        setPathfindingMalus(PathType.DAMAGE_OTHER, 8.0F);
        setPathfindingMalus(PathType.DANGER_OTHER, 4.0F);
        setPathfindingMalus(PathType.DANGER_POWDER_SNOW, 8.0F);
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
        builder.define(DATA_MINE_MODE, (byte) MineMode.VEIN.ordinal());
        builder.define(DATA_TUNNEL_DIR, (byte) -1);
        builder.define(DATA_COURIER_MODE, (byte) CourierMode.GATHER.ordinal());
        builder.define(DATA_FILTER, (byte) DigFilter.ALL);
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
        builder.define(DATA_AMBIENT, (byte) 0);
        builder.define(DATA_PERSONALITY, (byte) Personality.CURIOUS.ordinal());
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        // doors first: no flags, so it opens the way without taking it from the working goals below
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
        goalSelector.addGoal(2, new BubieFleeGoal(this));
        goalSelector.addGoal(3, new RestGoal(this));
        goalSelector.addGoal(4, new WorkGoal(this));
        goalSelector.addGoal(5, new FollowOwnerGoal(this));
        // also flagless: a greeting or a glance, never in the way of work
        goalSelector.addGoal(6, new BubieSocialGoal(this));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 6.0F));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
    }

    // ---------------------------------------------------------------- synced state

    @Nullable
    @Override
    public UUID getOwnerUUID() {
        return entityData.get(DATA_OWNER).orElse(null);
    }

    public void setOwnerUUID(@Nullable UUID owner) {
        entityData.set(DATA_OWNER, Optional.ofNullable(owner));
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
        String clean = ChatFormatting.stripFormatting(name == null ? "" : name);
        clean = clean == null ? "" : clean.replaceAll("\\p{Cntrl}", "").trim();
        if (clean.length() > MAX_NAME) clean = clean.substring(0, MAX_NAME).trim();
        setCustomName(clean.isEmpty() ? null : Component.literal(clean));
        if (!clean.isEmpty()) {
            showMood(Face.HAPPY, 40);
            playSound(BubieSounds.CHIRP_HAPPY.get(), 0.7F, 1.0F);
        }
        reportToTrackerNow();
    }

    /** Owners, their FTB Teams teammates, and operators in creative may give orders. */
    public boolean canCommand(Player player) {
        return isOwnedBy(player) || (player.isCreative() && player.hasPermissions(2))
                || (!level().isClientSide && Teams.sameTeam(getOwnerUUID(), player.getUUID()));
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
            if (requester != null) requester.displayClientMessage(Component.translatable("bubie.msg.no_home_or_empty"), true);
            return;
        }
        BlockPos home = getHome();
        if (home != null && blockPosition().distSqr(home) > 64 * 64) {
            if (requester != null) requester.displayClientMessage(Component.translatable("bubie.msg.home_too_far"), true);
            return;
        }
        runner().startOneShotDeposit();
    }

    /** The runner finished the delivery trip (unloaded, chest full, or no way there). */
    public void finishDelivering(boolean unloaded) {
        if (unloaded) {
            showMood(Face.HAPPY, 40);
            playSound(BubieSounds.CHIRP_HAPPY.get(), 0.65F, 1.0F);
        } else {
            showMood(Face.ERROR, 40);
            playSound(BubieSounds.ERROR.get(), 0.6F, 1.0F);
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
        if (job == getJob()) return;
        entityData.set(DATA_JOB, (byte) job.ordinal());
        updateCarriedPreview();
        runner.reset();
        // taking its job away while it works: it comes back to follow
        if (!job.works() && getMode() == Mode.WORK) setMode(Mode.FOLLOW);
    }

    public MineMode getMineMode() {
        return MineMode.byId(entityData.get(DATA_MINE_MODE));
    }

    /** Which way the Miner's tunnel goes, as drawn in the 3D view; null: along the area's long side. */
    @Nullable
    public Direction getTunnelDir() {
        int id = entityData.get(DATA_TUNNEL_DIR);
        return id < 2 || id > 5 ? null : Direction.from3DDataValue(id);
    }

    public void setTunnelDir(@Nullable Direction dir) {
        byte id = (byte) (dir == null || !dir.getAxis().isHorizontal() ? -1 : dir.get3DDataValue());
        if (id == entityData.get(DATA_TUNNEL_DIR)) return;
        entityData.set(DATA_TUNNEL_DIR, id);
        runner.reset();
    }

    public void setMineMode(MineMode mode) {
        entityData.set(DATA_MINE_MODE, (byte) mode.ordinal());
        runner.reset();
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
        if (old == status || level().isClientSide || tickCount - lastGestureTick < 100) return;
        if (status == Status.DONE) playGesture(Gesture.CELEBRATE);
        else if (status.problem && !old.problem) playGesture(Gesture.SHRUG);
    }

    /** A tool swing long enough to read each job's motion (vanilla's is 6 ticks); both sides know the job. */
    @Override
    public int getCurrentSwingDuration() {
        return switch (getJob()) {
            case LUMBERJACK, FARMER, RANCHER -> 12;
            case DIGGER -> 10;
            case MINER, QUARRY -> 8;
            default -> super.getCurrentSwingDuration();
        };
    }

    /** Server: plays a gesture for every player around (a one-byte entity event). */
    public void playGesture(Gesture g) {
        if (level().isClientSide) return;
        lastGestureTick = tickCount;
        level().broadcastEntityEvent(this, g.event());
        // the screen goes with the body: ^^ when celebrating, 404 on a shrug, eyes shut for a good stretch
        switch (g) {
            case CELEBRATE, WAVE_BACK, SNACK -> showMood(Face.HAPPY, g.ticks);
            case PETTED -> showMood(Face.ADORE, Math.max(g.ticks, 50));
            case STARTLE -> showMood(Face.HURT, 24);
            case SHRUG -> {
                showMood(Face.ERROR, g.ticks);
                playSound(BubieSounds.ERROR.get(), 0.6F, 1.0F);
            }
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

    /** Powering on: sparks at the CRT flash (the boot sound is played on placement). */
    private void bootEffects() {
        if (gesture != Gesture.BOOT) return;
        int t = tickCount - gestureStart;
        if (t == 20) {
            for (int i = 0; i < 8; i++) {
                level().addParticle(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK,
                        getX() + (random.nextDouble() - 0.5) * 0.8, getY() + 0.75 + random.nextDouble() * 0.3,
                        getZ() + (random.nextDouble() - 0.5) * 0.8, 0, 0.05, 0);
            }
        }
    }

    /** Powering down: a wisp of smoke once the screen collapses to dark. */
    @Override
    protected void tickDeath() {
        super.tickDeath();
        if (!level().isClientSide) return;
        if (deathTime == 14) {
            level().addParticle(net.minecraft.core.particles.ParticleTypes.SMOKE, getX(), getY() + 1.0, getZ(), 0, 0.03, 0);
        }
    }

    public Personality getPersonality() {
        return Personality.byIndex(entityData.get(DATA_PERSONALITY));
    }

    public void setPersonality(Personality p) {
        entityData.set(DATA_PERSONALITY, (byte) (p == null ? 0 : p.ordinal()));
    }

    /** Client: whether the Bubie has been idle long enough to display its retro CRT screensaver. */
    public boolean isScreensaverActive() {
        return clientIdleTicks >= getPersonality().screensaverTicks;
    }

    /** Client: true during the opening ticks of a thunder startle so the CRT flashes static briefly. */
    public boolean isStartleGlitch() {
        return gesture == Gesture.STARTLE && (tickCount - gestureStart) < 8;
    }

    public boolean isExposedToRain() {
        return (entityData.get(DATA_AMBIENT) & AMBIENT_RAIN) != 0;
    }

    public boolean isWarmingHands() {
        return (entityData.get(DATA_AMBIENT) & AMBIENT_WARM) != 0;
    }

    /** True when docked right beside its Station to charge or rest. */
    public boolean isDockedAtStation() {
        Status st = getStatus();
        if (st != Status.CHARGING && st != Status.RESTING) return false;
        BlockPos home = getHome();
        return home != null && distanceToSqr(Vec3.atCenterOf(home)) <= 3.2 * 3.2;
    }

    /**
     * Client-only secondary motion (zero server cost):
     * - damped spring on the heavy CRT head reacting to acceleration, braking and turns,
     * - elastic squash on landing from a jump or drop,
     * - idle timer for the CRT screensaver (wakes immediately if a player approaches closely).
     */
    private void tickClientMotion() {
        prevHeadLagX = headLagX;
        prevHeadLagZ = headLagZ;
        prevLandSquash = landSquash;

        double vx = getX() - xOld;
        double vy = getY() - yOld;
        double vz = getZ() - zOld;

        if (!clientMotionInit) {
            clientMotionInit = true;
            prevClientVx = vx;
            prevClientVy = vy;
            prevClientVz = vz;
            prevClientBodyYaw = yBodyRot;
            prevClientOnGround = onGround();
            return;
        }

        // horizontal acceleration projected into the Bubie's facing frame
        double ax = vx - prevClientVx;
        double az = vz - prevClientVz;
        float yawRad = yBodyRot * Mth.DEG_TO_RAD;
        float sin = Mth.sin(yawRad), cos = Mth.cos(yawRad);
        float forwardAcc = (float) (-ax * sin + az * cos);
        float rightAcc = (float) (ax * cos + az * sin);
        float turnVel = Mth.wrapDegrees(yBodyRot - prevClientBodyYaw) * Mth.DEG_TO_RAD;

        // braking tips the heavy CRT forward; turning tilts it slightly with momentum
        float targetX = Mth.clamp(-forwardAcc * 1.4F, -0.22F, 0.22F);
        float targetZ = Mth.clamp(rightAcc * 1.2F - turnVel * 0.45F, -0.22F, 0.22F);
        headLagVelX = (headLagVelX + (targetX - headLagX) * 0.34F) * 0.64F;
        headLagVelZ = (headLagVelZ + (targetZ - headLagZ) * 0.34F) * 0.64F;
        headLagX = Mth.clamp(headLagX + headLagVelX, -0.24F, 0.24F);
        headLagZ = Mth.clamp(headLagZ + headLagVelZ, -0.24F, 0.24F);

        // elastic landing squash
        if (onGround() && !prevClientOnGround && prevClientVy < -0.08) {
            landSquash = Mth.clamp((float) (-prevClientVy * 2.1), 0.25F, 1.0F);
        } else {
            landSquash *= 0.68F;
            if (landSquash < 0.01F) landSquash = 0.0F;
        }

        // screensaver idle counter (only when dry and not warming hands or charging)
        Status st = getStatus();
        Face face = getFace();
        boolean motionless = (vx * vx + vz * vz) < 1.0E-4 && onGround();
        boolean canSaver = motionless && gesture == null && hurtTime == 0 && !isBooting()
                && getDjTrack().isNone() && !isExposedToRain() && !isWarmingHands()
                && st != Status.CHARGING && (face == Face.IDLE || face == Face.SLEEP)
                && (getMode() == Mode.STAY || st == Status.IDLE || st == Status.RESTING
                || st == Status.DONE || st == Status.NOTHING_TO_DO);
        if (!canSaver) {
            clientIdleTicks = 0;
        } else {
            // wake up when a player walks right up close to look at it
            if (clientIdleTicks > 0 && tickCount % 5 == 0 && level().getNearestPlayer(this, 3.0) != null) {
                clientIdleTicks = 0;
            } else if (clientIdleTicks < 240) {
                clientIdleTicks++;
            }
        }

        // visual charging arc from Station to Bubie when docked and charging
        if (st == Status.CHARGING && tickCount % 4 == 0 && isDockedAtStation()) {
            BlockPos home = getHome();
            if (home != null) {
                double sx = home.getX() + 0.5, sy = home.getY() + 0.6, sz = home.getZ() + 0.5;
                double tx = getX(), ty = getY() + 0.72, tz = getZ();
                double f = 0.25 + random.nextDouble() * 0.55;
                double px = Mth.lerp(f, sx, tx) + (random.nextDouble() - 0.5) * 0.12;
                double py = Mth.lerp(f, sy, ty) + (random.nextDouble() - 0.5) * 0.12;
                double pz = Mth.lerp(f, sz, tz) + (random.nextDouble() - 0.5) * 0.12;
                level().addParticle(ParticleTypes.ELECTRIC_SPARK, px, py, pz,
                        (tx - sx) * 0.08, (ty - sy) * 0.08 + 0.02, (tz - sz) * 0.08);
            }
        }

        prevClientVx = vx;
        prevClientVy = vy;
        prevClientVz = vz;
        prevClientBodyYaw = yBodyRot;
        prevClientOnGround = onGround();
    }

    /**
     * Server: detects when the owner rapidly crouches (shift-spam) nearby and replies with a cheerful hop, wave,
     * heart particles and happy chirp. Short-circuits before looking up the owner while working (zero work-tick cost).
     */
    private void tickShiftGreeting() {
        if (tickCount % 4 != 0 || isBooting() || getStatus() == Status.NO_ENERGY || !canReactToGreeting()) return;
        LivingEntity owner = getOwner();
        if (!(owner instanceof Player player) || player.isRemoved() || player.level() != level()) return;
        observeOwnerCrouch(player);
    }

    /** Processes one crouch sample from the owner; triggers {@link #waveBackAt} on two rapid crouches within 7 blocks. */
    public void observeOwnerCrouch(Player player) {
        if (!canReactToGreeting()) return;
        boolean crouching = player.isShiftKeyDown() || player.isCrouching();
        long now = level().getGameTime();
        if (crouching && !ownerWasCrouching) {
            if (distanceToSqr(player) <= 7.0 * 7.0) {
                if (now - lastOwnerCrouchTick <= 35) ownerCrouchCount++;
                else ownerCrouchCount = 1;
                lastOwnerCrouchTick = now;
                if (ownerCrouchCount >= 2 && now - lastWaveBackTick >= 60) {
                    ownerCrouchCount = 0;
                    lastWaveBackTick = now;
                    waveBackAt(player);
                }
            } else {
                ownerCrouchCount = 0;
            }
        }
        ownerWasCrouching = crouching;
    }

    private boolean canReactToGreeting() {
        Status st = getStatus();
        return st != Status.WORKING && st != Status.COLLECTING && st != Status.FLEEING && st != Status.GOING_HOME;
    }

    /** Turns toward the player, waves happily, chirps, and pops a few heart particles. */
    public void waveBackAt(Player player) {
        getLookControl().setLookAt(player, 30.0F, 30.0F);
        playGesture(Gesture.WAVE_BACK);
        if (level() instanceof ServerLevel server) {
            server.playSound(null, blockPosition(), BubieSounds.CHIRP_HAPPY.get(), SoundSource.NEUTRAL,
                    0.7F, 0.96F + random.nextFloat() * 0.14F);
            server.sendParticles(ParticleTypes.HEART, getX(), getY() + 1.05, getZ(), 3, 0.25, 0.15, 0.25, 0.02);
        }
        if (player instanceof ServerPlayer sp) BubieTriggers.grant(sp, "wave_back");
    }

    /** Petted by the owner (via the Pet key or a feather): purrs, tilts head cozily, pops hearts and heals slightly. */
    public boolean pet(Player player) {
        if (level().isClientSide || !canCommand(player) || distanceToSqr(player) > 25.0) return false;
        long now = level().getGameTime();
        if (now - lastPetTick < 25) return false;
        lastPetTick = now;
        getLookControl().setLookAt(player, 30.0F, 30.0F);
        playGesture(Gesture.PETTED);
        if (getHealth() < getMaxHealth()) heal(getPersonality().petHeal);
        if (level() instanceof ServerLevel server) {
            server.playSound(null, blockPosition(), BubieSounds.PURR.get(), SoundSource.NEUTRAL,
                    0.75F, getPersonality().pitch * (0.95F + random.nextFloat() * 0.10F));
            server.sendParticles(ParticleTypes.HEART, getX(), getY() + 1.05, getZ(), 4, 0.28, 0.18, 0.28, 0.02);
        }
        if (player instanceof ServerPlayer sp) BubieTriggers.grant(sp, "pet");
        return true;
    }

    /** Startled by a nearby lightning strike: hops in surprise, flashes static on the CRT, and squeaks. */
    public void startleFromThunder() {
        if (level().isClientSide || isBooting() || getStatus() == Status.NO_ENERGY) return;
        playGesture(Gesture.STARTLE);
        if (level() instanceof ServerLevel server) {
            server.playSound(null, blockPosition(), BubieSounds.STARTLE.get(), SoundSource.NEUTRAL,
                    0.7F, 0.94F + random.nextFloat() * 0.14F);
            server.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 0.95, getZ(), 5, 0.25, 0.2, 0.25, 0.05);
        }
    }

    /** Server: once a second when not actively working, updates rain exposure and nearby campfire/furnace warmth. */
    private void tickEnvironment() {
        if (tickCount % 20 != 0) return;
        Status st = getStatus();
        boolean calm = !isBooting() && st != Status.WORKING && st != Status.COLLECTING
                && st != Status.FLEEING && st != Status.GOING_HOME && st != Status.CHARGING && st != Status.NO_ENERGY;
        if (!calm) {
            if (entityData.get(DATA_AMBIENT) != 0) entityData.set(DATA_AMBIENT, (byte) 0);
            return;
        }
        byte flags = 0;
        if (level().isRainingAt(blockPosition())) {
            flags |= AMBIENT_RAIN;
            if (random.nextInt(3) == 0 && level() instanceof ServerLevel server) {
                server.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 0.98, getZ(), 2, 0.2, 0.06, 0.2, 0.02);
            }
        } else if (getDeltaMovement().horizontalDistanceSqr() < 1.0E-4 && !getNavigation().isInProgress()
                && (getMode() == Mode.STAY || st == Status.IDLE || st == Status.DONE
                || st == Status.NOTHING_TO_DO || st == Status.RESTING)) {
            BlockPos warm = findNearbyWarmth();
            if (warm != null) {
                flags |= AMBIENT_WARM;
                lookAtBlock(warm);
            }
        }
        if (entityData.get(DATA_AMBIENT) != flags) entityData.set(DATA_AMBIENT, flags);
    }

    @Nullable
    private BlockPos findNearbyWarmth() {
        BlockPos center = blockPosition();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -3; dz <= 3; dz++) {
                    BlockPos p = center.offset(dx, dy, dz);
                    BlockState s = level().getBlockState(p);
                    boolean lit = (s.getBlock() instanceof CampfireBlock && s.getValue(CampfireBlock.LIT))
                            || (s.getBlock() instanceof AbstractFurnaceBlock && s.getValue(AbstractFurnaceBlock.LIT));
                    if (!lit) continue;
                    double d = p.distSqr(center);
                    if (d < bestDist) {
                        bestDist = d;
                        best = p;
                    }
                }
            }
        }
        return best;
    }

    // ---------------------------------------------------------------- Bubie-to-Bubie chat

    public boolean canStartChat() {
        return chatTimer == 0 && !isBooting() && getDjTrack().isNone() && getStatus() != Status.NO_ENERGY;
    }

    /** Initiates a cheerful two-turn beep conversation with another idle Bubie. */
    public void startChatWith(BubieEntity other) {
        chatPartner = other;
        chatPhase = 0;
        chatTimer = 36;
        getLookControl().setLookAt(other, 20.0F, 30.0F);
        playGesture(Gesture.CHAT_NOD);
        if (level() instanceof ServerLevel server) {
            server.playSound(null, blockPosition(), BubieSounds.CHAT.get(), SoundSource.NEUTRAL,
                    0.55F, 1.02F + random.nextFloat() * 0.1F);
            server.sendParticles(ParticleTypes.NOTE, getX(), getY() + 1.1, getZ(), 1, 0.15, 0.05, 0.15, 0.0);
        }
        other.receiveChatFrom(this);
    }

    public void receiveChatFrom(BubieEntity speaker) {
        chatPartner = speaker;
        chatPhase = 1;
        chatTimer = 18;
        getLookControl().setLookAt(speaker, 20.0F, 30.0F);
    }

    private void tickChat() {
        if (chatTimer <= 0) return;
        if (chatPartner != null && !chatPartner.isRemoved()) {
            getLookControl().setLookAt(chatPartner, 15.0F, 30.0F);
        }
        if (--chatTimer > 0) return;
        BubieEntity partner = chatPartner;
        if (partner == null || partner.isRemoved() || distanceToSqr(partner) > 64.0) {
            chatPartner = null;
            return;
        }
        if (chatPhase == 1) {
            // responder replies with a slightly lower voice and schedules the shared laugh
            playGesture(Gesture.CHAT_NOD);
            if (level() instanceof ServerLevel server) {
                server.playSound(null, blockPosition(), BubieSounds.CHAT.get(), SoundSource.NEUTRAL,
                        0.55F, 0.88F + random.nextFloat() * 0.1F);
                server.sendParticles(ParticleTypes.NOTE, getX(), getY() + 1.1, getZ(), 1, 0.15, 0.05, 0.15, 0.0);
            }
            chatPhase = 2;
            chatTimer = 16;
        } else {
            // shared giggle at the end of the chat
            showMood(Face.HAPPY, 35);
            if (level() instanceof ServerLevel server) {
                server.playSound(null, blockPosition(), BubieSounds.CHIRP_HAPPY.get(), SoundSource.NEUTRAL,
                        0.42F, 0.96F + random.nextFloat() * 0.14F);
                server.sendParticles(ParticleTypes.HEART, getX(), getY() + 1.08, getZ(), 1, 0.15, 0.08, 0.15, 0.01);
            }
            chatPartner = null;
        }
    }

    /** The moment of each job's swing where something flies: wood chips off the axe, dirt off the shovel. */
    private void swingEffects() {
        if (!swinging) return;
        JobType job = getJob();
        int at = job == JobType.LUMBERJACK ? 6 : job == JobType.DIGGER ? 7 : -1;
        if (at < 0 || swingTime != at) return;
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

    /** Server, once a second: now and then an idle Bubie fidgets according to its Firmware personality. */
    private void fidget() {
        if (tickCount % 20 != 0 || tickCount - lastGestureTick < 200 || getFace() != Face.IDLE) return;
        Status st = getStatus();
        boolean idle = st == Status.IDLE || st == Status.STAYING || st == Status.FOLLOWING || st == Status.NOTHING_TO_DO
                || st == Status.DONE;
        if (!idle || getNavigation().isInProgress() || getDeltaMovement().horizontalDistanceSqr() > 1.0E-4) return;
        Personality p = getPersonality();
        int chance = p == Personality.ENERGETIC ? 9 : p == Personality.CURIOUS ? 10 : 13;
        if (random.nextInt(chance) != 0) return;
        Gesture pick = switch (p) {
            case COZY -> random.nextBoolean() ? Gesture.STRETCH : Gesture.LOOK_AROUND;
            case ENERGETIC -> random.nextInt(3) == 0 ? Gesture.CELEBRATE : Gesture.LOOK_AROUND;
            default -> Gesture.LOOK_AROUND;
        };
        playGesture(pick);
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

    /** A new area forgets the tunnel's direction: the 3D view sets it again right after, the Clipboard doesn't. */
    public void setArea(@Nullable WorkArea area) {
        entityData.set(DATA_AREA_MIN, area == null ? Optional.empty() : Optional.of(area.min()));
        entityData.set(DATA_AREA_MAX, area == null ? Optional.empty() : Optional.of(area.max()));
        entityData.set(DATA_TUNNEL_DIR, (byte) -1);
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
        return level().isClientSide ? entityData.get(DATA_PLAN) : buildPlan;
    }

    @Nullable
    public BlockPos getBuildOrigin() {
        return level().isClientSide ? entityData.get(DATA_PLAN_AT).orElse(null) : buildOrigin;
    }

    public Direction getBuildDoor() {
        return level().isClientSide ? Direction.from3DDataValue(entityData.get(DATA_PLAN_DOOR)) : buildDoor;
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
            case DIGGER -> pitInFront(c, r, 6, 4);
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
        homeDimension = pos == null ? null : level().dimension().location().toString();
        reportToTrackerNow();
    }

    public void setHome(@Nullable BlockPos pos, @Nullable String dimension) {
        entityData.set(DATA_HOME, Optional.ofNullable(pos));
        homeDimension = pos == null ? null : (dimension != null && !dimension.isEmpty() ? dimension : level().dimension().location().toString());
        reportToTrackerNow();
    }

    /** Whether the Station it calls home is in the world it is in now (a Bubie moved by a portal or a command is not). */
    public boolean isHomeInThisDimension() {
        if (getHome() == null) return false;
        String current = level().dimension().location().toString();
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
        if (level().isClientSide) return;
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
        if (stack.is(Tags.Items.STORAGE_BLOCKS_REDSTONE)) return dust * 9;
        return 0;
    }

    /** What the fuel slot takes: anything that burns, or any item that stores FE (batteries, pocket accumulators). */
    public static boolean isFuel(ItemStack stack) {
        if (fuelValue(stack) > 0) return true;
        var energy = Capabilities.energy(stack);
        return energy != null && energy.canExtract();
    }

    /** Bubie energy per second a battery in the fuel slot can give (as fast as the station). */
    private static final int BATTERY_RATE = 800;

    private void burnFuel() {
        if (!BubieConfig.REQUIRE_ENERGY.get()) return;
        ItemStack fuel = extra().getItem(FUEL_SLOT);
        var battery = Capabilities.energy(extra(), FUEL_SLOT);
        if (battery != null && battery.canExtract()) {
            int need = Math.min(BATTERY_RATE, getMaxEnergy() - getEnergy());
            int fePer = BubieConfig.FE_PER_ENERGY.get();
            if (need <= 0) return;
            if (fePer <= 0) {
                setEnergy(getEnergy() + need);
                return;
            }
            int fe = battery.extractEnergy(need * fePer, false);
            if (fe >= fePer) {
                setEnergy(getEnergy() + fe / fePer);
                extra().setChanged();
            }
            return;
        }
        int value = fuelValue(fuel);
        // a block of redstone holds more than a full battery: it goes in once half of it fits
        if (value > 0 && getMaxEnergy() - getEnergy() >= Math.min(value, getMaxEnergy() / 2)) {
            ItemStack remainder = fuel.getRecipeRemainder();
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
        if (status == Status.WORKING) return Face.WORK;
        if (isExposedToRain()) return Face.WORRIED;
        if (isWarmingHands()) return Face.COZY;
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
        if (level().isClientSide) {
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
        // vanilla only advances the arm swing for monsters and players: without this the tool swing never animates
        updateSwingTime();
        if (level().isClientSide) {
            if (isBooting() && !bootSeen) {
                bootSeen = true;
                startGestureLocally(Gesture.BOOT);
            }
            bootEffects();
            swingEffects();
            tickClientMotion();
            if (gesture != null && tickCount - gestureStart > gesture.ticks) {
                gestureStates[gesture.ordinal()].stop();
                gesture = null;
            }
            return;
        }
        if (bootTicks > 0 && --bootTicks == 0) entityData.set(DATA_BOOTING, false);
        fidget();
        tickShiftGreeting();
        tickEnvironment();
        tickChat();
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
        } else if (getMode() == Mode.FOLLOW && getStatus() != Status.FLEEING && !runner.isDelivering()) {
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
        String dim = level().dimension().location().toString();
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
        if (!level().isClientSide && !canCommand(player)) {
            player.displayClientMessage(Component.translatable("bubie.message.not_yours"), true);
            return InteractionResult.CONSUME;
        }
        if (level().isClientSide) return InteractionResult.SUCCESS;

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
                playSound(BubieSounds.CHIP_INSTALL.get(), 0.75F, 1.0F);
                if (player instanceof ServerPlayer sp && countInstalledChips() >= CHIP_SLOTS) {
                    BubieTriggers.grant(sp, "overclocked");
                }
                return InteractionResult.CONSUME;
            }
            player.displayClientMessage(Component.translatable("bubie.message.chips_full"), true);
            return InteractionResult.CONSUME;
        }
        if (BubieConfig.REQUIRE_ENERGY.get() && fuelValue(held) > 0) {
            return feedRedstone(player, held);
        }
        if (held.is(Items.FEATHER)) {
            pet(player);
            return InteractionResult.CONSUME;
        }
        if (player.isShiftKeyDown() && held.isEmpty()) {
            packUp(player);
            return InteractionResult.CONSUME;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            Menus.open(serverPlayer, new SimpleMenuProvider(
                    (id, inv, p) -> new BubieMenu(id, inv, this), getDisplayName()), buf -> buf.writeVarInt(getId()));
        }
        return InteractionResult.CONSUME;
    }

    /** Right-clicking with redstone dust or a redstone block recharges the Bubie directly from the player's hand. */
    public InteractionResult feedRedstone(Player player, ItemStack held) {
        int value = fuelValue(held);
        if (value <= 0) return InteractionResult.PASS;
        if (getEnergy() >= getMaxEnergy()) {
            player.displayClientMessage(Component.translatable("bubie.message.battery_full", getDisplayName()), true);
            return InteractionResult.CONSUME;
        }
        setEnergy(getEnergy() + value);
        if (!player.getAbilities().instabuild) held.shrink(1);
        getLookControl().setLookAt(player, 30.0F, 30.0F);
        playGesture(Gesture.SNACK);
        showMood(Face.HAPPY, 45);
        if (level() instanceof ServerLevel server) {
            server.playSound(null, blockPosition(), BubieSounds.CHARGE.get(), SoundSource.NEUTRAL,
                    0.75F, 0.96F + random.nextFloat() * 0.12F);
            server.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 0.75, getZ(), 8, 0.3, 0.25, 0.3, 0.06);
            server.sendParticles(ParticleTypes.HEART, getX(), getY() + 1.05, getZ(), 2, 0.2, 0.1, 0.2, 0.02);
        }
        player.displayClientMessage(Component.translatable("bubie.message.recharged", getDisplayName(),
                Math.round(energyFraction() * 100)), true);
        if (player instanceof ServerPlayer sp) BubieTriggers.grant(sp, "snack");
        reportToTrackerNow();
        return InteractionResult.CONSUME;
    }

    private int countInstalledChips() {
        int n = 0;
        for (int i = 1; i <= CHIP_SLOTS; i++) {
            if (!extra().getItem(i).isEmpty()) n++;
        }
        return n;
    }

    /** Shift + right-click with an empty hand: the Bubie folds into its item, keeping everything. */
    public void packUp(Player player) {
        ItemStack stack = BubieItem.capture(this);
        if (!player.getInventory().add(stack)) spawnAtLocation(stack);
        playSound(BubieSounds.PACK_UP.get(), 0.75F, 1.0F);
        discard();
    }

    // ---------------------------------------------------------------- life and death

    /** At 0 health a Bubie shuts down into its item, inventory and settings included. It never dies for good. */
    @Override
    public void die(DamageSource source) {
        if (!isRemoved() && !dead && level() instanceof ServerLevel server) {
            ItemStack stack = BubieItem.capture(this);
            ItemEntity drop = spawnAtLocation(stack, 0.5F);
            if (drop != null) {
                drop.setUnlimitedLifetime();
                drop.setInvulnerable(true);
            }
            server.playSound(null, blockPosition(), BubieSounds.SHUTDOWN.get(), SoundSource.NEUTRAL, 0.8F, 1.0F);
            LivingEntity owner = getOwner();
            if (owner instanceof Player player) {
                player.displayClientMessage(Component.translatable("bubie.message.shut_down", getDisplayName(),
                        blockPosition().getX(), blockPosition().getY(), blockPosition().getZ()), false);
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
        if (!level().isClientSide && reason.shouldDestroy() && level() instanceof ServerLevel server) {
            BubieRegistry.get(server.getServer()).remove(getOwnerUUID(), getUUID());
            BubieRegistry.get(server.getServer()).forget(getUUID());
            runner.release();
        }
        super.remove(reason);
    }

    /**
     * Nothing a player does hurts a Bubie: no more killing it by accident. Machines that attack as fake players (mob
     * crushers, deployers, turrets) leave it alone too. To pick it up, sneak with an empty hand ({@link #packUp}).
     * Fire, lava and the rest of the world still can, and even then it shuts down into its item instead of dying.
     */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (dummyHit(source)) return super.hurt(source, amount); // a Dummy is there to be hit, by players most of all
        if (source.getEntity() instanceof Player || source.getDirectEntity() instanceof Player) return false;
        if (source.getEntity() instanceof FakePlayer) return false;
        // an arrow or a trident the player shot comes from a projectile, not from the player
        if (source.getDirectEntity() instanceof net.minecraft.world.entity.projectile.AbstractArrow arrow
                && arrow.getOwner() instanceof Player) return false;
        if (source.getEntity() instanceof net.minecraft.world.entity.projectile.AbstractArrow arrow
                && arrow.getOwner() instanceof Player) return false;
        return super.hurt(source, amount);
    }

    /**
     * A Dummy takes the hit as the game works it out (armor, enchantments, the moments of invulnerability after a hit,
     * other mods' damage events), logs what would have come off its health, and keeps all of it.
     */
    @Override
    protected void actuallyHurt(DamageSource source, float amount) {
        if (!dummyHit(source)) {
            super.actuallyHurt(source, amount);
            return;
        }
        float health = askedHealth = getHealth();
        super.actuallyHurt(source, amount);
        // what the game asked for, not what it got: health stops at 0, so a hit bigger than its health would read short
        float landed = health - askedHealth;
        setHealth(getMaxHealth());
        logHit(source, amount, Math.max(0.0F, landed));
    }

    /** The health last asked for, before it is kept between 0 and the maximum. */
    private float askedHealth;

    @Override
    public void setHealth(float health) {
        askedHealth = health;
        super.setHealth(health);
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
            player.displayClientMessage(Component.translatable("bubie.dummy.hit", DamageLog.format(landed),
                    DamageLog.format(streak.total()), DamageLog.format(streak.dps())), true);
        }
    }

    /** A Dummy stays where it was put. */
    @Override
    public void knockback(double strength, double x, double z) {
        if (!isDummy()) super.knockback(strength, x, z);
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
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
    protected boolean shouldDespawnInPeaceful() {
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
        return getStatus() == Status.CHARGING || getStatus() == Status.RESTING ? null : BubieSounds.CHIRP_IDLE.get();
    }

    @Override
    public int getAmbientSoundInterval() {
        return 360;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return BubieSounds.HURT.get();
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        playSound(BubieSounds.STEP.get(), 0.14F, 0.9F + random.nextFloat() * 0.2F);
    }

    @Override
    protected float getSoundVolume() {
        return 0.55F;
    }

    @Override
    public float getVoicePitch() {
        return getPersonality().pitch * (0.94F + random.nextFloat() * 0.12F);
    }

    // ---------------------------------------------------------------- save

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        writeBubieData(tag);
        runner.saveScars(tag);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        readBubieData(tag);
        runner.loadScars(tag, registryAccess());
    }

    /** Settings and inventory: saved with the entity and carried by the Bubie item. */
    public void writeBubieData(CompoundTag tag) {
        UUID owner = getOwnerUUID();
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putByte("Mode", (byte) getMode().ordinal());
        tag.putByte("Job", (byte) getJob().ordinal());
        tag.putByte("MineMode", (byte) getMineMode().ordinal());
        tag.putByte("TunnelDir", entityData.get(DATA_TUNNEL_DIR));
        tag.putByte("CourierMode", (byte) getCourierMode().ordinal());
        tag.putByte("DigFilter", (byte) getDigFilter());
        tag.putByte("Radius", entityData.get(DATA_RADIUS));
        tag.putInt("Energy", getEnergy());
        tag.put("Look", getSavedLook().save());
        tag.putString("Firmware", getPersonality().id());
        WorkArea area = getMarkedArea();
        if (area != null) tag.put("Area", area.save());
        if (getChest() != null) tag.putLong("Chest", getChest().asLong());
        if (getHome() != null) {
            tag.putLong("Home", getHome().asLong());
            if (homeDimension != null && !homeDimension.isEmpty()) tag.putString("HomeDim", homeDimension);
        }
        inventory.save(tag);
        if (!getTool().isEmpty()) tag.put("Tool", getTool().save(registryAccess()));
        dj.save(tag);
        if (!buildPlan.isEmpty() && buildOrigin != null) {
            CompoundTag build = new CompoundTag();
            build.put("Blueprint", buildPlan.save(registryAccess()));
            build.putLong("Origin", buildOrigin.asLong());
            build.putByte("Door", (byte) buildDoor.get3DDataValue());
            build.putInt("Progress", entityData.get(DATA_BUILD));
            tag.put("Build", build);
        }
    }

    public void readBubieData(CompoundTag tag) {
        setOwnerUUID(tag.hasUUID("Owner") ? tag.getUUID("Owner") : null);
        entityData.set(DATA_MODE, tag.getByte("Mode"));
        entityData.set(DATA_JOB, tag.getByte("Job"));
        entityData.set(DATA_MINE_MODE, tag.getByte("MineMode"));
        // saves from before the Courier had two modes (and before the Sorter existed) are GATHER
        entityData.set(DATA_COURIER_MODE, tag.contains("CourierMode") ? tag.getByte("CourierMode") : (byte) 0);
        entityData.set(DATA_FILTER, tag.contains("DigFilter") ? tag.getByte("DigFilter") : (byte) DigFilter.ALL);
        entityData.set(DATA_RADIUS, tag.contains("Radius") ? tag.getByte("Radius")
                : (byte) (BubieConfig.SPEC.isLoaded() ? BubieConfig.HOME_RADIUS.get() : 8));
        entityData.set(DATA_ENERGY, tag.getInt("Energy"));
        setLook(tag.contains("Look") ? Look.load(tag.getCompound("Look")) : Look.DEFAULT);
        setPersonality(tag.contains("Firmware") ? Personality.byId(tag.getString("Firmware")) : Personality.CURIOUS);
        entityData.set(DATA_MAX_ENERGY, BubieConfig.SPEC.isLoaded() ? BubieConfig.MAX_ENERGY.get() : 48000);
        WorkArea area = tag.contains("Area") ? WorkArea.load(tag.getCompound("Area")) : null;
        entityData.set(DATA_AREA_MIN, area == null ? Optional.empty() : Optional.of(area.min()));
        entityData.set(DATA_AREA_MAX, area == null ? Optional.empty() : Optional.of(area.max()));
        entityData.set(DATA_TUNNEL_DIR, tag.contains("TunnelDir") ? tag.getByte("TunnelDir") : (byte) -1);
        setChest(tag.contains("Chest") ? BlockPos.of(tag.getLong("Chest")) : null);
        setHome(tag.contains("Home") ? BlockPos.of(tag.getLong("Home")) : null,
                tag.contains("HomeDim") ? tag.getString("HomeDim") : null);
        inventory.load(tag);
        if (tag.contains("Tool")) {
            setItemSlot(EquipmentSlot.MAINHAND, ItemStack.parseOptional(registryAccess(), tag.getCompound("Tool")));
        }
        if (tag.contains("Build")) {
            CompoundTag build = tag.getCompound("Build");
            buildPlan = ItemStack.parseOptional(registryAccess(), build.getCompound("Blueprint"));
            buildOrigin = BlockPos.of(build.getLong("Origin"));
            buildDoor = Direction.from3DDataValue(build.getByte("Door"));
            entityData.set(DATA_BUILD, build.getInt("Progress"));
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
