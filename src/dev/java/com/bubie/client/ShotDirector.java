package com.bubie.client;

import com.bubie.Bubie;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.Face;
import com.bubie.entity.JobType;
import com.bubie.entity.Mode;
import com.bubie.entity.WorkArea;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** DEV ONLY (./gradlew runShots): builds scenes with Bubies at work and saves screenshots to run/screenshots. */
@EventBusSubscriber(modid = Bubie.MOD_ID, value = Dist.CLIENT)
public final class ShotDirector {
    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    private static final boolean LOGOS = Boolean.getBoolean("bubie.logos");
    /** -PmenuShots: only the Bubie's menu, every tab, for a Miner and for a Bubie with no job. */
    private static final boolean MENU_ONLY = Boolean.getBoolean("bubie.menushots");
    private static final boolean ON = Boolean.getBoolean("bubie.shots") || LOGOS;
    private static int cx = 3000, cz = 3000, g;

    private record Step(int delay, Runnable action) {
    }

    private static final List<Step> steps = new ArrayList<>();
    private static int index = -1, timer;
    /** The Bubie whose menu and editor the last shots show. */
    private static BubieEntity shotBubie;

    private ShotDirector() {
    }

    private static void server(Consumer<ServerPlayer> action) {
        Minecraft mc = Minecraft.getInstance();
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> action.accept(server.getPlayerList().getPlayer(mc.player.getUUID())));
    }

    private static void cmd(ServerPlayer p, String c) {
        p.server.getCommands().performPrefixedCommand(p.createCommandSourceStack().withPermission(4).withSuppressedOutput(), c);
    }

    private static void look(ServerPlayer p, double x, double y, double z, double tx, double ty, double tz) {
        double dx = tx - x, dy = ty - (y + p.getEyeHeight()), dz = tz - z;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
        p.teleportTo(p.serverLevel(), x, y, z, yaw, pitch);
        p.setDeltaMovement(0, 0, 0);
    }

    /** Screenshots to take, one at the end of each frame (the frame must already show what we want). */
    private static final java.util.ArrayDeque<String> pendingShots = new java.util.ArrayDeque<>();

    private static void shot(String name) {
        pendingShots.add(name);
    }

    /** Grabs after the GUI/screen of the frame has been drawn, so the file matches the shot's name. */
    private static void flushShot() {
        if (!ON || pendingShots.isEmpty()) return;
        String name = pendingShots.poll();
        Minecraft mc = Minecraft.getInstance();
        Screenshot.grab(mc.gameDirectory, "bubie_" + name + ".png", mc.getMainRenderTarget(), c -> LOG.info("shot {}", name));
    }

    @SubscribeEvent
    static void afterHud(RenderGuiEvent.Post event) {
        if (Minecraft.getInstance().screen == null) flushShot();
    }

    @SubscribeEvent
    static void afterScreen(ScreenEvent.Render.Post event) {
        flushShot();
    }

    @SubscribeEvent
    static void afterLevel(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_WEATHER && Minecraft.getInstance().options.hideGui) flushShot();
    }

    private static BlockPos at(int x, int y, int z) {
        return new BlockPos(cx + x, g + y, cz + z);
    }

    private static BubieEntity spawn(ServerPlayer p, int x, int z, float yaw) {
        ServerLevel level = p.serverLevel();
        BubieEntity b = Bubie.BUBIE_ENTITY.get().create(level);
        b.moveTo(cx + x + 0.5, g, cz + z + 0.5, yaw, 0);
        b.yHeadRot = yaw;
        b.yBodyRot = yaw;
        b.setOwnerUUID(p.getUUID());
        b.setEnergy(40000);
        level.addFreshEntity(b);
        return b;
    }

    private static void worker(ServerPlayer p, int x, int z, JobType job, ItemStack tool, BlockPos a, BlockPos b, BlockPos chest) {
        BubieEntity bubie = spawn(p, x, z, 0);
        bubie.setItemSlot(EquipmentSlot.MAINHAND, tool);
        bubie.setJob(job);
        bubie.setArea(WorkArea.of(a, b));
        p.serverLevel().setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        bubie.setChest(chest);
        bubie.setMode(Mode.WORK);
    }

    private static void flatten(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        g = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = -40; x <= 40; x++) {
            for (int z = -40; z <= 40; z++) {
                for (int y = g - 8; y <= g + 30; y++) {
                    m.set(cx + x, y, cz + z);
                    Block b = y >= g ? Blocks.AIR : y == g - 1 ? Blocks.GRASS_BLOCK : y > g - 4 ? Blocks.DIRT : Blocks.STONE;
                    level.setBlock(m, b.defaultBlockState(), 2);
                }
            }
        }
        for (Entity e : level.getEntities((Entity) null, new AABB(cx - 50, g - 10, cz - 50, cx + 50, g + 40, cz + 50),
                e -> !(e instanceof Player))) e.discard();
    }

    private static void scenes(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        // portrait: three Bubies by the camera
        BubieEntity a = spawn(p, -1, 0, 0);
        a.setMode(Mode.STAY);
        a.setLook(new com.bubie.entity.Look(0, 0, 0, 0, 0, com.bubie.entity.Outfit.SANTA.ordinal()));
        BubieEntity b = spawn(p, 0, 0, 0);
        shotBubie = b; // the one the menu shots use
        b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_PICKAXE));
        b.setMode(Mode.STAY);
        b.setMode(Mode.FOLLOW);
        BubieEntity c = spawn(p, 1, 0, 0);
        c.setLook(new com.bubie.entity.Look(7, 0, 0, 0, 0, com.bubie.entity.Outfit.ELF.ordinal()));
        c.showMood(Face.HAPPY, 100000);

        // lumberjack: a few oaks to the east
        for (int[] t : new int[][]{{12, -2}, {16, 2}, {12, 5}}) {
            cmd(p, "place feature minecraft:oak " + (cx + t[0]) + " " + g + " " + (cz + t[1]));
        }
        worker(p, 9, 1, JobType.LUMBERJACK, new ItemStack(Items.IRON_AXE), at(10, 0, -4), at(19, 10, 7), at(8, 0, 4));

        // farm to the west: ripe wheat around a water source
        for (int x = -16; x <= -10; x++) {
            for (int z = -3; z <= 3; z++) {
                BlockPos soil = at(x, -1, z);
                if (x == -13 && z == 0) {
                    level.setBlockAndUpdate(soil, Blocks.WATER.defaultBlockState());
                    continue;
                }
                level.setBlockAndUpdate(soil, Blocks.FARMLAND.defaultBlockState());
                level.setBlockAndUpdate(soil.above(), Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7));
            }
        }
        worker(p, -9, 0, JobType.FARMER, ItemStack.EMPTY, at(-16, 0, -3), at(-10, 1, 3), at(-9, 0, 4));

        // quarry to the south
        worker(p, 0, 12, JobType.QUARRY, new ItemStack(Items.IRON_PICKAXE), at(-2, -4, 14), at(3, -1, 19), at(-4, 0, 13));

        // a line-up of Bubies dressed up in the editor
        com.bubie.entity.Look[] looks = {
                new com.bubie.entity.Look(1, 3, 2, 6, 1), new com.bubie.entity.Look(4, 10, 3, 7, 7),
                new com.bubie.entity.Look(2, 4, 7, 2, 8), new com.bubie.entity.Look(0, 0, 0, 0, 0),
                new com.bubie.entity.Look(7, 5, 6, 3, 4, com.bubie.entity.Outfit.SANTA.ordinal()),
                new com.bubie.entity.Look(4, 10, 3, 7, 7, com.bubie.entity.Outfit.ELF.ordinal()),
                new com.bubie.entity.Look(3, 2, 4, 14, 5)};
        for (int i = 0; i < looks.length; i++) {
            BubieEntity d = spawn(p, -6 + i * 2, -20, 0);
            d.setOwnerUUID(null);
            d.setLook(looks[i]);
            d.setNoAi(true); // posing for the photo
        }

        // a builder raising a base from its chest (when Base Blueprint is installed)
        if (com.bubie.compat.BlueprintCompat.loaded()) {
            BlockPos chestPos = at(-9, 0, -9);
            level.setBlockAndUpdate(chestPos, Blocks.CHEST.defaultBlockState());
            if (level.getBlockEntity(chestPos) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chest) {
                for (int i = 0; i < 4; i++) chest.setItem(i, new ItemStack(Items.SPRUCE_PLANKS, 64));
            }
            BubieEntity builder = spawn(p, -14, -14, 0);
            builder.setChest(chestPos);
            ItemStack plan = BuilderShots.blueprint();
            p.setPos(cx - 14 + 0.5, g, cz - 6 + 0.5);
            com.bubie.compat.BlueprintCompat.handOver(builder, p, plan);
        }

        // station with a Bubie at home
        level.setBlockAndUpdate(at(4, 0, -6), Bubie.STATION.get().defaultBlockState());
        BubieEntity home = spawn(p, 4, -5, 0);
        home.setHome(at(4, 0, -6));
        home.setMode(Mode.STAY);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ON) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getSingleplayerServer() == null) return;
        if (index < 0) {
            mc.options.pauseOnLostFocus = false; // a recording must not stop when another window is in front
            long window = mc.getWindow().getWindow();
            GLFW.glfwShowWindow(window);
            GLFW.glfwSetWindowAttrib(window, GLFW.GLFW_FLOATING, GLFW.GLFW_TRUE); // stay visible while the shots run
            GLFW.glfwSetWindowSize(window, 1280, 720);
            GLFW.glfwSetWindowPos(window, 60, 60);
            GLFW.glfwFocusWindow(window);
            GLFW.glfwRequestWindowAttention(window);
            build();
            index = 0;
            timer = 100;
        }
        if (index >= steps.size()) return;
        if (--timer > 0) return;
        steps.get(index).action().run();
        index++;
        if (index < steps.size()) timer = steps.get(index).delay();
    }

    private static void add(int wait, Runnable r) {
        steps.add(new Step(wait, r));
    }

    /** -PhatShots: the profession hats and the Dummy's log only. */
    private static final boolean HATS_ONLY = System.getProperty("bubie.hatshots") != null;
    private static final JobType[] HAT_JOBS = {JobType.FARMER, JobType.RANCHER, JobType.MINER, JobType.BUILDER,
            JobType.LUMBERJACK, JobType.COURIER, JobType.GUARD, JobType.QUARRY};

    private static void hatScene(ServerPlayer p) {
        for (int i = 0; i < HAT_JOBS.length; i++) {
            BubieEntity b = spawn(p, i * 2, 0, 0);
            b.setJob(HAT_JOBS[i]);
            b.setMode(Mode.STAY);
            b.setNoAi(true);
        }
        BubieEntity dummy = spawn(p, 0, 6, 0);
        dummy.setJob(JobType.DUMMY);
        dummy.setMode(Mode.WORK);
        // outfits with the job hat over their own hat, and one outfit keeping its own for comparison
        for (int i = 0; i < OUTFIT_HATS.length; i++) {
            BubieEntity b = spawn(p, i * 2, 3, 0);
            b.setJob(OUTFIT_HATS[i].job());
            b.setMode(Mode.STAY);
            b.setNoAi(true);
            com.bubie.entity.Look look = new com.bubie.entity.Look(0, 0, 0, 0, 0).withOutfit(OUTFIT_HATS[i].outfit());
            b.setLook(look.withShowsJobHat(OUTFIT_HATS[i].over()));
        }
    }

    private record OutfitHat(com.bubie.entity.Outfit outfit, JobType job, boolean over) {
    }

    private static final OutfitHat[] OUTFIT_HATS = {
            new OutfitHat(com.bubie.entity.Outfit.MAID, JobType.FARMER, true),
            new OutfitHat(com.bubie.entity.Outfit.SANTA, JobType.MINER, true),
            new OutfitHat(com.bubie.entity.Outfit.ELF, JobType.LUMBERJACK, true),
            new OutfitHat(com.bubie.entity.Outfit.MAID, JobType.COURIER, false)};

    private static BubieEntity bubieAt(ServerPlayer p, int x, int z) {
        return p.serverLevel().getEntitiesOfClass(BubieEntity.class, new AABB(at(x, 0, z)).inflate(0.8)).stream().findFirst().orElse(null);
    }

    private static void hatSteps(Minecraft mc) {
        add(200, () -> server(ShotDirector::flatten));
        add(40, () -> server(ShotDirector::hatScene));
        add(20, () -> mc.options.hideGui = true);
        double mid = (HAT_JOBS.length - 1) + 0.5;
        add(20, () -> server(p -> look(p, cx + mid, g + 1.2, cz + 7.5, cx + mid, g + 0.6, cz + 0.5)));
        add(60, () -> shot("hats_row"));
        for (int i = 0; i < HAT_JOBS.length; i++) {
            int dx = i * 2;
            String name = HAT_JOBS[i].name().toLowerCase();
            // cx/cz are only known once the first step found the plains: read them when the step runs
            add(5, () -> server(p -> look(p, cx + dx + 1.4, g + 0.55, cz + 2.3, cx + dx + 0.5, g + 0.7, cz + 0.5)));
            add(25, () -> shot("hat_" + name));
        }
        // the miner's lamp at night
        add(5, () -> server(p -> cmd(p, "time set 18000")));
        add(5, () -> server(p -> look(p, cx + 4.5 + 0.9, g + 0.55, cz + 2.3, cx + 4.5, g + 0.7, cz + 0.5)));
        add(40, () -> shot("hat_miner_night"));
        add(5, () -> server(p -> cmd(p, "time set 6000")));
        // outfits wearing the job hat, then the editor's hat toggle with the Maid + straw hat
        double outfitMid = (OUTFIT_HATS.length - 1) + 0.5;
        add(5, () -> server(p -> look(p, cx + outfitMid, g + 1.0, cz + 8.0, cx + outfitMid, g + 0.6, cz + 3.5)));
        add(40, () -> shot("hats_outfits"));
        add(5, () -> mc.options.hideGui = false);
        add(10, () -> {
            if (mc.level == null) return;
            mc.level.getEntitiesOfClass(BubieEntity.class, new AABB(at(0, 0, 3)).inflate(0.8)).stream().findFirst()
                    .ifPresent(b -> {
                        LookScreen editor = new LookScreen(null, b);
                        mc.setScreen(editor);
                        editor.selectTab(1);
                    });
        });
        add(60, () -> shot("editor_hat_over_outfit"));
        add(10, () -> {
            if (mc.screen instanceof LookScreen editor) editor.setLook(new com.bubie.entity.Look(0, 0, 0, 0, 0));
        });
        add(40, () -> shot("editor_hat_hoodie"));
        add(5, () -> mc.setScreen(null));
        add(5, () -> mc.options.hideGui = true);
        // a few hits on the Dummy, then its log in the Job tab
        add(5, () -> mc.options.hideGui = false);
        add(5, () -> server(p -> {
            look(p, cx + 0.5, g, cz + 7.6, cx + 0.5, g + 0.6, cz + 6.5);
            p.getAbilities().flying = false;
            p.onUpdateAbilities();
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
        }));
        for (int i = 0; i < 6; i++) {
            add(14, () -> server(p -> {
                BubieEntity d = bubieAt(p, 0, 6);
                if (d == null) return;
                p.attack(d);
            }));
        }
        add(3, () -> shot("dummy_hit"));
        add(10, () -> server(p -> {
            BubieEntity d = bubieAt(p, 0, 6);
            if (d != null) d.hurt(p.damageSources().arrow(null, p), 6.0F);
            p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }));
        add(10, () -> server(p -> {
            BubieEntity d = bubieAt(p, 0, 6);
            if (d != null) d.interact(p, InteractionHand.MAIN_HAND);
        }));
        add(20, () -> BubieScreen.selectTab(1));
        add(20, () -> shot("menu_dummy"));
        add(5, () -> mc.setScreen(null));
        add(20, () -> LOG.info("hat shots done"));
        add(20, () -> Minecraft.getInstance().stop());
    }

    /** -PanimShots: each gesture and each job's tool swing, close up, as a run of frames (DEMO). */
    private static final boolean ANIM_ONLY = System.getProperty("bubie.animshots") != null;
    private static final com.bubie.entity.Gesture[] ANIM_GESTURES = {com.bubie.entity.Gesture.CELEBRATE,
            com.bubie.entity.Gesture.SHRUG, com.bubie.entity.Gesture.STRETCH, com.bubie.entity.Gesture.LOOK_AROUND};
    private static final JobType[] SWING_JOBS = {JobType.LUMBERJACK, JobType.MINER, JobType.DIGGER, JobType.FARMER,
            JobType.RANCHER};
    private static final int BOOT_X = 18;

    private static ItemStack swingTool(JobType job) {
        return new ItemStack(switch (job) {
            case LUMBERJACK -> Items.IRON_AXE;
            case MINER -> Items.IRON_PICKAXE;
            case DIGGER -> Items.IRON_SHOVEL;
            case FARMER -> Items.IRON_HOE;
            default -> Items.SHEARS;
        });
    }

    private static void animScene(ServerPlayer p) {
        // spectator: the camera can sit at the Bubie's eye level, half in the ground
        cmd(p, "gamemode spectator");
        for (int i = 0; i < ANIM_GESTURES.length; i++) {
            BubieEntity b = spawn(p, i * 3, 0, 0);
            b.setNoAi(true);
            b.setLook(b.getSavedLook().withJobHat(false));
        }
        for (int i = 0; i < SWING_JOBS.length; i++) {
            BubieEntity b = spawn(p, i * 3, 5, 0);
            b.setJob(SWING_JOBS[i]);
            b.setItemSlot(EquipmentSlot.MAINHAND, swingTool(SWING_JOBS[i]));
            b.setNoAi(true);
        }
    }

    /** The camera a little in front of the Bubie at (x, z), looking at its face, a bit of room above for hops. */
    private static void closeUp(ServerPlayer p, int x, int z) {
        double eye = p.getEyeHeight();
        look(p, cx + x + 1.2, g + 0.95 - eye, cz + z + 2.7, cx + x + 0.5, g + 0.6, cz + z + 0.5);
    }

    /** Three-quarters from its right, where the tool is: a swing reads better from the side. */
    private static void sideUp(ServerPlayer p, int x, int z) {
        double eye = p.getEyeHeight();
        look(p, cx + x + 0.5 - 2.3, g + 1.05 - eye, cz + z + 0.5 + 1.7, cx + x + 0.5, g + 0.6, cz + z + 0.5);
    }

    private static void frames(String name, int count, int every) {
        for (int f = 0; f < count; f++) {
            String file = String.format("anim_%s_%02d", name, f);
            add(every, () -> shot(file));
        }
    }

    private static void animSteps(Minecraft mc) {
        add(200, () -> server(ShotDirector::flatten));
        add(40, () -> server(ShotDirector::animScene));
        add(20, () -> mc.options.hideGui = true);
        for (int i = 0; i < ANIM_GESTURES.length; i++) {
            int dx = i * 3;
            com.bubie.entity.Gesture gesture = ANIM_GESTURES[i];
            add(5, () -> server(p -> closeUp(p, dx, 0)));
            add(30, () -> server(p -> {
                BubieEntity b = bubieAt(p, dx, 0);
                if (b != null) b.playGesture(gesture);
            }));
            frames(gesture.name().toLowerCase(), gesture.ticks / 2 + 3, 2);
        }
        for (int i = 0; i < SWING_JOBS.length; i++) {
            int dx = i * 3;
            String name = "swing_" + SWING_JOBS[i].name().toLowerCase();
            // first swing from the front (how you see it working), then from its right side
            add(5, () -> server(p -> closeUp(p, dx, 5)));
            add(30, () -> server(p -> {
                BubieEntity b = bubieAt(p, dx, 5);
                if (b != null) b.swing(InteractionHand.MAIN_HAND);
            }));
            frames(name, 7, 2);
            add(5, () -> server(p -> sideUp(p, dx, 5)));
            add(20, () -> server(p -> {
                BubieEntity b = bubieAt(p, dx, 5);
                if (b != null) b.swing(InteractionHand.MAIN_HAND);
            }));
            frames(name + "_b", 7, 2);
        }
        // placed on the ground: the screen powers on; then it shuts down (killed, it turns into its item)
        add(5, () -> server(p -> closeUp(p, BOOT_X, 0)));
        add(30, () -> server(p -> {
            BubieEntity b = spawn(p, BOOT_X, 0, 0);
            b.setNoAi(true);
            b.setLook(b.getSavedLook().withJobHat(false));
            b.startBoot();
        }));
        frames("boot", 20, 2);
        add(30, () -> server(p -> {
            BubieEntity b = bubieAt(p, BOOT_X, 0);
            if (b != null) b.kill();
        }));
        frames("shutdown", 12, 2);
        add(20, () -> LOG.info("anim shots done"));
        add(20, () -> Minecraft.getInstance().stop());
    }

    /** -PdjShots: the DJ scene only. */
    private static final boolean DJ_ONLY = System.getProperty("bubie.djshots") != null;

    private static void djScene(ServerPlayer p) {
        BubieEntity dj = spawn(p, 0, 0, 0);
        dj.setMode(Mode.STAY);
        dj.disc().setItem(0, new ItemStack(Items.MUSIC_DISC_PIGSTEP));
        dj.dj().toggle();
        BubieEntity friend = spawn(p, 2, 1, 150);
        friend.setLook(new com.bubie.entity.Look(4, 10, 3, 7, 7));
        friend.setMode(Mode.STAY);
    }

    private static void djSteps(Minecraft mc) {
        add(200, () -> server(ShotDirector::flatten));
        add(40, () -> server(ShotDirector::djScene));
        add(20, () -> mc.options.hideGui = true);
        add(20, () -> server(p -> look(p, cx + 1.2, g + 0.4, cz + 3.4, cx + 1.0, g + 0.55, cz + 0.5)));
        add(40, () -> shot("dj_face"));
        add(7, () -> shot("dj_face2"));
        add(5, () -> mc.options.hideGui = false);
        add(5, () -> server(p -> look(p, cx + 0.5, g + 0.6, cz + 2.4, cx + 0.5, g + 0.5, cz + 0.5)));
        add(20, () -> shot("dj_title"));
        add(5, () -> server(p -> {
            p.getAbilities().flying = false;
            p.onUpdateAbilities();
            p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            BubieEntity b = p.serverLevel().getEntitiesOfClass(BubieEntity.class, new AABB(at(0, 0, 0)).inflate(0.6)).stream().findFirst().orElse(null);
            if (b != null) b.interact(p, InteractionHand.MAIN_HAND);
        }));
        add(20, () -> BubieScreen.selectTab(3));
        add(20, () -> shot("menu_dj"));
        add(5, () -> mc.setScreen(null));
        add(20, () -> LOG.info("dj shots done"));
        add(20, () -> Minecraft.getInstance().stop());
    }

    private static void menuOnly(Minecraft mc) {
        BubieEntity[] made = new BubieEntity[3];
        add(1, () -> server(p -> {
            for (String c : List.of("gamerule doDaylightCycle false", "time set noon", "gamerule doMobSpawning false")) cmd(p, c);
            p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            BlockPos at = p.blockPosition();
            BubieEntity miner = Bubie.BUBIE_ENTITY.get().create(p.serverLevel());
            miner.moveTo(at.getX() + 2.5, at.getY(), at.getZ() + 0.5);
            miner.setOwnerUUID(p.getUUID());
            miner.setEnergy(40000);
            miner.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
            miner.setJob(JobType.MINER);
            miner.insert(new ItemStack(Items.TORCH, 23));
            p.serverLevel().addFreshEntity(miner);
            BubieEntity idle = Bubie.BUBIE_ENTITY.get().create(p.serverLevel());
            idle.moveTo(at.getX() - 2.5, at.getY(), at.getZ() + 0.5);
            idle.setOwnerUUID(p.getUUID());
            idle.setEnergy(40000);
            p.serverLevel().addFreshEntity(idle);
            BubieEntity digger = Bubie.BUBIE_ENTITY.get().create(p.serverLevel());
            digger.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 3.5);
            digger.setOwnerUUID(p.getUUID());
            digger.setEnergy(40000);
            digger.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SHOVEL));
            digger.setJob(JobType.QUARRY);
            digger.setMode(com.bubie.entity.Mode.STAY);
            p.serverLevel().addFreshEntity(digger);
            made[0] = miner;
            made[1] = idle;
            made[2] = digger;
        }));
        String[] names = {"miner", "nojob", "digger"};
        for (int k = 0; k < 3; k++) {
            int i = k;
            add(20, () -> server(p -> made[i].interact(p, InteractionHand.MAIN_HAND)));
            for (int t = 0; t < 3; t++) {
                int tab = t;
                add(5, () -> BubieScreen.selectTab(tab));
                add(15, () -> shot("ux_" + names[i] + "_" + new String[]{"status", "job", "area"}[tab]));
            }
            add(5, () -> mc.setScreen(null));
        }
        // the Miner left to stay: it only mines while it follows, and the list says so
        add(20, () -> server(p -> made[0].setMode(com.bubie.entity.Mode.STAY)));
        add(5, () -> server(p -> made[0].interact(p, InteractionHand.MAIN_HAND)));
        add(60, () -> {
        });
        add(5, () -> BubieScreen.selectTab(0));
        add(15, () -> shot("ux_miner_stay_status"));
        add(5, () -> mc.setScreen(null));
        add(20, () -> Minecraft.getInstance().stop());
    }

    private static void build() {
        Minecraft mc = Minecraft.getInstance();
        if (MENU_ONLY) {
            menuOnly(mc);
            return;
        }
        if (LOGOS) {
            add(20, () -> mc.options.hideGui = true);
            add(10, () -> mc.setScreen(new LogoScreen(LogoScreen.Kind.MOD)));
            add(30, () -> shot("logo_mod"));
            add(10, () -> mc.setScreen(new LogoScreen(LogoScreen.Kind.PACK)));
            add(30, () -> shot("logo_pack"));
            add(20, () -> Minecraft.getInstance().stop());
            return;
        }
        add(1, () -> server(p -> {
            for (String c : List.of("gamerule doDaylightCycle false", "gamerule doWeatherCycle false", "gamerule doMobSpawning false",
                    "time set 6000", "weather clear", "gamemode creative", "kill @e[type=bubie:bubie]"))
                cmd(p, c);
            var found = p.serverLevel().findClosestBiome3d(bio -> bio.is(net.minecraft.world.level.biome.Biomes.PLAINS),
                    new BlockPos(6000, 64, 6000), 6400, 32, 64);
            if (found != null) {
                cx = found.getFirst().getX();
                cz = found.getFirst().getZ();
            }
            cmd(p, "forceload add " + (cx - 48) + " " + (cz - 48) + " " + (cx + 48) + " " + (cz + 48));
            p.teleportTo(p.serverLevel(), cx, 200, cz, 0, 0);
        }));
        if (DJ_ONLY) {
            djSteps(mc);
            return;
        }
        if (HATS_ONLY) {
            hatSteps(mc);
            return;
        }
        if (ANIM_ONLY) {
            animSteps(mc);
            return;
        }
        add(200, () -> server(ShotDirector::flatten));
        add(40, () -> server(ShotDirector::scenes));
        add(20, () -> mc.options.hideGui = true);
        // portrait, close up
        add(20, () -> server(p -> look(p, cx + 0.5, g + 0.3, cz + 3.6, cx + 0.5, g + 0.55, cz + 0.5)));
        add(60, () -> shot("portrait"));
        add(5, () -> server(p -> look(p, cx + 2.6, g + 0.6, cz + 2.4, cx + 0.5, g + 0.5, cz + 0.5)));
        add(60, () -> shot("portrait_side"));
        add(5, () -> server(p -> look(p, cx + 0.5, g + 0.45, cz + 3.2, cx + 0.5, g + 0.7, cz + 0.5)));
        add(50, () -> shot("christmas"));
        // at work
        add(5, () -> server(p -> look(p, cx + 6, g + 2.5, cz + 7, cx + 11, g + 1, cz + 1)));
        add(120, () -> shot("lumberjack"));
        add(5, () -> server(p -> look(p, cx - 6, g + 5, cz + 9, cx - 13, g, cz)));
        add(120, () -> shot("farmer"));
        add(5, () -> server(p -> look(p, cx + 0.5, g + 6, cz + 9, cx + 0.5, g - 2, cz + 16)));
        add(300, () -> shot("quarry"));
        add(5, () -> server(p -> look(p, cx + 6, g + 2, cz - 3, cx + 4, g + 0.5, cz - 5.5)));
        add(40, () -> shot("station"));
        add(5, () -> server(p -> look(p, cx - 7, g + 5, cz - 5, cx - 14, g + 1, cz - 14)));
        add(60, () -> shot("builder"));
        // the menu, one shot per tab
        add(5, () -> mc.options.hideGui = false);
        add(5, () -> server(p -> {
            look(p, cx + 0.5, g, cz + 2.5, cx + 0.5, g + 0.5, cz + 0.5);
            p.getAbilities().flying = false;
            p.onUpdateAbilities();
            p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            BubieEntity b = p.serverLevel().getEntitiesOfClass(BubieEntity.class, new AABB(at(0, 0, 0)).inflate(0.5)).stream().findFirst().orElse(null);
            if (b != null) {
                b.insert(new ItemStack(Items.OAK_LOG, 37));
                b.insert(new ItemStack(Items.WHEAT_SEEDS, 12));
                b.extra().setItem(0, new ItemStack(Items.REDSTONE, 9));
                b.extra().setItem(1, new ItemStack(Bubie.CHIPS.get(com.bubie.item.ChipType.SPEED).get()));
                b.interact(p, InteractionHand.MAIN_HAND);
            }
        }));
        // the menu opens on STATUS now, so every shot picks its tab first
        add(5, () -> BubieScreen.selectTab(1)); // JOB
        add(25, () -> shot("menu_job"));
        add(5, () -> BubieScreen.selectTab(2)); // AREA
        add(10, () -> shot("menu_area"));
        add(5, () -> BubieScreen.selectTab(0)); // STATUS
        add(10, () -> shot("menu_status"));
        add(5, () -> {
            if (mc.screen != null) mc.screen.onClose();
        });
        add(5, () -> BubieScreen.selectTab(1)); // JOB
        add(5, () -> mc.setScreen(null));
        // the station's menu, with the Bubie that lives there
        add(5, () -> server(p -> {
            BlockPos st = at(4, 0, -6);
            look(p, cx + 4.5, g, cz - 3.5, cx + 4.5, g + 0.5, cz - 5.5);
            if (p.serverLevel().getBlockEntity(st) instanceof net.minecraft.world.MenuProvider provider) {
                p.openMenu(provider, buf -> buf.writeBlockPos(st));
            }
        }));
        add(40, () -> shot("menu_station"));
        add(5, () -> mc.setScreen(null));
        // the line-up
        add(10, () -> {
            mc.options.hideGui = true;
            server(p -> look(p, cx + 0.5, g + 0.9, cz - 14.5, cx + 0.5, g + 0.5, cz - 19.5));
        });
        add(60, () -> shot("lineup"));
        // night: the faces glow
        add(10, () -> {
            mc.options.hideGui = true;
            server(p -> cmd(p, "time set 18000"));
        });
        add(10, () -> server(p -> look(p, cx + 0.5, g + 0.4, cz + 3.4, cx + 0.5, g + 0.6, cz + 0.5)));
        add(80, () -> shot("night"));
        add(10, () -> server(p -> look(p, cx + 0.5, g + 0.9, cz - 14.5, cx + 0.5, g + 0.5, cz - 19.5)));
        add(60, () -> shot("lineup_night"));
        // Christmas outfits up close: Santa (ivory) and Elf (charcoal), front, side and back
        add(20, () -> {
            mc.options.hideGui = true;
            server(p -> {
                cmd(p, "time set 6000");
                BubieEntity santa = spawn(p, 30, -30, 0);
                santa.setLook(new com.bubie.entity.Look(0, 0, 0, 0, 0, com.bubie.entity.Outfit.SANTA.ordinal()));
                santa.setMode(Mode.STAY);
                santa.setNoAi(true);
                BubieEntity elf = spawn(p, 32, -30, 0);
                elf.setLook(new com.bubie.entity.Look(7, 0, 0, 0, 0, com.bubie.entity.Outfit.ELF.ordinal()));
                elf.setMode(Mode.STAY);
                elf.setNoAi(true);
            });
        });
        add(20, () -> server(p -> look(p, cx + 31.0, g + 0.2, cz - 27.6, cx + 31.0, g + 0.55, cz - 30.0)));
        add(40, () -> shot("xmas_front"));
        add(10, () -> server(p -> look(p, cx + 34.0, g + 0.2, cz - 27.4, cx + 31.0, g + 0.55, cz - 30.0)));
        add(40, () -> shot("xmas_side"));
        add(10, () -> server(p -> look(p, cx + 31.0, g + 0.2, cz - 32.4, cx + 31.0, g + 0.5, cz - 30.0)));
        add(40, () -> shot("xmas_back"));
        // the window follows the casing: pink menu, charcoal menu, charcoal outfit editor, pink editor
        add(10, () -> mc.options.hideGui = false);
        add(10, () -> server(p -> {
            if (shotBubie != null) shotBubie.setLook(new com.bubie.entity.Look(1, 9, 2, 6, 1));
        }));
        // open the menu directly on the client: the screen is the same one the server opens on interaction
        add(20, () -> {
            if (mc.player != null && shotBubie != null && mc.level.getEntity(shotBubie.getId()) instanceof BubieEntity b) {
                mc.setScreen(new BubieScreen(new com.bubie.menu.BubieMenu(0, mc.player.getInventory(), b),
                        mc.player.getInventory(), b.getDisplayName()));
            }
        });
        add(60, () -> shot("menu_pink"));
        add(10, () -> server(p -> {
            if (shotBubie != null) shotBubie.setLook(new com.bubie.entity.Look(7, 1, 0, 3, 4));
        }));
        add(40, () -> shot("menu_charcoal"));
        add(10, () -> {
            var parent = mc.screen;
            if (shotBubie != null) {
                LookScreen editor = new LookScreen(parent, shotBubie);
                mc.setScreen(editor);
                editor.selectTab(1);
                editor.setLook(new com.bubie.entity.Look(7, 5, 6, 3, 4, com.bubie.entity.Outfit.SANTA.ordinal()));
            }
        });
        add(80, () -> shot("editor_outfits"));
        add(10, () -> {
            if (mc.screen instanceof LookScreen editor) {
                editor.selectTab(0);
                editor.setLook(new com.bubie.entity.Look(1, 9, 2, 6, 1));
            }
        });
        add(60, () -> shot("editor_pink"));
        add(10, () -> {
            if (mc.screen != null) mc.screen.onClose();
        });
        add(10, () -> mc.setScreen(null));
        add(20, () -> LOG.info("shots done"));
        add(20, () -> Minecraft.getInstance().stop());
    }
}
