package com.bubie.network;

import com.bubie.Bubie;
import com.bubie.data.BubieRegistry;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.Mode;
import com.bubie.fabric.IPayloadContext;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.Utf8String;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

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
        List<ItemStack> storage) implements CustomPacketPayload {

    private static final int MAX_NAME = 64, MAX_DIM = 128, MAX_STORAGE = 36;
    public static final Type<BubieInfoPayload> TYPE = new Type<>(Bubie.id("bubie_info"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BubieInfoPayload> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeLong(p.uuid.getMostSignificantBits());
                buf.writeLong(p.uuid.getLeastSignificantBits());
                buf.writeBoolean(p.online);
                Utf8String.write(buf, p.name, MAX_NAME);
                buf.writeInt(p.look);
                VarInt.write(buf, p.face);
                VarInt.write(buf, p.doing + 16);
                VarInt.write(buf, p.status);
                VarInt.write(buf, p.energy);
                VarInt.write(buf, p.maxEnergy);
                buf.writeFloat(p.health);
                buf.writeFloat(p.maxHealth);
                buf.writeLong(p.pos);
                Utf8String.write(buf, p.dimension, MAX_DIM);
                VarInt.write(buf, p.unlockedSlots);
                ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.tool);
                ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.drive);
                ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.fuel);
                ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.disc);
                VarInt.write(buf, p.chips.size());
                for (ItemStack s : p.chips) ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, s);
                VarInt.write(buf, p.storage.size());
                for (ItemStack s : p.storage) ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, s);
            },
            buf -> {
                UUID uuid = new UUID(buf.readLong(), buf.readLong());
                boolean online = buf.readBoolean();
                String name = Utf8String.read(buf, MAX_NAME);
                int look = buf.readInt();
                int face = VarInt.read(buf);
                int doing = VarInt.read(buf) - 16;
                int status = VarInt.read(buf);
                int energy = VarInt.read(buf);
                int maxEnergy = VarInt.read(buf);
                float health = buf.readFloat();
                float maxHealth = buf.readFloat();
                long pos = buf.readLong();
                String dimension = Utf8String.read(buf, MAX_DIM);
                int unlocked = VarInt.read(buf);
                ItemStack tool = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
                ItemStack drive = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
                ItemStack fuel = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
                ItemStack disc = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
                int chipCount = Math.min(BubieEntity.CHIP_SLOTS, Math.max(0, VarInt.read(buf)));
                List<ItemStack> chips = new ArrayList<>(chipCount);
                for (int i = 0; i < chipCount; i++) chips.add(ItemStack.OPTIONAL_STREAM_CODEC.decode(buf));
                int storageCount = Math.min(MAX_STORAGE, Math.max(0, VarInt.read(buf)));
                List<ItemStack> storage = new ArrayList<>(storageCount);
                for (int i = 0; i < storageCount; i++) storage.add(ItemStack.OPTIONAL_STREAM_CODEC.decode(buf));
                return new BubieInfoPayload(uuid, online, name, look, face, doing, status, energy, maxEnergy,
                        health, maxHealth, pos, dimension, unlocked, tool, drive, fuel, disc, chips, storage);
            });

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
                bubie.level().dimension().identifier().toString(),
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

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(BubieInfoPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> latest = payload);
    }
}
