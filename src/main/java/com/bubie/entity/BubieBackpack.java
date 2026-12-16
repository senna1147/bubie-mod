package com.bubie.entity;

import com.bubie.Bubie;
import com.bubie.BubieConfig;
import com.bubie.BubieSounds;
import com.bubie.BubieTriggers;
import com.bubie.data.BubieRegistry;
import com.bubie.item.ChipItem;
import com.bubie.item.ChipType;
import com.bubie.item.DriveItem;
import com.bubie.network.BackpackSyncPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lets a player carry one Bubie on their back like a living CRT companion.
 *
 * <p>Full state (inventory, drive, chips, energy, look, firmware) is stored safely in a NeoForge player attachment
 * ({@code copyOnDeath}, survives dimension changes and logouts). While powered, the carried Bubie grants:
 * <ul>
 *   <li><b>Firmware perk:</b> Shy = subtle health regen even when hungry; Energetic = light speed boost;
 *       Curious = short item/XP magnet + extended ore radar; Cozy = auto-torch in darkness from Bubie storage.</li>
 *   <li><b>Universal perks:</b> Emergency SOS shield below 2 hearts, low-durability tool warning, overflow pickup
 *       into the Bubie's Drive storage, Creeper radar, and rare-ore sniffing.</li>
 *   <li><b>Chip synergy:</b> Efficiency lowers battery drain, Range widens radar/magnet, Speed boosts Shy/Energetic.</li>
 * </ul>
 */
