package com.bubie.gametest;

import com.bubie.Bubie;
import com.bubie.data.BubieRegistry;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.Mode;
import com.bubie.fabric.FakePlayerFactory;
import com.bubie.item.WirelessStationItem;
import com.bubie.network.StationBubiesPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** The Station's tracker (where its Bubies are, kept in the world's registry) and the Wireless Station linked to it. */
public class TrackerGameTests {
    private static final BlockPos STATION = new BlockPos(7, 1, 7);

    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 200)
    public static void stationTracksTheBubiesLivingThere(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.STONE);
        helper.setBlock(STATION, Bubie.STATION.get());
        BlockPos station = helper.absolutePos(STATION);
        String dimension = helper.getLevel().dimension().location().toString();
        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(4, 1, 4));
        bubie.setEnergy(40000);
        bubie.setCustomName(Component.literal("Tracked"));
        bubie.setHome(station);
        bubie.setMode(Mode.STAY);
        BubieEntity stranger = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(10, 1, 10)); // no home: not tracked
        stranger.setMode(Mode.STAY);
        BubieRegistry registry = BubieRegistry.get(helper.getLevel().getServer());
        helper.startSequence().thenWaitUntil(() -> {
            List<BubieRegistry.Sighting> seen = registry.livingAt(dimension, station);
            helper.assertTrue(seen.size() == 1, "one Bubie lives at the Station, the registry has " + seen.size());
            BubieRegistry.Sighting s = seen.get(0);
            helper.assertTrue(s.name().equals("Tracked"), "by its name, got " + s.name());
            helper.assertTrue(BlockPos.of(s.pos()).equals(bubie.blockPosition()), "where it stands, got " + BlockPos.of(s.pos()));
            helper.assertTrue(s.doing() == -1 - Mode.STAY.ordinal(), "staying, got " + s.doing());
            // what the Station's screen and the Wireless Station are sent
            List<StationBubiesPayload.Entry> sent = StationBubiesPayload.of(helper.getLevel().getServer(),
                    helper.getLevel().dimension(), station, helper.getLevel().dimension()).bubies();
            helper.assertTrue(sent.size() == 1 && sent.get(0).blockPos().equals(bubie.blockPosition()) && !sent.get(0).elsewhere(),
                    "the tracker shows it here, in this dimension");
            helper.assertTrue(sent.get(0).id() == bubie.getId(), "the entry carries the entity id, got " + sent.get(0).id());
        }).thenExecute(bubie::discard).thenExecuteAfter(1, () ->
                helper.assertTrue(registry.livingAt(dimension, station).isEmpty(), "a Bubie that is gone is no longer tracked")
        ).thenSucceed();
    }

    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void wirelessStationLinksWithAShiftClick(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.STONE);
        helper.setBlock(STATION, Bubie.STATION.get());
        BlockPos station = helper.absolutePos(STATION);
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "WirelessTester"));
        ItemStack handheld = new ItemStack(Bubie.WIRELESS_STATION.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, handheld);
        helper.assertTrue(WirelessStationItem.link(handheld) == null && WirelessStationItem.held(player) == null, "new: not linked");

        UseOnContext click = new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(station), Direction.UP, station, false));
        handheld.useOn(click);
        helper.assertTrue(WirelessStationItem.link(handheld) == null, "a plain click on the Station does not link");
        player.setShiftKeyDown(true);
        handheld.useOn(click);
        player.setShiftKeyDown(false);
        WirelessStationItem.Link link = WirelessStationItem.held(player);
        helper.assertTrue(link != null && link.pos().equals(station) && link.dimension() == helper.getLevel().dimension(),
                "shift + click links it to that Station, got " + link);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        helper.succeed();
    }

    /** The Wireless Station opens its Station's fuel slot from afar: redstone goes in, coal does not, storage stays out of reach. */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void wirelessStationRefuelsItsStation(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.STONE);
        helper.setBlock(STATION, Bubie.STATION.get());
        BlockPos station = helper.absolutePos(STATION);
        com.bubie.block.StationBlockEntity be = helper.getBlockEntity(STATION);
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "FuelTester"));
        ItemStack handheld = new ItemStack(Bubie.WIRELESS_STATION.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, handheld);
        player.setShiftKeyDown(true);
        handheld.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(station), Direction.UP, station, false)));
        player.setShiftKeyDown(false);

        helper.assertTrue(com.bubie.network.WirelessFuelPayload.open(player), "a linked handheld opens its Station's fuel");
        helper.assertTrue(com.bubie.menu.WirelessChunks.holding(player), "and keeps the Station's chunk loaded meanwhile");

        com.bubie.menu.WirelessFuelMenu menu = new com.bubie.menu.WirelessFuelMenu(1, player.getInventory(), helper.getLevel(), be);
        helper.assertTrue(menu.slots.size() == 1 + 36, "the fuel slot and the player's inventory, no storage; got " + menu.slots.size());
        int firstRow = com.bubie.menu.WirelessFuelMenu.PLAYER; // inventory slot 9 (slot 0 is the hand holding the handheld)
        player.getInventory().setItem(9, new ItemStack(net.minecraft.world.item.Items.REDSTONE, 5));
        menu.quickMoveStack(player, firstRow);
        ItemStack fuel = be.items().getStackInSlot(com.bubie.block.StationBlockEntity.FUEL);
        helper.assertTrue(fuel.is(net.minecraft.world.item.Items.REDSTONE) && fuel.getCount() == 5,
                "shift-clicked redstone lands in the Station's fuel slot, got " + fuel);
        player.getInventory().setItem(10, new ItemStack(net.minecraft.world.item.Items.COAL, 3));
        menu.quickMoveStack(player, firstRow + 1);
        helper.assertTrue(player.getInventory().getItem(10).getCount() == 3, "coal is not Station fuel: it stays with the player");
        helper.assertTrue(menu.stillValid(player), "open while the linked handheld is in hand");

        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        helper.assertTrue(!menu.stillValid(player), "put the handheld away and the menu closes");
        menu.removed(player);
        helper.assertTrue(!com.bubie.menu.WirelessChunks.holding(player), "closing lets go of the Station's chunk");

        player.setItemInHand(InteractionHand.MAIN_HAND, handheld);
        helper.setBlock(STATION, Blocks.AIR);
        helper.assertTrue(!com.bubie.network.WirelessFuelPayload.open(player), "no Station there any more: nothing opens");
        helper.assertTrue(!com.bubie.menu.WirelessChunks.holding(player), "and no chunk is kept loaded for it");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.getInventory().clearContent();
        helper.succeed();
    }

    /** Putting redstone in a Station fills its internal FE battery without any tech mods and charges a nearby Bubie. */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 200)
    public static void stationChargesFromRedstoneWithoutTechMods(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.STONE);
        helper.setBlock(STATION, Bubie.STATION.get());
        com.bubie.block.StationBlockEntity station = helper.getBlockEntity(STATION);
        station.items().setStackInSlot(com.bubie.block.StationBlockEntity.FUEL, new ItemStack(net.minecraft.world.item.Items.REDSTONE, 2));
        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(7, 1, 5));
        bubie.setMode(Mode.STAY);
        bubie.setEnergy(0);
        helper.succeedWhen(() -> {
            helper.assertTrue(station.energy().getEnergyStored() > 0, "station FE charged from redstone, is " + station.energy().getEnergyStored());
            helper.assertTrue(bubie.getEnergy() >= 1200, "nearby Bubie charged from station, energy " + bubie.getEnergy());
        });
    }

    /** Placing a Station adopts the player's nearby un-homed Bubies and reports them to the tracker immediately. */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void stationAutoLinksNearbyBubieOnPlacement(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.STONE);
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "StationOwner"));
        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(4, 1, 4));
        bubie.setOwnerUUID(player.getUUID());
        bubie.setMode(Mode.STAY);
        helper.setBlock(STATION, Bubie.STATION.get());
        BlockPos stationPos = helper.absolutePos(STATION);
        Bubie.STATION.get().setPlacedBy(helper.getLevel(), stationPos, helper.getBlockState(STATION), player,
                new ItemStack(Bubie.STATION_ITEM.get()));
        helper.assertTrue(stationPos.equals(bubie.getHome()), "placing a Station links nearby un-homed Bubie, home=" + bubie.getHome());
        String dim = helper.getLevel().dimension().location().toString();
        BubieRegistry registry = BubieRegistry.get(helper.getLevel().getServer());
        helper.assertTrue(registry.livingAt(dim, stationPos).size() == 1, "immediately visible in the tracker");
        bubie.discard();
        helper.succeed();
    }

    /** A Station remembered from another world is not its home here: the Bubie never walks to those coordinates. */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void stationFromAnotherDimensionIsNotHome(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.STONE);
        helper.setBlock(STATION, Bubie.STATION.get());
        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(4, 1, 4));
        bubie.setHome(helper.absolutePos(STATION));
        helper.assertTrue(bubie.isHomeInThisDimension(), "its own Station is in this world");
        net.minecraft.nbt.CompoundTag saved = new net.minecraft.nbt.CompoundTag();
        bubie.writeBubieData(saved);
        // carried to the Nether, the same coordinates are not its Station any more
        saved.putString("HomeDim", "minecraft:the_nether");
        BubieEntity moved = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(10, 1, 10));
        moved.readBubieData(saved);
        helper.assertTrue(!moved.isHomeInThisDimension(), "a Station of another world is not its home here");
        // a save from before HomeDim existed still loads, and counts as this world
        saved.remove("HomeDim");
        moved.readBubieData(saved);
        helper.assertTrue(moved.isHomeInThisDimension(), "an old save with no HomeDim is this world");
        helper.succeed();
    }

    /** Saved sightings preserve the Bubie entity id for the live camera button. */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 100)
    public static void trackerSightingSavesEntityIdForCamera(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.STONE);
        helper.setBlock(STATION, Bubie.STATION.get());
        BlockPos station = helper.absolutePos(STATION);
        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(4, 1, 4));
        bubie.setHome(station);
        bubie.setMode(Mode.STAY);
        BubieRegistry registry = BubieRegistry.get(helper.getLevel().getServer());
        helper.startSequence().thenWaitUntil(() -> {
            net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
            registry.save(tag, helper.getLevel().registryAccess());
            net.minecraft.nbt.ListTag list = tag.getList("Sightings", net.minecraft.nbt.Tag.TAG_COMPOUND);
            boolean kept = false;
            for (net.minecraft.nbt.Tag t : list) {
                net.minecraft.nbt.CompoundTag e = (net.minecraft.nbt.CompoundTag) t;
                if (e.hasUUID("Bubie") && e.getUUID("Bubie").equals(bubie.getUUID()) && e.getInt("Id") == bubie.getId()) {
                    kept = true;
                    break;
                }
            }
            helper.assertTrue(kept, "the saved sighting keeps the entity id");
        }).thenExecute(bubie::discard).thenSucceed();
    }

    /** BubieInfoPayload captures live vitals, tool and storage for the read-only Info screen. */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void bubieInfoPayloadCapturesVitalsAndStorage(GameTestHelper helper) {
        BubieGameTests.floor(helper, Blocks.STONE);
        BubieEntity bubie = helper.spawn(Bubie.BUBIE_ENTITY.get(), new BlockPos(4, 1, 4));
        bubie.setCustomName(Component.literal("InfoBot"));
        bubie.setEnergy(24000);
        bubie.setHealth(12.0F);
        bubie.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(net.minecraft.world.item.Items.IRON_PICKAXE));
        bubie.storage().setItem(0, new ItemStack(net.minecraft.world.item.Items.OAK_LOG, 16));
        com.bubie.network.BubieInfoPayload live = com.bubie.network.BubieInfoPayload.fromEntity(bubie);
        helper.assertTrue(live.online() && live.uuid().equals(bubie.getUUID()), "live snapshot matches Bubie UUID");
        helper.assertTrue(live.energy() == 24000 && Math.round(live.health()) == 12, "live energy and health captured");
        helper.assertTrue(live.tool().is(net.minecraft.world.item.Items.IRON_PICKAXE), "equipped tool captured");
        helper.assertTrue(!live.storage().isEmpty() && live.storage().get(0).is(net.minecraft.world.item.Items.OAK_LOG)
                && live.storage().get(0).getCount() == 16, "storage contents captured read-only");
        bubie.discard();
        helper.succeed();
    }
}
