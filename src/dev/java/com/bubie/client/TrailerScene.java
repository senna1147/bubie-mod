package com.bubie.client;

import com.bubie.Bubie;
import com.bubie.compat.BlueprintCompat;
import com.bubie.compat.BlueprintDemo;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.JobType;
import com.bubie.entity.Look;
import com.bubie.entity.Mode;
import com.bubie.entity.Outfit;
import com.bubie.entity.Personality;
import com.bubie.entity.WorkArea;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * DEV ONLY: builds the clean 81x81 recording studio for the Bubie 3.0.0 trailer:
 * porch hero, lumberjack forest, golden wheat/carrot farm, quarry spiral pit (+ optional builder),
 * cave trail with Creeper for the backpack companion shot, cozy campfire & chatting lounge,
 * night podium with all 6 3D outfits + charging Station, and the DJ stage with 5 costumed dancers.
 */
public final class TrailerScene {
    public static final int RADIUS = 40;
    public static final String TAG = "bubie_trailer";
    public static final String HERO_TAG = "trailer_hero";
    public static final String EDITOR_TAG = "trailer_editor";
    public static final String BACKPACK_TAG = "trailer_backpack";
    public static final String CHAT_A_TAG = "trailer_chat_a";
    public static final String CHAT_B_TAG = "trailer_chat_b";
    public static final String DJ_TAG = "trailer_dj";
    public static final String CHARGER_TAG = "trailer_charger";

    private TrailerScene() {
    }

