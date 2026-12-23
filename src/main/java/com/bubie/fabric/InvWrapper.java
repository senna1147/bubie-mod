package com.bubie.fabric;

import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

/** A vanilla container seen as an {@link IItemHandler}. */
public final class InvWrapper implements IItemHandlerModifiable {
    private final Container container;

    public InvWrapper(Container container) {
        this.container = container;
    }

    @Override
    public int getSlots() {
        return container.getContainerSize();
    }

    @Override
    public ItemStack getStackInSlot(int slot) {
        return container.getItem(slot);
    }

    @Override
    public void setStackInSlot(int slot, ItemStack stack) {
        container.setItem(slot, stack);
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        if (stack.isEmpty()) return ItemStack.EMPTY;
        if (!container.canPlaceItem(slot, stack)) return stack;
        ItemStack in = container.getItem(slot);
        if (!in.isEmpty() && !ItemStack.isSameItemSameComponents(in, stack)) return stack;
        int room = Math.min(getSlotLimit(slot), stack.getMaxStackSize()) - in.getCount();
        if (room <= 0) return stack;
        int moved = Math.min(room, stack.getCount());
        if (!simulate) {
            container.setItem(slot, stack.copyWithCount(in.getCount() + moved));
            container.setChanged();
        }
        return moved == stack.getCount() ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - moved);
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        ItemStack in = container.getItem(slot);
        if (amount <= 0 || in.isEmpty()) return ItemStack.EMPTY;
        int taken = Math.min(amount, Math.min(in.getCount(), in.getMaxStackSize()));
        if (simulate) return in.copyWithCount(taken);
        ItemStack out = container.removeItem(slot, taken);
        container.setChanged();
        return out;
    }

    @Override
    public int getSlotLimit(int slot) {
        return container.getMaxStackSize();
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        return container.canPlaceItem(slot, stack);
    }
}
