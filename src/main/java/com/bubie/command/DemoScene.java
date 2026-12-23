package com.bubie.command;

import com.bubie.Bubie;
import com.bubie.compat.BlueprintCompat;
import com.bubie.compat.BlueprintDemo;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.CourierMode;
import com.bubie.entity.JobType;
import com.bubie.entity.MineMode;
import com.bubie.entity.Mode;
import com.bubie.entity.WorkArea;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * {@code /bubie demo confirm}: a showcase built around the player, with a Bubie at every job doing it the way it is
 * meant to be done, and Bubies working together:
 * <ul>
 *   <li>two Lumberjacks share a forest (never the same trunk) and a Collector picks up what falls there;</li>
 *   <li>two Quarries dig the same pit; a Farmer, a Digger and two Miners (a branch tunnel and an ore-covered rock);</li>
 *   <li>a Rancher looks after a pen while a Guard keeps monsters away from it, next to a Dummy to hit;</li>
 *   <li>every one of them delivers to a chest by the plaza, and a Courier gathers all of them into the warehouse;</li>
 *   <li>a Builder raises a base while a second Courier brings it only the planks its plan still needs;</li>
 *   <li>without a job: one follows the player, one lives at its Station.</li>
 * </ul>
 * It rebuilds an 89×89 area (sets day and clear weather), so the command asks for {@code confirm} first.
 */
public final class DemoScene {
    /** Half the side of the square rebuilt around the player. */
    public static final int RADIUS = 44;
    private static final String TAG = "bubie_demo";

    private final ServerPlayer player;
    private final ServerLevel level;
    private final int cx, cz, g;
    private int bubies;

    private DemoScene(ServerPlayer player, int ground) {
        this.player = player;
        this.level = player.level();
        this.cx = player.getBlockX();
        this.cz = player.getBlockZ();
        this.g = ground;
    }

