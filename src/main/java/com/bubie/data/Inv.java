package com.bubie.data;

import com.bubie.fabric.Capabilities;
import com.bubie.fabric.IEnergyStorage;
import com.bubie.fabric.IItemHandler;
import com.bubie.fabric.ItemHandlerHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;

/** Stack-style helpers the jobs use ("insert this stack, get the rest back"), the same as on the NeoForge branch. */
public final class Inv {
    private Inv() {
    }

    @Nullable
    public static IItemHandler at(Level level, BlockPos pos, @Nullable Direction side) {
        return Capabilities.items(level, pos, side);
    }

    /** A copy of what is in the slot. */
    public static ItemStack get(IItemHandler handler, int index) {
        return handler.getStackInSlot(index).copy();
    }

    /** Inserts wherever the handler likes (existing stacks first); returns what did not fit. */
    public static ItemStack insert(IItemHandler handler, ItemStack stack, boolean simulate) {
        return ItemHandlerHelper.insertItemStacked(handler, stack, simulate);
    }

    public static ItemStack insert(IItemHandler handler, int index, ItemStack stack, boolean simulate) {
        return handler.insertItem(index, stack, simulate);
    }

    /** Takes up to {@code amount} from one slot; returns what was (or would be) taken. */
    public static ItemStack extract(IItemHandler handler, int index, int amount, boolean simulate) {
        return handler.extractItem(index, amount, simulate);
    }

    // ---------------------------------------------------------------- energy

    /** The battery of an item (batteries, electric tools), to read only; null if it has none. */
    @Nullable
    public static IEnergyStorage energy(ItemStack stack) {
        return Capabilities.energy(stack);
    }

    /** The battery of the item in a container's slot; what is taken out of it is written back to that slot. */
    @Nullable
    public static IEnergyStorage energy(Container container, int slot) {
        return Capabilities.energy(container, slot);
    }

    public static int extractEnergy(IEnergyStorage handler, int amount, boolean simulate) {
        return handler.extractEnergy(amount, simulate);
    }

    public static int insertEnergy(IEnergyStorage handler, int amount, boolean simulate) {
        return handler.receiveEnergy(amount, simulate);
    }

    /** It gives energy out (a charged battery; tools that only take energy in do not). */
    public static boolean canGive(@Nullable IEnergyStorage handler) {
        return handler != null && handler.canExtract() && handler.extractEnergy(1, true) > 0;
    }
}
