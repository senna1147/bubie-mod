package com.bubie.gametest;

import com.bubie.Bubie;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.Mode;
import com.bubie.entity.WorkArea;
import com.bubie.fabric.FakePlayerFactory;
import com.bubie.job.WorldTargets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;

import java.util.UUID;

/**
 * Picking a chest, a Station or a work area in the 3D "Show in world" view: the server side ({@link WorldTargets}),
 * with the same rules as the Clipboard and the menu.
 */
public class WorldViewGameTests {
    private static final BlockPos AT = new BlockPos(7, 1, 7), CHEST = new BlockPos(2, 1, 2), STATION = new BlockPos(12, 1, 2);

    private static BubieEntity bubie(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.STONE);
        return helper.spawn(Bubie.BUBIE_ENTITY.get(), AT);
    }

    /** A player standing {@code blocks} away from the Bubie (east of it), optionally its owner. */
    private static ServerPlayer player(GameTestHelper helper, BubieEntity bubie, boolean owner, double blocks) {
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(), new com.mojang.authlib.GameProfile(UUID.randomUUID(), "Picker"));
        player.moveTo(bubie.getX() + blocks, bubie.getY(), bubie.getZ(), 90F, 0F);
        if (owner) bubie.setOwnerUUID(player.getUUID());
        return player;
    }

    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_6", timeoutTicks = 20)
    public static void worldViewPicksAChest(GameTestHelper helper) {
        BubieEntity bubie = bubie(helper);
        helper.setBlock(CHEST, Blocks.CHEST);
        ServerPlayer owner = player(helper, bubie, true, 2);
        BlockPos chest = helper.absolutePos(CHEST);
        WorldTargets.Result result = WorldTargets.apply(owner, bubie, WorldTargets.CHEST, chest);
        helper.assertTrue(result == WorldTargets.Result.CHEST_SET, "a chest is taken, got " + result);
        helper.assertTrue(chest.equals(bubie.getChest()), "and it is the Bubie's chest now, got " + bubie.getChest());
        helper.succeed();
    }

    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_6", timeoutTicks = 20)
    public static void worldViewPicksAStationAsHome(GameTestHelper helper) {
        BubieEntity bubie = bubie(helper);
        helper.setBlock(STATION, Bubie.STATION.get());
        ServerPlayer owner = player(helper, bubie, true, 2);
        BlockPos station = helper.absolutePos(STATION);
        WorldTargets.Result result = WorldTargets.apply(owner, bubie, WorldTargets.HOME, station);
        helper.assertTrue(result == WorldTargets.Result.HOME_SET, "a Station is taken as home, got " + result);
        helper.assertTrue(station.equals(bubie.getHome()), "and it is the Bubie's home now, got " + bubie.getHome());
        helper.succeed();
    }

    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_6", timeoutTicks = 20)
    public static void worldViewRefusesStoneAsAChest(GameTestHelper helper) {
        BubieEntity bubie = bubie(helper);
        helper.setBlock(CHEST, Blocks.CHEST);
        ServerPlayer owner = player(helper, bubie, true, 2);
        bubie.setChest(helper.absolutePos(CHEST));
        WorldTargets.Result result = WorldTargets.apply(owner, bubie, WorldTargets.CHEST, helper.absolutePos(new BlockPos(4, 0, 4)));
        helper.assertTrue(result == WorldTargets.Result.NOT_CONTAINER, "stone holds nothing, got " + result);
        helper.assertTrue(helper.absolutePos(CHEST).equals(bubie.getChest()), "the old chest stays, got " + bubie.getChest());
        helper.succeed();
    }

    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_6", timeoutTicks = 20)
    public static void worldViewRefusesAChestAsHome(GameTestHelper helper) {
        BubieEntity bubie = bubie(helper);
        helper.setBlock(CHEST, Blocks.CHEST);
        ServerPlayer owner = player(helper, bubie, true, 2);
        WorldTargets.Result result = WorldTargets.apply(owner, bubie, WorldTargets.HOME, helper.absolutePos(CHEST));
        helper.assertTrue(result == WorldTargets.Result.NOT_STATION, "only a Bubie Station is a home, got " + result);
        helper.assertTrue(bubie.getHome() == null, "no home was set, got " + bubie.getHome());
        helper.succeed();
    }

    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_6", timeoutTicks = 20)
    public static void worldViewRefusesAStranger(GameTestHelper helper) {
        BubieEntity bubie = bubie(helper);
        helper.setBlock(CHEST, Blocks.CHEST);
        player(helper, bubie, true, 2);
        ServerPlayer stranger = player(helper, bubie, false, 2);
        WorldTargets.Result result = WorldTargets.apply(stranger, bubie, WorldTargets.CHEST, helper.absolutePos(CHEST));
        helper.assertTrue(result == WorldTargets.Result.NOT_ALLOWED, "someone else's Bubie takes no orders, got " + result);
        helper.assertTrue(bubie.getChest() == null, "no chest was set, got " + bubie.getChest());
        helper.succeed();
    }

    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_6", timeoutTicks = 20)
    public static void worldViewRefusesAnOwnerTooFarAway(GameTestHelper helper) {
        BubieEntity bubie = bubie(helper);
        helper.setBlock(CHEST, Blocks.CHEST);
        ServerPlayer owner = player(helper, bubie, true, 20);
        WorldTargets.Result result = WorldTargets.apply(owner, bubie, WorldTargets.CHEST, helper.absolutePos(CHEST));
        helper.assertTrue(result == WorldTargets.Result.NOT_ALLOWED, "the same 12 blocks as the menu, got " + result);
        helper.assertTrue(bubie.getChest() == null, "no chest was set, got " + bubie.getChest());
        helper.succeed();
    }

    /** Shift + drag and its depth: the box goes to the Bubie, which starts working there. */
    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_6", timeoutTicks = 20)
    public static void worldViewDrawsAQuarryArea(GameTestHelper helper) {
        BubieEntity bubie = bubie(helper);
        bubie.setJob(com.bubie.entity.JobType.QUARRY);
        ServerPlayer owner = player(helper, bubie, true, 2);
        // drawn upward from the test floor: the depth below a test structure may be under the world's bottom
        BlockPos a = helper.absolutePos(new BlockPos(2, 1, 2)), b = helper.absolutePos(new BlockPos(9, 17, 6));
        WorldTargets.Result result = WorldTargets.applyArea(owner, bubie, a, b);
        helper.assertTrue(result == WorldTargets.Result.AREA_SET, "the area is taken, got " + result);
        WorkArea area = bubie.getMarkedArea();
        helper.assertTrue(area != null && area.equals(WorkArea.of(a, b)), "with its depth, got " + area);
        helper.assertTrue(area.sizeY() == 17, "17 blocks tall, got " + area.sizeY());
        helper.assertTrue(bubie.getMode() == Mode.WORK, "and it goes to work, got " + bubie.getMode());
        helper.succeed();
    }

    /** Deeper than the largest side allowed (no Range Chip) is refused, and the old area stays. */
    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_6", timeoutTicks = 20)
    public static void worldViewRefusesAnAreaTooDeep(GameTestHelper helper) {
        BubieEntity bubie = bubie(helper);
        ServerPlayer owner = player(helper, bubie, true, 2);
        int deeper = bubie.maxAreaSide() + 1;
        BlockPos a = helper.absolutePos(new BlockPos(2, 1, 2)), b = helper.absolutePos(new BlockPos(6, deeper, 6));
        WorldTargets.Result result = WorldTargets.applyArea(owner, bubie, a, b);
        helper.assertTrue(result == WorldTargets.Result.TOO_BIG, deeper + " blocks deep is too big, got " + result);
        helper.assertTrue(bubie.getMarkedArea() == null, "no area was set, got " + bubie.getMarkedArea());
        helper.succeed();
    }

    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_6", timeoutTicks = 20)
    public static void worldViewRefusesAStrangersArea(GameTestHelper helper) {
        BubieEntity bubie = bubie(helper);
        player(helper, bubie, true, 2);
        ServerPlayer stranger = player(helper, bubie, false, 2);
        WorldTargets.Result result = WorldTargets.applyArea(stranger, bubie,
                helper.absolutePos(new BlockPos(2, 1, 2)), helper.absolutePos(new BlockPos(6, 3, 6)));
        helper.assertTrue(result == WorldTargets.Result.NOT_ALLOWED, "someone else's Bubie takes no area, got " + result);
        helper.assertTrue(bubie.getMarkedArea() == null, "no area was set, got " + bubie.getMarkedArea());
        helper.succeed();
    }

    /** A Bubie without a job takes the area too, but keeps following until a job is picked. */
    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_6", timeoutTicks = 20)
    public static void worldViewAreaWithoutAJobKeepsFollowing(GameTestHelper helper) {
        BubieEntity bubie = bubie(helper);
        ServerPlayer owner = player(helper, bubie, true, 2);
        WorldTargets.Result result = WorldTargets.applyArea(owner, bubie,
                helper.absolutePos(new BlockPos(2, 1, 2)), helper.absolutePos(new BlockPos(6, 3, 6)));
        helper.assertTrue(result == WorldTargets.Result.AREA_SET, "the area is taken, got " + result);
        helper.assertTrue(bubie.getMode() == Mode.FOLLOW, "no job, no work: it keeps following, got " + bubie.getMode());
        helper.succeed();
    }
}
