package com.bubie.gametest;

import com.bubie.Bubie;
import com.bubie.BubieConfig;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.JobType;
import com.bubie.entity.Mode;
import com.bubie.entity.ai.EscortMineGoal;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A Miner that follows its owner takes the ores it passes (no area, no chest), and only the ones it may take. */
@GameTestHolder(Bubie.MOD_ID)
@PrefixGameTestTemplate(false)
public class EscortMineGameTests {
    private static BubieEntity miner(GameTestHelper helper, ItemStack pickaxe) {
        BubieGameTests.floor(helper, Blocks.STONE);
        BubieEntity b = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(7, 1, 7));
        b.setEnergy(40000);
        b.setItemSlot(EquipmentSlot.MAINHAND, pickaxe);
        b.setJob(JobType.MINER);
        b.setMode(Mode.FOLLOW);
        return b;
    }

    /** The ore open to the air goes (and its drop is in storage); a buried one and ancient debris beyond the tool stay. */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 400)
    public static void followingMinerTakesOnlyExposedOresItsToolCanHarvest(GameTestHelper helper) {
        BubieEntity b = miner(helper, new ItemStack(Items.IRON_PICKAXE));
        BlockPos exposed = new BlockPos(9, 1, 7), buried = new BlockPos(9, 2, 11), debris = new BlockPos(5, 1, 7);
        helper.setBlock(exposed, Blocks.IRON_ORE);
        helper.setBlock(debris, Blocks.ANCIENT_DEBRIS);
        // buried: stone on all sides, so no face is open to air
        for (int x = 8; x <= 10; x++) for (int y = 1; y <= 3; y++) for (int z = 10; z <= 12; z++) helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        helper.setBlock(buried, Blocks.IRON_ORE);
        BlockPos anchor = helper.absolutePos(new BlockPos(7, 1, 7));
        helper.assertTrue(EscortMineGoal.find(b, anchor) != null, "it sees the exposed iron ore");
        helper.assertTrue(EscortMineGoal.find(b, anchor).equals(helper.absolutePos(exposed)),
                "and picks that one, not the buried one or the ancient debris its iron pickaxe cannot harvest");
        EscortMineGoal goal = new EscortMineGoal(b);
        helper.onEachTick(() -> {
            BlockPos next = EscortMineGoal.find(b, anchor);
            if (next != null) goal.mineForTest(next);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(helper.getBlockState(exposed).isAir(), "the exposed ore is mined");
            helper.assertTrue(b.count(Items.RAW_IRON) >= 1, "its raw iron is in storage");
            helper.assertTrue(helper.getBlockState(buried).is(Blocks.IRON_ORE), "the buried ore is left alone");
            helper.assertTrue(helper.getBlockState(debris).is(Blocks.ANCIENT_DEBRIS), "so is the ancient debris");
        });
    }

    /** Only a Miner that follows works this way: in Work or Stay, or with another job, the goal does not apply. */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 20)
    public static void escortMiningAppliesOnlyToAFollowingMiner(GameTestHelper helper) {
        BubieEntity b = miner(helper, new ItemStack(Items.IRON_PICKAXE));
        helper.assertTrue(EscortMineGoal.applies(b), "a following Miner escorts");
        b.setMode(Mode.STAY);
        helper.assertTrue(!EscortMineGoal.applies(b), "a staying one does not");
        b.setMode(Mode.FOLLOW);
        b.setJob(JobType.LUMBERJACK);
        helper.assertTrue(!EscortMineGoal.applies(b), "nor does another job");
        b.setJob(JobType.MINER);
        // all within this tick, and back to what it was: another test may be counting on the chip setting
        boolean before = BubieConfig.ADVANCED_JOBS_NEED_CHIP.get();
        BubieConfig.ADVANCED_JOBS_NEED_CHIP.set(true);
        boolean free = EscortMineGoal.applies(b);
        BubieConfig.ADVANCED_JOBS_NEED_CHIP.set(before);
        helper.assertTrue(free, "a Miner needs no Program Chip, even on a server that asks for one for other jobs");
        while (b.hasFreeSlot()) b.insert(new ItemStack(Items.COBBLESTONE, 64));
        helper.assertTrue(!EscortMineGoal.applies(b), "nor one with a full storage, which would leave the ores on the ground");
        helper.succeed();
    }

    /**
     * An ore that only touches a pocket of air hidden inside a wall is not taken, even when it is the nearest: the Bubie
     * goes for the farther one it can see. Taking ores through a wall looked like a cheat.
     */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 20)
    public static void followingMinerOnlyTakesTheOresItCanSee(GameTestHelper helper) {
        BubieEntity b = miner(helper, new ItemStack(Items.IRON_PICKAXE));
        BlockPos hidden = new BlockPos(10, 1, 7), seen = new BlockPos(3, 1, 7);
        // a stone cube with a pocket of air in its middle, right above the ore
        for (int x = 9; x <= 11; x++) for (int y = 1; y <= 3; y++) for (int z = 6; z <= 8; z++) helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        helper.setBlock(new BlockPos(10, 2, 7), Blocks.AIR);
        helper.setBlock(hidden, Blocks.IRON_ORE);
        helper.setBlock(seen, Blocks.IRON_ORE);
        BlockPos anchor = helper.absolutePos(new BlockPos(7, 1, 7));
        helper.assertTrue(EscortMineGoal.isMinable(b, helper.absolutePos(hidden)), "the hidden ore is open to air (the pocket)");
        helper.assertTrue(!EscortMineGoal.canSee(b, helper.absolutePos(hidden)), "but the Bubie cannot see it through the stone");
        BlockPos found = EscortMineGoal.find(b, anchor);
        helper.assertTrue(helper.absolutePos(seen).equals(found), "so it picks the ore in view, got " + found);
        helper.succeed();
    }

    /**
     * Once on a vein it finishes it: the ores the first one uncovered come next, even with another ore in plain view
     * and nearer, and it does not stop between them.
     */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 600)
    public static void followingMinerFinishesTheVeinItStarted(GameTestHelper helper) {
        BubieEntity b = miner(helper, new ItemStack(Items.DIAMOND_PICKAXE));
        // a vein of three running into a stone wall: only the first one shows
        for (int x = 9; x <= 12; x++) for (int y = 1; y <= 2; y++) for (int z = 6; z <= 8; z++) helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        BlockPos v1 = new BlockPos(9, 1, 7), v2 = new BlockPos(10, 1, 7), v3 = new BlockPos(11, 1, 7);
        for (BlockPos v : java.util.List.of(v1, v2, v3)) helper.setBlock(v, Blocks.IRON_ORE);
        // another ore out in the open, nearer to the Bubie than the back of the vein
        BlockPos other = new BlockPos(6, 1, 9);
        helper.setBlock(other, Blocks.IRON_ORE);
        BlockPos anchor = helper.absolutePos(new BlockPos(7, 1, 7));
        EscortMineGoal goal = new EscortMineGoal(b);
        java.util.List<BlockPos> order = new java.util.ArrayList<>();
        int[] idle = {0};
        helper.onEachTick(() -> {
            goal.tickForTest(anchor);
            for (BlockPos p : java.util.List.of(v1, v2, v3, other)) {
                if (!order.contains(p) && helper.getBlockState(p).isAir()) order.add(p);
            }
            if (goal.targetForTest() == null && order.size() < 4) idle[0]++;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(order.size() == 4, "every ore is mined, got " + order);
            helper.assertTrue(order.indexOf(other) == 3, "the vein first, the other ore last: " + order);
            helper.assertTrue(idle[0] == 0, "no pause between ores, idle for " + idle[0] + " ticks");
        });
    }

    /**
     * The Miner works by following: Work mode is refused, and a Miner saved working an area (before the Vein and Tunnel
     * modes went away) loads following its owner.
     */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 20)
    public static void minerHasNoWorkModeAndOldSavesFollow(GameTestHelper helper) {
        BubieEntity b = miner(helper, new ItemStack(Items.IRON_PICKAXE));
        b.setMode(Mode.WORK);
        helper.assertTrue(b.getMode() == Mode.FOLLOW, "a Miner can't be set to work, is " + b.getMode());
        net.minecraft.nbt.CompoundTag saved = new net.minecraft.nbt.CompoundTag();
        b.addAdditionalSaveData(saved);
        saved.putByte("Mode", (byte) Mode.WORK.ordinal());
        saved.putByte("MineMode", (byte) 1); // the old Tunnel mode, now ignored
        BubieEntity loaded = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(3, 1, 3));
        loaded.readAdditionalSaveData(saved);
        helper.assertTrue(loaded.getJob() == JobType.MINER, "still a Miner, is " + loaded.getJob());
        helper.assertTrue(loaded.getMode() == Mode.FOLLOW, "an old save working an area follows now, is " + loaded.getMode());
        helper.succeed();
    }
}
