package su.nightexpress.excellentcrates.keys.balance;

import java.util.UUID;

import su.nightexpress.excellentcrates.api.key.CrateKey;

/**
 * A give that was asked for and has not run yet. Compared by identity, so that two equal gives are two. Whoever
 * removes it from the set owns the keys.
 */
final class PendingKeys {

    final UUID     playerId;
    final CrateKey key;
    final int      amount;

    PendingKeys(UUID playerId, CrateKey key, int amount) {
        this.playerId = playerId;
        this.key = key;
        this.amount = amount;
    }
}
