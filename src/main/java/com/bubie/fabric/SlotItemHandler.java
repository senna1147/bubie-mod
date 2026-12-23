package com.bubie.fabric;

import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** A menu slot over one slot of an {@link IItemHandler}. */
public class SlotItemHandler extends Slot {
    private final IItemHandler handler;

    public SlotItemHandler(IItemHandler handler, int index, int x, int y) {
        super(new SimpleContainer(0), index, x, y);
        this.handler = handler;
    }

    @Override
    public boolean mayPlace(ItemStack stack) {
        return !stack.isEmpty() && handler.isItemValid(getContainerSlot(), stack);
    }

    @Override
    public ItemStack getItem() {
        return handler.getStackInSlot(getContainerSlot());
    }

    @Override
    public void set(ItemStack stack) {
        ((IItemHandlerModifiable) handler).setStackInSlot(getContainerSlot(), stack);
        setChanged();
    }

    @Override
    public int getMaxStackSize() {
        return handler.getSlotLimit(getContainerSlot());
    }

    @Override
    public boolean mayPickup(Player player) {
        return !handler.extractItem(getContainerSlot(), 1, true).isEmpty();
    }

    @Override
    public ItemStack remove(int amount) {
        return handler.extractItem(getContainerSlot(), amount, false);
    }
}
