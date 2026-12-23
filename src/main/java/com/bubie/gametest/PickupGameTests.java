package com.bubie.gametest;

import com.bubie.entity.BubieEntity;
import com.bubie.entity.JobType;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Player report (2.3.2): "sometimes they don't pick up items that are even in front of them".
 * <p>
 * Two causes, one test each. Both use only what 2.3.2 already had, so the same file fails there and passes from
 * 2.4.0 on:
 * <ol>
 * <li>A path to a drop ends up to a block short of it, and the vacuum reaches about 1.4 blocks: a drop 1.5 blocks
 * away was never taken. The Bubie is held still here (speed 0) right where such a path leaves it.</li>
 * <li>After 10 s of not getting there, the Bubie gave up on the drop for good: it never went back for it, even once it
 * could.</li>
 * </ol>
 */
public class PickupGameTests {
    private static final BlockPos START = new BlockPos(4, 1, 4);

    private static BubieEntity collector(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.STONE);
        return BubieGameTests.bubie(helper, START, JobType.COLLECTOR, ItemStack.EMPTY,
                new BlockPos(1, 1, 1), new BlockPos(12, 2, 12));
    }

    private static ItemEntity drop(GameTestHelper helper, BubieEntity bubie, double dx) {
        ItemEntity drop = new ItemEntity(helper.getLevel(), bubie.getX() + dx, bubie.getY(), bubie.getZ(),
                new ItemStack(Items.DIAMOND));
        drop.setDeltaMovement(Vec3.ZERO);
        drop.setNoPickUpDelay();
        helper.getLevel().addFreshEntity(drop);
        return drop;
    }

    private static void hold(BubieEntity bubie, boolean still) {
        bubie.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(still ? 0.0 : 0.28);
    }

    private static int taken(GameTestHelper helper, BubieEntity bubie) {
        return bubie.count(Items.DIAMOND) + BubieGameTests.inChest(helper, Items.DIAMOND);
    }

    /** 2.3.2: stands 1.5 blocks from the diamond, never gets it, gives up after 200 ticks. Now: takes it at once. */
    @GameTest(template = BubieGameTests.FIELD, batch = "pickup", timeoutTicks = 300)
    public static void dropRightInFrontIsTaken(GameTestHelper helper) {
        BubieEntity bubie = collector(helper);
        hold(bubie, true); // where the path to the drop stops: no step closer
        ItemEntity drop = drop(helper, bubie, 1.5);
        helper.assertTrue(!bubie.getBoundingBox().inflate(1.0, 0.5, 1.0).intersects(drop.getBoundingBox()),
                "setup: the drop lies just outside the vacuum");
        helper.succeedWhen(() -> helper.assertTrue(!drop.isAlive() && taken(helper, bubie) == 1,
                "the diamond right in front of the Bubie is still on the ground (" + bubie.getStatus() + ")"));
    }

    /** 2.3.2: a drop it once gave up on is ignored forever. Now: tried again 30 s later. */
    @GameTest(template = BubieGameTests.FIELD, batch = "pickup", timeoutTicks = 1200)
    public static void dropItGaveUpOnIsTriedAgain(GameTestHelper helper) {
        BubieEntity bubie = collector(helper);
        hold(bubie, true); // it cannot get there: it gives up after 200 ticks
        ItemEntity drop = drop(helper, bubie, 3.5);
        helper.startSequence()
                .thenExecuteAfter(230, () -> {
                    helper.assertTrue(drop.isAlive(), "setup: the Bubie could not reach the drop yet");
                    hold(bubie, false); // free to walk again, the drop in plain sight on open floor
                    drop.setPos(bubie.getX() + 4.0, bubie.getY(), bubie.getZ());
                })
                .thenWaitUntil(() -> helper.assertTrue(!drop.isAlive() && taken(helper, bubie) == 1,
                        "the Bubie never went back for the diamond it gave up on (" + bubie.getStatus() + ")"))
                .thenSucceed();
    }
}
