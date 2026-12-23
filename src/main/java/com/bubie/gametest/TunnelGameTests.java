package com.bubie.gametest;

import com.bubie.Bubie;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.JobType;
import com.bubie.entity.MineMode;
import com.bubie.entity.Status;
import com.bubie.entity.WorkArea;
import com.bubie.fabric.FakePlayerFactory;
import com.bubie.job.TunnelPlan;
import com.bubie.job.WorldTargets;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import java.util.UUID;

/** The Miner's branch tunnel: its plan in each direction, the direction drawn in the 3D view, and digging it. */
public class TunnelGameTests {
    /** 10 long on X, 5 wide on Z, at Y 0. */
    private static final WorkArea AREA = WorkArea.of(new BlockPos(0, 0, 0), new BlockPos(9, 1, 4));

    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_6", timeoutTicks = 20)
    public static void tunnelPlanGoesTheWayItWasDrawn(GameTestHelper helper) {
        TunnelPlan east = TunnelPlan.of(AREA, Direction.EAST);
        TunnelPlan west = TunnelPlan.of(AREA, Direction.WEST);
        helper.assertTrue(east.floors().get(0).equals(new BlockPos(0, 0, 2)), "east starts at the west edge, got " + east.floors().get(0));
        helper.assertTrue(west.floors().get(0).equals(new BlockPos(9, 0, 2)), "west starts at the east edge, got " + west.floors().get(0));
        helper.assertTrue(west.floors().contains(new BlockPos(5, 0, 0)) && west.floors().contains(new BlockPos(5, 0, 4)),
                "west has a branch 4 blocks in (x = 5) to both sides");
        // across the short side the corridor still runs from where it was drawn: 5 long, branch at the 5th block
        TunnelPlan north = TunnelPlan.of(AREA, Direction.NORTH);
        helper.assertTrue(north.floors().get(0).equals(new BlockPos(4, 0, 4)), "north starts at the south edge, got " + north.floors().get(0));
        helper.assertTrue(north.floors().contains(new BlockPos(0, 0, 0)) && north.floors().contains(new BlockPos(9, 0, 0)),
                "its branch at z = 0 reaches both sides");
        helper.succeed();
    }

    /** Without a direction (old areas, the Clipboard) it runs along the long side from the lowest corner, as before. */
    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_6", timeoutTicks = 20)
    public static void tunnelPlanWithoutDirectionIsAsBefore(GameTestHelper helper) {
        TunnelPlan auto = TunnelPlan.of(AREA, null);
        helper.assertTrue(auto.forward() == Direction.EAST, "along X, the long side, got " + auto.forward());
        helper.assertTrue(auto.floors().get(0).equals(new BlockPos(0, 0, 2)), "from the lowest corner, got " + auto.floors().get(0));
        helper.assertTrue(auto.torches().contains(new BlockPos(4, 0, 2)), "a torch at the 5th block");
        helper.succeed();
    }

    /** Branches never leave the area, whatever its width and direction (an even width used to poke out going south). */
    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_6", timeoutTicks = 20)
    public static void tunnelBranchesStayInTheArea(GameTestHelper helper) {
        WorkArea even = WorkArea.of(new BlockPos(0, 0, 0), new BlockPos(3, 1, 11));
        for (Direction dir : new Direction[]{null, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            for (BlockPos floor : TunnelPlan.of(even, dir).floors()) {
                helper.assertTrue(even.contains(floor), "going " + dir + ", " + floor + " is outside the area");
            }
        }
        helper.succeed();
    }

    /** The view sends the drag's direction with the area; the Clipboard (a plain new area) forgets it. */
    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_6", timeoutTicks = 20)
    public static void tunnelDirectionComesFromTheView(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.STONE);
        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(7, 1, 7));
        bubie.setJob(JobType.MINER);
        bubie.setMineMode(MineMode.TUNNEL);
        ServerPlayer owner = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Miner"));
        owner.moveTo(bubie.getX() + 2, bubie.getY(), bubie.getZ(), 90F, 0F);
        bubie.setOwnerUUID(owner.getUUID());
        WorldTargets.Result result = WorldTargets.applyArea(owner, bubie,
                helper.absolutePos(new BlockPos(2, 1, 5)), helper.absolutePos(new BlockPos(12, 2, 9)), Direction.WEST);
        helper.assertTrue(result == WorldTargets.Result.AREA_SET, "the tunnel is taken, got " + result);
        helper.assertTrue(bubie.getTunnelDir() == Direction.WEST, "going west, got " + bubie.getTunnelDir());
        bubie.setArea(WorkArea.of(helper.absolutePos(new BlockPos(2, 1, 5)), helper.absolutePos(new BlockPos(12, 2, 9))));
        helper.assertTrue(bubie.getTunnelDir() == null, "a new area without a direction goes along its long side");
        helper.succeed();
    }

    /** A Miner told to go west digs from the east edge: the corridor, a branch both ways, and done. */
    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_6", timeoutTicks = 1600)
    public static void tunnelMinerDigsWest(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.STONE);
        for (int x = 3; x <= 13; x++) for (int z = 4; z <= 10; z++) for (int y = 1; y <= 3; y++) {
            helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        }
        helper.setBlock(new BlockPos(13, 1, 7), Blocks.AIR); // the way in, on the east side
        helper.setBlock(new BlockPos(13, 2, 7), Blocks.AIR);
        BubieEntity bubie = BubieGameTests.bubie(helper, new BlockPos(14, 1, 7), JobType.MINER, new ItemStack(Items.IRON_PICKAXE),
                new BlockPos(4, 1, 5), new BlockPos(12, 2, 9));
        bubie.setMineMode(MineMode.TUNNEL);
        bubie.setTunnelDir(Direction.WEST);
        helper.succeedWhen(() -> {
            for (int x = 4; x <= 12; x++) {
                helper.assertBlockNotPresent(Blocks.STONE, new BlockPos(x, 1, 7));
                helper.assertBlockNotPresent(Blocks.STONE, new BlockPos(x, 2, 7));
            }
            // from x = 12 going west, the 5th block is x = 8: a branch both ways
            helper.assertBlockNotPresent(Blocks.STONE, new BlockPos(8, 1, 5));
            helper.assertBlockNotPresent(Blocks.STONE, new BlockPos(8, 1, 9));
            helper.assertTrue(bubie.getStatus() == Status.DONE, "tunnel done, is " + bubie.getStatus());
        });
    }
}
