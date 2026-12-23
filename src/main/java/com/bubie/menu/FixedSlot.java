package com.bubie.menu;

import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import com.bubie.fabric.ItemStackHandler;

import javax.annotation.Nullable;

/**
 * A slot that inventory-sorting mods leave alone: the Bubie's tool, fuel and chips, a station's fuel.
 * <p>
 * Inventory Tweaks Refoxed sorts every slot of an open menu that is not the player's, as one chest, unless the slot is
 * a plain slot over an empty container (and, from its newer versions, an item-handler slot that cannot be written to).
 * So this slot sits on an empty container of its own and reads and writes its real inventory itself: clicking,
 * shift-clicking, hoppers and the screen see the items as before, while sorters skip it.
 */
public class FixedSlot extends Slot {
    @Nullable
    private final ItemStackHandler handler;
    @Nullable
    private final Container backing;
    @Nullable
    private ItemStack last;
    private int lastCount;

    public FixedSlot(ItemStackHandler handler, int index, int x, int y) {
        super(new SimpleContainer(0), index, x, y);
        this.handler = handler;
        this.backing = null;
    }

    public FixedSlot(Container container, int index, int x, int y) {
        super(new SimpleContainer(0), index, x, y);
        this.handler = null;
        this.backing = container;
    }

    @Override
    public ItemStack getItem() {
        int slot = getContainerSlot();
        if (handler != null) {
            last = com.bubie.data.Inv.get(handler, slot);
            lastCount = last.getCount();
            return last;
        }
        return backing.getItem(slot);
    }

    @Override
    public void set(ItemStack stack) {
        int slot = getContainerSlot();
        if (handler != null) {
            last = null;
            handler.setStackInSlot(slot, stack);
        } else {
            backing.setItem(slot, stack);
            backing.setChanged();
        }
    }

    @Override
    public ItemStack remove(int amount) {
        int slot = getContainerSlot();
        if (handler != null) {
            ItemStack stack = getItem();
            ItemStack taken = stack.split(amount);
            set(stack);
            return taken;
        }
        ItemStack taken = backing.removeItem(slot, amount);
        setChanged();
        return taken;
    }

    @Override
    public boolean mayPlace(ItemStack stack) {
        int slot = getContainerSlot();
        return handler != null ? handler.isItemValid(slot, stack) : backing.canPlaceItem(slot, stack);
    }

    @Override
    public boolean mayPickup(Player player) {
        return !getItem().isEmpty();
    }

    @Override
    public int getMaxStackSize() {
        return handler != null ? 99 : backing.getMaxStackSize();
    }

    @Override
    public void setChanged() {
        if (handler != null) {
            if (last != null && last.getCount() != lastCount) {
                int slot = getContainerSlot();
                handler.setStackInSlot(slot, last);
                lastCount = last.getCount();
            }
            last = null;
        } else if (backing != null) {
            backing.setChanged();
        }
    }
}
