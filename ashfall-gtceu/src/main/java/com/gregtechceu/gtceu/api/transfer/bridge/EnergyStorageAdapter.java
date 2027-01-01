package com.gregtechceu.gtceu.api.transfer.bridge;

import com.gregtechceu.gtceu.api.transfer.handler.IEnergyStorage;

import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

import com.google.common.collect.MapMaker;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/** Shows an {@link IEnergyStorage} as a transactional handler, see {@link ItemHandlerAdapter}. */
public final class EnergyStorageAdapter extends SnapshotJournal<Integer> implements EnergyHandler {

    private static final Map<IEnergyStorage, EnergyStorageAdapter> ADAPTERS = new MapMaker()
            .weakKeys().weakValues().makeMap();

    private final IEnergyStorage storage;
    /** How much energy was put in, or, if negative, taken out. */
    private int change = 0;

    private EnergyStorageAdapter(IEnergyStorage storage) {
        this.storage = storage;
    }

    public static EnergyStorageAdapter of(IEnergyStorage storage) {
        return ADAPTERS.computeIfAbsent(storage, EnergyStorageAdapter::new);
    }

    /** The old kind of storage for a transactional one. */
    public static @Nullable IEnergyStorage unwrap(@Nullable EnergyHandler handler) {
        if (handler == null) return null;
        return handler instanceof EnergyStorageAdapter adapter ? adapter.storage : new View(handler);
    }

    @Override
    public long getAmountAsLong() {
        return Math.max(0, (long) storage.getEnergyStored() + change);
    }

    @Override
    public long getCapacityAsLong() {
        return storage.getMaxEnergyStored();
    }

    @Override
    public int insert(int amount, TransactionContext transaction) {
        TransferPreconditions.checkNonNegative(amount);
        if (amount == 0) return 0;
        int inserted;
        if (change < 0) {
            inserted = Math.min(amount, -change);
        } else {
            if (!storage.canReceive()) return 0;
            int wanted = (int) Math.min(Integer.MAX_VALUE, (long) change + amount);
            inserted = Math.max(0, storage.receiveEnergy(wanted, true) - change);
        }
        if (inserted == 0) return 0;
        updateSnapshots(transaction);
        change += inserted;
        return inserted;
    }

    @Override
    public int extract(int amount, TransactionContext transaction) {
        TransferPreconditions.checkNonNegative(amount);
        if (amount == 0) return 0;
        int extracted;
        if (change > 0) {
            extracted = Math.min(amount, change);
        } else {
            if (!storage.canExtract()) return 0;
            int wanted = (int) Math.min(Integer.MAX_VALUE, (long) amount - change);
            extracted = Math.max(0, storage.extractEnergy(wanted, true) + change);
        }
        if (extracted == 0) return 0;
        updateSnapshots(transaction);
        change -= extracted;
        return extracted;
    }

    @Override
    protected Integer createSnapshot() {
        return change;
    }

    @Override
    protected void revertToSnapshot(Integer snapshot) {
        change = snapshot;
    }

    @Override
    protected void onRootCommit(Integer originalState) {
        int committed = change;
        change = 0;
        if (committed > 0) {
            storage.receiveEnergy(committed, false);
        } else if (committed < 0) {
            storage.extractEnergy(-committed, false);
        }
    }

    /** Shows a transactional handler of another mod as an {@link IEnergyStorage}. */
    @SuppressWarnings("deprecation") // see ItemResourceView
    private record View(EnergyHandler handler) implements IEnergyStorage {

        @Override
        public int receiveEnergy(int amount, boolean simulate) {
            if (amount <= 0) return 0;
            try (Transaction transaction = Transaction.open(Transaction.getCurrentOpenedTransaction())) {
                int inserted = handler.insert(amount, transaction);
                if (!simulate) transaction.commit();
                return inserted;
            }
        }

        @Override
        public int extractEnergy(int amount, boolean simulate) {
            if (amount <= 0) return 0;
            try (Transaction transaction = Transaction.open(Transaction.getCurrentOpenedTransaction())) {
                int extracted = handler.extract(amount, transaction);
                if (!simulate) transaction.commit();
                return extracted;
            }
        }

        @Override
        public int getEnergyStored() {
            return handler.getAmountAsInt();
        }

        @Override
        public int getMaxEnergyStored() {
            return handler.getCapacityAsInt();
        }

        @Override
        public boolean canExtract() {
            // it can't be asked, but something that is empty might still be able to
            return handler.getAmountAsLong() == 0 || extractEnergy(1, true) > 0;
        }

        @Override
        public boolean canReceive() {
            return handler.getAmountAsLong() >= handler.getCapacityAsLong() || receiveEnergy(1, true) > 0;
        }
    }
}
