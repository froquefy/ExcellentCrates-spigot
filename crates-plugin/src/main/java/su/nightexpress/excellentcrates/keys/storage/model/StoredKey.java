package su.nightexpress.excellentcrates.keys.storage.model;

import java.util.UUID;

import org.jspecify.annotations.NullMarked;

import su.nightexpress.engine.id.Identifier;
import su.nightexpress.engine1.data.OwnableData;

@NullMarked
public class StoredKey implements OwnableData<UUID, Identifier> {

    private final UUID       ownerId;
    private final Identifier keyId;

    private int virtualBalance;
    private int unclaimedAmount;

    private String lastDelivery;

    public StoredKey(UUID ownerId, Identifier id, int virtualBalance, int unclaimedAmount, String lastDelivery) {
        this.ownerId = ownerId;
        this.keyId = id;
        this.virtualBalance = virtualBalance;
        this.unclaimedAmount = unclaimedAmount;
        this.lastDelivery = lastDelivery;
    }

    /**
     * Creates a new StoredKey with default values for virtualBalance and unclaimedAmount.
     * 
     * @param ownerId the ID of the owner
     * @param id      the ID of the key
     */
    public StoredKey(UUID ownerId, Identifier id) {
        this(ownerId, id, 0, 0, "");
    }

    @Override
    public Identifier getKey() {
        return this.keyId;
    }

    @Override
    public UUID getParentId() {
        return this.ownerId;
    }

    public Identifier getKeyId() {
        return keyId;
    }

    public UUID getOwnerId() {
        return ownerId;
    }

    public boolean sameAmounts(StoredKey other) {
        return this.getVirtualBalance() == other.getVirtualBalance() &&
            this.getUnclaimedAmount() == other.getUnclaimedAmount() &&
            this.getLastDelivery().equals(other.getLastDelivery());
    }

    public synchronized int getVirtualBalance() {
        return virtualBalance;
    }

    public synchronized void setVirtualBalance(int virtualBalance) {
        this.virtualBalance = virtualBalance;
    }

    public synchronized void addVirtualBalance(int amount) {
        this.virtualBalance += amount;
    }

    public synchronized int getUnclaimedAmount() {
        return unclaimedAmount;
    }

    public synchronized void setUnclaimedAmount(int unclaimedAmount) {
        this.unclaimedAmount = unclaimedAmount;
    }

    public synchronized void addUnclaimedAmount(int amount) {
        this.unclaimedAmount += amount;
    }

    public synchronized String getLastDelivery() {
        return this.lastDelivery;
    }

    /**
     * Takes keys that were handed over off the unclaimed amount, once per hand-over: one taken already changes
     * nothing.
     */
    public synchronized void takeDelivered(String deliveryId, int amount) {
        if (this.lastDelivery.equals(deliveryId)) return;

        this.unclaimedAmount = Math.max(0, this.unclaimedAmount - amount);
        this.lastDelivery = deliveryId;
    }
}
