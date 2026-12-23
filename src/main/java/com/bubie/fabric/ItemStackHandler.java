package com.bubie.fabric;

import net.minecraft.core.NonNullList;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Item slots; the Station saves them, in the same format as the NeoForge branch (a world can move between loaders). */
public class ItemStackHandler implements IItemHandlerModifiable {
    private NonNullList<ItemStack> stacks;

    public ItemStackHandler(int size) {
        stacks = NonNullList.withSize(size, ItemStack.EMPTY);
    }

    protected void onContentsChanged(int slot) {
    }

    @Override
    public void setStackInSlot(int slot, ItemStack stack) {
        stacks.set(slot, stack);
        onContentsChanged(slot);
    }

    @Override
    public int getSlots() {
        return stacks.size();
    }

    @Override
    public ItemStack getStackInSlot(int slot) {
        return stacks.get(slot);
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        if (stack.isEmpty()) return ItemStack.EMPTY;
        if (!isItemValid(slot, stack)) return stack;
        ItemStack in = stacks.get(slot);
        if (!in.isEmpty() && !ItemStack.isSameItemSameComponents(in, stack)) return stack;
        int room = Math.min(getSlotLimit(slot), stack.getMaxStackSize()) - in.getCount();
        if (room <= 0) return stack;
        int moved = Math.min(room, stack.getCount());
        if (!simulate) {
            if (in.isEmpty()) stacks.set(slot, stack.copyWithCount(moved));
            else in.grow(moved);
            onContentsChanged(slot);
        }
        return moved == stack.getCount() ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - moved);
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        ItemStack in = stacks.get(slot);
        if (amount <= 0 || in.isEmpty()) return ItemStack.EMPTY;
        int taken = Math.min(amount, Math.min(in.getCount(), in.getMaxStackSize()));
        ItemStack out = in.copyWithCount(taken);
        if (!simulate) {
            if (taken == in.getCount()) stacks.set(slot, ItemStack.EMPTY);
            else in.shrink(taken);
            onContentsChanged(slot);
        }
        return out;
    }

    @Override
    public int getSlotLimit(int slot) {
        return Item.ABSOLUTE_MAX_STACK_SIZE;
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        return true;
    }
}
