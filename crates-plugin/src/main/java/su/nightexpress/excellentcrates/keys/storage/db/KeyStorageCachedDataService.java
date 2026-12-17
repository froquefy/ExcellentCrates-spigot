package su.nightexpress.excellentcrates.keys.storage.db;

import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import org.jspecify.annotations.NullMarked;

import su.nightexpress.engine.id.Identifier;
import su.nightexpress.engine1.data.DataCacheService;
import su.nightexpress.excellentcrates.keys.storage.model.StoredKey;

@NullMarked
public class KeyStorageCachedDataService extends DataCacheService<UUID, Identifier, StoredKey> {

    /** Accounts whose write did not reach the database, tried again at every save interval until it does. */
    private final Set<StoredKey> unsaved = ConcurrentHashMap.newKeySet();

    /** The last save asked for. Saves run one after another, so an older value never lands after a newer. */
    private CompletableFuture<Void> lastSave = CompletableFuture.completedFuture(null);

    public KeyStorageCachedDataService(KeyStorageSQLRepository repository, Duration cacheTTL) {
        super(repository, cacheTTL);
    }

    @Override
    public CompletableFuture<Void> saveDirtyData() {
        // Off the list first: a save that fails again puts the account back on it.
        for (StoredKey data : Set.copyOf(this.unsaved)) {
            this.unsaved.remove(data);
            this.saveNow(data);
        }
        return this.enqueue(super::saveDirtyData);
    }

    /**
     * Saves an account now instead of at the next save interval, and reads its row back: a failed write is
     * only printed by the database layer, never thrown. An account that did not reach the database is tried
     * again at the next save interval.
     *
     * @return whether the database holds the account as it is now
     */
    public CompletableFuture<Boolean> saveNow(StoredKey data) {
        this.markDirty(data);

        CompletableFuture<Boolean> saved = new CompletableFuture<>();
        this.enqueue(() -> super.saveDirtyData()
            .thenCompose(nothing -> this.repository.loadById(data.getParentId(), data.getKey()))
            .handle((row, throwable) -> {
                boolean same = throwable == null && row.filter(data::sameAmounts).isPresent();
                if (!same) {
                    this.unsaved.add(data);
                }
                saved.complete(same);
                return null;
            })
        );
        return saved;
    }

    private synchronized CompletableFuture<Void> enqueue(Supplier<CompletableFuture<Void>> save) {
        this.lastSave = this.lastSave.handle((nothing, throwable) -> null).thenCompose(nothing -> save.get());
        return this.lastSave;
    }

    @Override
    public StoredKey createDefaultData(UUID parentId, Identifier key) {
        return new StoredKey(parentId, key);
    }
}
