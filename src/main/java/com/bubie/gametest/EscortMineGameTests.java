package com.bubie.gametest;

import com.bubie.Bubie;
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
        helper.succeed();
    }
}
