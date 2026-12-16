package com.bubie.gametest;

import com.bubie.Bubie;
import com.bubie.BubieConfig;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.Face;
import com.bubie.entity.JobType;
import com.bubie.entity.Look;
import com.bubie.entity.Mode;
import com.bubie.entity.Outfit;
import com.bubie.entity.Personality;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Tests for Marco 1 interactions: hand-feeding redstone and shift-spam greetings. */
@GameTestHolder(Bubie.MOD_ID)
@PrefixGameTestTemplate(false)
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

    /** Right-clicking a Bubie with redstone dust recharges it directly, consumes 1 dust and makes it happy. */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void feedRedstoneDustRechargesAndConsumes(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BubieEntity bubie = ownedBubie(helper, player);
        bubie.setEnergy(100);
        ItemStack dust = new ItemStack(Items.REDSTONE, 4);
        player.setItemInHand(InteractionHand.MAIN_HAND, dust);

        InteractionResult result = bubie.interact(player, InteractionHand.MAIN_HAND);
        helper.assertTrue(result.consumesAction(), "feeding redstone should consume the interaction");
        int expected = Math.min(bubie.getMaxEnergy(), 100 + BubieConfig.REDSTONE_ENERGY.get());
        helper.assertTrue(bubie.getEnergy() == expected,
                "energy should rise by one redstone dust (got " + bubie.getEnergy() + ", want " + expected + ")");
        helper.assertTrue(dust.getCount() == 3, "exactly one redstone dust should be consumed");
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(bubie.getFace() == Face.HAPPY, "Bubie should show HAPPY face after a snack");
            helper.succeed();
        });
    }

    /** Feeding redstone when the battery is already full must not waste the player's redstone. */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void feedWhenBatteryFullDoesNotConsume(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BubieEntity bubie = ownedBubie(helper, player);
        bubie.setEnergy(bubie.getMaxEnergy());
        ItemStack block = new ItemStack(Items.REDSTONE_BLOCK, 2);
        player.setItemInHand(InteractionHand.MAIN_HAND, block);

        InteractionResult result = bubie.interact(player, InteractionHand.MAIN_HAND);
        helper.assertTrue(result.consumesAction(), "full-battery feedback should still consume the click");
        helper.assertTrue(block.getCount() == 2, "no redstone block should be consumed when battery is full");
        helper.succeed();
    }

    /** Rapidly crouching twice nearby makes an idle Bubie wave back with a HAPPY face (a single crouch does not). */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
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
                        "Bubie should react happily to owner's shift-spam (face=" + bubie.getFace() + ")"))
                .thenSucceed();
    }

    /** Petting an injured Bubie with a feather shows ADORE, heals 2 HP, and keeps the feather intact. */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void petWithFeatherHealsAndShowsAdore(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BubieEntity bubie = ownedBubie(helper, player);
        player.setPos(bubie.getX() + 1.5, bubie.getY(), bubie.getZ());
        bubie.setHealth(14.0F);
        ItemStack feather = new ItemStack(Items.FEATHER, 1);
        player.setItemInHand(InteractionHand.MAIN_HAND, feather);

        InteractionResult result = bubie.interact(player, InteractionHand.MAIN_HAND);
        helper.assertTrue(result.consumesAction(), "petting with a feather should consume the interaction");
        helper.assertTrue(feather.getCount() == 1, "petting must not consume the feather");
        helper.assertTrue(bubie.getHealth() == 16.0F,
                "petting should heal 2 HP (got " + bubie.getHealth() + ")");
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(bubie.getFace() == Face.ADORE,
                    "Bubie should show ADORE face when petted (got " + bubie.getFace() + ")");
            helper.succeed();
        });
    }

    /** A stranger cannot pet someone else's Bubie. */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void petNonOwnerIsRejected(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        Player stranger = helper.makeMockPlayer(GameType.SURVIVAL);
        BubieEntity bubie = ownedBubie(helper, owner);
        stranger.setPos(bubie.getX() + 1.5, bubie.getY(), bubie.getZ());

        helper.assertTrue(!bubie.pet(stranger), "stranger must not be allowed to pet another player's Bubie");
        helper.succeed();
    }

    /** An idle Bubie next to a lit campfire warms its hands and displays the COZY face. */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 60)
    public static void campfireNearbyMakesBubieWarmHands(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BubieEntity bubie = ownedBubie(helper, player);
        helper.setBlock(SPOT.east(2), Blocks.CAMPFIRE.defaultBlockState());

        helper.succeedWhen(() -> helper.assertTrue(bubie.isWarmingHands() && bubie.getFace() == Face.COZY,
                "Bubie beside a lit campfire should warm its hands with COZY face (warm="
                        + bubie.isWarmingHands() + ", face=" + bubie.getFace() + ")"));
    }

    /** A nearby lightning bolt startles a Bubie into its HURT/static expression. */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void lightningStartlesNearbyBubie(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BubieEntity bubie = ownedBubie(helper, player);
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(helper.getLevel());
        bolt.setVisualOnly(true);
        bolt.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(SPOT.east(4))));
        helper.getLevel().addFreshEntity(bolt);

        helper.runAfterDelay(2, () -> {
            helper.assertTrue(bubie.getFace() == Face.HURT,
                    "lightning nearby should startle the Bubie (face=" + bubie.getFace() + ")");
            helper.succeed();
        });
    }

    /** Spotting a Creeper nearby puts a Bubie on ALERT. */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 100)
    public static void creeperNearbyTriggersAlert(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BubieEntity bubie = ownedBubie(helper, player);
        Creeper creeper = helper.spawn(EntityType.CREEPER, SPOT.east(3));
        creeper.setNoAi(true);

        helper.succeedWhen(() -> helper.assertTrue(bubie.getFace() == Face.ALERT,
                "Bubie should enter ALERT face when a Creeper is right nearby (face=" + bubie.getFace() + ")"));
    }

    /** Two idle Bubies chatting complete both turns and finish with HAPPY faces. */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 80)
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
                    "both Bubies should finish chatting happy (a=" + a.getFace() + ", b=" + b.getFace() + ")");
            helper.succeed();
        });
    }

    /** Firmware personality round-trips through Bubie NBT and affects petting heal (Shy heals 3 HP). */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void firmwareRoundTripAndShyPetHeal(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BubieEntity bubie = ownedBubie(helper, player);
        player.setPos(bubie.getX() + 1.5, bubie.getY(), bubie.getZ());
        bubie.setPersonality(Personality.SHY);
        bubie.setHealth(12.0F);

        CompoundTag saved = new CompoundTag();
        bubie.writeBubieData(saved);
        BubieEntity restored = Bubie.BUBIE_ENTITY.get().create(helper.getLevel());
        restored.readBubieData(saved);
        helper.assertTrue(restored.getPersonality() == Personality.SHY,
                "SHY firmware should survive save/load (got " + restored.getPersonality() + ")");

        helper.assertTrue(bubie.pet(player), "owner should be able to pet SHY Bubie");
        helper.assertTrue(bubie.getHealth() == 15.0F,
                "SHY firmware should heal 3 HP on pet (got " + bubie.getHealth() + ")");
        helper.succeed();
    }

    /** New 3D outfits (Wizard, Astro, Cat) pack/unpack cleanly through Look and save/load by name. */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void newOutfitsPackAndLoadCleanly(GameTestHelper helper) {
        for (Outfit o : new Outfit[]{Outfit.WIZARD, Outfit.ASTRO, Outfit.CAT}) {
            Look look = Look.DEFAULT.withOutfit(o);
            Look unpacked = Look.unpack(look.pack());
            Look loaded = Look.load(look.save());
            helper.assertTrue(unpacked.outfitType() == o && loaded.outfitType() == o,
                    "outfit " + o + " failed round-trip (unpacked=" + unpacked.outfitType()
                            + ", loaded=" + loaded.outfitType() + ")");
        }
        helper.succeed();
    }

    /** Carrying a Bubie via backpack attachment preserves its NBT data cleanly on the player. */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void backpackAttachmentStoresAndRestoresData(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BubieEntity bubie = ownedBubie(helper, player);
        bubie.setLook(Look.DEFAULT.withOutfit(Outfit.ASTRO));
        bubie.setPersonality(Personality.ENERGETIC);
        bubie.setEnergy(9876);

        CompoundTag tag = new CompoundTag();
        bubie.writeBubieData(tag);
        player.setData(com.bubie.entity.BubieBackpack.ATTACHMENT, tag);
        helper.assertTrue(com.bubie.entity.BubieBackpack.has(player), "player should report carrying a Bubie");

        BubieEntity restored = Bubie.BUBIE_ENTITY.get().create(helper.getLevel());
        restored.readBubieData(player.getData(com.bubie.entity.BubieBackpack.ATTACHMENT));
        helper.assertTrue(restored.getSavedLook().outfitType() == Outfit.ASTRO
                        && restored.getPersonality() == Personality.ENERGETIC
                        && restored.getEnergy() == 9876,
                "restored Bubie should preserve outfit, firmware, and energy");
        helper.succeed();
    }

    /** Shy backpack Bubie gently heals 0.5 hearts even when the player is starving, spending battery. */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void backpackShySubtleRegenWorksEvenWhenHungry(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BubieEntity bubie = ownedBubie(helper, player);
        bubie.setPersonality(Personality.SHY);
        bubie.setEnergy(2000);
        CompoundTag tag = new CompoundTag();
        bubie.writeBubieData(tag);
        player.setData(com.bubie.entity.BubieBackpack.ATTACHMENT, tag);
        player.getFoodData().setFoodLevel(0);
        player.setHealth(10.0F);

        boolean healed = com.bubie.entity.BubieBackpack.trySubtleRegen(player, helper.getLevel().getGameTime() + 500L);
        helper.assertTrue(healed, "Shy backpack should trigger subtle regen when hurt");
        helper.assertTrue(player.getHealth() == 11.0F, "Shy backpack should heal +1 HP (got " + player.getHealth() + ")");
        helper.assertTrue(player.getData(com.bubie.entity.BubieBackpack.ATTACHMENT).getInt("Energy") < 2000,
                "Shy regen should consume a small amount of Bubie energy");
        com.bubie.entity.BubieBackpack.clearPlayerState(player);
        helper.succeed();
    }

    /** Energetic backpack speed scales with installed Speed Chips and turns off cleanly at 0 energy. */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void backpackEnergeticSpeedScalesWithSpeedChips(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BubieEntity bubie = ownedBubie(helper, player);
        bubie.setPersonality(Personality.ENERGETIC);
        bubie.setEnergy(5000);

        CompoundTag t0 = new CompoundTag();
        bubie.writeBubieData(t0);
        helper.assertTrue(Math.abs(com.bubie.entity.BubieBackpack.energeticSpeedBonus(t0, player.registryAccess()) - 0.08) < 1e-4,
                "Energetic base speed bonus should be +8%");

        bubie.extra().setItem(1, new ItemStack(Bubie.CHIPS.get(com.bubie.item.ChipType.SPEED).get()));
        CompoundTag t1 = new CompoundTag();
        bubie.writeBubieData(t1);
        helper.assertTrue(Math.abs(com.bubie.entity.BubieBackpack.energeticSpeedBonus(t1, player.registryAccess()) - 0.10) < 1e-4,
                "Energetic + 1 Speed Chip should be +10%");

        t1.putInt("Energy", 0);
        helper.assertTrue(com.bubie.entity.BubieBackpack.energeticSpeedBonus(t1, player.registryAccess()) == 0.0,
                "Energetic speed bonus must disable at 0 energy");
        helper.succeed();
    }

    /** Emergency SOS shield activates below 2 hearts, grants Absorption, and Efficiency Chip cuts its drain. */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void backpackEmergencySosGrantsAbsorptionBelowTwoHearts(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BubieEntity bubie = ownedBubie(helper, player);
        bubie.setEnergy(40000);
        bubie.extra().setItem(1, new ItemStack(Bubie.CHIPS.get(com.bubie.item.ChipType.EFFICIENCY).get()));
        CompoundTag tag = new CompoundTag();
        bubie.writeBubieData(tag);
        player.setData(com.bubie.entity.BubieBackpack.ATTACHMENT, tag);
        player.setHealth(3.0F);

        boolean triggered = com.bubie.entity.BubieBackpack.tryEmergencySos(player);
        helper.assertTrue(triggered, "Emergency SOS should trigger at 1.5 hearts");
        helper.assertTrue(player.hasEffect(net.minecraft.world.effect.MobEffects.ABSORPTION),
                "Emergency SOS should grant Absorption shield");
        int energyAfter = player.getData(com.bubie.entity.BubieBackpack.ATTACHMENT).getInt("Energy");
        helper.assertTrue(energyAfter > 30000 && energyAfter < 40000,
                "Efficiency Chip should reduce SOS drain (energyAfter=" + energyAfter + ")");
        com.bubie.entity.BubieBackpack.clearPlayerState(player);
        helper.succeed();
    }

    /** Cozy backpack places a torch in darkness using a torch stored in the Bubie's inventory. */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void backpackCozyPlacesTorchInDarknessFromStorage(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BubieEntity bubie = ownedBubie(helper, player);
        bubie.setPersonality(Personality.COZY);
        bubie.setEnergy(5000);
        bubie.insert(new ItemStack(Items.TORCH, 4));
        CompoundTag tag = new CompoundTag();
        bubie.writeBubieData(tag);
        player.setData(com.bubie.entity.BubieBackpack.ATTACHMENT, tag);

        BlockPos spot = SPOT.east(3);
        BlockPos abs = helper.absolutePos(spot);
        player.setPos(abs.getX() + 0.5, abs.getY(), abs.getZ() + 0.5);
        player.setOnGround(true);

        boolean placed = com.bubie.entity.BubieBackpack.tryAutoTorch(player);
        helper.assertTrue(placed, "Cozy backpack should place a torch in darkness");
        helper.assertBlockPresent(Blocks.TORCH, spot);
        com.bubie.entity.BubieBackpack.clearPlayerState(player);
        helper.succeed();
    }

    /** When player inventory is full, overflow pickup stores ground items into the carried Bubie's Drive. */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 40)
    public static void backpackOverflowStoresItemsWhenPlayerFull(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BubieEntity bubie = ownedBubie(helper, player);
        bubie.setEnergy(5000);
        CompoundTag tag = new CompoundTag();
        bubie.writeBubieData(tag);
        player.setData(com.bubie.entity.BubieBackpack.ATTACHMENT, tag);

        // Fill every main inventory slot so the player has zero room
        for (int i = 0; i < player.getInventory().items.size(); i++) {
            player.getInventory().items.set(i, new ItemStack(Items.COBBLESTONE, 64));
        }

        BlockPos abs = helper.absolutePos(SPOT);
        net.minecraft.world.entity.item.ItemEntity drop = new net.minecraft.world.entity.item.ItemEntity(
                helper.getLevel(), abs.getX() + 0.5, abs.getY(), abs.getZ() + 0.5, new ItemStack(Items.DIAMOND, 5));
        drop.setNoPickUpDelay();
        helper.getLevel().addFreshEntity(drop);

        boolean stored = com.bubie.entity.BubieBackpack.tryStoreOverflow(player, drop);
        helper.assertTrue(stored, "Overflow pickup should store items into Bubie storage when player inventory is full");
        helper.assertTrue(!drop.isAlive(), "Ground diamond stack should be completely consumed");

        BubieEntity restored = Bubie.BUBIE_ENTITY.get().create(helper.getLevel());
        restored.readBubieData(player.getData(com.bubie.entity.BubieBackpack.ATTACHMENT));
        helper.assertTrue(restored.count(Items.DIAMOND) == 5,
                "Restored Bubie should hold the 5 overflow diamonds (got " + restored.count(Items.DIAMOND) + ")");
        com.bubie.entity.BubieBackpack.clearPlayerState(player);
        helper.succeed();
    }
}
