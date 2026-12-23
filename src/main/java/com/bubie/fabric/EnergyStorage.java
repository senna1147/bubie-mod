package com.bubie.fabric;

import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;

/** A battery, counted in the same units (and saved the same way) as FE on the NeoForge branch. */
public class EnergyStorage implements IEnergyStorage {
    protected int energy;
    protected final int capacity, maxReceive, maxExtract;
    private final Port port = new Port();

    public EnergyStorage(int capacity, int maxReceive, int maxExtract) {
        this.capacity = capacity;
        this.maxReceive = maxReceive;
        this.maxExtract = maxExtract;
    }

    /** Cables put energy in or took some out. */
    protected void onEnergyChanged() {
    }

    @Override
    public int receiveEnergy(int amount, boolean simulate) {
        int got = Math.max(0, Math.min(capacity - energy, Math.min(maxReceive, amount)));
        if (got > 0 && !simulate) {
            energy += got;
            onEnergyChanged();
        }
        return got;
    }

    @Override
    public int extractEnergy(int amount, boolean simulate) {
        int got = Math.max(0, Math.min(energy, Math.min(maxExtract, amount)));
        if (got > 0 && !simulate) {
            energy -= got;
            onEnergyChanged();
        }
        return got;
    }

    @Override
    public int getEnergyStored() {
        return energy;
    }

    @Override
    public int getMaxEnergyStored() {
        return capacity;
    }

    @Override
    public boolean canExtract() {
        return maxExtract > 0;
    }

    @Override
    public boolean canReceive() {
        return maxReceive > 0;
    }

    public Tag serializeNBT(HolderLookup.Provider registries) {
        return IntTag.valueOf(energy);
    }

    public void deserializeNBT(HolderLookup.Provider registries, Tag tag) {
        if (tag instanceof NumericTag number) energy = Math.max(0, Math.min(capacity, number.getAsInt()));
    }

    /** This battery for the energy API most Fabric tech mods share (Tech Reborn's), one unit to one FE. */
    public team.reborn.energy.api.EnergyStorage port() {
        return port;
    }

    private final class Port extends SnapshotParticipant<Integer> implements team.reborn.energy.api.EnergyStorage {
        @Override
        protected Integer createSnapshot() {
            return energy;
        }

        @Override
        protected void readSnapshot(Integer snapshot) {
            energy = snapshot;
        }

        @Override
        protected void onFinalCommit() {
            onEnergyChanged();
        }

        @Override
        public boolean supportsInsertion() {
            return canReceive();
        }

        @Override
        public boolean supportsExtraction() {
            return canExtract();
        }

        @Override
        public long insert(long maxAmount, TransactionContext transaction) {
            int got = (int) Math.max(0, Math.min(capacity - energy, Math.min(maxReceive, maxAmount)));
            if (got > 0) {
                updateSnapshots(transaction);
                energy += got;
            }
            return got;
        }

        @Override
        public long extract(long maxAmount, TransactionContext transaction) {
            int got = (int) Math.max(0, Math.min(energy, Math.min(maxExtract, maxAmount)));
            if (got > 0) {
                updateSnapshots(transaction);
                energy -= got;
            }
            return got;
        }

        @Override
        public long getAmount() {
            return energy;
        }

        @Override
        public long getCapacity() {
            return capacity;
        }
    }
}
