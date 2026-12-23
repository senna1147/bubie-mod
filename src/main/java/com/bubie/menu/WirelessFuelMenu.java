package com.bubie.menu;

import com.bubie.Bubie;
import com.bubie.block.StationBlockEntity;
import com.bubie.fabric.IItemHandler;
import com.bubie.fabric.ItemStackHandler;
import com.bubie.item.WirelessStationItem;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * The Station's fuel slot, reached from the Wireless Station in the hand: top it up with redstone from anywhere. Only
 * the fuel slot and the energy reading, not the storage: the handheld refuels, it is not a remote chest.
 */
public class WirelessFuelMenu extends AbstractContainerMenu {
    public static final int FUEL_X = 8, FUEL_Y = 22, INV_Y = 62;
    public static final int FUEL = 0, PLAYER = 1, END = PLAYER + 36;

    private final ContainerData data;
    private final BlockPos pos;
    /** Server side: the level of the Station whose slot this is, kept loaded while the menu is open. */
    @Nullable
    private final ServerLevel stationLevel;

    /** Server side, for a Station the player's linked handheld points at (its chunk already loaded). */
    public WirelessFuelMenu(int id, Inventory inventory, ServerLevel level, StationBlockEntity station) {
        this(id, inventory, station.items(), station.data(), station.getBlockPos(), level);
    }

    public static WirelessFuelMenu fromNetwork(int id, Inventory inventory, RegistryFriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        return new WirelessFuelMenu(id, inventory, new ItemStackHandler(StationBlockEntity.STORAGE + 1) {
            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return slot != StationBlockEntity.FUEL || StationBlockEntity.isStationFuel(stack);
            }
        }, new SimpleContainerData(4), pos, null);
    }

    private WirelessFuelMenu(int id, Inventory inventory, IItemHandler items, ContainerData data, BlockPos pos,
                             @Nullable ServerLevel stationLevel) {
        super(Bubie.WIRELESS_FUEL_MENU.get(), id);
        this.data = data;
        this.pos = pos;
        this.stationLevel = stationLevel;
        addSlot(new FixedSlot(items, StationBlockEntity.FUEL, FUEL_X, FUEL_Y));
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col + row * 9 + 9, 8 + col * 18, INV_Y + row * 18));
        }
        for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col, 8 + col * 18, INV_Y + 58));
        addDataSlots(data);
    }

    public BlockPos stationPos() {
        return pos;
    }

    public int energy() {
        return data.get(0) * 200;
    }

    public int capacity() {
        return Math.max(1, data.get(1) * 200);
    }

    public boolean charging() {
        return data.get(3) != 0;
    }

    /** Open while the handheld still points at this Station and the Station is still there. */
    @Override
    public boolean stillValid(Player player) {
        if (stationLevel == null) return true;
        WirelessStationItem.Link link = WirelessStationItem.held(player);
        if (link == null || !link.pos().equals(pos) || !link.dimension().equals(stationLevel.dimension())) return false;
        return stationLevel.isLoaded(pos) && stationLevel.getBlockState(pos).is(Bubie.STATION.get());
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (stationLevel != null) WirelessChunks.release(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        if (index == FUEL) {
            if (!moveItemStackTo(stack, PLAYER, END, true)) return ItemStack.EMPTY;
        } else if (!slots.get(FUEL).mayPlace(stack) || !moveItemStackTo(stack, FUEL, FUEL + 1, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return copy;
    }
}