    public static int build(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, player.getBlockX(), player.getBlockZ());
        BlockPos origin = new BlockPos(player.getBlockX(), ground, player.getBlockZ());
        flatten(level, origin);
        border(level, origin, player);
        UUID owner = player.getUUID();
        porch(level, origin.offset(-22, 0, -24), owner);
        lumber(level, origin.offset(10, 0, -26), player, owner);
        farm(level, origin.offset(-25, 0, -4), owner);
        quarryAndBuilder(level, origin.offset(12, 0, 0), player, owner);
        winterTrail(level, origin.offset(-4, 0, -24), owner);
        campfireLounge(level, origin.offset(-4, 0, 4), owner);
        nightPodium(level, origin.offset(-25, 0, 18), owner);
        djStage(level, origin.offset(16, 0, 18), owner);
        christmasTree(level, origin.offset(-11, 0, -23));
        christmasTree(level, origin.offset(3, 0, 6));
        winterize(level, origin);
        return ground;
    }

    // ------------------------------------------------------------------ helpers

    private static void set(ServerLevel level, BlockPos origin, int x, int y, int z, Block block) {
        level.setBlock(origin.offset(x, y, z), block.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    private static void cmd(ServerPlayer p, String c) {
        p.server.getCommands().performPrefixedCommand(
                p.createCommandSourceStack().withPermission(4).withSuppressedOutput(), c);
    }

    private static BlockPos chest(ServerLevel level, BlockPos origin, int x, int z, ItemStack... contents) {
        BlockPos pos = origin.offset(x, 0, z);
        level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
        if (level.getBlockEntity(pos) instanceof ChestBlockEntity chest) {
            for (int i = 0; i < contents.length; i++) chest.setItem(i, contents[i]);
        }
        return pos;
    }

    private static BubieEntity bubie(ServerLevel level, BlockPos origin, double x, double y, double z, float yaw,
                                     JobType job, ItemStack tool, Look look, Mode mode, @Nullable UUID owner) {
        BubieEntity b = Bubie.BUBIE_ENTITY.get().create(level);
        b.moveTo(origin.getX() + x + 0.5, origin.getY() + y, origin.getZ() + z + 0.5, yaw, 0F);
        if (owner != null) b.setOwnerUUID(owner);
        b.setEnergy(40000);
        b.addTag(TAG);
        if (!tool.isEmpty()) b.setItemSlot(EquipmentSlot.MAINHAND, tool);
        b.setJob(job);
        b.setLook(look);
        b.setMode(mode);
        level.addFreshEntity(b);
        return b;
    }

    private static void flatten(ServerLevel level, BlockPos origin) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = -RADIUS; x <= RADIUS; x++) {
            for (int z = -RADIUS; z <= RADIUS; z++) {
                for (int y = -10; y <= 26; y++) {
                    m.set(origin.getX() + x, origin.getY() + y, origin.getZ() + z);
                    Block block = y >= 0 ? Blocks.AIR : y == -1 ? Blocks.GRASS_BLOCK : y >= -3 ? Blocks.DIRT : Blocks.STONE;
                    if (!level.getBlockState(m).is(block)) {
                        level.setBlock(m, block.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
        AABB box = new AABB(origin).inflate(RADIUS + 4, 28, RADIUS + 4);
        for (Entity e : level.getEntities(null, box)) {
            if (!(e instanceof Player)) e.discard();
        }
    }

    private static void border(ServerLevel level, BlockPos origin, ServerPlayer p) {
        int r = RADIUS - 3;
        for (int i = -r; i <= r; i += 8) {
            placeSpruce(p, origin.offset(i, 0, -r));
            placeSpruce(p, origin.offset(i, 0, r));
            placeSpruce(p, origin.offset(-r, 0, i));
            placeSpruce(p, origin.offset(r, 0, i));
        }
    }

    private static void placeSpruce(ServerPlayer p, BlockPos pos) {
        cmd(p, "place feature minecraft:spruce " + pos.getX() + " " + pos.getY() + " " + pos.getZ());
    }

    private static void placeTree(ServerPlayer p, BlockPos pos, boolean birch) {
        cmd(p, "place feature " + (birch ? "minecraft:spruce" : "minecraft:oak") + " " + pos.getX() + " " + pos.getY() + " " + pos.getZ());
    }

    private static void christmasTree(ServerLevel level, BlockPos base) {
        for (int y = 0; y <= 6; y++) level.setBlock(base.above(y), Blocks.SPRUCE_LOG.defaultBlockState(), Block.UPDATE_CLIENTS);
        BlockState leaves = Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1).setValue(LeavesBlock.PERSISTENT, true);
        int[] radii = {0, 2, 2, 1, 1, 1, 0};
        for (int y = 1; y <= 6; y++) {
            int r = radii[y];
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx == 0 && dz == 0 && y < 6) continue;
                    if (Math.abs(dx) + Math.abs(dz) > r + 1) continue;
                    BlockPos lp = base.offset(dx, y, dz);
                    boolean ornament = (y == 2 || y == 4) && Math.abs(dx) == r && Math.abs(dz) == 0;
                    Block b = ornament ? ((dx > 0) ? Blocks.RED_CONCRETE : Blocks.GOLD_BLOCK) : null;
                    level.setBlock(lp, b != null ? b.defaultBlockState() : leaves, Block.UPDATE_CLIENTS);
                    if (y == 1 && Math.abs(dx) == r && Math.abs(dz) == r) {
                        level.setBlock(lp.above(), Blocks.LANTERN.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
        level.setBlock(base.above(7), Blocks.GLOWSTONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        // Presents under the tree
        level.setBlock(base.offset(-1, 0, 1), Blocks.RED_CONCRETE.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(base.offset(1, 0, 1), Blocks.GREEN_CONCRETE.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(base.offset(1, 0, -1), Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    private static void winterize(ServerLevel level, BlockPos origin) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = -RADIUS; x <= RADIUS; x++) {
            for (int z = -RADIUS; z <= RADIUS; z++) {
                // Skip quarry pit area so the spiral dig stays clean
                if (x >= 12 && x <= 21 && z >= 0 && z <= 7) continue;
                m.set(origin.getX() + x, origin.getY(), origin.getZ() + z);
                BlockState below = level.getBlockState(m.below());
                if (level.getBlockState(m).isAir() && below.is(Blocks.GRASS_BLOCK)) {
                    level.setBlock(m, Blocks.SNOW.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    // ------------------------------------------------------------------ Set 1: Porch + Hero

    private static void porch(ServerLevel level, BlockPos origin, UUID owner) {
        for (int x = 0; x <= 8; x++) {
            for (int z = 0; z <= 4; z++) set(level, origin, x, 0, z, Blocks.OAK_PLANKS);
        }
        for (int x = 0; x <= 8; x++) {
            for (int y = 1; y <= 3; y++) {
                Block b = (x == 0 || x == 8) ? Blocks.OAK_LOG : (y == 2 && (x == 2 || x == 6)) ? Blocks.GLASS_PANE : Blocks.SPRUCE_PLANKS;
                set(level, origin, x, y, 0, b);
            }
        }
        for (int y = 1; y <= 3; y++) {
            set(level, origin, 0, y, 4, Blocks.OAK_LOG);
            set(level, origin, 8, y, 4, Blocks.OAK_LOG);
        }
        for (int x = 0; x <= 8; x++) {
            for (int z = 0; z <= 4; z++) set(level, origin, x, 4, z, Blocks.SPRUCE_SLAB);
        }
        set(level, origin, 1, 1, 4, Blocks.LANTERN);
        set(level, origin, 7, 1, 4, Blocks.LANTERN);
        set(level, origin, 2, 1, 4, Blocks.POTTED_POPPY);
        set(level, origin, 6, 1, 4, Blocks.POTTED_DANDELION);
        set(level, origin, 4, 1, 1, Bubie.STATION.get());
        // Hero Bubie out in front of the porch (open sky above so rain/lightning hits it cleanly in Shot 9a!)
        BubieEntity hero = bubie(level, origin, 4, 0, 6, 0F, JobType.NONE, ItemStack.EMPTY, Look.DEFAULT, Mode.STAY, owner);
        hero.setPersonality(Personality.ENERGETIC);
        hero.addTag(HERO_TAG);
        // Two festive companions on the porch deck behind the hero
        bubie(level, origin, 2, 1, 2, 0F, JobType.NONE, ItemStack.EMPTY,
                new Look(0, 5, 0, 1, 1, Outfit.SANTA.ordinal()), Mode.STAY, owner);
        bubie(level, origin, 6, 1, 2, 0F, JobType.NONE, ItemStack.EMPTY,
                new Look(0, 6, 1, 1, 1, Outfit.ELF.ordinal()), Mode.STAY, owner);
        // Presents beside the porch
        set(level, origin, -1, 0, 4, Blocks.RED_CONCRETE);
        set(level, origin, -1, 0, 5, Blocks.GOLD_BLOCK);
        set(level, origin, 9, 0, 4, Blocks.GREEN_CONCRETE);
    }

    // ------------------------------------------------------------------ Set 2: Lumberjack Forest

    private static void lumber(ServerLevel level, BlockPos origin, ServerPlayer p, UUID owner) {
        BlockPos chestPos = chest(level, origin, 0, 7);
        set(level, origin, 0, 0, 5, Blocks.OAK_FENCE);
        set(level, origin, 0, 1, 5, Blocks.LANTERN);
        int[][] trees = {{4, 3}, {9, 2}, {6, 8}, {12, 6}, {10, 11}};
        for (int i = 0; i < trees.length; i++) {
            BlockPos base = origin.offset(trees[i][0], 0, trees[i][1]);
            placeTree(p, base, i % 2 == 1);
            // fallback mini-oak if feature placement skipped
            if (level.getBlockState(base).isAir()) {
                for (int y = 0; y < 5; y++) level.setBlock(base.above(y), Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_CLIENTS);
                BlockState leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1);
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        for (int y = 3; y <= 5; y++) {
                            BlockPos lp = base.offset(dx, y, dz);
                            if (level.getBlockState(lp).isAir()) level.setBlock(lp, leaves, Block.UPDATE_CLIENTS);
                        }
                    }
                }
            }
        }
        BubieEntity b = bubie(level, origin, 2, 0, 7, 0F, JobType.LUMBERJACK, new ItemStack(Items.DIAMOND_AXE),
                Look.DEFAULT, Mode.WORK, owner);
        b.setArea(WorkArea.of(origin.offset(2, 0, 0), origin.offset(15, 12, 13)));
        b.setChest(chestPos);
        b.insert(new ItemStack(Items.OAK_SAPLING, 16));
        b.insert(new ItemStack(Items.BIRCH_SAPLING, 16));
    }

    // ------------------------------------------------------------------ Set 3: Golden Wheat & Carrot Farm (Farmer!)

    private static void farm(ServerLevel level, BlockPos origin, UUID owner) {
        // Fence perimeter around x=0..10, z=0..8, with opening on east side (x=10, z=4)
        for (int x = 0; x <= 10; x++) {
            for (int z = 0; z <= 8; z++) {
                boolean edge = x == 0 || x == 10 || z == 0 || z == 8;
                if (edge) {
                    if (x == 10 && (z == 3 || z == 4 || z == 5)) continue;
                    boolean corner = (x == 0 || x == 10) && (z == 0 || z == 8);
                    set(level, origin, x, 0, z, corner ? Blocks.OAK_LOG : Blocks.OAK_FENCE);
                    if (corner) set(level, origin, x, 1, z, Blocks.LANTERN);
                    continue;
                }
                if (x == 5) {
                    set(level, origin, x, -1, z, Blocks.WATER);
                    if (z == 1 || z == 7) set(level, origin, x, 0, z, Blocks.OAK_SLAB);
                    continue;
                }
                level.setBlock(origin.offset(x, -1, z),
                        Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7), Block.UPDATE_CLIENTS);
                CropBlock crop = (CropBlock) (z <= 4 ? Blocks.WHEAT : Blocks.CARROTS);
                level.setBlock(origin.offset(x, 0, z), crop.getStateForAge(crop.getMaxAge()), Block.UPDATE_CLIENTS);
            }
        }
        // Cozy hay bales + chest just outside the east opening
        set(level, origin, 12, 0, 2, Blocks.HAY_BLOCK);
        set(level, origin, 13, 0, 2, Blocks.HAY_BLOCK);
        set(level, origin, 12, 1, 2, Blocks.HAY_BLOCK);
        BlockPos chestPos = chest(level, origin, 12, 4);
        BubieEntity farmer = bubie(level, origin, 8, 0, 4, 90F, JobType.FARMER, new ItemStack(Items.DIAMOND_HOE),
                Look.DEFAULT, Mode.WORK, owner);
        farmer.setArea(WorkArea.of(origin.offset(1, -1, 1), origin.offset(9, 1, 7)));
        farmer.setChest(chestPos);
        farmer.insert(new ItemStack(Items.WHEAT_SEEDS, 32));
        farmer.insert(new ItemStack(Items.CARROT, 32));
    }

    // ------------------------------------------------------------------ Set 4: Quarry Spiral Pit + Optional Builder

    private static void quarryAndBuilder(ServerLevel level, BlockPos origin, ServerPlayer owner, UUID id) {
        BlockPos chestPos = chest(level, origin, 0, 3);
        BubieEntity quarry = bubie(level, origin, 1, 0, 3, 0F, JobType.QUARRY, new ItemStack(Items.DIAMOND_SHOVEL),
                Look.DEFAULT, Mode.WORK, id);
        quarry.setArea(WorkArea.of(origin.offset(2, -6, 0), origin.offset(8, 0, 6)));
        quarry.insert(new ItemStack(Items.DIAMOND_PICKAXE));
        quarry.insert(new ItemStack(Items.TORCH, 16));
        quarry.setChest(chestPos);

        if (!BlueprintCompat.loaded()) return;
        BlockPos builderChest = chest(level, origin, 12, 8,
                new ItemStack(Items.SPRUCE_PLANKS, 64), new ItemStack(Items.SPRUCE_PLANKS, 64),
                new ItemStack(Items.SPRUCE_PLANKS, 64), new ItemStack(Items.SPRUCE_PLANKS, 64));
        BubieEntity builder = bubie(level, origin, 14, 0, 4, 0F, JobType.NONE, ItemStack.EMPTY, Look.DEFAULT, Mode.WORK, id);
        builder.setChest(builderChest);
        double px = owner.getX(), py = owner.getY(), pz = owner.getZ();
        owner.teleportTo(origin.getX() + 14.5, origin.getY(), origin.getZ() + 8.5);
        BlueprintCompat.handOver(builder, owner, BlueprintDemo.blueprint());
        owner.teleportTo(px, py, pz);
    }

    // ------------------------------------------------------------------ Set 5: Snowy Christmas Trail + Backpack Companion

    private static void winterTrail(ServerLevel level, BlockPos origin, UUID owner) {
        // Cozy spruce & snow path leading north toward a decorated Christmas tree (z: 13 down to 2)
        for (int z = 2; z <= 13; z++) {
            for (int x = -1; x <= 1; x++) {
                Block path = (x == 0) ? Blocks.SPRUCE_PLANKS : Blocks.PACKED_ICE;
                set(level, origin, x, -1, z, path);
            }
            if (z == 4 || z == 9) {
                set(level, origin, -2, 0, z, Blocks.SPRUCE_FENCE);
                set(level, origin, -2, 1, z, Blocks.LANTERN);
                set(level, origin, 2, 0, z, Blocks.SPRUCE_FENCE);
                set(level, origin, 2, 1, z, Blocks.LANTERN);
            }
        }
        // Decorated Christmas tree at the end of the trail (no Creeper!)
        christmasTree(level, origin.offset(0, 0, 0));
        // Cozy Bubie waiting to hop onto the player's back in Shot 9 ("Carry your Bubie!")
        BubieEntity buddy = bubie(level, origin, 0, 0, 12, 180F, JobType.NONE, ItemStack.EMPTY,
                new Look(0, 5, 0, 1, 1, Outfit.SANTA.ordinal()), Mode.STAY, owner);
        buddy.addTag(BACKPACK_TAG);
    }

    // ------------------------------------------------------------------ Set 6: Cozy Campfire & Chat Lounge

    private static void campfireLounge(ServerLevel level, BlockPos origin, UUID owner) {
        for (int x = -3; x <= 3; x++) {
            for (int z = -2; z <= 4; z++) {
                if (x * x + (z - 1) * (z - 1) <= 10) {
                    set(level, origin, x, -1, z, (x + z) % 2 == 0 ? Blocks.COARSE_DIRT : Blocks.COBBLESTONE);
                }
            }
        }
        set(level, origin, 0, 0, 0, Blocks.CAMPFIRE);
        set(level, origin, -3, 0, 0, Blocks.SPRUCE_STAIRS);
        set(level, origin, 3, 0, 0, Blocks.SPRUCE_STAIRS);
        set(level, origin, -3, 0, -2, Blocks.OAK_FENCE);
        set(level, origin, -3, 1, -2, Blocks.LANTERN);
        set(level, origin, 3, 0, -2, Blocks.OAK_FENCE);
        set(level, origin, 3, 1, -2, Blocks.LANTERN);
        // Two Bubies warming hands beside the campfire (COZY face)
        bubie(level, origin, -2, 0, 0, -90F, JobType.NONE, ItemStack.EMPTY,
                new Look(0, 5, 0, 1, 1, Outfit.SANTA.ordinal()), Mode.STAY, owner);
        bubie(level, origin, 2, 0, 0, 90F, JobType.NONE, ItemStack.EMPTY,
                new Look(3, 1, 3, 1, 1, Outfit.ASTRO.ordinal()), Mode.STAY, owner);
        // Two idle Bubies chatting right beside the cozy clearing
        BubieEntity chatA = bubie(level, origin, -1, 0, 3, -90F, JobType.NONE, ItemStack.EMPTY,
                new Look(1, 0, 2, 1, 1, Outfit.MAID.ordinal()), Mode.STAY, owner);
        chatA.addTag(CHAT_A_TAG);
        BubieEntity chatB = bubie(level, origin, 1, 0, 3, 90F, JobType.NONE, ItemStack.EMPTY,
                new Look(7, 4, 7, 1, 1, Outfit.WIZARD.ordinal()), Mode.STAY, owner);
        chatB.addTag(CHAT_B_TAG);
    }

    // ------------------------------------------------------------------ Set 7: Night Podium (All 6 Outfits + Charging)

    private static void nightPodium(ServerLevel level, BlockPos origin, UUID owner) {
        for (int x = 0; x <= 14; x++) {
            for (int z = 0; z <= 6; z++) set(level, origin, x, 0, z, Blocks.DEEPSLATE_TILES);
        }
        for (int x = 1; x <= 13; x++) {
            for (int z = 3; z <= 5; z++) set(level, origin, x, 1, z, Blocks.SPRUCE_PLANKS);
        }
        set(level, origin, 0, 1, 0, Blocks.LANTERN);
        set(level, origin, 5, 1, 0, Blocks.LANTERN);
        set(level, origin, 9, 1, 0, Blocks.LANTERN);
        set(level, origin, 14, 1, 0, Blocks.LANTERN);
        set(level, origin, 0, 1, 6, Blocks.LANTERN);
        set(level, origin, 7, 2, 5, Blocks.LANTERN);
        set(level, origin, 14, 1, 6, Blocks.LANTERN);
        Look[] outfits = {
                new Look(0, 5, 0, 1, 1, Outfit.SANTA.ordinal()),
                new Look(0, 6, 1, 1, 1, Outfit.ELF.ordinal()),
                new Look(1, 0, 2, 1, 1, Outfit.MAID.ordinal()),
                new Look(7, 4, 7, 1, 1, Outfit.WIZARD.ordinal()),
                new Look(3, 1, 3, 1, 1, Outfit.ASTRO.ordinal()),
                new Look(0, 0, 0, 1, 1, Outfit.CAT.ordinal())
        };
        for (int i = 0; i < outfits.length; i++) {
            bubie(level, origin, 2 + i * 2, 2, 4, 180F, JobType.NONE, ItemStack.EMPTY, outfits[i], Mode.STAY, owner);
        }
        // Plain Bubie in front of the podium for Shot 3 (Edit my Bubie live!)
        BubieEntity editor = bubie(level, origin, 7, 1, 0, 180F, JobType.NONE, ItemStack.EMPTY, Look.DEFAULT, Mode.STAY, owner);
        editor.addTag(EDITOR_TAG);
        // Charging Station right beside the podium (shows animated charging % CRT screen at night)
        BlockPos stationPos = origin.offset(15, 0, 4);
        level.setBlockAndUpdate(stationPos, Bubie.STATION.get().defaultBlockState());
        if (level.getBlockEntity(stationPos) instanceof com.bubie.block.StationBlockEntity st) {
            st.items().setStackInSlot(com.bubie.block.StationBlockEntity.FUEL, new ItemStack(Items.REDSTONE_BLOCK, 8));
            st.energy().receiveEnergy(100_000, false);
        }
        BubieEntity charger = bubie(level, origin, 15, 0, 3, 180F, JobType.NONE, ItemStack.EMPTY,
                new Look(0, 0, 1, 1, 1), Mode.STAY, owner);
        charger.setHome(stationPos);
        charger.setEnergy(16000);
        charger.addTag(CHARGER_TAG);
    }

    // ------------------------------------------------------------------ Set 8: DJ Stage + 5 Costumed Dancers

    private static void djStage(ServerLevel level, BlockPos origin, UUID owner) {
        for (int x = 0; x <= 8; x++) {
            for (int z = 0; z <= 6; z++) {
                Block carpet = (x == 0 || x == 8 || z == 0 || z == 6) ? Blocks.BLACK_CARPET : Blocks.RED_CARPET;
                set(level, origin, x, 0, z, carpet);
            }
        }
        set(level, origin, 0, 1, 0, Blocks.LANTERN);
        set(level, origin, 4, 1, 0, Blocks.LANTERN);
        set(level, origin, 8, 1, 0, Blocks.LANTERN);
        set(level, origin, 0, 1, 6, Blocks.LANTERN);
        set(level, origin, 4, 1, 6, Blocks.LANTERN);
        set(level, origin, 8, 1, 6, Blocks.LANTERN);
        chest(level, origin, 2, 4, new ItemStack(Items.MUSIC_DISC_PIGSTEP), new ItemStack(Items.MUSIC_DISC_CAT));
        // DJ Bubie front-and-center (glowing 3D cyan headphones activate when disc plays!)
        BubieEntity dj = bubie(level, origin, 4, 0, 2.4, 180F, JobType.NONE, ItemStack.EMPTY,
                new Look(7, 2, 3, 1, 1), Mode.STAY, owner);
        dj.addTag(DJ_TAG);
        // 5 costumed dancers arranged in a semi-circle behind/beside the DJ so the DJ is never blocked
        Look[] dancers = {
                new Look(1, 0, 2, 1, 1, Outfit.MAID.ordinal()),
                new Look(7, 4, 7, 1, 1, Outfit.WIZARD.ordinal()),
                new Look(3, 1, 3, 1, 1, Outfit.ASTRO.ordinal()),
                new Look(0, 0, 0, 1, 1, Outfit.CAT.ordinal()),
                new Look(0, 5, 0, 1, 1, Outfit.SANTA.ordinal())
        };
        double[][] spots = {{1.4, 2.0}, {2.5, 4.4}, {4.0, 5.0}, {5.5, 4.4}, {6.6, 2.0}};
        for (int i = 0; i < dancers.length; i++) {
            bubie(level, origin, spots[i][0], 0, spots[i][1], 180F, JobType.NONE, ItemStack.EMPTY,
                    dancers[i], Mode.STAY, owner);
        }
    }
}
