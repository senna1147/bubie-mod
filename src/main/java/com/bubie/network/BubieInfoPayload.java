package com.bubie.network;

import com.bubie.Bubie;
import com.bubie.data.BubieRegistry;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.Mode;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import com.bubie.fabric.NetworkEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Server to client: read-only telemetry and inventory snapshot for one Bubie shown in the Info screen.
 */
public record BubieInfoPayload(
        UUID uuid,
        boolean online,
        String name,
        int look,
        int face,
        int doing,
        int status,
        int energy,
        int maxEnergy,
        float health,
        float maxHealth,
        long pos,
        String dimension,
        int unlockedSlots,
        ItemStack tool,
        ItemStack drive,
        ItemStack fuel,
        ItemStack disc,
        List<ItemStack> chips,
        List<ItemStack> storage) {

    private static final int MAX_NAME = 64, MAX_DIM = 128, MAX_STORAGE = 36;

    public void write(FriendlyByteBuf buf) {
        buf.writeLong(uuid.getMostSignificantBits());
        buf.writeLong(uuid.getLeastSignificantBits());
        buf.writeBoolean(online);
        buf.writeUtf(name, MAX_NAME);
        buf.writeInt(look);
        buf.writeVarInt(face);
        buf.writeVarInt(doing + 16);
        buf.writeVarInt(status);
        buf.writeVarInt(energy);
        buf.writeVarInt(maxEnergy);
        buf.writeFloat(health);
        buf.writeFloat(maxHealth);
        buf.writeLong(pos);
        buf.writeUtf(dimension, MAX_DIM);
        buf.writeVarInt(unlockedSlots);
        buf.writeItem(tool);
        buf.writeItem(drive);
        buf.writeItem(fuel);
        buf.writeItem(disc);
        buf.writeVarInt(chips.size());
        for (ItemStack s : chips) buf.writeItem(s);
        buf.writeVarInt(storage.size());
        for (ItemStack s : storage) buf.writeItem(s);
    }

    public static BubieInfoPayload read(FriendlyByteBuf buf) {
        UUID uuid = new UUID(buf.readLong(), buf.readLong());
        boolean online = buf.readBoolean();
        String name = buf.readUtf(MAX_NAME);
        int look = buf.readInt();
        int face = buf.readVarInt();
        int doing = buf.readVarInt() - 16;
        int status = buf.readVarInt();
        int energy = buf.readVarInt();
        int maxEnergy = buf.readVarInt();
        float health = buf.readFloat();
        float maxHealth = buf.readFloat();
        long pos = buf.readLong();
        String dimension = buf.readUtf(MAX_DIM);
        int unlocked = buf.readVarInt();
        ItemStack tool = buf.readItem();
        ItemStack drive = buf.readItem();
        ItemStack fuel = buf.readItem();
        ItemStack disc = buf.readItem();
        int chipCount = Math.min(BubieEntity.CHIP_SLOTS, Math.max(0, buf.readVarInt()));
        List<ItemStack> chips = new ArrayList<>(chipCount);
        for (int i = 0; i < chipCount; i++) chips.add(buf.readItem());
        int storageCount = Math.min(MAX_STORAGE, Math.max(0, buf.readVarInt()));
        List<ItemStack> storage = new ArrayList<>(storageCount);
        for (int i = 0; i < storageCount; i++) storage.add(buf.readItem());
        return new BubieInfoPayload(uuid, online, name, look, face, doing, status, energy, maxEnergy,
                health, maxHealth, pos, dimension, unlocked, tool, drive, fuel, disc, chips, storage);
    }

    public static void handle(BubieInfoPayload payload, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.setPacketHandled(true);
        context.enqueueWork(() -> latest = payload);
    }
    @Nullable
    public static volatile BubieInfoPayload latest;

    public BlockPos blockPos() {
        return BlockPos.of(pos);
    }

    public static BubieInfoPayload fromEntity(BubieEntity bubie) {
        String name = bubie.getName().getString();
        if (name.length() > MAX_NAME) name = name.substring(0, MAX_NAME);
        int doing = bubie.getMode() == Mode.WORK ? bubie.getJob().ordinal() : -1 - bubie.getMode().ordinal();
        List<ItemStack> chips = new ArrayList<>(BubieEntity.CHIP_SLOTS);
        for (int i = 1; i <= BubieEntity.CHIP_SLOTS; i++) chips.add(bubie.extra().getItem(i).copy());
        int slots = Math.min(MAX_STORAGE, bubie.storage().getContainerSize());
        List<ItemStack> storage = new ArrayList<>(slots);
        for (int i = 0; i < slots; i++) storage.add(bubie.storage().getItem(i).copy());
        return new BubieInfoPayload(
                bubie.getUUID(),
                true,
                name,
                bubie.getLook().pack(),
                bubie.getFace().ordinal(),
                doing,
                bubie.getStatus().ordinal(),
                bubie.getEnergy(),
                Math.max(1, bubie.getMaxEnergy()),
                bubie.getHealth(),
                Math.max(1F, bubie.getMaxHealth()),
                bubie.blockPosition().asLong(),
                bubie.level().dimension().location().toString(),
                bubie.getUnlockedSlots(),
                bubie.getMainHandItem().copy(),
                bubie.drive().getItem(0).copy(),
                bubie.extra().getItem(BubieEntity.FUEL_SLOT).copy(),
                bubie.disc().getItem(0).copy(),
                chips,
                storage);
    }

    public static BubieInfoPayload fromSighting(UUID uuid, BubieRegistry.Sighting s) {
        String name = s.name().length() > MAX_NAME ? s.name().substring(0, MAX_NAME) : s.name();
        return new BubieInfoPayload(
                uuid,
                false,
                name,
                s.look(),
                s.face(),
                s.doing(),
                s.status(),
                s.energy(),
                100,
                0F,
                20F,
                s.pos(),
                s.dimension(),
                0,
                ItemStack.EMPTY,
                ItemStack.EMPTY,
                ItemStack.EMPTY,
                ItemStack.EMPTY,
                List.of(),
                List.of());
    }

}
