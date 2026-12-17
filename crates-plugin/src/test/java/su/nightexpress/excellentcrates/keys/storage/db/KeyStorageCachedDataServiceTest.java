package su.nightexpress.excellentcrates.keys.storage.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.jupiter.api.Test;

import su.nightexpress.engine1.data.cache.CacheStrategy;
import su.nightexpress.engine.id.Identifier;
import su.nightexpress.excellentcrates.keys.storage.model.StoredKey;

class KeyStorageCachedDataServiceTest {

    private static final UUID       PLAYER = UUID.randomUUID();
    private static final Identifier KEY    = new Identifier("klucz_epicki");

    /** One table in memory. Reads answer when told, writes fail silently when told, as the database layer does. */
    private static final class Rows extends KeyStorageSQLRepository {

        final Map<Identifier, int[]>         rows      = new ConcurrentHashMap<>();
        final List<CompletableFuture<Void>>  heldReads = new ArrayList<>();
        boolean                              holdReads;
        boolean                              writesFail;

        Rows() {
            super(null, "test");
        }

        private Optional<StoredKey> row(UUID player, Identifier key) {
            return Optional.ofNullable(this.rows.get(key)).map(row -> new StoredKey(player, key, row[0], row[1]));
        }

        private <T> CompletableFuture<T> answer(T value) {
            if (!this.holdReads) return CompletableFuture.completedFuture(value);

            CompletableFuture<Void> gate = new CompletableFuture<>();
            this.heldReads.add(gate);
            return gate.thenApply(nothing -> value);
        }

        void releaseReads() {
            this.holdReads = false;
            this.heldReads.forEach(gate -> gate.complete(null));
        }

        @Override
        public CompletableFuture<List<StoredKey>> loadAllByParent(UUID player) {
            return this.answer(this.row(player, KEY).stream().toList());
        }

        @Override
        public CompletableFuture<Optional<StoredKey>> loadById(UUID player, Identifier key) {
            return this.answer(this.row(player, key));
        }

        @Override
        public CompletableFuture<Void> upsert(Collection<StoredKey> data) {
            if (!this.writesFail) {
                data.forEach(key -> this.rows.put(key.getKeyId(),
                    new int[]{key.getVirtualBalance(), key.getUnclaimedAmount()}));
            }
            return CompletableFuture.completedFuture(null);
        }
    }

    private final Rows                        rows    = new Rows();
    private final KeyStorageCachedDataService service = new KeyStorageCachedDataService(this.rows, Duration.ofMinutes(15));

    private StoredKey cached() {
        return this.service.getCached(PLAYER, KEY).orElseThrow();
    }

    private void give(int amount) {
        this.service.loadOrCreateAndCacheAsync(PLAYER, KEY, CacheStrategy.TEMPORARY).thenCompose(key -> {
            key.addUnclaimedAmount(amount);
            return this.service.saveNow(key);
        });
    }

    @Test
    void loginKeepsAnAccountChangedAndNotSavedYet() {
        this.rows.rows.put(KEY, new int[]{0, 2});
        this.service.loadAndCacheAsync(PLAYER, CacheStrategy.TEMPORARY).join();
        StoredKey account = this.cached();
        assertEquals(2, account.takeUnclaimedAmount(2));
        this.service.markDirty(account);

        this.service.loadAndCacheAsync(PLAYER, CacheStrategy.TEMPORARY).join(); // the relog, before the save

        assertSame(account, this.cached());
        assertEquals(0, this.cached().getUnclaimedAmount(), "the two keys would come a second time");
    }

    @Test
    void aRowReadBeforeAGiveDoesNotReplaceIt() {
        this.rows.rows.put(KEY, new int[]{0, 1});
        this.rows.holdReads = true;
        CompletableFuture<List<StoredKey>> login = this.service.loadAndCacheAsync(PLAYER, CacheStrategy.TEMPORARY);
        this.rows.holdReads = false;
        this.give(3);
        this.rows.releaseReads();
        login.join();

        assertEquals(4, this.cached().getUnclaimedAmount());
        assertEquals(4, this.rows.rows.get(KEY)[1]);
    }

    @Test
    void givesOfOneTickToAnUnloadedAccountAllCount() {
        this.rows.holdReads = true;
        this.give(1);
        this.give(1);
        this.give(2);
        this.rows.releaseReads();

        assertEquals(4, this.cached().getUnclaimedAmount());
        assertEquals(4, this.rows.rows.get(KEY)[1]);
    }

    @Test
    void aWriteThatFailsIsReportedAndTriedAgain() {
        this.rows.writesFail = true;
        StoredKey account = this.service.loadOrCreateAndCacheAsync(PLAYER, KEY, CacheStrategy.PERMANENT).join();
        account.addUnclaimedAmount(1);
        assertFalse(this.service.saveNow(account).join(), "nothing may be handed over on this answer");
        this.service.saveDirtyData().join();
        assertTrue(this.rows.rows.isEmpty());

        this.rows.writesFail = false;
        this.service.saveDirtyData().join();
        assertEquals(1, this.rows.rows.get(KEY)[1]);
        assertTrue(this.service.saveNow(account).join());
    }

    @Test
    void takingNeverGoesBelowZero() {
        StoredKey account = new StoredKey(PLAYER, KEY, 0, 3);
        assertEquals(0, account.takeUnclaimedAmount(0));
        assertEquals(2, account.takeUnclaimedAmount(2));
        assertEquals(1, account.takeUnclaimedAmount(64));
        assertEquals(0, account.takeUnclaimedAmount(64));
        assertEquals(0, account.getUnclaimedAmount());
    }
}
