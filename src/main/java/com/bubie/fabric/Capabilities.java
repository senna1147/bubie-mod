package com.bubie.fabric;

import com.bubie.block.StationBlockEntity;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import team.reborn.energy.api.EnergyStorage;

import javax.annotation.Nullable;
import java.util.function.Function;

/** What blocks and items hold: items through Fabric's Transfer API, energy through the API of Tech Reborn's Energy. */
public final class Capabilities {
    private Capabilities() {
    }

    /** The items of the block at pos, or null when it holds none on that side. */
    @Nullable
    public static IItemHandler items(Level level, BlockPos pos, @Nullable Direction side) {
        if (level.getBlockEntity(pos) instanceof StationBlockEntity station) return station.storageHandler();
        Storage<ItemVariant> storage = ItemStorage.SIDED.find(level, pos, side);
        return storage == null ? null : new StorageItemHandler(storage);
    }

    /** The energy of the block at pos, or null when it stores none on that side. */
    @Nullable
    public static IEnergyStorage energy(Level level, BlockPos pos, @Nullable Direction side) {
        EnergyStorage storage = EnergyStorage.SIDED.find(level, pos, side);
        return storage == null ? null : new Energy(storage);
    }

    /** The battery of an item, to read only: taking energy out needs the slot it sits in. */
    @Nullable
    public static IEnergyStorage energy(ItemStack stack) {
        if (stack.isEmpty()) return null;
        EnergyStorage storage = EnergyStorage.ITEM.find(stack, ContainerItemContext.withConstant(stack));
        return storage == null ? null : new Energy(storage);
    }

    /** The battery of the item in a container's slot; what is taken out of it is written back to that slot. */
    @Nullable
    public static IEnergyStorage energy(Container container, int slot) {
        if (container.getItem(slot).isEmpty()) return null;
        EnergyStorage storage = ContainerItemContext.ofSingleSlot(InventoryStorage.of(container, null).getSlot(slot))
                .find(EnergyStorage.ITEM);
        return storage == null ? null : new Energy(storage);
    }

    public static void register(BlockEntityType<StationBlockEntity> station) {
        ItemStorage.SIDED.registerForBlockEntity((be, side) -> be.itemStorage(), station);
        EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.energy().port(), station);
    }

    /** The slots of a handler for {@link ItemStorage}, in the given order. */
    public static Storage<ItemVariant> storage(ItemStackHandler items, int[] order, int insertOnly) {
        return HandlerSlot.storage(items, order, insertOnly);
    }

    private record Energy(EnergyStorage storage) implements IEnergyStorage {
        private int move(boolean simulate, Function<Transaction, Long> action) {
            try (Transaction tx = Transaction.openNested(Transaction.getCurrentUnsafe())) {
                int moved = clamp(action.apply(tx));
                if (!simulate) tx.commit();
                return moved;
            }
        }

        private static int clamp(long amount) {
            return (int) Math.max(0, Math.min(Integer.MAX_VALUE, amount));
        }

        @Override
        public int receiveEnergy(int amount, boolean simulate) {
            return amount <= 0 ? 0 : move(simulate, tx -> storage.insert(amount, tx));
        }

        @Override
        public int extractEnergy(int amount, boolean simulate) {
            return amount <= 0 ? 0 : move(simulate, tx -> storage.extract(amount, tx));
        }

        @Override
        public int getEnergyStored() {
            return clamp(storage.getAmount());
        }

        @Override
        public int getMaxEnergyStored() {
            return clamp(storage.getCapacity());
        }

        @Override
        public boolean canExtract() {
            return storage.supportsExtraction();
        }

        @Override
        public boolean canReceive() {
            return storage.supportsInsertion();
        }
    }
}
