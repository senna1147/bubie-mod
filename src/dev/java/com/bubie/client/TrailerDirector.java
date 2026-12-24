package com.bubie.client;

import com.bubie.Bubie;
import com.bubie.entity.BubieBackpack;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.Face;
import com.bubie.entity.JobType;
import com.bubie.entity.Look;
import com.bubie.entity.Mode;
import com.bubie.entity.Outfit;
import com.bubie.entity.Personality;
import com.bubie.network.StationBubiesPayload;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * DEV ONLY (./gradlew runTrailerShaders or ./gradlew runTrailer): builds the {@link TrailerScene} 3.1.0 studio
 * and pipes every 1080p60 frame to ffmpeg at 120 BPM (1 beat = 10 ticks).
 *
 * Camera interpolation runs continuously at 60 FPS inside {@link #beforeFrame(RenderFrameEvent.Pre)} with
 * synchronized old/new positions and rotations (eliminating 20Hz stepping, ±180° yaw wrap jitter, and view bobbing).
 */
@EventBusSubscriber(modid = Bubie.MOD_ID, value = Dist.CLIENT)
public final class TrailerDirector {
    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    private static final boolean ON = Boolean.getBoolean("bubie.trailer");
    private static int cx = 3000, cz = 3000;

    private static final int FPS = 60;
    private static final double TICKS_PER_SECOND = 1.5;
    private static final double FRAME_TICKS = 20.0 / FPS;
    private static final int OVERLAP_TICKS = 5;
    private static final StringBuilder shotLog = new StringBuilder();

    private static final class Shot {
        int ticks;
        final double[] eye0, at0, eye1, at1;
        final Map<Integer, Runnable> events = new TreeMap<>();
        AABB face;
        boolean thirdPersonWalk;

        Shot(int ticks, double[] eye0, double[] at0, double[] eye1, double[] at1) {
            this.ticks = ticks;
            this.eye0 = eye0;
            this.at0 = at0;
            this.eye1 = eye1;
            this.at1 = at1;
        }

        boolean free() {
            return eye0 == null;
        }

        Shot on(int tick, Runnable action) {
            events.merge(tick, action, (a, b) -> () -> {
                a.run();
                b.run();
            });
            return this;
        }

        Shot faces(AABB box) {
            face = box;
            return this;
        }

        Shot walkThirdPerson() {
            thirdPersonWalk = true;
            return this;
        }
    }

    private static int g;
    private static int phase;
    private static int timer;
    private static int shotIndex = -1, shotTick, holdTicks;
    private static List<Shot> shots;
    private static Process ffmpeg;
    private static java.io.OutputStream video;
    private static long totalTicks;
    private static double nextFrameAt;
    private static int frames;
    private static int videoWidth, videoHeight;
    private static boolean warnedResize;
    private static int repeated;

    private TrailerDirector() {
    }

    private static double[] v(double x, double y, double z) {
        return new double[]{x, y, z};
    }

    private static Shot cam(int ticks, double[] eye0, double[] at0, double[] eye1, double[] at1) {
        return new Shot(ticks, eye0, at0, eye1, at1);
    }

    private static Shot free(int ticks) {
        return new Shot(ticks, null, null, null, null);
    }

    private static void server(Consumer<ServerPlayer> action) {
        Minecraft mc = Minecraft.getInstance();
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> action.accept(server.getPlayerList().getPlayer(mc.player.getUUID())));
    }

    private static void cmd(ServerPlayer p, String c) {
        p.server.getCommands().performPrefixedCommand(p.createCommandSourceStack().withPermission(4).withSuppressedOutput(), c);
    }

    private static AABB studio() {
        return new AABB(cx - 50, g - 20, cz - 50, cx + 50, g + 40, cz + 50);
    }

    private static BubieEntity serverByTag(ServerPlayer p, String tag) {
        for (BubieEntity b : p.serverLevel().getEntitiesOfClass(BubieEntity.class, studio())) {
            if (b.getTags().contains(tag)) return b;
        }
        return null;
    }

    private static void setFrozen(ServerPlayer p, JobType job, boolean frozen) {
        for (BubieEntity b : p.serverLevel().getEntitiesOfClass(BubieEntity.class, studio())) {
            if (b.getJob() == job) b.setNoAi(frozen);
        }
    }

    private static void thaw(JobType... jobs) {
        server(p -> {
            for (JobType job : jobs) setFrozen(p, job, false);
        });
    }

    private static void chooseSpot(ServerPlayer p) {
        var level = p.serverLevel();
        int best = Integer.MAX_VALUE, bx = cx, bz = cz;
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                int ox = 3000 + i * 500, oz = 3000 + j * 500;
                int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, wet = 0;
                for (int dx = -60; dx <= 60; dx += 20) {
                    for (int dz = -60; dz <= 60; dz += 20) {
                        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, ox + dx, oz + dz);
                        int floor = level.getHeight(Heightmap.Types.OCEAN_FLOOR, ox + dx, oz + dz);
                        if (top != floor) wet++;
                        lo = Math.min(lo, top);
                        hi = Math.max(hi, top);
                    }
                }
                int score = hi - lo + wet * 20;
                if (score < best) {
                    best = score;
                    bx = ox;
                    bz = oz;
                }
            }
        }
        cx = bx;
        cz = bz;
        LOG.info("trailer: studio at {} {} (height range score {})", cx, cz, best);
    }

    // ------------------------------------------------------------------ client screen helpers

    private static BubieEntity clientBubie(JobType job) {
        Minecraft mc = Minecraft.getInstance();
        for (BubieEntity b : mc.level.getEntitiesOfClass(BubieEntity.class, studio())) {
            if (b.getJob() == job) return b;
        }
        return null;
    }

    private static void watch(JobType job) {
        BubieEntity b = clientBubie(job);
        if (b == null) return;
        Minecraft mc = Minecraft.getInstance();
        BubieCam.watch(new StationBubiesPayload.Entry(b.getUUID(), "", 0, 0, 0, 0, 0, 0L, false, b.getId()));
        if (!(mc.screen instanceof BubieCamScreen)) mc.setScreen(new BubieCamScreen(null));
    }

    private static void openMenu() {
        Minecraft mc = Minecraft.getInstance();
        BubieEntity b = clientBubie(JobType.QUARRY);
        if (b == null) return;
        mc.setScreen(new BubieScreen(new com.bubie.menu.BubieMenu(0, mc.player.getInventory(), b), mc.player.getInventory(),
                b.getDisplayName()));
        BubieScreen.selectTab(0);
    }

    private static void showInWorld() {
        Minecraft mc = Minecraft.getInstance();
        BubieEntity b = clientBubie(JobType.QUARRY);
        if (b != null) mc.setScreen(new WorldViewScreen(b, 24));
    }

    private static void depth(int delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof WorldViewScreen view) view.mouseScrolled(0, 0, 0, delta);
    }

    private static void openLookEditor() {
        Minecraft mc = Minecraft.getInstance();
        BubieEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (BubieEntity b : mc.level.getEntitiesOfClass(BubieEntity.class, studio())) {
            double d = b.distanceToSqr(cx - 18 + 0.5, g + 1, cz + 18 + 0.5);
            if (d < bestDist) {
                best = b;
                bestDist = d;
            }
        }
        if (best != null) mc.setScreen(new LookScreen(null, best));
    }

    private static void look(Look next) {
        if (Minecraft.getInstance().screen instanceof LookScreen editor) editor.setLook(next);
    }

    private static void editorTab(int index) {
        if (Minecraft.getInstance().screen instanceof LookScreen editor) editor.selectTab(index);
    }

    private static void editorFirmware(Personality p) {
        if (Minecraft.getInstance().screen instanceof LookScreen editor) editor.setPersonality(p);
    }

    private static void snapPlayer(Player player, double x, double y, double z, float yaw, float pitch) {
        player.setPos(x, y, z);
        player.xo = x;
        player.yo = y;
        player.zo = z;
        player.xOld = x;
        player.yOld = y;
        player.zOld = z;
        player.setYRot(yaw);
        player.yRotO = yaw;
        player.setXRot(pitch);
        player.xRotO = pitch;
        player.yHeadRot = yaw;
        player.yHeadRotO = yaw;
        player.yBodyRot = yaw;
        player.yBodyRotO = yaw;
        player.setDeltaMovement(0, 0, 0);
    }

    private static void pose(double[] eye, double[] at) {
        Player player = Minecraft.getInstance().player;
        double dx = at[0] - eye[0], dy = at[1] - eye[1], dz = at[2] - eye[2];
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        snapPlayer(player, cx + eye[0], g + eye[1] - player.getEyeHeight(), cz + eye[2], yaw, pitch);
    }

    private static void closeScreen() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null) mc.screen.onClose();
    }

    private static void stopCam() {
        Minecraft mc = Minecraft.getInstance();
        BubieCam.stop();
        if (mc.screen instanceof BubieCamScreen) mc.setScreen(null);
    }

    private static long videoNanos() {
        return frames * 1_000_000_000L / FPS;
    }

    // ------------------------------------------------------------------ 3.1.0 Shot List (120 BPM · 15 Shots)

    private static void buildShots() {
        AABB porch = new AABB(cx - 23, g - 1, cz - 25, cx - 13, g + 4, cz - 16);
        AABB podium = new AABB(cx - 26, g, cz + 17, cx - 9, g + 4, cz + 25);
        AABB stage = new AABB(cx + 15, g, cz + 18, cx + 25, g + 3, cz + 25);

        List<Shot> list = new ArrayList<>();

        // Shot 0 (0:00-0:03.75 · 75t): Golden hour porch hook — eye-tracking + shift-spam wave-back!
        list.add(cam(75, v(-17.5, 2.0, -14.2), v(-17.5, 1.0, -17.5), v(-17.5, 1.55, -15.3), v(-17.5, 0.9, -17.5))
                .faces(porch)
                .on(0, () -> server(p -> {
                    cmd(p, "time set 1000");
                    cmd(p, "weather clear");
                    BubieEntity hero = serverByTag(p, TrailerScene.HERO_TAG);
                    if (hero != null) p.setPos(hero.getX(), hero.getY(), hero.getZ() + 2.2);
                }))
                .on(30, () -> server(p -> {
                    BubieEntity hero = serverByTag(p, TrailerScene.HERO_TAG);
                    if (hero != null) {
                        p.setShiftKeyDown(true);
                        hero.observeOwnerCrouch(p);
                        p.setShiftKeyDown(false);
                        hero.observeOwnerCrouch(p);
                        p.setShiftKeyDown(true);
                        hero.observeOwnerCrouch(p);
                        p.setShiftKeyDown(false);
                    }
                })));

        // Shot 1 (75t): Smooth close-up push-in — Petting (ADORE hearts) & Redstone snack facing the camera!
        list.add(cam(75, v(-16.5, 1.4, -15.2), v(-17.5, 0.85, -17.5), v(-17.1, 1.28, -15.7), v(-17.5, 0.85, -17.5))
                .on(0, () -> server(p -> {
                    BubieEntity hero = serverByTag(p, TrailerScene.HERO_TAG);
                    if (hero != null) {
                        p.setPos(hero.getX() + 0.6, hero.getY(), hero.getZ() + 2.2);
                        hero.setNoAi(true);
                        hero.setYRot(-20F);
                        hero.setYHeadRot(-20F);
                        hero.yBodyRot = -20F;
                    }
                }))
                .on(10, () -> server(p -> {
                    BubieEntity hero = serverByTag(p, TrailerScene.HERO_TAG);
                    if (hero != null) hero.pet(p);
                }))
                .on(42, () -> server(p -> {
                    BubieEntity hero = serverByTag(p, TrailerScene.HERO_TAG);
                    if (hero != null) {
                        hero.setEnergy(24000);
                        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.REDSTONE, 4));
                        hero.interact(p, InteractionHand.MAIN_HAND);
                        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    }
                }))
                .on(74, () -> server(p -> {
                    BubieEntity hero = serverByTag(p, TrailerScene.HERO_TAG);
                    if (hero != null) hero.setNoAi(false);
                })));

        // Shot 2 (120t): Edit my Bubie live — theme shift, 4 3D outfits (Maid/Wizard/Astro/Cat) & Firmware!
        list.add(free(120)
                .on(0, () -> {
                    thaw(JobType.QUARRY);
                    pose(v(-18, 3.4, 12), v(-18, 2.0, 22));
                    openLookEditor();
                })
                .on(16, () -> look(new Look(1, 0, 2, 1, 1)))
                .on(30, () -> {
                    editorTab(1);
                    look(new Look(1, 0, 2, 1, 1, Outfit.MAID.ordinal()));
                })
                .on(46, () -> look(new Look(7, 4, 7, 1, 1, Outfit.WIZARD.ordinal())))
                .on(62, () -> look(new Look(3, 1, 3, 1, 1, Outfit.ASTRO.ordinal())))
                .on(78, () -> look(new Look(0, 0, 0, 1, 1, Outfit.CAT.ordinal())))
                .on(94, () -> {
                    editorTab(2);
                    editorFirmware(Personality.SHY);
                })
                .on(119, TrailerDirector::closeScreen));

        // Shot 3 (80t): Lumberjack chopping oak tree & replanting (framed for 9:16)!
        list.add(cam(80, v(7.5, 3.0, -14.0), v(13.5, 2.0, -20.5), v(10.0, 2.4, -16.0), v(14.0, 1.8, -21.5))
                .on(0, () -> thaw(JobType.LUMBERJACK)));

        // Shot 4 (80t): Farmer harvesting golden wheat & carrots & replanting (centered for 9:16)!
        list.add(cam(80, v(-14.0, 4.8, 5.2), v(-19.5, 0.8, 0.0), v(-15.5, 3.6, 3.8), v(-20.0, 0.8, -0.3))
                .on(0, () -> thaw(JobType.FARMER)));

        // Shot 5 (95t): Polished Bubie Menu + Show in World 3D depth scroll!
        list.add(free(95)
                .on(0, () -> {
                    thaw(JobType.BUILDER);
                    pose(v(11.5, 3.8, 8.0), v(17.0, -2.5, 3.0));
                    openMenu();
                })
                .on(22, TrailerDirector::showInWorld)
                .on(50, () -> depth(1)).on(56, () -> depth(1)).on(62, () -> depth(1))
                .on(68, () -> depth(1))
                .on(94, TrailerDirector::closeScreen));

        // Shot 6 (75t): Quarry carving spiral staircase into stone!
        list.add(cam(75, v(11.5, 5.4, 8.8), v(17.0, -2.2, 3.0), v(21.0, 4.6, 8.2), v(17.0, -2.8, 3.0))
                .on(0, () -> {
                    OrbitCamera.stop();
                    closeScreen();
                }));

        // Shot 7 & 8 (2 x 35t): Smooth Bubie Cam 3.0 POV (Quarry -> Lumberjack with full HUD visible!)
        list.add(free(35).on(0, () -> watch(JobType.QUARRY)));
        list.add(free(35).on(0, () -> watch(JobType.LUMBERJACK)));

        // Shot 9 (65t): "Carry your Bubie!" — 3rd-person walk down the snowy Christmas trail toward the lit tree!
        list.add(cam(65, v(-3.5, 0.2, -12.0), v(-3.5, 1.2, -23.5), v(-3.5, 0.2, -17.5), v(-3.5, 1.2, -23.5))
                .walkThirdPerson()
                .on(0, () -> {
                    stopCam();
                    Minecraft mc = Minecraft.getInstance();
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    server(p -> {
                        cmd(p, "time set 13500");
                        p.getAbilities().flying = false;
                        p.setNoGravity(true);
                        p.onUpdateAbilities();
                        BubieEntity buddy = serverByTag(p, TrailerScene.BACKPACK_TAG);
                        if (buddy != null) {
                            p.setPos(buddy.getX(), buddy.getY(), buddy.getZ());
                            BubieBackpack.pickUp(p, buddy);
                        }
                    });
                })
                .on(64, () -> {
                    Minecraft.getInstance().options.setCameraType(CameraType.FIRST_PERSON);
                    server(p -> {
                        p.setNoGravity(false);
                        p.getAbilities().flying = true;
                        p.onUpdateAbilities();
                        p.setData(BubieBackpack.ATTACHMENT, new CompoundTag());
                        BubieBackpack.syncToAll(p, Face.IDLE);
                    });
                }));

        // Shot 10 (48t): Rain shield + lightning CRT static glitch!
        list.add(cam(48, v(-17.0, 1.75, -14.8), v(-17.5, 0.9, -17.5), v(-17.3, 1.5, -15.3), v(-17.5, 0.9, -17.5))
                .faces(porch)
                .on(0, () -> server(p -> {
                    cmd(p, "weather thunder");
                    cmd(p, "time set 6000");
                }))
                .on(20, () -> server(p -> {
                    BubieEntity hero = serverByTag(p, TrailerScene.HERO_TAG);
                    if (hero != null) {
                        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(p.serverLevel());
                        if (bolt != null) {
                            bolt.setVisualOnly(true);
                            bolt.moveTo(hero.getX() + 3.2, hero.getY(), hero.getZ() - 1.5);
                            p.serverLevel().addFreshEntity(bolt);
                        }
                    }
                })));

        // Shot 11 (60t): Cozy Campfire (COZY warming hands) + two Bubies chatting at dusk!
        list.add(cam(60, v(-3.2, 2.35, 11.0), v(-3.5, 0.9, 4.8), v(-3.5, 1.95, 9.2), v(-3.5, 0.9, 4.5))
                .on(0, () -> server(p -> {
                    cmd(p, "weather clear");
                    cmd(p, "time set 14500");
                }))
                .on(6, () -> server(p -> {
                    BubieEntity a = serverByTag(p, TrailerScene.CHAT_A_TAG);
                    BubieEntity b = serverByTag(p, TrailerScene.CHAT_B_TAG);
                    if (a != null && b != null) a.startChatWith(b);
                })));

        // Shot 12 (105t): Twilight Podium — all 6 3D Outfits + Charging Station! (Banner plays here!)
        list.add(cam(105, v(-23.0, 3.3, 14.5), v(-17.5, 2.0, 22.0), v(-12.5, 3.1, 15.0), v(-17.5, 2.0, 22.0))
                .faces(podium)
                .on(0, () -> server(p -> {
                    cmd(p, "time set 13500");
                    BubieEntity ch = serverByTag(p, TrailerScene.CHARGER_TAG);
                    if (ch != null) ch.setEnergy(16000);
                })));

        // Shot 13 (100t, NO BANNER!): Bubie DJ front-and-center with glowing 3D cyan headphones + 5 costumed dancers!
        list.add(cam(100, v(23.2, 2.4, 15.2), v(20.0, 1.2, 20.5), v(16.8, 2.1, 15.5), v(20.0, 1.2, 21.0))
                .faces(stage)
                .on(0, () -> server(p -> {
                    cmd(p, "time set 13500");
                    BubieEntity dj = serverByTag(p, TrailerScene.DJ_TAG);
                    if (dj != null) {
                        dj.disc().setItem(0, new ItemStack(Items.MUSIC_DISC_PIGSTEP));
                        dj.dj().toggle();
                    }
                })));

        // Shot 14 (70t, NO BANNER!): Grand aerial pull-back over the lit studio (no dark empty grass!)
        list.add(cam(70, v(18.0, 6.5, 12.0), v(12.0, 1.2, 16.0), v(-16.0, 20.0, -22.0), v(0.0, 0.5, 2.0)));

        for (int i = 0; i < list.size() - 1; i++) list.get(i).ticks += OVERLAP_TICKS;
        shots = list;
    }

    // ------------------------------------------------------------------ lifecycle & 60 FPS camera driving

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ON) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getSingleplayerServer() == null) return;
        if (phase == 0) {
            mc.options.pauseOnLostFocus = false;
            mc.options.hideGui = true;
            mc.options.bobView().set(false);
            mc.options.enableVsync().set(false);
            mc.options.guiScale().set(1);
            mc.options.fov().set(70);
            long win = mc.getWindow().getWindow();
            GLFW.glfwSetWindowAttrib(win, GLFW.GLFW_RESIZABLE, GLFW.GLFW_FALSE);
            GLFW.glfwSetWindowSize(win, 608, 1080);
            GLFW.glfwShowWindow(win);
            floatWindowIfHyprland(608, 1080);
            timer = 120;
            phase = 1;
        }
        if (phase < 4 && --timer > 0) return;
        switch (phase) {
            case 1 -> {
                server(p -> {
                    p.setGameMode(GameType.CREATIVE);
                    p.getAbilities().flying = true;
                    p.getAbilities().invulnerable = true;
                    p.onUpdateAbilities();
                    chooseSpot(p);
                    int y = p.serverLevel().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz);
                    p.teleportTo(p.serverLevel(), cx + 0.5, y + 10, cz + 0.5, 0, 0);
                });
                timer = 100;
                phase = 2;
            }
            case 2 -> {
                server(p -> {
                    cmd(p, "gamerule doDaylightCycle false");
                    cmd(p, "gamerule doWeatherCycle false");
                    cmd(p, "gamerule doMobSpawning false");
                    cmd(p, "gamerule announceAdvancements false");
                    cmd(p, "advancement grant @s everything");
                    cmd(p, "difficulty easy");
                    cmd(p, "time set 1000");
                    cmd(p, "weather clear");
                    g = p.serverLevel().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz);
                    p.teleportTo(p.serverLevel(), cx + 0.5, g, cz + 0.5, 0, 0);
                    TrailerScene.build(p);
                    for (JobType job : JobType.values()) setFrozen(p, job, true);
                });
                timer = 160;
                phase = 3;
            }
            case 3 -> {
                buildShots();
                startRecording();
                timer = 12;
                phase = 31;
            }
            case 31 -> {
                if (--timer > 0) return;
                OrbitCamera.clock = TrailerDirector::videoNanos;
                totalTicks = 0;
                nextFrameAt = 0;
                LOG.info("TRAILER START");
                phase = 4;
            }
            case 4 -> advanceTick(mc);
            case 5 -> {
                totalTicks++;
                if (--holdTicks <= 0) {
                    finishRecording();
                    mc.stop();
                }
            }
            default -> {
            }
        }
    }

    private static void advanceTick(Minecraft mc) {
        if (shotIndex < 0 || shotTick >= shots.get(shotIndex).ticks) {
            shotIndex++;
            shotTick = 0;
            if (shotIndex >= shots.size()) {
                LOG.info("TRAILER END");
                phase = 5;
                holdTicks = 10;
                return;
            }
        }
        Shot s = shots.get(shotIndex);
        if (shotTick == 0) shotLog.append(frames).append('\n');
        Runnable event = s.events.get(shotTick);
        if (event != null) event.run();
        if (!s.free()) {
            double t = (shotTick + 0.5) / (double) s.ticks;
            double ex = lerp(s.eye0[0], s.eye1[0], t), ey = lerp(s.eye0[1], s.eye1[1], t), ez = lerp(s.eye0[2], s.eye1[2], t);
            if (s.thirdPersonWalk && shotTick % 5 == 0) {
                final double sx = cx + ex, sy = g + ey, sz = cz + ez;
                server(p -> p.setPos(sx, sy, sz));
            }
            if (s.face != null && shotTick == 0) {
                faceCamera(s.face, cx + (s.eye0[0] + s.eye1[0]) * 0.5, cz + (s.eye0[2] + s.eye1[2]) * 0.5);
            }
            if ((shotIndex == 0 || shotIndex == 1 || shotIndex == 9 || shotIndex == 11 || shotIndex == 12 || shotIndex == 13)
                    && shotTick % 2 == 0) {
                final double fx = cx + lerp(s.at0[0], s.at1[0], t);
                final double fy = g + lerp(s.at0[1], s.at1[1], t) + 2.5;
                final double fz = cz + lerp(s.at0[2], s.at1[2], t);
                server(p -> p.serverLevel().sendParticles(ParticleTypes.SNOWFLAKE, fx, fy, fz, 10, 4.5, 2.0, 4.5, 0.02));
            }
        }
        shotTick++;
        totalTicks++;
    }

    /** Continuous 60-FPS gimbal camera placement before each frame is rendered (zero tick stepping, zero ±180° wrap). */
    @SubscribeEvent
    static void beforeFrame(RenderFrameEvent.Pre event) {
        if (!ON || phase != 4 || shots == null || shotIndex < 0 || shotIndex >= shots.size()) return;
        Shot s = shots.get(shotIndex);
        if (s.free()) return;
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null) return;
        double partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
        double t = Mth.clamp((Math.max(0, shotTick - 1) + partial) / (double) s.ticks, 0.0, 1.0);
        double ex = lerp(s.eye0[0], s.eye1[0], t), ey = lerp(s.eye0[1], s.eye1[1], t), ez = lerp(s.eye0[2], s.eye1[2], t);
        double ax = lerp(s.at0[0], s.at1[0], t), ay = lerp(s.at0[1], s.at1[1], t), az = lerp(s.at0[2], s.at1[2], t);
        double dx = ax - ex, dy = ay - ey, dz = az - ez;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = s.thirdPersonWalk ? 8.0F : (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        double py = s.thirdPersonWalk ? g + ey : g + ey - player.getEyeHeight();
        snapPlayer(player, cx + ex, py, cz + ez, yaw, pitch);
        if (s.thirdPersonWalk) {
            player.walkAnimation.setSpeed(0.45F);
        }
    }

    private static void faceCamera(AABB box, double x, double z) {
        server(p -> {
            for (BubieEntity b : p.serverLevel().getEntitiesOfClass(BubieEntity.class, box)) {
                if (b.getMode() != Mode.STAY) continue;
                float yaw = (float) (Math.atan2(z - b.getZ(), x - b.getX()) * 180.0 / Math.PI) - 90.0F;
                b.setYRot(yaw);
                b.setYHeadRot(yaw);
                b.yBodyRot = yaw;
            }
        });
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    private static void floatWindowIfHyprland(int w, int h) {
        if (System.getenv("HYPRLAND_INSTANCE_SIGNATURE") == null) return;
        try {
            long pid = ProcessHandle.current().pid();
            String batch = String.format(
                    "dispatch setfloating pid:%d; dispatch resizewindowpixel exact %d %d,pid:%d; dispatch centerwindow",
                    pid, w, h, pid);
            new ProcessBuilder("hyprctl", "--batch", batch).start();
        } catch (Exception e) {
            LOG.warn("could not float window via hyprctl", e);
        }
    }

    // ------------------------------------------------------------------ ffmpeg recording

    private static void startRecording() {
        Minecraft mc = Minecraft.getInstance();
        videoWidth = mc.getMainRenderTarget().width;
        videoHeight = mc.getMainRenderTarget().height;
        try {
            java.nio.file.Files.createDirectories(java.nio.file.Path.of("trailer"));
            ffmpeg = new ProcessBuilder("ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgba",
                    "-s", videoWidth + "x" + videoHeight,
                    "-r", String.valueOf(FPS), "-i", "-",
                    "-vf", "scale=608:1080:force_original_aspect_ratio=increase,crop=608:1080",
                    "-c:v", "libx264", "-preset", "medium", "-crf", "15", "-pix_fmt", "yuv420p", "-movflags", "+faststart",
                    "trailer/bubie-trailer.mp4").redirectError(ProcessBuilder.Redirect.INHERIT).start();
            video = new java.io.BufferedOutputStream(ffmpeg.getOutputStream(), 1 << 20);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("ffmpeg is needed to record the trailer", e);
        }
        server(p -> cmd(p, "tick rate " + TICKS_PER_SECOND));
    }

    private static void finishRecording() {
        try {
            server(p -> cmd(p, "tick rate 20"));
            video.close();
            java.nio.file.Files.writeString(java.nio.file.Path.of("trailer/shots.txt"), shotLog + String.valueOf(frames) + "\n");
            ffmpeg.waitFor();
            LOG.info("TRAILER FILE {} frames, {} repeated because the render was slow", frames, repeated);
        } catch (Exception e) {
            LOG.error("could not finish the video", e);
        }
    }

    @SubscribeEvent
    static void capture(RenderFrameEvent.Post event) {
        if (!ON || video == null || phase < 4) return;
        Minecraft mc = Minecraft.getInstance();
        double now = totalTicks + mc.getTimer().getGameTimeDeltaPartialTick(false);
        if (now < nextFrameAt) return;
        try (com.mojang.blaze3d.platform.NativeImage image = net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            int[] pixels = image.getPixelsRGBA();
            if (image.getWidth() != videoWidth || image.getHeight() != videoHeight) {
                if (!warnedResize) {
                    LOG.warn("TRAILER window resized to {}x{} (recording {}x{}): scaling frames", image.getWidth(),
                            image.getHeight(), videoWidth, videoHeight);
                    warnedResize = true;
                }
                int[] scaled = new int[videoWidth * videoHeight];
                for (int y = 0; y < videoHeight; y++) {
                    int sy = y * image.getHeight() / videoHeight;
                    for (int x = 0; x < videoWidth; x++) {
                        scaled[y * videoWidth + x] = pixels[sy * image.getWidth() + x * image.getWidth() / videoWidth];
                    }
                }
                pixels = scaled;
            }
            java.nio.ByteBuffer bytes = java.nio.ByteBuffer.allocate(pixels.length * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            bytes.asIntBuffer().put(pixels);
            boolean first = true;
            while (nextFrameAt <= now) {
                video.write(bytes.array());
                nextFrameAt += FRAME_TICKS;
                frames++;
                if (!first) repeated++;
                first = false;
            }
        } catch (java.io.IOException e) {
            LOG.error("could not write a frame", e);
            video = null;
        }
    }
}
