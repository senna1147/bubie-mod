package com.bubie.gametest;

import com.bubie.Bubie;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.JobType;
import com.bubie.entity.Mode;
import com.bubie.entity.Status;
import com.bubie.entity.WorkArea;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Run with ./gradlew runGameTestServer (exits non-zero when a test fails). Template "field": 16×10×16 of air over stone. */
public class BubieGameTests {
    static final String FIELD = "field";
    static final BlockPos CHEST = new BlockPos(2, 1, 2);

    static void floor(GameTestHelper helper, Block block) {
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) helper.setBlock(new BlockPos(x, 0, z), block);
    }

    static BubieEntity bubie(GameTestHelper helper, BlockPos at, JobType job, ItemStack tool, BlockPos a, BlockPos b) {
        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), at);
        bubie.setEnergy(40000);
        bubie.setItemSlot(EquipmentSlot.MAINHAND, tool);
        bubie.setJob(job);
        bubie.setArea(WorkArea.of(helper.absolutePos(a), helper.absolutePos(b)));
        helper.setBlock(CHEST, Blocks.CHEST);
        bubie.setChest(helper.absolutePos(CHEST));
        bubie.setMode(Mode.WORK);
        return bubie;
    }

    /** The Bubie's save, as a tag (without its UUID, so it can be read into another Bubie). */
    static net.minecraft.nbt.CompoundTag save(GameTestHelper helper, BubieEntity bubie) {
        var out = net.minecraft.world.level.storage.TagValueOutput.createWithContext(
                net.minecraft.util.ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
        bubie.saveWithoutId(out);
        net.minecraft.nbt.CompoundTag tag = out.buildResult();
        tag.remove("UUID");
        return tag;
    }

    /** Reads a save back into a Bubie, where it stands. */
    static void load(GameTestHelper helper, BubieEntity bubie, net.minecraft.nbt.CompoundTag tag) {
        net.minecraft.world.phys.Vec3 at = bubie.position();
        bubie.load(net.minecraft.world.level.storage.TagValueInput.create(
                net.minecraft.util.ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), tag));
        bubie.snapTo(at.x, at.y, at.z, bubie.getYRot(), bubie.getXRot());
    }

    static int inChest(GameTestHelper helper, Item item) {
        return inChestAt(helper, CHEST, item);
    }

    /** How many of an item a chest somewhere in the field holds. */
    static int inChestAt(GameTestHelper helper, BlockPos pos, Item item) {
        ChestBlockEntity chest = helper.getBlockEntity(pos, ChestBlockEntity.class);
        int n = 0;
        for (int i = 0; i < chest.getContainerSize(); i++) {
            if (chest.getItem(i).is(item)) n += chest.getItem(i).getCount();
        }
        return n;
    }

    @BubieTest(template = FIELD, timeoutTicks = 1600)
    public static void lumberjackFellsTheTreeAndReplants(GameTestHelper helper) {
        floor(helper, Blocks.GRASS_BLOCK);
        BlockPos trunk = new BlockPos(8, 1, 8);
        for (int y = 0; y < 5; y++) helper.setBlock(trunk.above(y), Blocks.OAK_LOG);
        BlockState leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1);
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int y = 3; y <= 5; y++) {
                    BlockPos p = trunk.offset(dx, y, dz);
                    if ((dx != 0 || dz != 0 || y == 5) && helper.getBlockState(p).isAir()) helper.setBlock(p, leaves);
                }
            }
        }
        BubieEntity bubie = bubie(helper, new BlockPos(5, 1, 8), JobType.LUMBERJACK, new ItemStack(Items.IRON_AXE),
                new BlockPos(4, 1, 4), new BlockPos(12, 8, 12));
        bubie.insert(new ItemStack(Items.OAK_SAPLING));
        helper.succeedWhen(() -> {
            for (int y = 1; y < 5; y++) helper.assertBlockNotPresent(Blocks.OAK_LOG, trunk.above(y));
            helper.assertBlockPresent(Blocks.OAK_SAPLING, trunk);
            helper.assertTrue(inChest(helper, Items.OAK_LOG) >= 5, "5 logs in the chest; status " + bubie.getStatus()
                    + ", carrying " + bubie.storage().getItems() + ", chest " + helper.getBlockEntity(CHEST, ChestBlockEntity.class).getItem(0) + "," + helper.getBlockEntity(CHEST, ChestBlockEntity.class).getItem(1) + ", loose items " + helper.getLevel().getEntitiesOfClass(
                    ItemEntity.class, new AABB(helper.absolutePos(trunk)).inflate(8)).size());
        });
    }

    @BubieTest(template = FIELD, timeoutTicks = 800)
    public static void farmerHarvestsAndReplants(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        for (int x = 6; x <= 8; x++) {
            helper.setBlock(new BlockPos(x, 0, 8), Blocks.FARMLAND);
            helper.setBlock(new BlockPos(x, 1, 8), Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7));
        }
        bubie(helper, new BlockPos(4, 1, 8), JobType.FARMER, ItemStack.EMPTY, new BlockPos(5, 1, 7), new BlockPos(9, 2, 9));
        helper.succeedWhen(() -> {
            for (int x = 6; x <= 8; x++) {
                BlockState crop = helper.getBlockState(new BlockPos(x, 1, 8));
                helper.assertTrue(crop.is(Blocks.WHEAT) && crop.getValue(CropBlock.AGE) == 0, "wheat replanted at " + x);
            }
            helper.assertTrue(inChest(helper, Items.WHEAT) >= 3, "3 wheat in the chest");
        });
    }

    /** A Digger set to sand only (not Everything) takes the sand layer by layer and leaves the gravel among it. */
    @BubieTest(template = FIELD, timeoutTicks = 1200)
    public static void diggerOnSandOnlyLeavesTheRest(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        for (int x = 6; x <= 8; x++) for (int z = 6; z <= 8; z++) for (int y = 1; y <= 2; y++) {
            helper.setBlock(new BlockPos(x, y, z), Blocks.SAND);
        }
        BlockPos gravel = new BlockPos(6, 1, 6);
        helper.setBlock(gravel, Blocks.GRAVEL);
        BubieEntity bubie = bubie(helper, new BlockPos(4, 1, 7), JobType.QUARRY, new ItemStack(Items.IRON_SHOVEL),
                new BlockPos(6, 1, 6), new BlockPos(8, 2, 8));
        bubie.setDigFilter(com.bubie.entity.DigFilter.SAND.bit());
        helper.succeedWhen(() -> {
            helper.assertTrue(inChest(helper, Items.SAND) == 17, "17 sand in the chest, " + inChest(helper, Items.SAND));
            helper.assertBlockPresent(Blocks.GRAVEL, gravel);
        });
    }

    /**
     * The Quarry and the Digger are one job: an old Quarry loads digging Everything, an old Digger keeps its materials,
     * and clicks on the filters go between the two the way the menu shows.
     */
    @BubieTest(template = FIELD, timeoutTicks = 20)
    public static void oldQuarriesAndDiggersLoadAsTheDigger(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        int sand = com.bubie.entity.DigFilter.SAND.bit(), all = com.bubie.entity.DigFilter.EVERYTHING.bit();
        BubieEntity fresh = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(9, 1, 3));
        net.minecraft.nbt.CompoundTag base = save(helper, fresh);
        base.remove("DigEverything"); // as saved before the two jobs became one
        net.minecraft.nbt.CompoundTag digger = base.copy();
        digger.putByte("Job", (byte) JobType.DIGGER.ordinal());
        digger.putByte("Mode", (byte) Mode.WORK.ordinal());
        digger.putByte("DigFilter", (byte) sand);
        BubieEntity a = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(3, 1, 3));
        load(helper, a, digger);
        helper.assertTrue(a.getJob() == JobType.QUARRY, "an old Digger is the Digger job, is " + a.getJob());
        helper.assertTrue(a.getDigFilter() == sand, "with its sand only, mask " + a.getDigFilter());
        helper.assertTrue(a.getMode() == Mode.WORK, "and still at work, is " + a.getMode());

        net.minecraft.nbt.CompoundTag quarry = base.copy();
        quarry.putByte("Job", (byte) JobType.QUARRY.ordinal());
        quarry.putByte("DigFilter", (byte) com.bubie.entity.DigFilter.MATERIALS);
        BubieEntity b = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(5, 1, 3));
        load(helper, b, quarry);
        helper.assertTrue((b.getDigFilter() & all) != 0, "an old Quarry digs everything, mask " + b.getDigFilter());

        // a new save is read back as it was, Everything off included
        b.setDigFilter(sand);
        net.minecraft.nbt.CompoundTag saved = save(helper, b);
        BubieEntity c = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(7, 1, 3));
        load(helper, c, saved);
        helper.assertTrue(c.getDigFilter() == sand, "a sand-only Digger stays sand-only, mask " + c.getDigFilter());

        int m = com.bubie.entity.DigFilter.click(com.bubie.entity.DigFilter.DEFAULT, com.bubie.entity.DigFilter.GRAVEL);
        helper.assertTrue(m == com.bubie.entity.DigFilter.GRAVEL.bit(), "a material picked from Everything is the only one, " + m);
        m = com.bubie.entity.DigFilter.click(m, com.bubie.entity.DigFilter.GRAVEL);
        helper.assertTrue((m & all) != 0, "the last material off goes back to Everything, " + m);
        helper.succeed();
    }

    @BubieTest(template = FIELD, timeoutTicks = 1600)
    public static void quarryPlugsWaterAndLeavesStairs(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        for (int x = 6; x <= 8; x++) for (int z = 6; z <= 8; z++) for (int y = 1; y <= 2; y++) {
            helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        }
        // a pool of water against the east wall of the area
        for (BlockPos p : new BlockPos[]{new BlockPos(9, 1, 7), new BlockPos(10, 2, 7), new BlockPos(9, 2, 6), new BlockPos(9, 2, 8)}) {
            helper.setBlock(p, Blocks.STONE);
        }
        helper.setBlock(new BlockPos(9, 2, 7), Blocks.WATER);
        BubieEntity bubie = bubie(helper, new BlockPos(4, 1, 7), JobType.QUARRY, new ItemStack(Items.STONE_PICKAXE),
                new BlockPos(6, 1, 6), new BlockPos(8, 2, 8));
        bubie.insert(new ItemStack(Items.COBBLESTONE, 8));
        helper.succeedWhen(() -> {
            helper.assertBlockPresent(Blocks.COBBLESTONE, new BlockPos(9, 2, 7));
            // stairs: top layer keeps (6,2,6), the layer below keeps (7,1,6)
            helper.assertBlockPresent(Blocks.STONE, new BlockPos(6, 2, 6));
            helper.assertBlockPresent(Blocks.STONE, new BlockPos(7, 1, 6));
            for (int x = 6; x <= 8; x++) for (int z = 6; z <= 8; z++) for (int y = 1; y <= 2; y++) {
                BlockPos p = new BlockPos(x, y, z);
                if (p.equals(new BlockPos(6, 2, 6)) || p.equals(new BlockPos(7, 1, 6))) continue;
                helper.assertBlockNotPresent(Blocks.STONE, p);
            }
            helper.assertTrue(bubie.getStatus() == Status.DONE, "quarry reports done, is " + bubie.getStatus());
        });
    }

    /** Iron ore in its pit and only a wooden pickaxe: it waits for a better one instead of skipping the ore. */
    @BubieTest(template = FIELD, timeoutTicks = 400)
    public static void quarryWaitsForABetterPickaxe(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        helper.setBlock(new BlockPos(7, 1, 7), Blocks.IRON_ORE);
        BubieEntity bubie = bubie(helper, new BlockPos(4, 1, 7), JobType.QUARRY, new ItemStack(Items.WOODEN_PICKAXE),
                new BlockPos(5, 1, 5), new BlockPos(9, 2, 9));
        helper.succeedWhen(() -> {
            helper.assertTrue(bubie.getStatus() == Status.NO_TOOL, "status should be NO_TOOL, is " + bubie.getStatus());
            helper.assertBlockPresent(Blocks.IRON_ORE, new BlockPos(7, 1, 7));
        });
    }

    @BubieTest(template = FIELD, timeoutTicks = 100)
    public static void shutsDownIntoItsItemKeepingItsThings(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(7, 1, 7));
        bubie.insert(new ItemStack(Items.DIAMOND, 3));
        bubie.setLook(new com.bubie.entity.Look(1, 3, 2, 6, 1));
        bubie.kill(helper.getLevel());
        helper.succeedWhen(() -> {
            AABB box = new AABB(helper.absolutePos(new BlockPos(7, 1, 7))).inflate(3);
            ItemEntity drop = helper.getLevel().getEntitiesOfClass(ItemEntity.class, box).stream()
                    .filter(e -> e.getItem().is(Bubie.BUBIE_ITEM.get())).findFirst().orElse(null);
            helper.assertTrue(drop != null, "the Bubie item dropped");
            var data = drop.getItem().get(DataComponents.CUSTOM_DATA);
            helper.assertTrue(data != null && data.copyTag().getCompoundOrEmpty("Bubie").getListOrEmpty("Storage").size() == 1,
                    "the item keeps the diamonds");
            var saved = com.bubie.entity.Look.load(data.copyTag().getCompoundOrEmpty("Bubie").getCompoundOrEmpty("Look"));
            helper.assertTrue(saved.equals(new com.bubie.entity.Look(1, 3, 2, 6, 1)), "the item keeps the look, got " + saved);
            helper.assertTrue(com.bubie.entity.Look.unpack(saved.pack()).equals(saved), "look packs and unpacks");
        });
    }


    /** A Quarry whose pickaxe is nearly broken takes the new one from its chest and finishes the ore. */
    @BubieTest(template = FIELD, timeoutTicks = 2400)
    public static void bubieFetchesReplacementToolFromChest(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        BlockPos ore = new BlockPos(7, 1, 7);
        helper.setBlock(ore, Blocks.IRON_ORE);
        ItemStack worn = new ItemStack(Items.STONE_PICKAXE);
        worn.setDamageValue(worn.getMaxDamage() - 2); // two hits left
        BubieEntity bubie = bubie(helper, new BlockPos(4, 1, 7), JobType.QUARRY, worn,
                new BlockPos(5, 1, 5), new BlockPos(9, 2, 9));
        helper.getBlockEntity(CHEST, ChestBlockEntity.class).setItem(0, new ItemStack(Items.IRON_PICKAXE));
        helper.succeedWhen(() -> {
            helper.assertBlockNotPresent(Blocks.IRON_ORE, ore);
            helper.assertTrue(bubie.getTool().is(Items.IRON_PICKAXE), "it swapped to the iron pickaxe, holding "
                    + bubie.getTool() + "; " + bubie.getStatus());
            helper.assertTrue(inChest(helper, Items.RAW_IRON) >= 1, "raw iron in the chest; " + bubie.getStatus());
        });
    }

    /** Nothing to do and an almost empty battery: it walks to its Station and charges. */
    @BubieTest(template = FIELD, timeoutTicks = 2400)
    public static void idleBubieChargesAtStationWhenAlmostEmpty(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        BlockPos station = new BlockPos(11, 1, 11);
        helper.setBlock(station, Bubie.STATION.get());
        com.bubie.block.StationBlockEntity be = helper.getBlockEntity(station, com.bubie.block.StationBlockEntity.class);
        be.setStack(com.bubie.block.StationBlockEntity.FUEL, new ItemStack(Items.REDSTONE_BLOCK, 4));
        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(3, 1, 3));
        bubie.setJob(JobType.FARMER); // nothing to farm here
        bubie.setHome(helper.absolutePos(station));
        bubie.setEnergy(bubie.getMaxEnergy() * 4 / 100);
        bubie.setMode(Mode.WORK);
        helper.succeedWhen(() -> {
            helper.assertTrue(bubie.energyFraction() >= 0.9F, "topped up at the Station, energy " + bubie.getEnergy()
                    + " of " + bubie.getMaxEnergy() + "; " + bubie.getStatus() + " at " + helper.relativePos(bubie.blockPosition()));
            helper.assertTrue(bubie.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(helper.absolutePos(station))) <= 3 * 3,
                    "at the Station; " + bubie.getStatus() + " at " + helper.relativePos(bubie.blockPosition()));
        });
    }

    /**
     * A Bubie in Work mode only goes to charge when its battery is almost empty (under 5%): no bedtime, no going home
     * at 10%, no topping up when idle. Night is not part of the decision any more, so the time of day is left alone (tests share the world).
     */
    @BubieTest(template = FIELD, timeoutTicks = 20)
    public static void workingBubieChargesOnlyUnderFivePercent(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        BlockPos station = new BlockPos(11, 1, 11);
        helper.setBlock(station, Bubie.STATION.get());
        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(3, 1, 3));
        bubie.setJob(JobType.QUARRY);
        bubie.setHome(helper.absolutePos(station));
        bubie.setMode(Mode.WORK);
        com.bubie.entity.ai.RestGoal rest = new com.bubie.entity.ai.RestGoal(bubie);
        int max = bubie.getMaxEnergy();
        bubie.setStatus(com.bubie.entity.Status.WORKING);
        bubie.setEnergy(max * 8 / 100);
        helper.assertTrue(!rest.canUse(), "at 8% it keeps working");
        bubie.setEnergy(max * 4 / 100);
        helper.assertTrue(rest.canUse(), "at 4% it goes home to charge");
        bubie.setStatus(com.bubie.entity.Status.NOTHING_TO_DO);
        bubie.setEnergy(max / 2);
        helper.assertTrue(!rest.canUse(), "with nothing to do and half a battery it stays where it is");
        helper.succeed();
    }

    /** What it carries shows in its free hand; a tool in that hand wins, and empty storage shows nothing. */
    @BubieTest(template = FIELD, timeoutTicks = 40)
    public static void carriedPreviewShowsWhatItCarries(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(7, 1, 7));
        bubie.insert(new ItemStack(Items.COAL, 5));
        helper.assertTrue(bubie.getCarriedPreview().is(Items.COAL), "one of the coal it carries, got " + bubie.getCarriedPreview());
        helper.assertTrue(bubie.getCarriedPreview().getCount() == 1, "one of them, not the whole stack");
        // a Miner needs its pickaxe in that hand
        bubie.setJob(JobType.MINER);
        bubie.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        bubie.storage().setChanged();
        helper.assertTrue(bubie.getCarriedPreview().isEmpty(), "a tool in the hand hides it, got " + bubie.getCarriedPreview());
        // a Courier has no tool to show: its load is back
        bubie.setJob(JobType.COURIER);
        bubie.storage().setChanged();
        helper.assertTrue(bubie.getCarriedPreview().is(Items.COAL), "a Courier shows its load again");
        bubie.storage().setItem(0, ItemStack.EMPTY);
        bubie.storage().setChanged();
        helper.assertTrue(bubie.getCarriedPreview().isEmpty(), "nothing carried, nothing shown");
        helper.succeed();
    }

    /**
     * A Bubie sealed in a bedrock pocket, with its chest out of reach: the path is re-planned later and later
     * (10, 20, 40... up to 80 ticks) instead of every half second.
     */
    @BubieTest(template = FIELD, timeoutTicks = 400)
    public static void pathRetriesBackOffWhenTheBubieIsBoxedIn(GameTestHelper helper) {
        // bedrock everywhere, and a sealed pocket, so it can neither walk nor dig its way out
        floor(helper, Blocks.BEDROCK);
        for (int x = 2; x <= 4; x++) {
            for (int y = 1; y <= 3; y++) {
                for (int z = 8; z <= 10; z++) {
                    boolean pocket = x == 3 && z == 9 && y <= 2;
                    if (!pocket) helper.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
                }
            }
        }
        BlockPos chest = new BlockPos(11, 1, 9);
        helper.setBlock(chest, Blocks.CHEST);
        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(3, 1, 9));
        bubie.setEnergy(40000);
        bubie.setJob(JobType.COLLECTOR);
        bubie.setChest(helper.absolutePos(chest));
        bubie.insert(new ItemStack(Items.SAND, 8)); // not a filler: it cannot bridge or fill its way out
        bubie.setMode(Mode.WORK);
        helper.succeedWhen(() -> {
            int interval = bubie.runner().pathIntervalTicks();
            helper.assertTrue(interval > 10, "the path retries back off, the interval is " + interval + "; "
                    + bubie.getStatus() + " at " + helper.relativePos(bubie.blockPosition()));
            helper.assertTrue(interval <= 80, "and they stop at the cap, got " + interval);
        });
    }

    /**
     * A chest farther than its path search reaches (as from deep in a tunnel): it walks the part of the way it can see
     * and looks again, at walking speed, instead of making a way a block every half second the whole trip.
     */
    @BubieTest(template = FIELD, timeoutTicks = 400)
    public static void aFarChestIsReachedAtWalkingSpeed(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        BlockPos chest = new BlockPos(1, 1, 1);
        helper.setBlock(chest, Blocks.CHEST);
        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(14, 1, 14));
        // a short search range stands in for a long trip: no path it finds reaches the chest
        bubie.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE).setBaseValue(10.0);
        bubie.setEnergy(40000);
        bubie.setJob(JobType.COLLECTOR);
        bubie.setChest(helper.absolutePos(chest));
        bubie.insert(new ItemStack(Items.RAW_IRON, 8));
        bubie.setMode(Mode.WORK);
        long[] left = {-1};
        helper.onEachTick(() -> {
            if (left[0] < 0 && bubie.getStatus() == Status.DEPOSITING) left[0] = helper.getTick();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(inChestAt(helper, chest, Items.RAW_IRON) == 8, "the raw iron reaches the chest; "
                    + bubie.getStatus() + " at " + helper.relativePos(bubie.blockPosition()));
            long took = helper.getTick() - left[0];
            // about 18 blocks: walking takes a few seconds, a block every half second would take 9 at the very least
            helper.assertTrue(left[0] >= 0 && took <= 130, "it walked there, in " + took + " ticks");
        });
    }

    /** Coal is not fuel any more: the fuel slot refuses it and only redstone (or FE) charges the Bubie. */
    @BubieTest(template = FIELD)
    public static void runsOnRedstoneNotCoal(GameTestHelper helper) {
        helper.assertTrue(!BubieEntity.isFuel(new ItemStack(Items.COAL)), "coal is not fuel");
        helper.assertTrue(!BubieEntity.isFuel(new ItemStack(Items.OAK_LOG)), "wood is not fuel");
        helper.assertTrue(BubieEntity.isFuel(new ItemStack(Items.REDSTONE)), "redstone is");
        helper.assertTrue(BubieEntity.fuelValue(new ItemStack(Items.REDSTONE_BLOCK)) == 9 * BubieEntity.fuelValue(new ItemStack(Items.REDSTONE)),
                "a block is nine dusts");
        helper.assertTrue(!com.bubie.block.StationBlockEntity.isStationFuel(new ItemStack(Items.COAL)), "nor for the station");
        helper.succeed();
    }

    @BubieTest(template = FIELD, timeoutTicks = 200)
    public static void burnsFuelWhenTheBatteryIsEmpty(GameTestHelper helper) {
        floor(helper, Blocks.GRASS_BLOCK);
        BubieEntity bubie = bubie(helper, new BlockPos(7, 1, 7), JobType.FARMER, ItemStack.EMPTY,
                new BlockPos(5, 1, 5), new BlockPos(9, 2, 9));
        bubie.setEnergy(0);
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(bubie.getStatus() == Status.NO_ENERGY, "no energy, is " + bubie.getStatus());
            bubie.extra().setItem(BubieEntity.FUEL_SLOT, new ItemStack(Items.REDSTONE, 2));
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(bubie.getEnergy() >= 6000, "one redstone burnt, energy " + bubie.getEnergy());
            helper.assertTrue(bubie.extra().getItem(BubieEntity.FUEL_SLOT).getCount() == 1, "one redstone left");
        });
    }

    /** A name from the menu: formatting stripped, cut to 32, empty back to "Bubie"; it stays on the item. */
    @BubieTest(template = FIELD, timeoutTicks = 20)
    public static void renameFromTheMenu(GameTestHelper helper) {
        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(7, 1, 7));
        bubie.rename("  §cDigger  ");
        helper.assertTrue(bubie.hasCustomName() && bubie.getCustomName().getString().equals("Digger"),
                "formatting and spaces stripped, got " + bubie.getCustomName());
        helper.assertTrue(!bubie.isCustomNameVisible(), "the name shows when looked at, like a name tag");
        bubie.rename("A".repeat(60));
        helper.assertTrue(bubie.getCustomName().getString().length() == BubieEntity.MAX_NAME, "cut to " + BubieEntity.MAX_NAME);
        bubie.rename("Miner of the north");
        ItemStack item = com.bubie.item.BubieItem.capture(bubie);
        helper.assertTrue(item.getHoverName().getString().equals("Miner of the north"), "the item keeps the name, got " + item.getHoverName().getString());
        bubie.rename("   ");
        helper.assertTrue(!bubie.hasCustomName(), "an empty name clears it");
        helper.succeed();
    }

    /** Outfits ride in the packed look and in its NBT, and old saves without them read as the bare hoodie. */
    @BubieTest(template = FIELD, timeoutTicks = 20)
    public static void outfitsPackSaveAndSurviveTheItem(GameTestHelper helper) {
        for (com.bubie.entity.Outfit outfit : com.bubie.entity.Outfit.values()) {
            com.bubie.entity.Look look = new com.bubie.entity.Look(1, 3, 2, 6, 1, outfit.ordinal());
            helper.assertTrue(com.bubie.entity.Look.unpack(look.pack()).equals(look), "pack/unpack keeps " + outfit);
            var tag = look.save();
            helper.assertTrue(tag.getStringOr("Outfit", "").equals(outfit.id()), "NBT saves the outfit by name, got " + tag.getStringOr("Outfit", ""));
            helper.assertTrue(com.bubie.entity.Look.load(tag).equals(look), "NBT round-trip keeps " + outfit);
        }
        // every other field at once, to be sure the six outfit bits do not overlap the rest
        com.bubie.entity.Look busy = new com.bubie.entity.Look(7, 11, 7, 17, 9, com.bubie.entity.Outfit.ELF.ordinal());
        helper.assertTrue(com.bubie.entity.Look.unpack(busy.pack()).equals(busy), "outfit bits do not disturb the colours or face");

        com.bubie.entity.Look santa = new com.bubie.entity.Look(1, 3, 2, 6, 1, com.bubie.entity.Outfit.SANTA.ordinal());
        // an old save has no "Outfit" tag at all
        var legacy = santa.save();
        legacy.remove("Outfit");
        helper.assertTrue(com.bubie.entity.Look.load(legacy).outfitType() == com.bubie.entity.Outfit.NONE,
                "a save without Outfit is the bare hoodie");
        // and an old synced int has zeros in bits 21..26
        int oldPacked = 1 | 3 << 4 | 2 << 8 | 6 << 12 | 1 << 17;
        helper.assertTrue(com.bubie.entity.Look.unpack(oldPacked).outfitType() == com.bubie.entity.Outfit.NONE,
                "an old packed look is the bare hoodie");
        helper.assertTrue(com.bubie.entity.Look.load(new net.minecraft.nbt.CompoundTag()).outfitType() == com.bubie.entity.Outfit.NONE,
                "an empty tag is the bare hoodie");
        var unknown = santa.save();
        unknown.putString("Outfit", "reindeer");
        helper.assertTrue(com.bubie.entity.Look.load(unknown).outfitType() == com.bubie.entity.Outfit.NONE,
                "an unknown outfit id falls back to the bare hoodie");

        // the entity and its folded item keep the outfit
        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(7, 1, 7));
        bubie.setLook(santa);
        ItemStack item = com.bubie.item.BubieItem.capture(bubie);
        var data = item.get(DataComponents.CUSTOM_DATA);
        helper.assertTrue(data != null, "the item carries the Bubie data");
        var saved = com.bubie.entity.Look.load(data.copyTag().getCompoundOrEmpty("Bubie").getCompoundOrEmpty("Look"));
        helper.assertTrue(saved.equals(santa), "the item keeps the outfit, got " + saved);
        helper.succeed();
    }

    /** A lumberjack still deposits its logs into the chest even when another tree in the area is unreachable/blacklisted. */
    @BubieTest(template = FIELD, timeoutTicks = 1600)
    public static void lumberjackDepositsEvenWithBlacklistedTree(GameTestHelper helper) {
        floor(helper, Blocks.GRASS_BLOCK);
        BlockState leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1);
        BlockPos good = new BlockPos(6, 1, 6);
        for (int y = 0; y < 4; y++) helper.setBlock(good.above(y), Blocks.OAK_LOG);
        helper.setBlock(good.above(4), leaves);
        BlockPos bad = new BlockPos(12, 1, 12);
        for (int y = 0; y < 4; y++) helper.setBlock(bad.above(y), Blocks.OAK_LOG);
        helper.setBlock(bad.above(4), leaves);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int y = 1; y <= 5; y++) {
            if (dx == 0 && dz == 0) continue;
            helper.setBlock(new BlockPos(12 + dx, y, 12 + dz), Blocks.BEDROCK);
        }
        helper.setBlock(new BlockPos(12, 6, 12), Blocks.BEDROCK);
        BubieEntity bubie = bubie(helper, new BlockPos(4, 1, 6), JobType.LUMBERJACK, new ItemStack(Items.IRON_AXE),
                new BlockPos(4, 1, 4), new BlockPos(13, 8, 13));
        helper.succeedWhen(() -> helper.assertTrue(inChest(helper, Items.OAK_LOG) >= 4,
                "4 logs deposited despite unreachable tree; status=" + bubie.getStatus() + ", carrying=" + bubie.storage().getItems()));
    }

    /** Every outfit is its own set in the editor, and its two textures are really shipped with the mod. */
    @BubieTest(template = FIELD, timeoutTicks = 20)
    public static void outfitsShipTheirTextures(GameTestHelper helper) {
        ClassLoader resources = com.bubie.Bubie.class.getClassLoader();
        for (com.bubie.entity.Outfit outfit : com.bubie.entity.Outfit.values()) {
            if (outfit == com.bubie.entity.Outfit.NONE) continue;
            helper.assertTrue(outfit.bodyTexture() != null && outfit.texture3d() != null, outfit + " names its textures");
            for (String kind : new String[]{"_body.png", "_3d.png"}) {
                String path = "assets/bubie/textures/entity/outfit/" + outfit.id() + kind;
                helper.assertTrue(resources.getResource(path) != null, path + " ships with the mod");
            }
        }
        // the maid arrived as a set of its own
        helper.assertTrue(com.bubie.entity.Outfit.of(com.bubie.entity.OutfitSet.MAID).length == 1
                        && com.bubie.entity.Outfit.of(com.bubie.entity.OutfitSet.MAID)[0] == com.bubie.entity.Outfit.MAID,
                "the Maid outfit is its own set");
        helper.succeed();
    }


    @BubieTest(template = FIELD, timeoutTicks = 200)
    public static void followModePlacesTorchInDarkness(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(7, 1, 7));
        bubie.setEnergy(40000);
        bubie.insert(new ItemStack(Items.TORCH, 4));
        bubie.setMode(Mode.FOLLOW);
        helper.assertTrue(com.bubie.entity.ai.FollowOwnerGoal.placeTorch(bubie, null), "a torch was placed");
        helper.assertTrue(helper.getBlockState(new BlockPos(7, 1, 7)).is(Blocks.TORCH), "the torch stands at its feet");
        helper.assertTrue(bubie.count(Items.TORCH) == 3, "one torch was spent, it has " + bubie.count(Items.TORCH));
        helper.assertTrue(!com.bubie.entity.ai.FollowOwnerGoal.placeTorch(bubie, null),
                "the spot it lit is skipped, not lit twice");
        helper.assertTrue(bubie.count(Items.TORCH) == 3, "and no second torch was spent");
        helper.succeed();
    }


    /** The deliver button walks a following Bubie home, unloads everything and leaves it following. */
    @BubieTest(template = FIELD, timeoutTicks = 1200)
    public static void deliverHomeDepositsStorageAndReturnsToFollow(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        BlockPos station = new BlockPos(11, 1, 11);
        helper.setBlock(station, Bubie.STATION.get());
        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(4, 1, 4));
        bubie.setEnergy(40000);
        bubie.setHome(helper.absolutePos(station));
        bubie.insert(new ItemStack(Items.OAK_LOG, 5));
        bubie.setMode(Mode.FOLLOW);
        helper.assertTrue(bubie.canDeliverHome(), "there is a Station and something to carry");
        bubie.deliverLootHome(null);
        helper.succeedWhen(() -> {
            helper.assertTrue(!bubie.hasStoredItems(), "the storage was unloaded; " + bubie.getStatus()
                    + " at " + helper.relativePos(bubie.blockPosition()));
            com.bubie.block.StationBlockEntity be = helper.getBlockEntity(station, com.bubie.block.StationBlockEntity.class);
            int logs = 0;
            for (int i = 0; i < com.bubie.block.StationBlockEntity.STORAGE; i++) {
                ItemStack stack = be.stackIn(i);
                if (stack.is(Items.OAK_LOG)) logs += stack.getCount();
            }
            helper.assertTrue(logs == 5, "5 logs in the Station, found " + logs);
            helper.assertTrue(bubie.getMode() == Mode.FOLLOW, "back to following, it is " + bubie.getMode());
        });
    }


    /** The Rancher shears, milks and breeds, all with vanilla animals. */
    @BubieTest(template = FIELD, timeoutTicks = 2400)
    public static void rancherShearsSheepMilksCowAndBreeds(GameTestHelper helper) {
        floor(helper, Blocks.GRASS_BLOCK);
        net.minecraft.world.entity.animal.sheep.Sheep sheep = helper.spawn(net.minecraft.world.entity.EntityTypes.SHEEP, new BlockPos(6, 1, 4));
        net.minecraft.world.entity.animal.cow.Cow cow = helper.spawn(net.minecraft.world.entity.EntityTypes.COW, new BlockPos(6, 1, 11));
        net.minecraft.world.entity.animal.pig.Pig pig1 = helper.spawn(net.minecraft.world.entity.EntityTypes.PIG, new BlockPos(12, 1, 4));
        net.minecraft.world.entity.animal.pig.Pig pig2 = helper.spawn(net.minecraft.world.entity.EntityTypes.PIG, new BlockPos(12, 1, 11));
        // they stand still, so the Bubie always finds them and the test is about the job, not about wandering animals
        for (net.minecraft.world.entity.Mob animal : java.util.List.of(sheep, cow, pig1, pig2)) {
            animal.setNoAi(true);
            animal.setPersistenceRequired();
        }
        helper.assertTrue(sheep.readyForShearing(), "a fresh sheep has wool");
        BubieEntity bubie = bubie(helper, new BlockPos(8, 1, 7), JobType.RANCHER, new ItemStack(Items.SHEARS),
                new BlockPos(1, 0, 1), new BlockPos(14, 4, 14));
        bubie.insert(new ItemStack(Items.BUCKET));
        bubie.insert(new ItemStack(Items.CARROT, 4));
        // the courtship only lasts a minute, so remember it happened instead of demanding it at the end
        boolean[] courted = {false};
        helper.succeedWhen(() -> {
            if (pig1.isInLove() || pig2.isInLove() || pig1.isBaby() || pig2.isBaby()) courted[0] = true;
            helper.assertTrue(!sheep.readyForShearing(), "the sheep was sheared; " + bubie.getStatus()
                    + " at " + helper.relativePos(bubie.blockPosition()));
            helper.assertTrue(inChest(helper, Items.WOOL.white()) >= 1, "wool in the chest, it has "
                    + inChest(helper, Items.WOOL.white()));
            helper.assertTrue(inChest(helper, Items.MILK_BUCKET) >= 1, "milk in the chest, it has "
                    + inChest(helper, Items.MILK_BUCKET) + "; " + bubie.getStatus());
            helper.assertTrue(courted[0], "the pigs were fed and are courting");
        });
    }


    /** How many torches stand in a box around a spot. */
    private static int countTorches(GameTestHelper helper, BlockPos around, int r) {
        int n = 0;
        for (int x = -r; x <= r; x++) {
            for (int y = -2; y <= 2; y++) {
                for (int z = -r; z <= r; z++) {
                    BlockPos p = around.offset(x, y, z);
                    if (p.getX() < 0 || p.getX() > 15 || p.getZ() < 0 || p.getZ() > 15 || p.getY() < 1 || p.getY() > 9) continue;
                    if (helper.getBlockState(p).is(Blocks.TORCH)) n++;
                }
            }
        }
        return n;
    }

    /** A player's hit is ignored (the user complaint: "I keep killing him"); the rest of the world can still hurt it. */
    @BubieTest(template = FIELD, timeoutTicks = 100)
    public static void playersCannotHurtTheBubie(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(7, 1, 7));
        net.minecraft.server.level.ServerPlayer player =
                net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(helper.getLevel());
        float before = bubie.getHealth();
        helper.assertTrue(!bubie.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 100.0F),
                "a player's sword does nothing");
        helper.assertTrue(!bubie.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 100.0F)
                && bubie.getHealth() == before, "and it keeps its health");
        helper.assertTrue(bubie.hurtServer(helper.getLevel(), helper.getLevel().damageSources().magic(), 3.0F) && bubie.getHealth() < before,
                "the world can still hurt it, so it still shuts down into its item");
        helper.succeed();
    }

}
