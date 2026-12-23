package com.bubie.fabric;

import net.minecraft.world.item.ItemStack;

public final class ItemHandlerHelper {
    private ItemHandlerHelper() {
    }

    /** Puts a stack anywhere it fits, on top of the same item first; returns what did not fit. */
    public static ItemStack insertItemStacked(IItemHandler handler, ItemStack stack, boolean simulate) {
        if (stack.isEmpty()) return ItemStack.EMPTY;
        if (handler instanceof StorageItemHandler storage) return storage.insertAnywhere(stack, simulate);
        ItemStack rest = stack;
        for (int pass = 0; pass < 2; pass++) {
            for (int slot = 0; slot < handler.getSlots() && !rest.isEmpty(); slot++) {
                if (handler.getStackInSlot(slot).isEmpty() == (pass == 1)) rest = handler.insertItem(slot, rest, simulate);
            }
        }
        return rest;
    }
}
