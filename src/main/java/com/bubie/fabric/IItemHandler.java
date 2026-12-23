package com.bubie.fabric;

import net.minecraft.world.item.ItemStack;

/** A row of item slots, as the Bubies see any container. Stacks it returns are for looking at, not for changing. */
public interface IItemHandler {
    int getSlots();

    ItemStack getStackInSlot(int slot);

    /** Puts a stack in a slot; returns what did not fit. The stack passed in is not changed. */
    ItemStack insertItem(int slot, ItemStack stack, boolean simulate);

    ItemStack extractItem(int slot, int amount, boolean simulate);

    int getSlotLimit(int slot);

    boolean isItemValid(int slot, ItemStack stack);
}
