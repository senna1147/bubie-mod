package com.bubie.gametest;

import com.bubie.Bubie;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.DamageLog;
import com.bubie.entity.JobType;
import com.bubie.entity.Mode;
import com.bubie.entity.Status;
import com.bubie.fabric.FakePlayerFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

/** The Dummy job: a Bubie players may hit, that never loses health and logs every hit. */
public class DummyGameTests {
    private static final BlockPos AT = new BlockPos(7, 1, 7);

    private static BubieEntity dummy(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.STONE);
        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), AT);
        bubie.setJob(JobType.DUMMY);
        bubie.setMode(Mode.WORK);
        return bubie;
    }

    private static ServerPlayer player(GameTestHelper helper, BubieEntity near) {
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(), new com.mojang.authlib.GameProfile(UUID.randomUUID(), "Trainer"));
        player.moveTo(near.getX() + 1.5, near.getY(), near.getZ(), 90F, 0F);
        return player;
    }

    /** A real player attack (the whole vanilla path) lands, is logged with who and with what, and changes nothing. */
    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_5", timeoutTicks = 60)
    public static void dummyTakesAPlayersHitAndKeepsItsHealth(GameTestHelper helper) {
        BubieEntity bubie = dummy(helper);
        ServerPlayer player = player(helper, bubie);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        helper.runAfterDelay(5, () -> {
            Vec3 before = bubie.position();
            player.attack(bubie);
            List<DamageLog.Hit> hits = bubie.damageLog().hits();
            helper.assertTrue(hits.size() == 1, "the hit is logged, got " + hits.size());
            DamageLog.Hit hit = hits.get(0);
            helper.assertTrue(hit.amount() > 0, "with the damage it did, got " + hit.amount());
            helper.assertTrue(hit.attacker().equals("Trainer"), "by whom, got " + hit.attacker());
            helper.assertTrue(hit.weapon().contains("Sword"), "with what, got " + hit.weapon());
            helper.assertTrue(bubie.isAlive() && bubie.getHealth() == bubie.getMaxHealth(),
                    "its health stays full, is " + bubie.getHealth());
            helper.assertTrue(bubie.getDeltaMovement().horizontalDistanceSqr() < 1.0E-6 && bubie.position().distanceToSqr(before) < 1.0E-6,
                    "a Dummy is not knocked back, moving " + bubie.getDeltaMovement());
            helper.assertTrue(bubie.getStatus() == Status.TRAINING, "it says it is training, got " + bubie.getStatus());
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            helper.succeed();
        });
    }

    /** A hit far bigger than its whole health is logged at its full size, and the Dummy is still there. */
    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_5", timeoutTicks = 40)
    public static void dummyLogsAHitBiggerThanItsHealth(GameTestHelper helper) {
        BubieEntity bubie = dummy(helper);
        ServerPlayer player = player(helper, bubie);
        bubie.hurt(helper.getLevel().damageSources().playerAttack(player), 500.0F);
        List<DamageLog.Hit> hits = bubie.damageLog().hits();
        helper.assertTrue(hits.size() == 1 && Math.abs(hits.get(0).amount() - 500.0F) < 0.01F,
                "the whole 500 is logged, got " + hits);
        helper.assertTrue(bubie.isAlive() && !bubie.isRemoved() && bubie.getHealth() == bubie.getMaxHealth(),
                "and it is still standing at full health");
        helper.succeed();
    }

    /** Any other job: a player's hit is still ignored, and nothing is logged. */
    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_5", timeoutTicks = 40)
    public static void onlyADummyCanBeHitByPlayers(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.STONE);
        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), AT);
        bubie.setJob(JobType.FARMER);
        bubie.setMode(Mode.WORK);
        ServerPlayer player = player(helper, bubie);
        helper.assertTrue(!bubie.hurt(helper.getLevel().damageSources().playerAttack(player), 5.0F),
                "a working Farmer ignores the hit");
        helper.assertTrue(bubie.damageLog().hits().isEmpty(), "and logs nothing");
        // a Dummy that is told to follow is not a Dummy right now
        bubie.setJob(JobType.DUMMY);
        bubie.setMode(Mode.FOLLOW);
        helper.assertTrue(!bubie.hurt(helper.getLevel().damageSources().playerAttack(player), 5.0F),
                "a Dummy only while working");
        helper.succeed();
    }

    /** What ends any entity (/kill, the void) still ends a Dummy: it shuts down into its item, as always. */
    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_5", timeoutTicks = 40)
    public static void killStillShutsADummyDown(GameTestHelper helper) {
        BubieEntity bubie = dummy(helper);
        bubie.hurt(helper.getLevel().damageSources().genericKill(), Float.MAX_VALUE);
        helper.assertTrue(bubie.isDeadOrDying(), "/kill is not a hit to log");
        helper.assertTrue(bubie.damageLog().hits().isEmpty(), "and it is not logged");
        helper.succeed();
    }

    /** The streak: hits with no 5 s pause between them, its total, biggest hit and damage per second. */
    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_5", timeoutTicks = 20)
    public static void dummyStreakAddsUpDamagePerSecond(GameTestHelper helper) {
        // newest first: 6 at t=140, 4 at t=100, 10 at t=40 (a streak of 5 s), and an older one past the gap
        List<DamageLog.Hit> hits = List.of(
                new DamageLog.Hit(140, "A", "", "player", 6, 6),
                new DamageLog.Hit(100, "A", "", "player", 4, 4),
                new DamageLog.Hit(40, "A", "", "player", 10, 10),
                new DamageLog.Hit(-100, "A", "", "player", 99, 99));
        DamageLog.Streak s = DamageLog.streak(hits, 150);
        helper.assertTrue(s.hits() == 3 && s.total() == 20 && s.biggest() == 10, "3 hits, 20 in all, 10 at most: " + s);
        helper.assertTrue(Math.abs(s.dps() - 4.0F) < 0.01F, "20 damage over 5 s is 4 DPS, got " + s.dps());
        helper.assertTrue(DamageLog.streak(hits, 140 + DamageLog.STREAK_GAP + 1).hits() == 0, "5 s after the last hit it is over");
        helper.assertTrue(DamageLog.format(7.0F).equals("7") && DamageLog.format(7.25F).equals("7.3"), "damage reads as 7 and 7.3");
        helper.succeed();
    }
}
