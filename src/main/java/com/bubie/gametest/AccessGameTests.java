package com.bubie.gametest;

import com.bubie.Bubie;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.JobType;
import com.bubie.entity.Mode;
import com.bubie.entity.WorkArea;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** Getting there when no path does: digging down a pit, cutting steps up a cliff, and closing the way afterwards. */
public class AccessGameTests {
    private static void fill(GameTestHelper helper, int x0, int y0, int z0, int x1, int y1, int z1, Block block) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) {
            helper.setBlock(new BlockPos(x, y, z), block);
        }
    }

    /** Holes left in a box (other than the ones listed as meant to be open). */
    private static int holes(GameTestHelper helper, int x0, int y0, int z0, int x1, int y1, int z1, java.util.Set<BlockPos> open) {
        int n = 0;
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) {
            BlockPos p = new BlockPos(x, y, z);
            if (!open.contains(p) && helper.getBlockState(p).isAir()) n++;
        }
        return n;
    }

    /** A 1x1 area seven blocks deep: no room for stairs, so it digs down under itself, climbs out and fills its way back in. */
    @BubieTest(template = BubieGameTests.FIELD, timeoutTicks = 3600)
    public static void quarryDigsANarrowShaftAndClosesItsWayOut(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.STONE);
        fill(helper, 4, 1, 4, 12, 7, 12, Blocks.STONE);
        BubieEntity bubie = BubieGameTests.bubie(helper, new BlockPos(8, 8, 7), JobType.QUARRY, new ItemStack(Items.IRON_PICKAXE),
                new BlockPos(8, 1, 8), new BlockPos(8, 7, 8));
        java.util.Set<BlockPos> shaft = new java.util.HashSet<>();
        for (int y = 1; y <= 7; y++) shaft.add(new BlockPos(8, y, 8));
        helper.succeedWhen(() -> {
            for (BlockPos p : shaft) {
                helper.assertTrue(helper.getBlockState(p).isAir(), "shaft dug at " + p + "; " + bubie.getStatus() + " at "
                        + helper.relativePos(bubie.blockPosition()));
            }
            // it keeps the cobblestone (filler), but comes back up to its chest
            helper.assertTrue(bubie.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(helper.absolutePos(BubieGameTests.CHEST))) <= 6 * 6,
                    "back at its chest; " + bubie.getStatus() + " at " + helper.relativePos(bubie.blockPosition()));
            int left = holes(helper, 4, 1, 4, 12, 7, 12, shaft);
            helper.assertTrue(left == 0, left + " holes left outside the area; " + bubie.getStatus() + " at "
                    + helper.relativePos(bubie.blockPosition()));
        });
    }

    /** The tree stands on a cliff five blocks high: it cuts steps up, fells it, and fills the steps in again. */
    @BubieTest(template = BubieGameTests.FIELD, timeoutTicks = 3600)
    public static void lumberjackCutsStepsUpACliff(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.GRASS_BLOCK);
        fill(helper, 0, 1, 10, 15, 5, 15, Blocks.STONE);
        BlockPos trunk = new BlockPos(8, 6, 13);
        helper.setBlock(trunk.below(), Blocks.GRASS_BLOCK);
        for (int y = 0; y < 3; y++) helper.setBlock(trunk.above(y), Blocks.OAK_LOG);
        BlockState leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1);
        helper.setBlock(trunk.above(3), leaves);
        BubieEntity bubie = BubieGameTests.bubie(helper, new BlockPos(8, 1, 5), JobType.LUMBERJACK, new ItemStack(Items.IRON_PICKAXE),
                new BlockPos(1, 1, 1), new BlockPos(14, 9, 14));
        helper.succeedWhen(() -> {
            for (int y = 0; y < 3; y++) {
                helper.assertTrue(!helper.getBlockState(trunk.above(y)).is(Blocks.OAK_LOG), "log " + y + " felled; "
                        + bubie.getStatus() + " at " + helper.relativePos(bubie.blockPosition()));
            }
            helper.assertTrue(BubieGameTests.inChest(helper, Items.OAK_LOG) >= 3, "logs in the chest; " + bubie.getStatus());
            int left = holes(helper, 0, 1, 10, 15, 5, 15, java.util.Set.of());
            helper.assertTrue(left == 0, left + " steps still cut in the cliff; " + bubie.getStatus() + " at "
                    + helper.relativePos(bubie.blockPosition()));
        });
    }

    /** Scars opened to reach a job are saved with the entity and still closed after a save/load cycle. */
    @BubieTest(template = BubieGameTests.FIELD, timeoutTicks = 3600)
    public static void scarsSurviveEntitySaveAndLoad(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.GRASS_BLOCK);
        fill(helper, 0, 1, 10, 15, 5, 15, Blocks.STONE);
        BlockPos trunk = new BlockPos(8, 6, 13);
        helper.setBlock(trunk.below(), Blocks.GRASS_BLOCK);
        for (int y = 0; y < 3; y++) helper.setBlock(trunk.above(y), Blocks.OAK_LOG);
        helper.setBlock(trunk.above(3), Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1));
        BubieEntity first = BubieGameTests.bubie(helper, new BlockPos(8, 1, 5), JobType.LUMBERJACK, new ItemStack(Items.IRON_PICKAXE),
                new BlockPos(1, 1, 1), new BlockPos(14, 9, 14));

        final boolean[] reloaded = {false};
        final BubieEntity[] active = {first};
        helper.succeedWhen(() -> {
            if (!reloaded[0]) {
                for (int y = 0; y < 3; y++) {
                    helper.assertTrue(!helper.getBlockState(trunk.above(y)).is(Blocks.OAK_LOG), "waiting for tree to be felled");
                }
                int opened = holes(helper, 0, 1, 10, 15, 5, 15, java.util.Set.of());
                helper.assertTrue(opened > 0, "expected open scars on the cliff before reload");
                var out = net.minecraft.world.level.storage.TagValueOutput.createWithContext(
                        net.minecraft.util.ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
                first.saveWithoutId(out);
                net.minecraft.nbt.CompoundTag saved = out.buildResult();
                net.minecraft.world.phys.Vec3 pos = first.position();
                first.discard();
                BubieEntity copy = helper.spawn(com.bubie.Bubie.BUBIE_ENTITY.get(), helper.relativePos(first.blockPosition()));
                copy.load(net.minecraft.world.level.storage.TagValueInput.create(
                        net.minecraft.util.ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), saved));
                copy.snapTo(pos.x, pos.y, pos.z, first.getYRot(), first.getXRot());
                active[0] = copy;
                reloaded[0] = true;
            }
            helper.assertTrue(BubieGameTests.inChest(helper, Items.OAK_LOG) >= 3, "logs in the chest; " + active[0].getStatus());
            int left = holes(helper, 0, 1, 10, 15, 5, 15, java.util.Set.of());
            helper.assertTrue(left == 0, left + " scars still open after reload; " + active[0].getStatus() + " at "
                    + helper.relativePos(active[0].blockPosition()));
        });
    }

    /**
     * A closed oak door in a cobblestone room between the Bubie and its chest: it opens it, walks in, deposits, and the
     * door is shut again behind it. (Bedrock floor and cobblestone, so it cannot just dig its own way in.)
     */
    @BubieTest(template = BubieGameTests.FIELD, timeoutTicks = 2400)
    public static void bubieOpensWoodenDoorToDeposit(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.BEDROCK); // nothing to dig: the way in is the door
        // a 5x5 room of cobblestone from x 6..10, z 11..15, hollow inside (x 7..9, y 1..2, z 12..14)
        for (int x = 6; x <= 10; x++) {
            for (int z = 11; z <= 15; z++) {
                for (int y = 1; y <= 3; y++) {
                    boolean inside = x >= 7 && x <= 9 && z >= 12 && z <= 14 && y <= 2;
                    boolean doorway = x == 8 && z == 11 && y <= 2;
                    if (inside || doorway) continue;
                    helper.setBlock(new BlockPos(x, y, z), Blocks.COBBLESTONE);
                }
            }
        }
        BlockPos door = new BlockPos(8, 1, 11);
        BlockState lower = Blocks.OAK_DOOR.defaultBlockState()
                .setValue(DoorBlock.FACING, Direction.NORTH)
                .setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER)
                .setValue(DoorBlock.OPEN, false);
        helper.setBlock(door, lower);
        helper.setBlock(door.above(), lower.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));

        BlockPos chest = new BlockPos(8, 1, 14); // deep enough that it has to walk in, not deposit from the doorway
        helper.setBlock(chest, Blocks.CHEST);
        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(8, 1, 6));
        bubie.setEnergy(40000);
        bubie.setJob(JobType.COLLECTOR);
        bubie.setChest(helper.absolutePos(chest));
        bubie.setArea(WorkArea.of(helper.absolutePos(new BlockPos(1, 1, 1)), helper.absolutePos(new BlockPos(14, 6, 15))));
        bubie.insert(new ItemStack(Items.OAK_LOG, 4));
        bubie.setMode(Mode.WORK);

        boolean[] opened = {false};
        int[] ticksAfterDeposit = {-1};
        helper.succeedWhen(() -> {
            if (helper.getBlockState(door).getValue(DoorBlock.OPEN)) opened[0] = true;
            helper.assertTrue(opened[0], "the Bubie opens the door to get in; " + bubie.getStatus() + " at "
                    + helper.relativePos(bubie.blockPosition()));
            int logs = BubieGameTests.inChestAt(helper, chest, Items.OAK_LOG);
            if (logs < 4) {
                helper.assertTrue(false, "logs in the chest, it has " + logs + "; " + bubie.getStatus() + " at "
                        + helper.relativePos(bubie.blockPosition()));
            }
            if (ticksAfterDeposit[0] < 0) ticksAfterDeposit[0] = 0;
            else ticksAfterDeposit[0]++;
            if (ticksAfterDeposit[0] > 80) {
                helper.assertTrue(!helper.getBlockState(door).getValue(DoorBlock.OPEN), "the door is closed again behind it");
            }
        });
    }

    /**
     * A one-block pit high on a stone wall, out of reach from the floor: the Quarry cuts steps up the wall to it (or
     * stacks a block under itself) instead of standing under it.
     */
    @BubieTest(template = BubieGameTests.FIELD, timeoutTicks = 800)
    public static void quarryClimbsToABlockHighOnAWall(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.STONE);
        fill(helper, 10, 1, 1, 15, 9, 14, Blocks.STONE);
        BlockPos ore = new BlockPos(10, 7, 7);
        helper.setBlock(ore, Blocks.IRON_ORE);
        BubieEntity bubie = BubieGameTests.bubie(helper, new BlockPos(5, 1, 7), JobType.QUARRY, new ItemStack(Items.IRON_PICKAXE),
                ore, ore);
        helper.succeedWhen(() -> helper.assertTrue(helper.getBlockState(ore).isAir(), "the block up the wall is dug; "
                + bubie.getStatus() + " at " + helper.relativePos(bubie.blockPosition())));
    }

    /**
     * A block in a ceiling over open ground, out of reach and with no wall to cut steps in: it climbs on blocks of its
     * own, and takes the column down again once the job is done.
     */
    @BubieTest(template = BubieGameTests.FIELD, timeoutTicks = 1200)
    public static void quarryStacksBlocksToReachTheCeiling(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.STONE);
        fill(helper, 6, 8, 4, 14, 8, 10, Blocks.STONE); // a ceiling seven blocks over the floor
        BlockPos ore = new BlockPos(10, 8, 7);
        helper.setBlock(ore, Blocks.IRON_ORE);
        BubieEntity bubie = BubieGameTests.bubie(helper, new BlockPos(5, 1, 7), JobType.QUARRY, new ItemStack(Items.IRON_PICKAXE),
                ore, ore);
        bubie.insert(new ItemStack(Items.COBBLESTONE, 16));
        boolean[] climbed = {false};
        helper.onEachTick(() -> {
            if (!climbed[0]) climbed[0] = cobblestone(helper) > 0;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(helper.getBlockState(ore).isAir(), "the block in the ceiling is dug; "
                    + bubie.getStatus() + " at " + helper.relativePos(bubie.blockPosition()));
            helper.assertTrue(climbed[0], "it climbed on blocks of its own");
            int left = cobblestone(helper);
            helper.assertTrue(left == 0, left + " blocks of its column still standing; " + bubie.getStatus() + " at "
                    + helper.relativePos(bubie.blockPosition()));
        });
    }

    private static int cobblestone(GameTestHelper helper) {
        int n = 0;
        for (int x = 0; x <= 15; x++) for (int y = 1; y <= 7; y++) for (int z = 0; z <= 15; z++) {
            if (helper.getBlockState(new BlockPos(x, y, z)).is(Blocks.COBBLESTONE)) n++;
        }
        return n;
    }
}
