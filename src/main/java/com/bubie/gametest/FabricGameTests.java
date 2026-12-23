package com.bubie.gametest;

import com.bubie.Bubie;
import com.bubie.block.StationBlockEntity;
import com.bubie.entity.BubieEntity;
import com.bubie.fabric.ModConfigSpec;
import com.bubie.job.BlockBreaker;
import com.bubie.menu.FixedSlot;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import team.reborn.energy.api.EnergyStorage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static com.bubie.gametest.BubieGameTests.FIELD;
import static com.bubie.gametest.BubieGameTests.floor;

/** What only the Fabric port does: its own item, energy and config plumbing, its mixins, and protection mods. */
public class FabricGameTests {
    private static BlockPos denied;

    static {
        // a claim mod, as far as the Bubie can tell: nothing may be broken or placed at one spot
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, be) -> !pos.equals(denied));
        UseBlockCallback.EVENT.register((player, level, hand, hit) ->
                hit.getBlockPos().equals(denied) ? InteractionResult.FAIL : InteractionResult.PASS);
    }

    /** A vanilla hopper on top fills the Station: redstone into the fuel slot, the rest into storage. */
    @GameTest(template = FIELD, timeoutTicks = 200)
    public static void hopperFillsTheStation(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        BlockPos at = new BlockPos(7, 1, 7);
        helper.setBlock(at, Bubie.STATION.get());
        helper.setBlock(at.above(), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        HopperBlockEntity hopper = (HopperBlockEntity) helper.getBlockEntity(at.above());
        hopper.setItem(0, new ItemStack(Items.REDSTONE, 2));
        hopper.setItem(1, new ItemStack(Items.OAK_LOG, 3));
        StationBlockEntity station = (StationBlockEntity) helper.getBlockEntity(at);
        helper.succeedWhen(() -> {
            helper.assertTrue(hopper.isEmpty(), "the hopper emptied");
            helper.assertTrue(station.items().getStackInSlot(0).is(Items.OAK_LOG)
                    && station.items().getStackInSlot(0).getCount() == 3, "the logs are in storage");
        });
    }

    /** A hopper below takes the storage and never the fuel. */
    @GameTest(template = FIELD, timeoutTicks = 200)
    public static void hopperLeavesTheFuel(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        BlockPos at = new BlockPos(7, 2, 7);
        helper.setBlock(at, Bubie.STATION.get());
        helper.setBlock(at.below(), Blocks.HOPPER);
        StationBlockEntity station = (StationBlockEntity) helper.getBlockEntity(at);
        station.energy().receiveEnergy(4000, false);
        while (station.energy().receiveEnergy(4000, false) > 0) ; // full, so it burns no redstone
        station.items().setStackInSlot(StationBlockEntity.FUEL, new ItemStack(Items.REDSTONE, 5));
        station.items().setStackInSlot(3, new ItemStack(Items.OAK_LOG, 2));
        HopperBlockEntity hopper = (HopperBlockEntity) helper.getBlockEntity(at.below());
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(hopper.countItem(Items.OAK_LOG) == 2, "the logs went down");
            helper.assertTrue(hopper.countItem(Items.REDSTONE) == 0, "no fuel went down");
            helper.assertTrue(station.items().getStackInSlot(StationBlockEntity.FUEL).getCount() == 5, "the fuel stayed");
            helper.succeed();
        });
    }

    /** A stack grown in the Station's fuel slot (as shift-clicking does) stays grown. */
    @GameTest(template = FIELD, timeoutTicks = 20)
    public static void stationFuelSlotKeepsStackedRedstone(GameTestHelper helper) {
        BlockPos at = new BlockPos(7, 1, 7);
        helper.setBlock(at, Bubie.STATION.get());
        StationBlockEntity station = (StationBlockEntity) helper.getBlockEntity(at);
        FixedSlot slot = new FixedSlot(station.items(), StationBlockEntity.FUEL, 0, 0);
        slot.set(new ItemStack(Items.REDSTONE, 4));
        slot.getItem().setCount(12);
        slot.setChanged();
        int count = station.items().getStackInSlot(StationBlockEntity.FUEL).getCount();
        helper.assertTrue(count == 12, "stacked redstone kept, got " + count);
        helper.succeed();
    }

    /** Energy put in inside a transaction that is given up does not stay. */
    @GameTest(template = FIELD, timeoutTicks = 20)
    public static void energyFollowsTheTransaction(GameTestHelper helper) {
        BlockPos at = new BlockPos(7, 1, 7);
        helper.setBlock(at, Bubie.STATION.get());
        EnergyStorage energy = EnergyStorage.SIDED.find(helper.getLevel(), helper.absolutePos(at), Direction.NORTH);
        helper.assertTrue(energy != null && energy.supportsInsertion() && !energy.supportsExtraction(), "takes energy, gives none");
        try (Transaction tx = Transaction.openOuter()) {
            helper.assertTrue(energy.insert(1000, tx) == 1000, "takes 1000");
        }
        helper.assertTrue(energy.getAmount() == 0, "given up: still empty, has " + energy.getAmount());
        try (Transaction tx = Transaction.openOuter()) {
            energy.insert(1000, tx);
            tx.commit();
        }
        helper.assertTrue(energy.getAmount() == 1000, "kept");
        helper.succeed();
    }

    /** With no room left, what a broken block drops falls to the ground, once. */
    @GameTest(template = FIELD, timeoutTicks = 40)
    public static void dropsFallWhenItIsFull(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(5, 1, 5));
        bubie.setNoAi(true);
        BlockPos at = new BlockPos(6, 1, 5);
        helper.setBlock(at, Blocks.DIRT);
        helper.assertTrue(BlockBreaker.breakBlock(bubie, helper.absolutePos(at), ItemStack.EMPTY), "broke it");
        helper.assertTrue(bubie.count(Items.DIRT) == 1, "the dirt is in storage, has " + bubie.count(Items.DIRT));
        helper.assertItemEntityCountIs(Items.DIRT, at, 3.0, 0);
        for (int i = 0; i < bubie.getUnlockedSlots(); i++) bubie.storage().setItem(i, new ItemStack(Items.STICK, 64));
        helper.setBlock(at, Blocks.DIRT);
        helper.assertTrue(BlockBreaker.breakBlock(bubie, helper.absolutePos(at), ItemStack.EMPTY), "broke it again");
        helper.assertItemEntityCountIs(Items.DIRT, at, 3.0, 1);
        helper.succeed();
    }

    /** Protection mods listen to Fabric's block events: a Bubie neither breaks nor places where they say no. */
    @GameTest(template = FIELD, timeoutTicks = 40)
    public static void protectionModsAreAsked(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(5, 1, 5));
        bubie.setNoAi(true);
        BlockPos at = new BlockPos(6, 1, 5), abs = helper.absolutePos(at);
        try {
            helper.setBlock(at, Blocks.DIRT);
            denied = abs;
            helper.assertTrue(!BlockBreaker.breakBlock(bubie, abs, ItemStack.EMPTY), "may not break");
            helper.assertBlockPresent(Blocks.DIRT, at);
            helper.setBlock(at, Blocks.AIR);
            helper.assertTrue(!BlockBreaker.place(bubie, abs, new ItemStack(Items.COBBLESTONE)), "may not place");
            helper.assertBlockPresent(Blocks.AIR, at);
            helper.assertTrue(bubie.count(Items.COBBLESTONE) == 1, "the block went back into storage");
            denied = null;
            helper.assertTrue(BlockBreaker.place(bubie, abs, new ItemStack(Items.COBBLESTONE)), "places once it may");
        } finally {
            denied = null;
        }
        helper.succeed();
    }

    /** The config file: written when missing, kept when good, put right when not; a server's values are given back. */
    @GameTest(template = FIELD, timeoutTicks = 20)
    public static void configFile(GameTestHelper helper) throws IOException {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        ModConfigSpec.IntValue number = b.comment("A number").defineInRange("number", 5, 1, 10);
        ModConfigSpec.DoubleValue speed = b.defineInRange("speed", 0.75, 0.05, 10.0);
        ModConfigSpec.BooleanValue on = b.define("on", true);
        ModConfigSpec spec = b.build();
        Path file = Files.createTempFile("bubie", ".toml");
        try {
            Files.delete(file);
            spec.load(file);
            helper.assertTrue(Files.readString(file).contains("number = 5"), "written with the defaults");
            Files.writeString(file, "# mine\n\tnumber = 7 # seven\nspeed = 2.5\non = false\n");
            spec.load(file);
            helper.assertTrue(number.get() == 7 && speed.get() == 2.5 && !on.get(), "read back");
            helper.assertTrue(Files.readString(file).startsWith("# mine"), "a good file is left alone");
            spec.useRemote(java.util.Map.of("number", "3", "unknown", "1"));
            helper.assertTrue(number.get() == 3, "the server's value");
            spec.restoreOwn();
            helper.assertTrue(number.get() == 7, "my own again");
            Files.writeString(file, "number = 99\non = maybe\n");
            spec.load(file);
            helper.assertTrue(number.get() == 10 && on.get() && speed.get() == 0.75, "put right");
        } finally {
            Files.deleteIfExists(file);
        }
        helper.succeed();
    }
}
