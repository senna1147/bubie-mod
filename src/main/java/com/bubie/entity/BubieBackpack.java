package com.bubie.entity;

import com.bubie.Bubie;
import com.bubie.BubieSounds;
import com.bubie.BubieTriggers;
import com.bubie.data.BubieRegistry;
import com.bubie.network.BackpackSyncPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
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
 * Lets a player carry one Bubie on their back like a living CRT backpack.
 * The full Bubie state (inventory, energy, look, firmware) is stored safely in a NeoForge player attachment
 * ({@code copyOnDeath}, survives dimension changes and logouts); nearby clients receive a compact visual sync
 * to render the Bubie on the player's back with its glowing CRT face.
 */
public final class BubieBackpack {
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, Bubie.MOD_ID);

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<CompoundTag>> ATTACHMENT =
            ATTACHMENTS.register("backpack", () -> AttachmentType.builder(() -> new CompoundTag())
                    .serialize(CompoundTag.CODEC)
                    .copyOnDeath()
                    .build());

    /** Client-side display state for each player currently carrying a Bubie. */
    public record ClientView(Look look, Face face, long faceResetAt) {
        public Face activeFace(long now) {
            return faceResetAt > 0 && now > faceResetAt ? Face.IDLE : face;
        }
    }

    private static final Map<Integer, ClientView> CLIENT_VIEWS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_CREEPER_ALERT = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_ORE_ALERT = new ConcurrentHashMap<>();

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

    /** Picks a Bubie up onto the player's back, preserving all of its data safely in the attachment. */
    public static boolean pickUp(ServerPlayer player, BubieEntity bubie) {
        if (has(player) || !bubie.canCommand(player) || bubie.distanceToSqr(player) > 25.0) return false;
        CompoundTag tag = new CompoundTag();
        bubie.writeBubieData(tag);
        if (bubie.hasCustomName()) tag.putString("CustomName", bubie.getCustomName().getString());
        player.setData(ATTACHMENT, tag);
        bubie.discard();
        player.level().playSound(null, player.blockPosition(), BubieSounds.PACK_UP.get(), SoundSource.PLAYERS, 0.7F, 1.08F);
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
        server.playSound(null, bubie.blockPosition(), BubieSounds.CHIRP_HAPPY.get(), SoundSource.NEUTRAL,
                0.75F, bubie.getPersonality().pitch);
        syncToAll(player, Face.IDLE);
        return true;
    }

    public static void syncTo(ServerPlayer carrier, ServerPlayer viewer, Face face) {
        CompoundTag tag = carrier.getData(ATTACHMENT);
        boolean present = !tag.isEmpty();
        int look = present && tag.contains("Look") ? Look.load(tag.getCompound("Look")).pack() : Look.DEFAULT.pack();
        PacketDistributor.sendToPlayer(viewer, new BackpackSyncPayload(carrier.getId(), present, look, face.ordinal()));
    }

    public static void syncToAll(ServerPlayer carrier, Face face) {
        CompoundTag tag = carrier.getData(ATTACHMENT);
        boolean present = !tag.isEmpty();
        int look = present && tag.contains("Look") ? Look.load(tag.getCompound("Look")).pack() : Look.DEFAULT.pack();
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(carrier,
                new BackpackSyncPayload(carrier.getId(), present, look, face.ordinal()));
    }

    /** Server: once per second while carrying a Bubie, runs Creeper radar and rare-ore sniffing. */
    public static void tickCompanion(ServerPlayer player) {
        if (!has(player) || player.tickCount % 20 != 0) return;
        CompoundTag tag = player.getData(ATTACHMENT);
        String name = tag.contains("CustomName") ? tag.getString("CustomName") : Component.translatable("entity.bubie.bubie").getString();
        long now = player.level().getGameTime();
        UUID id = player.getUUID();

        // 1. Creeper radar within 9 blocks
        if (now - LAST_CREEPER_ALERT.getOrDefault(id, -1000L) >= 160) {
            AABB box = player.getBoundingBox().inflate(9.0);
            boolean creeperNear = !player.level().getEntitiesOfClass(Creeper.class, box, LivingEntity::isAlive).isEmpty();
            if (creeperNear) {
                LAST_CREEPER_ALERT.put(id, now);
                player.level().playSound(null, player.blockPosition(), BubieSounds.ALERT.get(), SoundSource.PLAYERS, 0.7F, 1.0F);
                player.displayClientMessage(Component.translatable("bubie.backpack.creeper", name), true);
                syncToAll(player, Face.ALERT);
                return;
            }
        }

        // 2. Rare ore sniffer within 5 blocks
        if (now - LAST_ORE_ALERT.getOrDefault(id, -1000L) >= 500) {
            if (hasRareOreNearby(player)) {
                LAST_ORE_ALERT.put(id, now);
                player.level().playSound(null, player.blockPosition(), BubieSounds.CHIRP_HAPPY.get(), SoundSource.PLAYERS, 0.55F, 1.15F);
                player.displayClientMessage(Component.translatable("bubie.backpack.ore", name), true);
                syncToAll(player, Face.ADORE);
            }
        }
    }

    private static boolean hasRareOreNearby(ServerPlayer player) {
        BlockPos c = player.blockPosition();
        for (int dx = -5; dx <= 5; dx++) {
            for (int dy = -3; dy <= 3; dy++) {
                for (int dz = -5; dz <= 5; dz++) {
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