    /** Builds the whole scene; returns the message for the player. */
    public static Component build(ServerPlayer player) {
        ServerLevel level = player.level();
        int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, player.getBlockX(), player.getBlockZ());
        if (ground - 14 <= level.getMinY() || ground + 34 >= level.getMaxY()) {
            return Component.translatable("bubie.demo.bad_height");
        }
        DemoScene scene = new DemoScene(player, ground);
        scene.flatten();
        cmd(player, "time set day");
        cmd(player, "weather clear");
        scene.forest();
        scene.farm();
        scene.ranch();
        scene.quarry();
        scene.dune();
        scene.tunnel();
        scene.rock();
        boolean builder = scene.builder();
        scene.plaza();
        player.teleportTo(level, scene.cx + 0.5, scene.g, scene.cz + 8.5, java.util.Set.of(), 180F, 10F, true);
        Component done = Component.translatable("bubie.demo.done", scene.bubies);
        if (!builder) done = done.copy().append(" ").append(Component.translatable("bubie.demo.no_blueprint"));
        if (level.getDifficulty() == Difficulty.PEACEFUL) done = done.copy().append(" ").append(Component.translatable("bubie.demo.peaceful"));
        return done;
    }

    // ------------------------------------------------------------------ helpers

    private BlockPos at(int x, int y, int z) {
        return new BlockPos(cx + x, g + y, cz + z);
    }

    private void set(int x, int y, int z, Block block) {
        level.setBlock(at(x, y, z), block.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    private static void cmd(ServerPlayer p, String c) {
        p.level().getServer().getCommands().performPrefixedCommand(
                p.level().getServer().createCommandSourceStack().withLevel(p.level()).withSuppressedOutput(), c);
    }

    private BlockPos chest(int x, int z, ItemStack... contents) {
        BlockPos pos = at(x, 0, z);
        level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
        if (level.getBlockEntity(pos) instanceof ChestBlockEntity chest) {
            for (int i = 0; i < contents.length; i++) chest.setItem(i, contents[i]);
        }
        return pos;
    }

    /** A Bubie of the player's, named after its job (a second one gets a number), with a full battery. */
    private BubieEntity bubie(int x, int z, JobType job, ItemStack tool, String suffix) {
        BubieEntity b = Bubie.BUBIE_ENTITY.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        b.snapTo(cx + x + 0.5, g, cz + z + 0.5, 0F, 0F);
        b.setOwnerUUID(player.getUUID());
        b.setEnergy(40000);
        b.addTag(TAG);
        if (!tool.isEmpty()) b.setItemSlot(EquipmentSlot.MAINHAND, tool);
        b.setJob(job);
        b.setCustomName(Component.translatable(job.key()).append(suffix));
        level.addFreshEntity(b);
        bubies++;
        return b;
    }

    private BubieEntity worker(int x, int z, JobType job, ItemStack tool, WorkArea area, BlockPos chest, String suffix) {
        BubieEntity b = bubie(x, z, job, tool, suffix);
        b.setArea(area);
        b.setChest(chest);
        b.setMode(Mode.WORK);
        return b;
    }

    private WorkArea area(int x1, int y1, int z1, int x2, int y2, int z2) {
        return WorkArea.of(at(x1, y1, z1), at(x2, y2, z2));
    }

    /** A floating label in the player's language (text displays read translation keys on the client). */
    private void label(int x, int y, int z, String key) {
        BlockPos p = at(x, y, z);
        cmd(player, "summon minecraft:text_display " + (p.getX() + 0.5) + " " + p.getY() + " " + (p.getZ() + 0.5)
                + " {billboard:\"center\",Tags:[\"" + TAG + "\"],background:1711276032,"
                + "text:{translate:\"" + key + "\",color:\"#F5BE68\"}}");
    }

    private void flatten() {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = -RADIUS; x <= RADIUS; x++) {
            for (int z = -RADIUS; z <= RADIUS; z++) {
                for (int y = -12; y <= 32; y++) {
                    m.set(cx + x, g + y, cz + z);
                    Block b = y >= 0 ? Blocks.AIR : y == -1 ? Blocks.GRASS_BLOCK : y > -4 ? Blocks.DIRT : Blocks.STONE;
                    level.setBlock(m, b.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
        AABB box = new AABB(cx - RADIUS - 2, g - 14, cz - RADIUS - 2, cx + RADIUS + 3, g + 34, cz + RADIUS + 3);
        for (Entity e : level.getEntities((Entity) null, box, e -> !(e instanceof Player))) e.discard();
    }

    // ------------------------------------------------------------------ the zones

    /** North-west: two Lumberjacks share the forest; a Collector picks up what falls there. */
    private void forest() {
        int[][] trees = {{-31, -31}, {-25, -33}, {-33, -24}, {-26, -26}, {-19, -31}, {-31, -18}, {-20, -21}, {-25, -19}};
        for (int i = 0; i < trees.length; i++) {
            BlockPos p = at(trees[i][0], 0, trees[i][1]);
            cmd(player, "place feature minecraft:" + (i % 3 == 2 ? "birch" : "oak") + " " + p.getX() + " " + p.getY() + " " + p.getZ());
        }
        BlockPos chest = chest(-10, -10);
        WorkArea forest = area(-35, -1, -35, -15, 12, -15);
        worker(-16, -16, JobType.LUMBERJACK, new ItemStack(Items.IRON_AXE), forest, chest, "");
        worker(-17, -14, JobType.LUMBERJACK, new ItemStack(Items.IRON_AXE), forest, chest, " 2");
        worker(-14, -17, JobType.COLLECTOR, ItemStack.EMPTY, area(-35, 0, -35, -15, 3, -15), chest, "");
        ItemStack[] litter = {new ItemStack(Items.OAK_SAPLING, 2), new ItemStack(Items.STICK, 3), new ItemStack(Items.APPLE),
                new ItemStack(Items.BIRCH_SAPLING), new ItemStack(Items.OAK_LOG, 2), new ItemStack(Items.STICK, 2)};
        for (int i = 0; i < litter.length; i++) {
            BlockPos p = at(-30 + i * 3, 0, -22 + (i % 2) * 6);
            level.addFreshEntity(new ItemEntity(level, p.getX() + 0.5, p.getY() + 0.2, p.getZ() + 0.5, litter[i]));
        }
        label(-25, 13, -25, "bubie.demo.forest");
    }

    /** West: a wheat and carrot field with a water channel; the Farmer harvests and replants. */
    private void farm() {
        for (int x = -34; x <= -18; x++) {
            for (int z = -6; z <= 6; z++) {
                if (x == -26) {
                    set(x, -1, z, Blocks.WATER);
                    continue;
                }
                set(x, -1, z, Blocks.FARMLAND);
                CropBlock crop = (CropBlock) (z < 0 ? Blocks.WHEAT : Blocks.CARROTS);
                int age = (x * 7 + z * 3 & 7);
                level.setBlock(at(x, 0, z), crop.getStateForAge(Math.min(age, crop.getMaxAge())), Block.UPDATE_CLIENTS);
            }
        }
        worker(-16, 0, JobType.FARMER, new ItemStack(Items.IRON_HOE), area(-34, -1, -6, -18, 1, 6), chest(-12, 0), "");
        label(-26, 4, 0, "bubie.demo.farm");
    }

    /** South-west: a pen with a door (the Bubie opens it, the animals can't); a Guard keeps monsters off it. */
    private void ranch() {
        for (int x = -34; x <= -20; x++) {
            for (int z = 18; z <= 32; z++) {
                boolean edge = x == -34 || x == -20 || z == 18 || z == 32;
                if (!edge) continue;
                if (x == -20 && z == 25) {
                    BlockState lower = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST)
                            .setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER);
                    level.setBlockAndUpdate(at(x, 0, z), lower);
                    level.setBlockAndUpdate(at(x, 1, z), lower.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
                    continue;
                }
                level.setBlockAndUpdate(at(x, 0, z), Blocks.OAK_FENCE.defaultBlockState());
            }
        }
        EntityType<?>[] animals = {net.minecraft.world.entity.EntityTypes.SHEEP, net.minecraft.world.entity.EntityTypes.SHEEP, net.minecraft.world.entity.EntityTypes.SHEEP, net.minecraft.world.entity.EntityTypes.COW, net.minecraft.world.entity.EntityTypes.COW,
                net.minecraft.world.entity.EntityTypes.CHICKEN};
        for (int i = 0; i < animals.length; i++) {
            Entity e = animals[i].create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            if (e == null) continue;
            e.snapTo(cx - 31 + i * 2 + 0.5, g, cz + 21 + (i % 3) * 3 + 0.5, i * 60F, 0F);
            level.addFreshEntity(e);
        }
        BubieEntity rancher = worker(-27, 25, JobType.RANCHER, new ItemStack(Items.SHEARS), area(-33, 0, 19, -21, 3, 31),
                chest(-10, 10), "");
        rancher.insert(new ItemStack(Items.BUCKET, 3));
        rancher.insert(new ItemStack(Items.WHEAT, 16));
        rancher.insert(new ItemStack(Items.WHEAT_SEEDS, 16));

        // the Guard watches the pen and the ground around it; husks don't burn in daylight, so it has something to do
        worker(-17, 25, JobType.GUARD, new ItemStack(Items.IRON_SWORD), area(-38, 0, 14, -16, 3, 36), chest(-10, 10), "");
        if (level.getDifficulty() != Difficulty.PEACEFUL) {
            for (int[] p : new int[][]{{-37, 15}, {-37, 35}, {-30, 36}}) {
                Mob husk = net.minecraft.world.entity.EntityTypes.HUSK.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                if (husk == null) continue;
                husk.snapTo(cx + p[0] + 0.5, g, cz + p[1] + 0.5, 0F, 0F);
                husk.setPersistenceRequired();
                level.addFreshEntity(husk);
            }
        }
        label(-27, 4, 25, "bubie.demo.ranch");
    }

    /** North-east: two Quarries dig the same pit, each its own blocks, and light it with torches. */
    private void quarry() {
        WorkArea pit = area(18, -9, -30, 26, 0, -22);
        BlockPos chest = chest(10, -10);
        BubieEntity a = worker(16, -20, JobType.QUARRY, new ItemStack(Items.IRON_PICKAXE), pit, chest, "");
        BubieEntity b = worker(17, -19, JobType.QUARRY, new ItemStack(Items.IRON_PICKAXE), pit, chest, " 2");
        a.insert(new ItemStack(Items.TORCH, 16));
        b.insert(new ItemStack(Items.TORCH, 16));
        label(22, 4, -26, "bubie.demo.quarry");
    }

    /** East: a dune of sand, gravel and clay for the Digger and its shovel. */
    private void dune() {
        for (int x = 18; x <= 28; x++) {
            for (int z = -6; z <= 6; z++) {
                int h = 3 - Math.max(Math.abs(x - 23), Math.abs(z)) / 3;
                for (int y = 0; y < Math.max(1, h); y++) set(x, y, z, y == 0 ? Blocks.CLAY : y == 1 ? Blocks.GRAVEL : Blocks.SAND);
            }
        }
        worker(16, 0, JobType.DIGGER, new ItemStack(Items.IRON_SHOVEL), area(18, -2, -6, 28, 3, 6), chest(12, 0), "");
        label(23, 5, 0, "bubie.demo.dune");
    }

    /** South-east, underground: a branch tunnel dug westward from its east end, with ores along the walls. */
    private void tunnel() {
        // corridor at y -7 (floor) and -6, along z = 20 from x = 32 to 18; branches every 4 blocks reach z 16..24
        Block[] ores = {Blocks.COAL_ORE, Blocks.IRON_ORE, Blocks.COPPER_ORE, Blocks.DIAMOND_ORE, Blocks.REDSTONE_ORE,
                Blocks.LAPIS_ORE, Blocks.GOLD_ORE};
        int[][] spots = {{30, -6, 21}, {29, -5, 20}, {26, -7, 19}, {25, -6, 22}, {22, -6, 19}, {21, -7, 17}, {19, -5, 20}};
        for (int i = 0; i < spots.length; i++) set(spots[i][0], spots[i][1], spots[i][2], ores[i]);
        BlockPos chest = chest(10, 10);
        BubieEntity miner = worker(34, 20, JobType.MINER, new ItemStack(Items.IRON_PICKAXE), area(18, -7, 16, 32, -6, 24), chest, "");
        miner.setMineMode(MineMode.TUNNEL);
        miner.setTunnelDir(Direction.WEST);
        miner.insert(new ItemStack(Items.TORCH, 32));
        label(34, 4, 20, "bubie.demo.tunnel");
    }

    /** South-east, above ground: a rock with ores showing; the Vein Miner takes them, each one opening the next. */
    private void rock() {
        Block[] ores = {Blocks.COAL_ORE, Blocks.IRON_ORE, Blocks.COPPER_ORE, Blocks.GOLD_ORE, Blocks.LAPIS_ORE, Blocks.EMERALD_ORE};
        for (int layer = 0; layer < 5; layer++) {
            int r = 5 - layer;
            for (int x = -r; x <= r; x++) {
                for (int z = -r; z <= r; z++) {
                    // veins of 2-3 ores, some on the surface and some just behind it
                    int vein = Math.floorMod(x * 3 + z * 5 + layer * 7, 13);
                    Block b = vein < 2 ? ores[Math.floorMod(x + z + layer, ores.length)] : Blocks.STONE;
                    set(23 + x, layer, 33 + z, b);
                }
            }
        }
        worker(14, 30, JobType.MINER, new ItemStack(Items.IRON_PICKAXE), area(16, 0, 26, 30, 5, 40), chest(10, 10), " 2");
        label(23, 7, 33, "bubie.demo.rock");
    }

    /**
     * North: a Builder raises a base from its chest, which starts empty; a second Courier carries over from the store
     * next to it only the planks the plan still needs, and leaves the rest there.
     */
    private boolean builder() {
        if (!BlueprintCompat.loaded()) return false;
        BlockPos builderChest = chest(0, -17);
        chest(6, -17, new ItemStack(Items.SPRUCE_PLANKS, 64), new ItemStack(Items.SPRUCE_PLANKS, 64),
                new ItemStack(Items.SPRUCE_PLANKS, 64), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.DIRT, 32));
        BubieEntity builder = bubie(0, -26, JobType.NONE, ItemStack.EMPTY, "");
        builder.setChest(builderChest);
        // the door of the base faces where the player stands when handing the plan over
        double px = player.getX(), py = player.getY(), pz = player.getZ();
        player.teleportTo(cx + 0.5, g, cz - 18 + 0.5);
        BlueprintCompat.handOver(builder, player, BlueprintDemo.blueprint());
        player.teleportTo(px, py, pz);
        builder.setCustomName(Component.translatable(JobType.BUILDER.key()));
        BubieEntity feeder = worker(3, -15, JobType.COURIER, ItemStack.EMPTY, area(5, 0, -18, 7, 1, -16), builderChest, " 2");
        feeder.setCourierMode(CourierMode.GATHER);
        label(0, 5, -26, "bubie.demo.builder");
        return true;
    }

    /**
     * The plaza: every worker's chest stands around it, and a Courier gathers them all into the warehouse in the middle.
     * Next to it, a Bubie without a job follows the player, another lives at its Station, and a Dummy waits to be hit.
     */
    private void plaza() {
        BlockPos warehouse = chest(0, -2);
        BubieEntity courier = worker(2, 0, JobType.COURIER, ItemStack.EMPTY, area(-13, 0, -13, 13, 1, 13), warehouse, "");
        courier.setCourierMode(CourierMode.GATHER);
        label(0, 4, -2, "bubie.demo.warehouse");

        BlockPos station = at(-4, 0, 20);
        level.setBlockAndUpdate(station, Bubie.STATION.get().defaultBlockState());
        BubieEntity home = bubie(-4, 19, JobType.NONE, ItemStack.EMPTY, "");
        home.setHome(station);
        home.setMode(Mode.STAY);
        home.setCustomName(Component.translatable("bubie.demo.name.home"));
        label(-4, 3, 20, "bubie.demo.station");

        BubieEntity dummy = bubie(4, 22, JobType.DUMMY, ItemStack.EMPTY, "");
        dummy.setMode(Mode.WORK);
        label(4, 3, 22, "bubie.demo.dummy");

        BubieEntity buddy = bubie(1, 9, JobType.NONE, ItemStack.EMPTY, "");
        buddy.setCustomName(Component.translatable("bubie.demo.name.buddy"));
        buddy.setMode(Mode.FOLLOW);
    }
}
