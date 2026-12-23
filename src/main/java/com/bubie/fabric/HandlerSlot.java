package com.bubie.fabric;

import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedSlottedStorage;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** One slot of an {@link ItemStackHandler} offered to pipes and hoppers through Fabric's Transfer API. */
final class HandlerSlot extends SingleStackStorage {
    private final ItemStackHandler items;
    private final int slot;
    private final boolean extract;

    private HandlerSlot(ItemStackHandler items, int slot, boolean extract) {
        this.items = items;
        this.slot = slot;
        this.extract = extract;
    }

    /** The slots in the given order; {@code insertOnly} is the one nothing can be pulled out of. */
    static Storage<ItemVariant> storage(ItemStackHandler items, int[] order, int insertOnly) {
        List<HandlerSlot> slots = new ArrayList<>();
        for (int slot : order) slots.add(new HandlerSlot(items, slot, slot != insertOnly));
        return new CombinedSlottedStorage<>(slots);
    }

    @Override
    protected ItemStack getStack() {
        return items.getStackInSlot(slot);
    }

    @Override
    protected void setStack(ItemStack stack) {
        items.setStackInSlot(slot, stack);
    }

    @Override
    protected boolean canInsert(ItemVariant variant) {
        return items.isItemValid(slot, variant.toStack());
    }

    @Override
    protected boolean canExtract(ItemVariant variant) {
        return extract;
    }
}
