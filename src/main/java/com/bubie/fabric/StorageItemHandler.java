package com.bubie.fabric;

import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.SlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Any block's items through Fabric's Transfer API (vanilla containers and other mods' storage), seen as slots. A
 * storage with no slots of its own shows one per kind of item it holds; those are looked up again after each change.
 */
final class StorageItemHandler implements IItemHandler {
    private final Storage<ItemVariant> storage;
    private List<StorageView<ItemVariant>> views;

    StorageItemHandler(Storage<ItemVariant> storage) {
        this.storage = storage;
    }

    private List<StorageView<ItemVariant>> views() {
        if (views == null) {
            views = new ArrayList<>();
            if (storage instanceof SlottedStorage<ItemVariant> slotted) {
                for (int i = 0; i < slotted.getSlotCount(); i++) views.add(slotted.getSlot(i));
            } else {
                for (StorageView<ItemVariant> view : storage) views.add(view);
            }
        }
        return views;
    }

    private void changed() {
        if (!(storage instanceof SlottedStorage<?>)) views = null;
    }

    @Override
    public int getSlots() {
        return views().size();
    }

    @Override
    public ItemStack getStackInSlot(int slot) {
        if (slot >= views().size()) return ItemStack.EMPTY;
        StorageView<ItemVariant> view = views().get(slot);
        if (view.isResourceBlank() || view.getAmount() <= 0) return ItemStack.EMPTY;
        return view.getResource().toStack((int) Math.min(Integer.MAX_VALUE, view.getAmount()));
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        if (stack.isEmpty()) return ItemStack.EMPTY;
        if (!(storage instanceof SlottedStorage<ItemVariant> slotted)) return insertAnywhere(stack, simulate);
        long moved;
        try (Transaction tx = open()) {
            moved = slotted.getSlot(slot).insert(ItemVariant.of(stack), stack.getCount(), tx);
            if (!simulate) tx.commit();
        }
        return rest(stack, moved);
    }

    ItemStack insertAnywhere(ItemStack stack, boolean simulate) {
        long moved;
        try (Transaction tx = open()) {
            moved = StorageUtil.tryInsertStacking(storage, ItemVariant.of(stack), stack.getCount(), tx);
            if (!simulate) tx.commit();
        }
        if (moved > 0 && !simulate) changed();
        return rest(stack, moved);
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        ItemStack in = getStackInSlot(slot);
        if (amount <= 0 || in.isEmpty()) return ItemStack.EMPTY;
        ItemVariant variant = ItemVariant.of(in);
        long taken;
        try (Transaction tx = open()) {
            taken = views().get(slot).extract(variant, Math.min(amount, Math.min(in.getCount(), in.getMaxStackSize())), tx);
            if (!simulate) tx.commit();
        }
        if (taken > 0 && !simulate) changed();
        return taken <= 0 ? ItemStack.EMPTY : variant.toStack((int) taken);
    }

    @Override
    public int getSlotLimit(int slot) {
        return slot >= views().size() ? 0 : (int) Math.min(Integer.MAX_VALUE, views().get(slot).getCapacity());
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        return storage.supportsInsertion();
    }

    private static Transaction open() {
        return Transaction.openNested(Transaction.getCurrentUnsafe());
    }

    private static ItemStack rest(ItemStack stack, long moved) {
        return moved <= 0 ? stack : moved >= stack.getCount() ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - (int) moved);
    }
}
