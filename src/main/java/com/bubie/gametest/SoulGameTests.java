package com.bubie.gametest;

import com.bubie.Bubie;
import com.bubie.BubieConfig;
import com.bubie.entity.BubieBackpack;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.Face;
import com.bubie.entity.JobType;
import com.bubie.entity.Look;
import com.bubie.entity.Mode;
import com.bubie.entity.Outfit;
import com.bubie.entity.Personality;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Tests for 3.0.0 interactions, environment reactions, firmware, outfits, and backpack storage (MC 26.3). */
public class SoulGameTests {
    private static final BlockPos SPOT = new BlockPos(4, 1, 4);

    private static BubieEntity ownedBubie(GameTestHelper helper, Player owner) {
        BubieGameTests.floor(helper, Blocks.STONE);
        BubieEntity bubie = BubieGameTests.bubie(helper, SPOT, JobType.NONE, ItemStack.EMPTY,
                new BlockPos(1, 1, 1), new BlockPos(8, 2, 8));
        bubie.setOwnerUUID(owner.getUUID());
        bubie.setMode(Mode.STAY);
        return bubie;
    }

    @BubieTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void feedRedstoneDustRechargesAndConsumes(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BubieEntity bubie = ownedBubie(helper, player);
        bubie.setEnergy(100);
        ItemStack dust = new ItemStack(Items.REDSTONE, 4);
        player.setItemInHand(InteractionHand.MAIN_HAND, dust);

        InteractionResult result = bubie.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO);
        helper.assertTrue(result.consumesAction(), "feeding redstone should consume the interaction");
        int expected = Math.min(bubie.getMaxEnergy(), 100 + BubieConfig.REDSTONE_ENERGY.get());
        helper.assertTrue(bubie.getEnergy() == expected, "energy should rise by one redstone dust");
        helper.assertTrue(dust.getCount() == 3, "exactly one redstone dust should be consumed");
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(bubie.getFace() == Face.HAPPY, "Bubie should show HAPPY face after a snack");
            helper.succeed();
        });
    }

    @BubieTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void feedWhenBatteryFullDoesNotConsume(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BubieEntity bubie = ownedBubie(helper, player);
        bubie.setEnergy(bubie.getMaxEnergy());
        ItemStack block = new ItemStack(Items.REDSTONE_BLOCK, 2);
        player.setItemInHand(InteractionHand.MAIN_HAND, block);

        InteractionResult result = bubie.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO);
        helper.assertTrue(result.consumesAction(), "full-battery feedback should still consume the click");
        helper.assertTrue(block.getCount() == 2, "no redstone block should be consumed when battery is full");
        helper.succeed();
    }

    @BubieTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void shiftSpamTriggersHappyWaveBack(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BubieEntity bubie = ownedBubie(helper, player);
        player.setPos(bubie.getX() + 2.0, bubie.getY(), bubie.getZ());

        helper.startSequence()
                .thenExecuteAfter(2, () -> {
                    player.setShiftKeyDown(true);
                    bubie.observeOwnerCrouch(player);
                })
                .thenExecuteAfter(3, () -> {
                    helper.assertTrue(bubie.getFace() != Face.HAPPY, "a single crouch should not trigger wave-back");
                    player.setShiftKeyDown(false);
                    bubie.observeOwnerCrouch(player);
                })
                .thenExecuteAfter(3, () -> {
                    player.setShiftKeyDown(true);
                    bubie.observeOwnerCrouch(player);
                })
                .thenWaitUntil(() -> helper.assertTrue(bubie.getFace() == Face.HAPPY,
                        "Bubie should react happily to owner's shift-spam"))
                .thenSucceed();
    }

    @BubieTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void petWithFeatherHealsAndShowsAdore(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BubieEntity bubie = ownedBubie(helper, player);
        player.setPos(bubie.getX() + 1.5, bubie.getY(), bubie.getZ());
        bubie.setHealth(14.0F);
        ItemStack feather = new ItemStack(Items.FEATHER, 1);
        player.setItemInHand(InteractionHand.MAIN_HAND, feather);

        InteractionResult result = bubie.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO);
        helper.assertTrue(result.consumesAction(), "petting with a feather should consume the interaction");
        helper.assertTrue(feather.getCount() == 1, "petting must not consume the feather");
        helper.assertTrue(bubie.getHealth() == 16.0F, "petting should heal 2 HP");
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(bubie.getFace() == Face.ADORE, "Bubie should show ADORE face when petted");
            helper.succeed();
        });
    }

    @BubieTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void petNonOwnerIsRejected(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        Player stranger = helper.makeMockPlayer(GameType.SURVIVAL);
        BubieEntity bubie = ownedBubie(helper, owner);
        stranger.setPos(bubie.getX() + 1.5, bubie.getY(), bubie.getZ());

        helper.assertTrue(!bubie.pet(stranger), "stranger must not be allowed to pet another player's Bubie");
        helper.succeed();
    }

    @BubieTest(template = BubieGameTests.FIELD, timeoutTicks = 60)
    public static void campfireNearbyMakesBubieWarmHands(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BubieEntity bubie = ownedBubie(helper, player);
        helper.setBlock(SPOT.east(2), Blocks.CAMPFIRE.defaultBlockState());

        helper.succeedWhen(() -> helper.assertTrue(bubie.isWarmingHands() && bubie.getFace() == Face.COZY,
                "Bubie beside a lit campfire should warm its hands with COZY face"));
    }

    @BubieTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void lightningStartlesNearbyBubie(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BubieEntity bubie = ownedBubie(helper, player);
        LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        bolt.setVisualOnly(true);
        bolt.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(SPOT.east(4))));
        helper.getLevel().addFreshEntity(bolt);

        helper.runAfterDelay(2, () -> {
            helper.assertTrue(bubie.getFace() == Face.HURT, "lightning nearby should startle the Bubie");
            helper.succeed();
        });
    }

    @BubieTest(template = BubieGameTests.FIELD, timeoutTicks = 100)
    public static void creeperNearbyTriggersAlert(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BubieEntity bubie = ownedBubie(helper, player);
        Creeper creeper = helper.spawn(EntityTypes.CREEPER, SPOT.east(3));
        creeper.setNoAi(true);

        helper.succeedWhen(() -> helper.assertTrue(bubie.getFace() == Face.ALERT,
                "Bubie should enter ALERT face when a Creeper is right nearby"));
    }

    @BubieTest(template = BubieGameTests.FIELD, timeoutTicks = 80)
    public static void twoIdleBubiesChatAndEndHappy(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BubieEntity a = ownedBubie(helper, player);
        BubieEntity b = BubieGameTests.bubie(helper, SPOT.east(2), JobType.NONE, ItemStack.EMPTY,
                new BlockPos(1, 1, 1), new BlockPos(8, 2, 8));
        b.setOwnerUUID(player.getUUID());
        b.setMode(Mode.STAY);

        a.startChatWith(b);
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(a.getFace() == Face.HAPPY && b.getFace() == Face.HAPPY,
                    "both Bubies should finish chatting happy");
            helper.succeed();
        });
    }

    @BubieTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void firmwareRoundTripAndShyPetHeal(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BubieEntity bubie = ownedBubie(helper, player);
        player.setPos(bubie.getX() + 1.5, bubie.getY(), bubie.getZ());
        bubie.setPersonality(Personality.SHY);
        bubie.setHealth(12.0F);

        CompoundTag saved = new CompoundTag();
        bubie.writeBubieData(saved);
        BubieEntity restored = Bubie.BUBIE_ENTITY.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        restored.readBubieData(saved);
        helper.assertTrue(restored.getPersonality() == Personality.SHY, "SHY firmware should survive save/load");

        helper.assertTrue(bubie.pet(player), "owner should be able to pet SHY Bubie");
        helper.assertTrue(bubie.getHealth() == 15.0F, "SHY firmware should heal 3 HP on pet");
        helper.succeed();
    }

    @BubieTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void newOutfitsPackAndLoadCleanly(GameTestHelper helper) {
        for (Outfit o : new Outfit[]{Outfit.WIZARD, Outfit.ASTRO, Outfit.CAT}) {
            Look look = Look.DEFAULT.withOutfit(o);
            helper.assertTrue(Look.unpack(look.pack()).outfitType() == o && Look.load(look.save()).outfitType() == o,
                    "outfit " + o + " failed round-trip");
        }
        helper.succeed();
    }

    @BubieTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void backpackAttachmentStoresAndRestoresData(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BubieEntity bubie = ownedBubie(helper, player);
        bubie.setLook(Look.DEFAULT.withOutfit(Outfit.ASTRO));
        bubie.setPersonality(Personality.ENERGETIC);
        bubie.setEnergy(9876);

        CompoundTag tag = new CompoundTag();
        bubie.writeBubieData(tag);
        player.setData(BubieBackpack.ATTACHMENT, tag);
        helper.assertTrue(BubieBackpack.has(player), "player should report carrying a Bubie");

        BubieEntity restored = Bubie.BUBIE_ENTITY.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        restored.readBubieData(player.getData(BubieBackpack.ATTACHMENT));
        helper.assertTrue(restored.getSavedLook().outfitType() == Outfit.ASTRO
                        && restored.getPersonality() == Personality.ENERGETIC
                        && restored.getEnergy() == 9876,
                "restored Bubie should preserve outfit, firmware, and energy");
        helper.succeed();
    }
}