public final class BubieBackpack {
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, Bubie.MOD_ID);

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<CompoundTag>> ATTACHMENT =
            ATTACHMENTS.register("backpack", () -> AttachmentType.builder(() -> new CompoundTag())
                    .serialize(CompoundTag.CODEC)
                    .copyOnDeath()
                    .build());

    private static final ResourceLocation SPEED_MOD_ID = Bubie.id("backpack_speed");

    /** Client-side display state for each player currently carrying a Bubie. */
    public record ClientView(Look look, Face face, long faceResetAt) {
        public Face activeFace(long now) {
            return faceResetAt > 0 && now > faceResetAt ? Face.IDLE : face;
        }
    }

    private static final Map<Integer, ClientView> CLIENT_VIEWS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_CREEPER_ALERT = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_ORE_ALERT = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_REGEN = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_SOS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_TOOL_WARN = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_LOW_BATTERY = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_OVERFLOW_MSG = new ConcurrentHashMap<>();
    private static final Map<UUID, Float> LAST_WALK_DIST = new ConcurrentHashMap<>();

    private BubieBackpack() {
    }

    public static boolean has(Player player) {
        return !player.getData(ATTACHMENT).isEmpty();
    }

    @Nullable
    public static ClientView clientView(int playerEntityId) {
        return CLIENT_VIEWS.get(playerEntityId);
    }

    public static void applyClientSync(int playerEntityId, boolean present, int packedLook, int faceId, long gameTime) {
        if (!present) {
            CLIENT_VIEWS.remove(playerEntityId);
            return;
        }
        Face face = Face.byId(faceId);
        long resetAt = face == Face.IDLE ? 0L : gameTime + 60L;
        CLIENT_VIEWS.put(playerEntityId, new ClientView(Look.unpack(packedLook), face, resetAt));
    }

    public static void clearClientViews() {
        CLIENT_VIEWS.clear();
    }

    public static void clearPlayerState(Player player) {
        UUID id = player.getUUID();
        LAST_CREEPER_ALERT.remove(id);
        LAST_ORE_ALERT.remove(id);
        LAST_REGEN.remove(id);
        LAST_SOS.remove(id);
        LAST_TOOL_WARN.remove(id);
        LAST_LOW_BATTERY.remove(id);
        LAST_OVERFLOW_MSG.remove(id);
        LAST_WALK_DIST.remove(id);
        removeSpeedModifier(player);
    }

    /** Picks a Bubie up onto the player's back, preserving all of its data safely in the attachment. */
    public static boolean pickUp(ServerPlayer player, BubieEntity bubie) {
        if (has(player) || !bubie.canCommand(player) || bubie.distanceToSqr(player) > 25.0) return false;
        CompoundTag tag = new CompoundTag();
        bubie.writeBubieData(tag);
        if (bubie.hasCustomName()) tag.putString("CustomName", bubie.getCustomName().getString());
        player.setData(ATTACHMENT, tag);
        bubie.discard();
        player.level().playSound(null, player.blockPosition(), BubieSounds.PACK_UP.get(), SoundSource.PLAYERS, 0.7F, 1.08F);
        applySpeedModifier(player, tag);
        syncToAll(player, Face.HAPPY);
        BubieTriggers.grant(player, "backpack");
        return true;
    }

    /** Sets the carried Bubie back down in front of the player (or at their feet if blocked). */
    public static boolean putDown(ServerPlayer player) {
        CompoundTag tag = player.getData(ATTACHMENT);
        if (tag.isEmpty()) return false;
        ServerLevel server = player.serverLevel();
        BubieEntity bubie = Bubie.BUBIE_ENTITY.get().create(server);
        if (bubie == null) return false;
        bubie.readBubieData(tag);
        bubie.setOwnerUUID(player.getUUID());
        bubie.setHealth(bubie.getMaxHealth());
        if (tag.contains("CustomName")) bubie.setCustomName(Component.literal(tag.getString("CustomName")));
        Vec3 forward = Vec3.directionFromRotation(0.0F, player.getYRot()).scale(1.1);
        Vec3 dropPos = player.position().add(forward);
        bubie.moveTo(dropPos.x, dropPos.y, dropPos.z, player.getYRot() + 180.0F, 0.0F);
        if (!server.noCollision(bubie)) {
            bubie.moveTo(player.getX(), player.getY(), player.getZ(), player.getYRot() + 180.0F, 0.0F);
        }
        bubie.yHeadRot = bubie.getYRot();
        bubie.yBodyRot = bubie.getYRot();
        server.addFreshEntity(bubie);
        BubieRegistry.get(server.getServer()).add(player.getUUID(), bubie.getUUID());
        bubie.reportToTrackerNow();
        bubie.showMood(Face.HAPPY, 40);
        player.setData(ATTACHMENT, new CompoundTag());
        removeSpeedModifier(player);
        server.playSound(null, bubie.blockPosition(), BubieSounds.CHIRP_HAPPY.get(), SoundSource.NEUTRAL,
                0.75F, bubie.getPersonality().pitch);
        syncToAll(player, Face.IDLE);
        return true;
    }

    public static void syncTo(ServerPlayer carrier, ServerPlayer viewer, Face face) {
        if (viewer.connection == null) return;
        CompoundTag tag = carrier.getData(ATTACHMENT);
        boolean present = !tag.isEmpty();
        int look = present && tag.contains("Look") ? Look.load(tag.getCompound("Look")).pack() : Look.DEFAULT.pack();
        PacketDistributor.sendToPlayer(viewer, new BackpackSyncPayload(carrier.getId(), present, look, face.ordinal()));
    }

    public static void syncToAll(ServerPlayer carrier, Face face) {
        if (carrier.connection == null) return;
        CompoundTag tag = carrier.getData(ATTACHMENT);
        boolean present = !tag.isEmpty();
        int look = present && tag.contains("Look") ? Look.load(tag.getCompound("Look")).pack() : Look.DEFAULT.pack();
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(carrier,
                new BackpackSyncPayload(carrier.getId(), present, look, face.ordinal()));
    }

    // ------------------------------------------------------------------ Companion passive loop

    /** Server tick hook for backpack companion passives (Firmware + Universal + Chip synergy). */
    public static void tickCompanion(ServerPlayer player) {
        if (!has(player)) {
            if (player.tickCount % 20 == 0) removeSpeedModifier(player);
            return;
        }
        CompoundTag tag = player.getData(ATTACHMENT);
        boolean powered = hasEnergy(tag);

        // Fast cadence (every 5 ticks): Curious short item & XP magnet
        if (powered && player.tickCount % 5 == 0 && !player.isSpectator()
                && firmware(tag) == Personality.CURIOUS) {
            pullNearbyDrops(player, tag);
        }

        // Medium cadence (every 10 ticks): Emergency SOS Shield when critically hurt
        if (powered && player.tickCount % 10 == 0) {
            tryEmergencySos(player);
        }

        // 1 Hz cadence: speed boost, regen, auto-torch, low-durability warning, Creeper & Ore radar
        if (player.tickCount % 20 != 0) return;

        long now = player.level().getGameTime();
        UUID id = player.getUUID();
        String name = bubieName(tag);

        if (!powered) {
            removeSpeedModifier(player);
            if (now - LAST_LOW_BATTERY.getOrDefault(id, -10000L) >= 1200) {
                LAST_LOW_BATTERY.put(id, now);
                player.displayClientMessage(Component.translatable("bubie.backpack.low_battery", name), true);
            }
            return;
        }

        Personality fw = firmware(tag);
        int rangeChips = chipCount(tag, player.registryAccess(), ChipType.RANGE);
        int effChips = chipCount(tag, player.registryAccess(), ChipType.EFFICIENCY);

        // Energetic speed modifier & light movement drain
        applySpeedModifier(player, tag);
        if (fw == Personality.ENERGETIC) {
            float prevDist = LAST_WALK_DIST.getOrDefault(id, player.walkDist);
            LAST_WALK_DIST.put(id, player.walkDist);
            if (player.walkDist - prevDist > 0.25F) {
                spendEnergy(tag, 8, effChips);
            }
        }

        // Shy subtle regeneration (works even when hungry)
        if (fw == Personality.SHY) {
            trySubtleRegen(player, now);
        }

        // Cozy auto-torch placement in darkness
        if (fw == Personality.COZY) {
            tryAutoTorch(player);
        }

        // Universal low-durability tool warning
        checkLowToolWarning(player, now);

        // Universal Creeper radar (boosted by Range Chips)
        if (now - LAST_CREEPER_ALERT.getOrDefault(id, -1000L) >= 160) {
            double creeperRange = 9.0 + rangeChips * 2.0;
            AABB box = player.getBoundingBox().inflate(creeperRange);
            boolean creeperNear = !player.level().getEntitiesOfClass(Creeper.class, box, LivingEntity::isAlive).isEmpty();
            if (creeperNear) {
                LAST_CREEPER_ALERT.put(id, now);
                player.level().playSound(null, player.blockPosition(), BubieSounds.ALERT.get(), SoundSource.PLAYERS, 0.7F, 1.0F);
                player.displayClientMessage(Component.translatable("bubie.backpack.creeper", name), true);
                syncToAll(player, Face.ALERT);
                return;
            }
        }

        // Universal rare-ore sniffer (Curious extends base range; Range Chips widen it further)
        if (now - LAST_ORE_ALERT.getOrDefault(id, -1000L) >= 500) {
            int oreRadius = (fw == Personality.CURIOUS ? 9 : 5) + rangeChips * 2;
            if (hasRareOreNearby(player, oreRadius)) {
                LAST_ORE_ALERT.put(id, now);
                player.level().playSound(null, player.blockPosition(), BubieSounds.CHIRP_HAPPY.get(), SoundSource.PLAYERS, 0.55F, 1.15F);
                player.displayClientMessage(Component.translatable("bubie.backpack.ore", name), true);
                syncToAll(player, Face.ADORE);
            }
        }
    }

    /** Shy firmware: heals 0.5 hearts every 11s (faster with Speed Chips), even when hungry. */
    public static boolean trySubtleRegen(Player player, long now) {
        if (!has(player) || !player.isAlive() || player.isSpectator()) return false;
        if (player.getHealth() >= player.getMaxHealth()) return false;
        CompoundTag tag = player.getData(ATTACHMENT);
        if (!hasEnergy(tag) || firmware(tag) != Personality.SHY) return false;
        int speedChips = chipCount(tag, player.registryAccess(), ChipType.SPEED);
        long interval = Math.max(140L, 220L - speedChips * 40L);
        UUID id = player.getUUID();
        if (now - LAST_REGEN.getOrDefault(id, -1000L) < interval) return false;

        LAST_REGEN.put(id, now);
        int effChips = chipCount(tag, player.registryAccess(), ChipType.EFFICIENCY);
        spendEnergy(tag, 30, effChips);
        player.heal(1.0F);
        if (player.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, player.getX(), player.getY() + 1.1, player.getZ(),
                    2, 0.3, 0.25, 0.3, 0.02);
        }
        return true;
    }

    /** Universal Emergency SOS Shield: below 2 hearts, spends 25% battery for 2 yellow Absorption hearts (8s). */
    public static boolean tryEmergencySos(Player player) {
        if (!has(player) || !player.isAlive() || player.isSpectator() || player.isCreative()) return false;
        if (player.getHealth() <= 0.0F || player.getHealth() > 4.0F) return false;
        CompoundTag tag = player.getData(ATTACHMENT);
        long now = player.level().getGameTime();
        UUID id = player.getUUID();
        if (now - LAST_SOS.getOrDefault(id, -10000L) < 2400) return false;

        int maxEnergy = BubieConfig.SPEC.isLoaded() ? BubieConfig.MAX_ENERGY.get() : 48000;
        int effChips = chipCount(tag, player.registryAccess(), ChipType.EFFICIENCY);
        int cost = scaledCost(Math.max(1000, maxEnergy / 4), effChips);
        if (BubieConfig.SPEC.isLoaded() && BubieConfig.REQUIRE_ENERGY.get() && tag.getInt("Energy") < cost) {
            return false;
        }

        LAST_SOS.put(id, now);
        if (BubieConfig.SPEC.isLoaded() && BubieConfig.REQUIRE_ENERGY.get()) {
            tag.putInt("Energy", Math.max(0, tag.getInt("Energy") - cost));
        }
        player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 160, 0, false, true, true));
        player.level().playSound(null, player.blockPosition(), BubieSounds.ALERT.get(), SoundSource.PLAYERS, 0.85F, 1.25F);
        if (player.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, player.getX(), player.getY() + 1.0, player.getZ(),
                    10, 0.4, 0.4, 0.4, 0.08);
        }
        player.displayClientMessage(Component.translatable("bubie.backpack.sos", bubieName(tag)), true);
        if (player instanceof ServerPlayer sp) syncToAll(sp, Face.ALERT);
        return true;
    }

    /** Cozy firmware: places a torch from the Bubie's saved Storage when stepping into darkness. */
    public static boolean tryAutoTorch(Player player) {
        if (!has(player) || player.isSpectator() || !player.onGround()) return false;
        if (!(player.level() instanceof ServerLevel level)) return false;
        CompoundTag tag = player.getData(ATTACHMENT);
        if (!hasEnergy(tag) || firmware(tag) != Personality.COZY) return false;
        BlockPos pos = player.blockPosition();
        if (!level.getBlockState(pos).isAir()) return false;
        if (level.getBrightness(LightLayer.BLOCK, pos) > 3) return false;
        if (!Blocks.TORCH.defaultBlockState().canSurvive(level, pos)) return false;
        if (!takeOneTorchFromStorage(tag, player.registryAccess())) return false;

        int effChips = chipCount(tag, player.registryAccess(), ChipType.EFFICIENCY);
        spendEnergy(tag, 15, effChips);
        level.setBlockAndUpdate(pos, Blocks.TORCH.defaultBlockState());
        level.playSound(null, pos, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.7F, 1.05F);
        return true;
    }

    /** Curious firmware: gently pulls nearby loose items and XP orbs toward the player. */
    private static void pullNearbyDrops(ServerPlayer player, CompoundTag tag) {
        int rangeChips = chipCount(tag, player.registryAccess(), ChipType.RANGE);
        double radius = 3.5 + rangeChips * 1.5;
        AABB box = player.getBoundingBox().inflate(radius, 2.0, radius);
        Vec3 target = player.position().add(0.0, 0.7, 0.0);
        boolean pulled = false;
        for (ItemEntity item : player.level().getEntitiesOfClass(ItemEntity.class, box,
                e -> e.isAlive() && !e.hasPickUpDelay())) {
            Vec3 delta = target.subtract(item.position());
            if (delta.lengthSqr() > 0.25) {
                item.setDeltaMovement(item.getDeltaMovement().scale(0.6).add(delta.normalize().scale(0.28)));
                pulled = true;
            }
        }
        for (ExperienceOrb orb : player.level().getEntitiesOfClass(ExperienceOrb.class, box, ExperienceOrb::isAlive)) {
            Vec3 delta = target.subtract(orb.position());
            if (delta.lengthSqr() > 0.25) {
                orb.setDeltaMovement(orb.getDeltaMovement().scale(0.6).add(delta.normalize().scale(0.32)));
                pulled = true;
            }
        }
        if (pulled) {
            int effChips = chipCount(tag, player.registryAccess(), ChipType.EFFICIENCY);
            spendEnergy(tag, 4, effChips);
        }
    }

    /** Universal low-durability warning when the held tool drops to <= 10% remaining durability. */
    public static boolean checkLowToolWarning(ServerPlayer player, long now) {
        if (!has(player)) return false;
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty() || !held.isDamageableItem()) return false;
        int max = held.getMaxDamage();
        if (max < 32) return false;
        int left = max - held.getDamageValue();
        int threshold = Math.max(5, max / 10);
        if (left <= 0 || left > threshold) return false;
        UUID id = player.getUUID();
        if (now - LAST_TOOL_WARN.getOrDefault(id, -10000L) < 600) return false;

        CompoundTag tag = player.getData(ATTACHMENT);
        LAST_TOOL_WARN.put(id, now);
        player.level().playSound(null, player.blockPosition(), BubieSounds.ALERT.get(), SoundSource.PLAYERS, 0.55F, 1.35F);
        player.displayClientMessage(Component.translatable("bubie.backpack.low_tool", bubieName(tag), held.getHoverName()), true);
        syncToAll(player, Face.ALERT);
        return true;
    }

    /**
     * Overflow pickup: when the player's own inventory has no room for a ground {@link ItemEntity},
     * routes as much as fits into the carried Bubie's open Drive storage slots.
     */
    public static boolean tryStoreOverflow(Player player, ItemEntity itemEntity) {
        if (!has(player) || itemEntity.hasPickUpDelay() || !itemEntity.isAlive()) return false;
        ItemStack ground = itemEntity.getItem();
        if (ground.isEmpty() || hasRoomInPlayerInventory(player.getInventory(), ground)) return false;
        CompoundTag tag = player.getData(ATTACHMENT);
        if (!hasEnergy(tag)) return false;

        int moved = insertIntoSavedStorage(tag, player.registryAccess(), ground);
        if (moved <= 0) return false;

        ground.shrink(moved);
        if (ground.isEmpty()) itemEntity.discard();
        else itemEntity.setItem(ground);
        player.level().playSound(null, player.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS,
                0.35F, 1.35F + player.getRandom().nextFloat() * 0.2F);
        long now = player.level().getGameTime();
        UUID id = player.getUUID();
        if (now - LAST_OVERFLOW_MSG.getOrDefault(id, -1000L) >= 120) {
            LAST_OVERFLOW_MSG.put(id, now);
            player.displayClientMessage(Component.translatable("bubie.backpack.overflow", bubieName(tag)), true);
        }
        return true;
    }

    // ------------------------------------------------------------------ Helpers (speed, chips, storage, energy)

    public static double energeticSpeedBonus(CompoundTag tag, HolderLookup.Provider registries) {
        if (tag.isEmpty() || !hasEnergy(tag) || firmware(tag) != Personality.ENERGETIC) return 0.0;
        int speedChips = Math.min(2, chipCount(tag, registries, ChipType.SPEED));
        return 0.08 + speedChips * 0.02;
    }

    private static void applySpeedModifier(ServerPlayer player, CompoundTag tag) {
        AttributeInstance attr = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr == null) return;
        double bonus = energeticSpeedBonus(tag, player.registryAccess());
        attr.removeModifier(SPEED_MOD_ID);
        if (bonus > 0.0) {
            attr.addOrUpdateTransientModifier(new AttributeModifier(SPEED_MOD_ID, bonus,
                    AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        }
    }

    private static void removeSpeedModifier(Player player) {
        AttributeInstance attr = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr != null) attr.removeModifier(SPEED_MOD_ID);
    }

    private static Personality firmware(CompoundTag tag) {
        return tag.contains("Firmware") ? Personality.byId(tag.getString("Firmware")) : Personality.CURIOUS;
    }

    private static String bubieName(CompoundTag tag) {
        return tag.contains("CustomName") ? tag.getString("CustomName")
                : Component.translatable("entity.bubie.bubie").getString();
    }

    private static boolean hasEnergy(CompoundTag tag) {
        if (BubieConfig.SPEC.isLoaded() && !BubieConfig.REQUIRE_ENERGY.get()) return true;
        return tag.getInt("Energy") > 0;
    }

    private static int scaledCost(int base, int effChips) {
        double mult = switch (Math.max(0, effChips)) {
            case 0 -> 1.0;
            case 1 -> 0.65;
            case 2 -> 0.40;
            default -> 0.25;
        };
        return Math.max(1, (int) Math.round(base * mult));
    }

    private static void spendEnergy(CompoundTag tag, int baseCost, int effChips) {
        if (BubieConfig.SPEC.isLoaded() && !BubieConfig.REQUIRE_ENERGY.get()) return;
        int cost = scaledCost(baseCost, effChips);
        tag.putInt("Energy", Math.max(0, tag.getInt("Energy") - cost));
    }

    private static int chipCount(CompoundTag tag, HolderLookup.Provider registries, ChipType type) {
        if (!tag.contains("Extra")) return 0;
        ListTag list = tag.getList("Extra", Tag.TAG_COMPOUND);
        int count = 0;
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            int slot = entry.getByte("Slot") & 255;
            if (slot < 1 || slot > BubieEntity.CHIP_SLOTS) continue;
            ItemStack stack = ItemStack.parseOptional(registries, entry);
            if (stack.getItem() instanceof ChipItem chip && chip.type() == type) count++;
        }
        return count;
    }

    private static int storageCapacity(CompoundTag tag, HolderLookup.Provider registries) {
        if (!tag.contains("Drive")) return 18;
        ListTag driveList = tag.getList("Drive", Tag.TAG_COMPOUND);
        if (driveList.isEmpty()) return 1;
        ItemStack drive = ItemStack.parseOptional(registries, driveList.getCompound(0));
        int cap = DriveItem.capacity(drive);
        return cap > 0 ? Math.min(BubieEntity.STORAGE_SLOTS, cap) : 1;
    }

    private static boolean takeOneTorchFromStorage(CompoundTag tag, HolderLookup.Provider registries) {
        if (!tag.contains("Storage")) return false;
        ListTag list = tag.getList("Storage", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            int slot = entry.getByte("Slot") & 255;
            ItemStack stack = ItemStack.parseOptional(registries, entry);
            if (!stack.isEmpty() && stack.is(Items.TORCH)) {
                stack.shrink(1);
                if (stack.isEmpty()) {
                    list.remove(i);
                } else {
                    CompoundTag updated = new CompoundTag();
                    updated.putByte("Slot", (byte) slot);
                    list.set(i, stack.save(registries, updated));
                }
                tag.put("Storage", list);
                return true;
            }
        }
        return false;
    }

    private static int insertIntoSavedStorage(CompoundTag tag, HolderLookup.Provider registries, ItemStack incoming) {
        int cap = storageCapacity(tag, registries);
        ItemStack[] slots = new ItemStack[BubieEntity.STORAGE_SLOTS];
        for (int i = 0; i < slots.length; i++) slots[i] = ItemStack.EMPTY;
        ListTag list = tag.getList("Storage", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            int s = entry.getByte("Slot") & 255;
            if (s < slots.length) slots[s] = ItemStack.parseOptional(registries, entry);
        }

        int left = incoming.getCount();
        // Pass 1: merge with matching partial stacks
        for (int i = 0; i < cap && left > 0; i++) {
            ItemStack in = slots[i];
            if (!in.isEmpty() && ItemStack.isSameItemSameComponents(in, incoming)) {
                int move = Math.min(left, in.getMaxStackSize() - in.getCount());
                if (move > 0) {
                    in.grow(move);
                    left -= move;
                }
            }
        }
        // Pass 2: empty slots
        for (int i = 0; i < cap && left > 0; i++) {
            if (slots[i].isEmpty()) {
                int move = Math.min(left, incoming.getMaxStackSize());
                ItemStack placed = incoming.copyWithCount(move);
                slots[i] = placed;
                left -= move;
            }
        }

        int moved = incoming.getCount() - left;
        if (moved <= 0) return 0;

        ListTag out = new ListTag();
        for (int i = 0; i < slots.length; i++) {
            if (slots[i].isEmpty()) continue;
            CompoundTag entry = new CompoundTag();
            entry.putByte("Slot", (byte) i);
            out.add(slots[i].save(registries, entry));
        }
        tag.put("Storage", out);
        return moved;
    }

    private static boolean hasRoomInPlayerInventory(Inventory inv, ItemStack stack) {
        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack s = inv.items.get(i);
            if (s.isEmpty()) return true;
            if (ItemStack.isSameItemSameComponents(s, stack) && s.getCount() < s.getMaxStackSize()) return true;
        }
        return false;
    }

    private static boolean hasRareOreNearby(ServerPlayer player, int radius) {
        BlockPos c = player.blockPosition();
        int dyRange = Math.min(4, radius);
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -dyRange; dy <= dyRange; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    Block b = player.level().getBlockState(c.offset(dx, dy, dz)).getBlock();
                    if (b == Blocks.DIAMOND_ORE || b == Blocks.DEEPSLATE_DIAMOND_ORE
                            || b == Blocks.EMERALD_ORE || b == Blocks.DEEPSLATE_EMERALD_ORE
                            || b == Blocks.ANCIENT_DEBRIS) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
