package com.bubie.block;

import com.bubie.Bubie;
import com.bubie.BubieConfig;
import com.bubie.entity.BubieEntity;
import com.bubie.menu.StationMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import com.bubie.data.Inv;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import com.bubie.fabric.IItemHandler;
import com.bubie.fabric.Capabilities;
import com.bubie.fabric.EnergyStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import com.bubie.fabric.ItemStackHandler;

import javax.annotation.Nullable;

public class StationBlockEntity extends BlockEntity implements MenuProvider {
    public static final int STORAGE = 27;
    public static final int FUEL = 27;
    public static final int FE_CAPACITY = 200_000;
    /** Bubie energy given per 10 ticks to each Bubie at home (full battery in about a minute). */
    private static final int CHARGE_PER_CYCLE = 400;

    private final ItemStackHandler items = new ItemStackHandler(STORAGE + 1) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return slot != FUEL || isStationFuel(stack);
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };
    /**
     * What pipes, hoppers, funnels and Bubies see: the fuel slot first (insert only, so coal sent by a pipe tops it
     * up before anything else), then the 27 storage slots.
     */
    private final IItemHandler storage = new IItemHandler() {
        private int real(int slot) {
            return slot == 0 ? FUEL : slot - 1;
        }

        @Override
        public int getSlots() {
            return STORAGE + 1;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return items.getStackInSlot(real(slot));
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return items.insertItem(real(slot), stack, simulate);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return slot == 0 ? ItemStack.EMPTY : items.extractItem(real(slot), amount, simulate);
        }

        @Override
        public int getSlotLimit(int slot) {
            return items.getSlotLimit(real(slot));
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return items.isItemValid(real(slot), stack);
        }
    };
    /** The same slots, in the same order, for Fabric's Transfer API. */
    private final Storage<ItemVariant> itemStorage = Capabilities.storage(items, pipeOrder(), FUEL);

    private static int[] pipeOrder() {
        int[] order = new int[STORAGE + 1];
        order[0] = FUEL;
        for (int i = 1; i <= STORAGE; i++) order[i] = i - 1;
        return order;
    }

    /** Accepts energy from cables; only the station itself spends it. */
    private final class StationEnergy extends EnergyStorage {
        StationEnergy() {
            super(FE_CAPACITY, 4000, 0);
        }

        @Override
        protected void onEnergyChanged() {
            setChanged();
        }

        int stored() {
            return energy;
        }

        void set(int amount) {
            energy = amount;
            setChanged();
        }

        void use(int amount) {
            set(Math.max(0, energy - amount));
        }

        int add(int amount) {
            int added = Math.min(amount, capacity - energy);
            if (added > 0) set(energy + added);
            return added;
        }
    }

    private final StationEnergy energy = new StationEnergy();
    /** Bubie energy already paid for with burnt fuel. */
    private int fuelBuffer;
    private boolean chunksLoaded;
    private int charging;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> energy.stored() / 200;
                case 1 -> FE_CAPACITY / 200;
                case 2 -> fuelBuffer / 100;
                case 3 -> charging;
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
        }

        @Override
        public int getCount() {
            return 4;
        }
    };

    /** Redstone dust or blocks, like the Bubie itself (coal is not fuel). */
    public static boolean isStationFuel(ItemStack stack) {
        return com.bubie.entity.BubieEntity.fuelValue(stack) > 0;
    }

    public StationBlockEntity(BlockPos pos, BlockState state) {
        super(Bubie.STATION_BE.get(), pos, state);
    }

    public ItemStackHandler items() {
        return items;
    }

    public ItemStack stackIn(int slot) {
        return Inv.get(items, slot);
    }

    public void setStack(int slot, ItemStack stack) {
        items.setStackInSlot(slot, stack);
    }

    public IItemHandler storageHandler() {
        return storage;
    }

    public Storage<ItemVariant> itemStorage() {
        return itemStorage;
    }

    public EnergyStorage energy() {
        return energy;
    }

    /** Energy, capacity, fuel already burnt and charging, as the Station's screens show them. */
    public ContainerData data() {
        return data;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, StationBlockEntity be) {
        ServerLevel server = (ServerLevel) level;
        boolean wantChunks = BubieConfig.STATION_LOADS_CHUNKS.get();
        if (wantChunks != be.chunksLoaded) {
            StationChunks.set(server, pos, wantChunks);
            be.chunksLoaded = wantChunks;
        }
        if (level.getGameTime() % 10 != 0) return;
        be.chargeFromFuel();
        be.charging = 0;
        for (BubieEntity bubie : level.getEntitiesOfClass(BubieEntity.class, new AABB(pos).inflate(3.0))) {
            if (bubie.getHome() != null && !pos.equals(bubie.getHome())) continue;
            int need = Math.min(CHARGE_PER_CYCLE, bubie.getMaxEnergy() - bubie.getEnergy());
            if (need <= 0) continue;
            int given = be.supply(need);
            if (given <= 0) continue;
            bubie.setEnergy(bubie.getEnergy() + given);
            be.charging = 1;
            if (level.getRandom().nextInt(3) == 0) {
                server.sendParticles(ParticleTypes.ELECTRIC_SPARK, bubie.getX(), bubie.getY() + 0.5, bubie.getZ(),
                        3, 0.2, 0.3, 0.2, 0.05);
            }
        }
    }

    /** Converts redstone in the fuel slot into the station's internal FE battery so it works standalone (no tech mods). */
    private void chargeFromFuel() {
        int fePer = BubieConfig.FE_PER_ENERGY.get();
        if (fePer <= 0) return;
        int space = FE_CAPACITY - energy.stored();
        if (space < fePer) return;
        if (fuelBuffer > 0) {
            int units = Math.min(fuelBuffer, space / fePer);
            if (units > 0) {
                energy.add(units * fePer);
                fuelBuffer -= units;
                setChanged();
            }
            return;
        }
        ItemStack fuel = stackIn(FUEL);
        int burn = com.bubie.entity.BubieEntity.fuelValue(fuel);
        if (burn <= 0) return;
        long feGain = (long) burn * fePer;
        if (space < Math.min(feGain, FE_CAPACITY / 2)) return;
        ItemStack remainder = com.bubie.entity.BubieEntity.remainder(fuel);
        fuel.shrink(1);
        setStack(FUEL, fuel.isEmpty() && !remainder.isEmpty() ? remainder : fuel);
        fuelBuffer += burn;
        int units = Math.min(fuelBuffer, space / fePer);
        if (units > 0) {
            energy.add(units * fePer);
            fuelBuffer -= units;
        }
        setChanged();
    }

    /** Pays for Bubie energy: fuel already burnt, then FE, then burns another fuel item. */
    private int supply(int need) {
        int given = 0;
        int fromBuffer = Math.min(need, fuelBuffer);
        fuelBuffer -= fromBuffer;
        given += fromBuffer;
        int fePer = BubieConfig.FE_PER_ENERGY.get();
        if (given < need) {
            int units = fePer <= 0 ? need - given : Math.min(need - given, energy.stored() / fePer);
            if (units > 0) {
                energy.use(units * fePer);
                given += units;
            }
        }
        if (given < need) {
            ItemStack fuel = stackIn(FUEL);
            int burn = com.bubie.entity.BubieEntity.fuelValue(fuel);
            if (burn > 0) {
                ItemStack remainder = com.bubie.entity.BubieEntity.remainder(fuel);
                fuel.shrink(1);
                setStack(FUEL, fuel.isEmpty() && !remainder.isEmpty() ? remainder : fuel);
                fuelBuffer += burn;
                int more = Math.min(need - given, fuelBuffer);
                fuelBuffer -= more;
                given += more;
            }
        }
        if (given > 0) setChanged();
        return given;
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        // the layout item handlers used ("Items": {Items: [{Slot, ...}], Size}), so older stations load
        ValueOutput saved = out.child("Items");
        ValueOutput.TypedOutputList<ItemStackWithSlot> list = saved.list("Items", ItemStackWithSlot.CODEC);
        for (int i = 0; i < items.getSlots(); i++) {
            ItemStack stack = stackIn(i);
            if (!stack.isEmpty()) list.add(new ItemStackWithSlot(i, stack));
        }
        saved.putInt("Size", items.getSlots());
        out.putInt("Energy", energy.stored());
        out.putInt("FuelBuffer", fuelBuffer);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        for (int i = 0; i < items.getSlots(); i++) items.setStackInSlot(i, ItemStack.EMPTY);
        in.childOrEmpty("Items").listOrEmpty("Items", ItemStackWithSlot.CODEC).forEach(entry -> {
            if (entry.slot() >= 0 && entry.slot() < items.getSlots()) setStack(entry.slot(), entry.stack());
        });
        energy.set(Math.min(FE_CAPACITY, Math.max(0, in.getIntOr("Energy", 0))));
        fuelBuffer = in.getIntOr("FuelBuffer", 0);
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level == null) return;
        for (int i = 0; i < items.getSlots(); i++) {
            net.minecraft.world.Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), stackIn(i));
        }
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.bubie.bubie_station");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new StationMenu(id, inventory, this, data);
    }
}
