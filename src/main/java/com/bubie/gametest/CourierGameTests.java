package com.bubie.gametest;

import com.bubie.Bubie;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.CourierMode;
import com.bubie.entity.JobType;
import com.bubie.entity.Mode;
import com.bubie.entity.WorkArea;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

/** The Courier's two modes: emptying the area into its chest (GATHER) and filing its chest into the area (SORT). */
public class CourierGameTests {

    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 2400)
    public static void courierSortsIntoFramedMatchingAndEmptyChests(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.STONE);
        BlockPos source = new BlockPos(2, 1, 2);
        BlockPos framed = new BlockPos(11, 1, 2);
        BlockPos holds = new BlockPos(11, 1, 7);
        BlockPos empty = new BlockPos(11, 1, 12);
        helper.setBlock(source, Blocks.CHEST);
        helper.setBlock(framed, Blocks.CHEST);
        helper.setBlock(holds, Blocks.CHEST);
        helper.setBlock(empty, Blocks.CHEST);
        // the framed chest asks for iron; the second one already holds wood; the third is empty
        ChestBlockEntity src = helper.getBlockEntity(source);
        src.setItem(0, new ItemStack(Items.COAL, 16));
        src.setItem(1, new ItemStack(Items.IRON_INGOT, 16));
        src.setItem(2, new ItemStack(Items.OAK_LOG, 16));
        ChestBlockEntity holdsChest = helper.getBlockEntity(holds);
        holdsChest.setItem(0, new ItemStack(Items.OAK_LOG, 1));
        // a frame sits in the block in front of what it hangs on, facing away from it
        ItemFrame frame = new ItemFrame(helper.getLevel(), helper.absolutePos(framed).above(), Direction.UP);
        frame.setItem(new ItemStack(Items.IRON_INGOT));
        helper.getLevel().addFreshEntity(frame);

        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(6, 1, 6));
        bubie.setEnergy(40000);
        bubie.setJob(JobType.COURIER);
        bubie.setCourierMode(CourierMode.SORT);
        bubie.setChest(helper.absolutePos(source));
        bubie.setArea(WorkArea.of(helper.absolutePos(new BlockPos(1, 1, 1)), helper.absolutePos(new BlockPos(13, 4, 14))));
        bubie.setMode(Mode.WORK);

        helper.succeedWhen(() -> {
            int iron = BubieGameTests.inChestAt(helper, framed, Items.IRON_INGOT);
            int wood = BubieGameTests.inChestAt(helper, holds, Items.OAK_LOG);
            int coal = BubieGameTests.inChestAt(helper, empty, Items.COAL);
            String where = "; " + bubie.getStatus() + " at " + helper.relativePos(bubie.blockPosition()) + ", carrying "
                    + bubie.storage().getItem(0);
            helper.assertTrue(iron == 16, "iron filed into the chest with the iron frame, it has " + iron + where);
            helper.assertTrue(wood == 17, "wood joined the chest that already had wood, it has " + wood + where);
            helper.assertTrue(coal == 16, "coal went to the empty chest, it has " + coal + where);
        });
    }

    /** GATHER still works: the containers of the area are emptied into the Courier's own chest. */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 1600)
    public static void courierGathersIntoItsOwnChest(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.STONE);
        BlockPos source = new BlockPos(11, 1, 11);
        helper.setBlock(source, Blocks.CHEST);
        ChestBlockEntity src = helper.getBlockEntity(source);
        src.setItem(0, new ItemStack(Items.COAL, 7));
        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(6, 1, 6));
        bubie.setEnergy(40000);
        bubie.setJob(JobType.COURIER); // GATHER is the default
        bubie.setChest(helper.absolutePos(BubieGameTests.CHEST));
        helper.setBlock(BubieGameTests.CHEST, Blocks.CHEST);
        bubie.setArea(WorkArea.of(helper.absolutePos(new BlockPos(1, 1, 1)), helper.absolutePos(new BlockPos(13, 4, 14))));
        bubie.setMode(Mode.WORK);
        helper.succeedWhen(() -> helper.assertTrue(BubieGameTests.inChest(helper, Items.COAL) == 7,
                "coal in its own chest, it has " + BubieGameTests.inChest(helper, Items.COAL) + "; " + bubie.getStatus()));
    }

    /** A chest with two Item Frames accepts both items, and a full framed chest is skipped for the next valid chest. */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 2400)
    public static void courierSortsMultiFrameAndSkipsFullChests(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.STONE);
        BlockPos source = new BlockPos(2, 1, 2);
        BlockPos fullIron = new BlockPos(11, 1, 2);
        BlockPos multi = new BlockPos(11, 1, 7);
        helper.setBlock(source, Blocks.CHEST);
        helper.setBlock(fullIron, Blocks.CHEST);
        helper.setBlock(multi, Blocks.CHEST);

        // fill fullIron completely with stone so iron cannot fit there
        ChestBlockEntity full = helper.getBlockEntity(fullIron);
        for (int i = 0; i < full.getContainerSize(); i++) full.setItem(i, new ItemStack(Items.STONE, 64));
        ItemFrame fullFrame = new ItemFrame(helper.getLevel(), helper.absolutePos(fullIron).above(), Direction.UP);
        fullFrame.setItem(new ItemStack(Items.IRON_INGOT));
        helper.getLevel().addFreshEntity(fullFrame);

        // multi has BOTH an iron frame (top) and a gold frame (west)
        ItemFrame ironFrame = new ItemFrame(helper.getLevel(), helper.absolutePos(multi).above(), Direction.UP);
        ironFrame.setItem(new ItemStack(Items.IRON_INGOT));
        helper.getLevel().addFreshEntity(ironFrame);
        ItemFrame goldFrame = new ItemFrame(helper.getLevel(), helper.absolutePos(multi).west(), Direction.WEST);
        goldFrame.setItem(new ItemStack(Items.GOLD_INGOT));
        helper.getLevel().addFreshEntity(goldFrame);

        ChestBlockEntity src = helper.getBlockEntity(source);
        src.setItem(0, new ItemStack(Items.IRON_INGOT, 8));
        src.setItem(1, new ItemStack(Items.GOLD_INGOT, 8));

        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(6, 1, 6));
        bubie.setEnergy(40000);
        bubie.setJob(JobType.COURIER);
        bubie.setCourierMode(CourierMode.SORT);
        bubie.setChest(helper.absolutePos(source));
        bubie.setArea(WorkArea.of(helper.absolutePos(new BlockPos(1, 1, 1)), helper.absolutePos(new BlockPos(13, 4, 14))));
        bubie.setMode(Mode.WORK);

        helper.succeedWhen(() -> {
            int iron = BubieGameTests.inChestAt(helper, multi, Items.IRON_INGOT);
            int gold = BubieGameTests.inChestAt(helper, multi, Items.GOLD_INGOT);
            helper.assertTrue(iron == 8 && gold == 8,
                    "both iron (" + iron + ") and gold (" + gold + ") filed into multi-frame chest; status=" + bubie.getStatus());
        });
    }
}
