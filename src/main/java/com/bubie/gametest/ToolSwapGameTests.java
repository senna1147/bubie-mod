package com.bubie.gametest;

import com.bubie.Bubie;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.JobType;
import com.bubie.entity.Mode;
import com.bubie.entity.WorkArea;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Automatic tool selection from storage (shovel for dirt, pickaxe for stone, spare when worn) and keep rules. */
@GameTestHolder(Bubie.MOD_ID)
@PrefixGameTestTemplate(false)
public class ToolSwapGameTests {

    private static ItemStack findTool(BubieEntity bubie, Item item) {
        if (bubie.getTool().is(item)) return bubie.getTool();
        for (int i = 0; i < BubieEntity.STORAGE_SLOTS; i++) {
            ItemStack s = bubie.storage().getItem(i);
            if (s.is(item)) return s;
        }
        return ItemStack.EMPTY;
    }

    /** Quarry starts with a pickaxe in hand and a shovel in storage: swaps to the shovel for dirt, then back for stone. */
    @GameTest(template = BubieGameTests.FIELD, batch = "tool_swap", timeoutTicks = 1600)
    public static void quarrySwapsShovelForDirtAndPickaxeForStone(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.STONE);
        for (int x = 7; x <= 8; x++) {
            for (int z = 7; z <= 8; z++) {
                helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
                helper.setBlock(new BlockPos(x, 2, z), Blocks.DIRT);
            }
        }
        BubieEntity bubie = BubieGameTests.bubie(helper, new BlockPos(5, 1, 7), JobType.QUARRY,
                new ItemStack(Items.IRON_PICKAXE), new BlockPos(7, 1, 7), new BlockPos(8, 2, 8));
        bubie.insert(new ItemStack(Items.IRON_SHOVEL));

        boolean[] heldShovel = {false};
        helper.succeedWhen(() -> {
            if (bubie.getTool().is(Items.IRON_SHOVEL)) heldShovel[0] = true;
            for (int x = 7; x <= 8; x++) {
                for (int z = 7; z <= 8; z++) {
                    helper.assertBlockPresent(Blocks.AIR, new BlockPos(x, 2, z));
                    helper.assertBlockPresent(Blocks.AIR, new BlockPos(x, 1, z));
                }
            }
            ItemStack shovel = findTool(bubie, Items.IRON_SHOVEL);
            ItemStack pick = findTool(bubie, Items.IRON_PICKAXE);
            helper.assertTrue(heldShovel[0], "should have swapped to the shovel for dirt");
            helper.assertTrue(!shovel.isEmpty() && shovel.getDamageValue() >= 4,
                    "shovel should have dug the 4 dirt blocks, damage=" + shovel.getDamageValue());
            helper.assertTrue(!pick.isEmpty() && pick.getDamageValue() >= 4,
                    "pickaxe should have mined the 4 stone blocks, damage=" + pick.getDamageValue());
        });
    }

    /** Unloading keeps usable spare tools in storage, while unloading loot and worn-out tools into the chest. */
    @GameTest(template = BubieGameTests.FIELD, batch = "tool_swap", timeoutTicks = 600)
    public static void quarryKeepsUsableToolsAndUnloadsWornToolsOnDeposit(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.STONE);
        BubieEntity bubie = BubieGameTests.bubie(helper, new BlockPos(4, 1, 4), JobType.QUARRY,
                new ItemStack(Items.IRON_PICKAXE), new BlockPos(8, 1, 8), new BlockPos(9, 1, 9));
        ItemStack worn = new ItemStack(Items.STONE_PICKAXE);
        worn.setDamageValue(worn.getMaxDamage() - 2);
        bubie.insert(new ItemStack(Items.IRON_SHOVEL));
        bubie.insert(worn);
        bubie.insert(new ItemStack(Items.DIAMOND, 8));

        helper.succeedWhen(() -> {
            helper.assertTrue(BubieGameTests.inChest(helper, Items.DIAMOND) == 8,
                    "diamonds unloaded, found " + BubieGameTests.inChest(helper, Items.DIAMOND));
            helper.assertTrue(BubieGameTests.inChest(helper, Items.STONE_PICKAXE) == 1,
                    "worn pickaxe unloaded, found " + BubieGameTests.inChest(helper, Items.STONE_PICKAXE));
            helper.assertTrue(BubieGameTests.inChest(helper, Items.IRON_SHOVEL) == 0,
                    "usable shovel should not be unloaded into the chest");
            helper.assertTrue(bubie.count(Items.IRON_SHOVEL) == 1,
                    "usable shovel stayed in storage, count=" + bubie.count(Items.IRON_SHOVEL));
        });
    }

    /** A worn pickaxe in hand swaps straight to a spare in storage without needing a chest. */
    @GameTest(template = BubieGameTests.FIELD, batch = "tool_swap", timeoutTicks = 600)
    public static void quarrySwapsWornPickaxeForSpareInStorage(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.STONE);
        BlockPos ore = new BlockPos(7, 1, 7);
        helper.setBlock(ore, Blocks.IRON_ORE);

        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(5, 1, 7));
        bubie.setEnergy(40000);
        ItemStack worn = new ItemStack(Items.IRON_PICKAXE);
        worn.setDamageValue(worn.getMaxDamage() - 2);
        bubie.setItemSlot(EquipmentSlot.MAINHAND, worn);
        bubie.insert(new ItemStack(Items.IRON_PICKAXE));
        bubie.setJob(JobType.QUARRY);
        bubie.setArea(WorkArea.of(helper.absolutePos(new BlockPos(6, 1, 6)), helper.absolutePos(new BlockPos(8, 2, 8))));
        bubie.setMode(Mode.WORK);

        helper.succeedWhen(() -> {
            helper.assertBlockNotPresent(Blocks.IRON_ORE, ore);
            helper.assertTrue(bubie.count(Items.RAW_IRON) >= 1, "raw iron collected, count=" + bubie.count(Items.RAW_IRON));
            helper.assertTrue(bubie.getTool().is(Items.IRON_PICKAXE)
                    && bubie.getTool().getDamageValue() < bubie.getTool().getMaxDamage() - 2,
                    "holding the fresh pickaxe from storage, damage=" + bubie.getTool().getDamageValue());
        });
    }
}
