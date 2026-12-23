package com.bubie.gametest;

import com.bubie.Bubie;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.JobType;
import com.bubie.entity.Mode;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;

/** A new Bubie has no job: it only follows or stays until one is picked in its menu. */
public class NoJobGameTests {
    private static BubieEntity spawn(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.STONE);
        return helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(7, 1, 7));
    }

    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_6", timeoutTicks = 20)
    public static void newBubieHasNoJobAndCannotWork(GameTestHelper helper) {
        BubieEntity bubie = spawn(helper);
        helper.assertTrue(bubie.getJob() == JobType.NONE, "a new Bubie has no job, got " + bubie.getJob());
        helper.assertTrue(bubie.getMode() == Mode.FOLLOW, "and follows, got " + bubie.getMode());
        bubie.setMode(Mode.WORK);
        helper.assertTrue(bubie.getMode() == Mode.FOLLOW, "Work needs a job, got " + bubie.getMode());
        bubie.setMode(Mode.STAY);
        helper.assertTrue(bubie.getMode() == Mode.STAY, "Stay is fine, got " + bubie.getMode());
        helper.succeed();
    }

    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_6", timeoutTicks = 20)
    public static void takingTheJobAwayBringsItBackToFollow(GameTestHelper helper) {
        BubieEntity bubie = spawn(helper);
        bubie.setJob(JobType.LUMBERJACK);
        bubie.setMode(Mode.WORK);
        helper.assertTrue(bubie.getMode() == Mode.WORK, "with a job it works, got " + bubie.getMode());
        bubie.setJob(JobType.NONE);
        helper.assertTrue(bubie.getMode() == Mode.FOLLOW, "without it, it follows again, got " + bubie.getMode());
        helper.succeed();
    }

    /** Saves keep the job by its position: NONE comes last, while the menu shows it first. */
    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_6", timeoutTicks = 20)
    public static void noJobIsLastInSavesAndFirstInTheMenu(GameTestHelper helper) {
        JobType[] all = JobType.values();
        helper.assertTrue(JobType.NONE.ordinal() == all.length - 1, "NONE is saved after every older job");
        helper.assertTrue(JobType.byId(0) == JobType.LUMBERJACK && JobType.byId(10) == JobType.DUMMY,
                "the older jobs keep their saved numbers");
        helper.assertTrue(JobType.NONE.step(1) == JobType.LUMBERJACK, "the menu goes from None to the first job");
        helper.assertTrue(JobType.LUMBERJACK.step(-1) == JobType.NONE, "and back");
        helper.assertTrue(JobType.NONE.step(-1) == JobType.DUMMY, "and round to the last job");
        helper.assertTrue(JobType.DUMMY.step(1) == JobType.NONE, "and from the last job to None");
        helper.succeed();
    }
}
