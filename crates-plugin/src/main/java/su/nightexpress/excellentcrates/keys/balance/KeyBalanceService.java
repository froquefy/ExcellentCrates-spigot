package su.nightexpress.excellentcrates.keys.balance;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jspecify.annotations.NullMarked;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import su.nightexpress.engine.id.Identifier;
import su.nightexpress.engine.placeholder.PlaceholderApplier;
import su.nightexpress.engine1.action.ActionResult;
import su.nightexpress.engine1.data.cache.CacheStrategy;
import su.nightexpress.engine1.settings.ReadOnlySettings;
import su.nightexpress.excellentcrates.api.CratesPlugin;
import su.nightexpress.excellentcrates.api.key.CrateKey;
import su.nightexpress.excellentcrates.api.key.balance.IKeyBalance;
import su.nightexpress.excellentcrates.api.key.dispatcher.KeyMessageDispatcher;
import su.nightexpress.excellentcrates.keys.config.settings.KeyCoreSettings;
import su.nightexpress.excellentcrates.keys.item.KeyItemService;
import su.nightexpress.excellentcrates.keys.lang.KeyLang;
import su.nightexpress.excellentcrates.keys.storage.db.KeyStorageCachedDataService;
import su.nightexpress.excellentcrates.keys.storage.model.StoredKey;
import su.nightexpress.excellentcrates.util.InventoryUtils;
import su.nightexpress.nightcore.locale.entry.MessageLocale;
import su.nightexpress.nightcore.util.NumberUtil;
import su.nightexpress.nightcore.util.Players;
import su.nightexpress.nightcore.util.placeholder.CommonPlaceholders;

@NullMarked
public class KeyBalanceService {

    private static final Logger LOGGER = LoggerFactory.getLogger(KeyBalanceService.class);

    private static final int SHUTDOWN_KEEP_SECONDS = 10;

    private final CratesPlugin                plugin;
    private final KeyStorageCachedDataService storageService;
    private final KeyItemService              itemService;
    private final KeyMessageDispatcher        dispatcher;
    private final ReadOnlySettings<KeyCoreSettings> settings;

    /** Gives that were asked for and wait for the server thread. */
    private final Set<PendingKeys>             pending = ConcurrentHashMap.newKeySet();
    /** Keys being written to an account. */
    private final Set<CompletableFuture<Void>> keeping = ConcurrentHashMap.newKeySet();

    public KeyBalanceService(CratesPlugin plugin,
                             KeyStorageCachedDataService storageService,
                             KeyItemService itemService,
                             KeyMessageDispatcher dispatcher,
                             ReadOnlySettings<KeyCoreSettings> settings) {
        this.plugin = plugin;
        this.storageService = storageService;
        this.itemService = itemService;
        this.dispatcher = dispatcher;
        this.settings = settings;
    }

    public boolean hasKey(Player player, CrateKey key, int amount) {
        int absAmount = Math.abs(amount);
        return this.countKeys(player, key) >= absAmount;
    }

    public int countKeys(Player player, CrateKey key) {
        if (key.getBase().isVirtual()) {
            return this.countVirtualKeys(player, key);
        }

        return this.countPhysicalKeys(player, key);
    }

    public int countPhysicalKeys(Player player, CrateKey key) {
        return this.countPhysicalKeys(player, key.getId());
    }

    public int countPhysicalKeys(Player player, Identifier keyId) {
        return InventoryUtils.countInventoryAmount(player, itemStack -> this.itemService.isKeyItem(itemStack, keyId));
    }

    public int countVirtualKeys(Player player, CrateKey key) {
        return this.countVirtualKeys(player, key.getId());
    }

    public int countVirtualKeys(Player player, Identifier keyId) {
        StoredKey storedKey = this.storageService.getCached(player.getUniqueId(), keyId).orElse(null);
        return storedKey != null ? storedKey.getVirtualBalance() : 0;
    }

    public int countUnclaimedKeys(Player player, CrateKey key) {
        return this.countUnclaimedKeys(player, key.getId());
    }

    public int countUnclaimedKeys(Player player, Identifier keyId) {
        StoredKey storedKey = this.storageService.getCached(player.getUniqueId(), keyId).orElse(null);
        return storedKey != null ? storedKey.getUnclaimedAmount() : 0;
    }

    public IKeyBalance getKeyBalance(Player player, CrateKey key) {
        int physical = this.countPhysicalKeys(player, key);
        int virtual = this.countVirtualKeys(player, key);
        int unclaimed = this.countUnclaimedKeys(player, key);

        return new KeyBalance(physical, virtual, unclaimed);
    }

    public CompletableFuture<IKeyBalance> getKeyBalanceAsync(UUID playerId, CrateKey key) {
        Identifier keyId = key.getId();

        Player player = Players.getPlayer(playerId);
        if (player != null) {
            return CompletableFuture.completedFuture(this.getKeyBalance(player, key));
        }

        return this.storageService.loadAndCacheAsync(playerId, keyId, CacheStrategy.TEMPORARY)
            .thenApply(opt -> {
                if (opt.isEmpty()) {
                    return KeyBalance.empty();
                }

                StoredKey storedKey = opt.get();

                int inventory = 0;  // Player is offline, can't count physical keys
                int virtual = storedKey != null ? storedKey.getVirtualBalance() : 0;
                int unclaimed = storedKey != null ? storedKey.getUnclaimedAmount() : 0;

                return new KeyBalance(inventory, virtual, unclaimed);
            });
    }

    /**
     * Hands over as many of the player's unclaimed keys as fit. The rest stays unclaimed.
     */
    public ActionResult redeemKey(Player player, CrateKey key) {
        StoredKey storedKey = this.storageService.getCached(player.getUniqueId(), key.getId()).orElse(null);
        if (storedKey == null || storedKey.getUnclaimedAmount() <= 0) {
            return ActionResult.fail(KeyLang.KEY_REDEEM_NO_UNCLAIMED);
        }

        int redeemed = this.deliverUnclaimed(player, key, storedKey, false);
        if (redeemed <= 0) {
            return ActionResult.fail(KeyLang.ERROR_INVENTORY_SPACE);
        }

        return ActionResult.ok(KeyLang.KEY_REDEEM_FEEDBACK, ctx -> ctx
            .with(CommonPlaceholders.GENERIC_AMOUNT, () -> NumberUtil.format(redeemed))
        );
    }

    /**
     * Hands over as many of the player's unclaimed keys as fit, telling the player.
     *
     * @return how many still wait for room
     */
    public int deliverUnclaimed(Player player, CrateKey key) {
        StoredKey storedKey = this.storageService.getCached(player.getUniqueId(), key.getId()).orElse(null);
        if (storedKey == null) return 0;

        // The account may have been loaded while the player was joining, with a time to live.
        this.storageService.updateCacheStrategy(storedKey, CacheStrategy.PERMANENT);

        int given = this.deliverUnclaimed(player, key, storedKey, true);
        // While the last hand-over is being settled the amount is not final: the next round tells.
        return KeyDelivery.read(player, key).isPresent() && given == 0 ? 0 : storedKey.getUnclaimedAmount();
    }

    /**
     * Puts the keys and a receipt in the player's hands and saves both in the player's file, then takes the keys
     * off the account under the receipt's id. Whatever a crash cuts off, the next call settles.
     */
    private int deliverUnclaimed(Player player, CrateKey key, StoredKey storedKey, boolean notify) {
        KeyDelivery unsettled = KeyDelivery.read(player, key).orElse(null);
        if (unsettled != null) {
            this.settleDelivery(player, key, storedKey, unsettled);
            return 0;
        }

        int unclaimed = storedKey.getUnclaimedAmount();
        if (unclaimed <= 0) return 0;

        int given = this.putInInventory(player, key, unclaimed);
        if (given <= 0) return 0;

        KeyDelivery delivery = KeyDelivery.of(given);
        delivery.write(player, key);
        player.saveData();
        this.settleDelivery(player, key, storedKey, delivery);

        if (notify) {
            this.notifyAmount(player, key, KeyLang.KEY_GIVE_DELIVERED, given);
        }
        return given;
    }

    private void settleDelivery(Player player, CrateKey key, StoredKey storedKey, KeyDelivery delivery) {
        storedKey.takeDelivered(delivery.id(), delivery.amount());

        this.storageService.saveNow(storedKey).thenAccept(saved -> {
            if (!saved) return;

            // A player who left meanwhile keeps the receipt, and the next join settles it: nothing is taken twice.
            this.plugin.runTask(() -> {
                if (player.isOnline() && KeyDelivery.read(player, key).filter(delivery::equals).isPresent()) {
                    KeyDelivery.remove(player, key);
                }
            });
        });
    }

    /**
     * Puts the gives that did not run yet on the accounts. For the shutdown, when no task runs any more.
     */
    public void returnPending() {
        this.pending.forEach(keys -> {
            if (this.pending.remove(keys)) {
                this.keepUnclaimed(keys.playerId, keys.key, keys.amount);
            }
        });

        CompletableFuture.allOf(this.keeping.toArray(CompletableFuture[]::new))
            .completeOnTimeout(null, SHUTDOWN_KEEP_SECONDS, TimeUnit.SECONDS)
            .exceptionally(throwable -> null)
            .join();
    }

    private PendingKeys addPending(UUID playerId, CrateKey key, int amount) {
        PendingKeys keys = new PendingKeys(playerId, key, amount);
        this.pending.add(keys);
        return keys;
    }

    private CompletableFuture<Void> keepUnclaimed(UUID playerId, CrateKey key, int amount) {
        CacheStrategy strategy = Players.getPlayer(playerId) == null ? CacheStrategy.TEMPORARY : CacheStrategy.PERMANENT;

        CompletableFuture<Void> kept = this.storageService.loadOrCreateAndCacheAsync(playerId, key.getId(), strategy)
            .thenCompose(storedKey -> {
                storedKey.addUnclaimedAmount(amount);
                return this.storageService.saveNow(storedKey);
            })
            .thenAccept(saved -> {})
            .whenComplete((nothing, throwable) -> {
                if (throwable != null) {
                    LOGGER.error("Could not keep {} of key '{}' for player {}", amount, key.getId(), playerId, throwable);
                }
            });

        this.keeping.add(kept);
        kept.whenComplete((nothing, throwable) -> this.keeping.remove(kept));
        return kept;
    }

    /** How many of the item the player can be given now: none while dead or while a plugin holds their inventory. */
    private int countSpace(Player player, ItemStack keyItem) {
        return this.isBusy(player) ? 0 : InventoryUtils.countInventorySpace(player, keyItem);
    }

    public boolean isBusy(Player player) {
        // What a dead player is given does not survive the respawn.
        if (player.isDead()) return true;

        for (String metadata : this.settings.get().unclaimedDeliveryHoldMetadata()) {
            if (player.hasMetadata(metadata)) return true;
        }
        return false;
    }

    private int putInInventory(Player player, CrateKey key, int amount) {
        ItemStack keyItem = this.itemService.createTaggedItem(key).orElse(null);
        if (keyItem == null) {
            LOGGER.warn("Could not create the item of key '{}': x{} for {} stays unclaimed", key.getId(), amount, player.getName());
            return 0;
        }

        int given = Math.min(amount, this.countSpace(player, keyItem));
        if (given > 0) {
            keyItem.setAmount(given);
            Players.addItem(player, keyItem);
        }
        return given;
    }

    private void notifyAmount(Player player, CrateKey key, MessageLocale locale, int amount) {
        this.dispatcher.sendBase(player, key, locale, ctx -> ctx
            .with(CommonPlaceholders.GENERIC_AMOUNT, () -> NumberUtil.format(amount))
        );
    }

    public void notifyWaiting(Player player, CrateKey key, int amount) {
        this.notifyAmount(player, key,
            this.isBusy(player) ? KeyLang.KEY_GIVE_WAITING_BUSY : KeyLang.KEY_GIVE_WAITING_SPACE, amount);
    }

    /**
     * Gives keys to an online player. Physical keys that do not fit wait on the account as unclaimed, and the
     * player is told; the result then has the reason {@link KeyBalanceReason#WAITING}.
     */
    public ActionResult addKey(Player player, CrateKey key, int amount) {
        int absAmount = Math.abs(amount);
        PlaceholderApplier placeholders = ctx -> ctx
            .with(CommonPlaceholders.GENERIC_AMOUNT, () -> NumberUtil.format(absAmount));

        if (key.getBase().isVirtual()) {
            StoredKey storedKey = this.storageService.getCachedOrCreate(
                player.getUniqueId(), key.getId(), CacheStrategy.PERMANENT
            );
            storedKey.addVirtualBalance(absAmount);
            this.storageService.markDirty(storedKey);
            return ActionResult.ok(KeyLang.KEY_GIVE_FEEDBACK, placeholders);
        }

        int given = this.putInInventory(player, key, absAmount);
        int waiting = absAmount - given;
        if (waiting <= 0) {
            return ActionResult.ok(KeyLang.KEY_GIVE_FEEDBACK, placeholders);
        }

        this.keepUnclaimed(player.getUniqueId(), key, waiting);
        if (given > 0) {
            this.notifyAmount(player, key, KeyLang.KEY_GIVE_NOTIFY, given);
        }
        this.notifyWaiting(player, key, waiting);

        return ActionResult.ok(KeyBalanceReason.WAITING, KeyLang.KEY_GIVE_FEEDBACK, placeholders);
    }

    /**
     * Gives a key to a player asynchronously.
     * If the key is virtual, it will update the player's virtual balance in the database.
     * If the key is physical and the player is online, it will add the key item to their inventory, and what does
     * not fit to their unclaimed keys.
     * If the player is offline, it will add the unclaimed amount to their account for later retrieval.
     * 
     * @param playerId the UUID of the player to give the key to
     * @param key      the key to give
     * @param amount   the amount of keys to give (can be negative for removal)
     * @return the result of the action
     */
    public CompletableFuture<ActionResult> giveKeyAsync(UUID playerId, CrateKey key, int amount) {
        Identifier keyId = key.getId();
        int absAmount = Math.abs(amount);
        boolean virtual = key.getBase().isVirtual();

        ActionResult success = ActionResult.ok(KeyLang.KEY_GIVE_FEEDBACK, ctx -> ctx
            .with(CommonPlaceholders.GENERIC_AMOUNT, () -> NumberUtil.format(absAmount))
        );

        if (virtual) {
            return this.storageService.updateDataAndCreateIfAbsentAsync(playerId, keyId, CacheStrategy.TEMPORARY,
                storedKey -> {
                    storedKey.addVirtualBalance(absAmount);
                    return success;
                });
        }
        else {
            PendingKeys give = this.addPending(playerId, key, absAmount);

            // Player inventory access and item delivery must run on the server thread.
            return CompletableFuture.supplyAsync(() -> {
                if (!this.pending.remove(give)) return CompletableFuture.completedFuture(success);

                Player player = Players.getPlayer(playerId);
                if (player != null) {
                    return CompletableFuture.completedFuture(this.addKey(player, key, absAmount));
                }

                return this.keepUnclaimed(playerId, key, absAmount).thenApply(nothing -> success);
            }, this.plugin::runTask).thenCompose(result -> result);
        }
    }

    public ActionResult removeKey(Player player, CrateKey key, int amount) {
        Identifier keyId = key.getId();
        int absAmount = Math.abs(amount);
        boolean virtual = key.getBase().isVirtual();

        if (virtual) {
            StoredKey storedKey = this.storageService.getCached(player.getUniqueId(), keyId).orElse(null);
            if (storedKey == null || storedKey.getVirtualBalance() < absAmount) {
                return ActionResult.fail(KeyLang.KEY_REMOVE_NOT_ENOUGH, ctx -> ctx
                    .with(CommonPlaceholders.GENERIC_AMOUNT, () -> NumberUtil.format(absAmount))
                );
            }

            storedKey.setVirtualBalance(Math.max(0, storedKey.getVirtualBalance() - absAmount));
            this.storageService.markDirty(storedKey);
        }
        else {
            InventoryUtils.removeFromInventory(player,
                itemStack -> this.itemService.isKeyItem(itemStack, keyId),
                absAmount
            );
        }

        return ActionResult.ok(KeyLang.KEY_REMOVE_FEEDBACK, ctx -> ctx
            .with(CommonPlaceholders.GENERIC_AMOUNT, () -> NumberUtil.format(absAmount))
        );
    }

    public CompletableFuture<ActionResult> removeKeyAsync(UUID playerId, CrateKey key, int amount) {
        Identifier keyId = key.getId();
        int absAmount = Math.abs(amount);
        boolean virtual = key.getBase().isVirtual();

        ActionResult success = ActionResult.ok(KeyLang.KEY_REMOVE_FEEDBACK, ctx -> ctx
            .with(CommonPlaceholders.GENERIC_AMOUNT, () -> NumberUtil.format(absAmount))
        );

        ActionResult notEnough = ActionResult.fail(KeyLang.KEY_REMOVE_NOT_ENOUGH, ctx -> ctx
            .with(CommonPlaceholders.GENERIC_AMOUNT, () -> NumberUtil.format(absAmount))
        );

        if (virtual) {
            return this.storageService.updateDataIfExistsAsync(playerId, keyId, CacheStrategy.TEMPORARY, storedKey -> {
                if (storedKey == null || storedKey.getVirtualBalance() < absAmount) {
                    return notEnough;
                }

                storedKey.setVirtualBalance(Math.max(0, storedKey.getVirtualBalance() - absAmount));
                return success;
            });
        }
        else {
            Player player = Players.getPlayer(playerId);
            if (player != null) {
                return CompletableFuture.completedFuture(this.removeKey(player, key, amount));
            }

            return this.storageService.updateDataIfExistsAsync(playerId, keyId, CacheStrategy.TEMPORARY, storedKey -> {
                if (storedKey == null || storedKey.getUnclaimedAmount() < absAmount) {
                    return notEnough;
                }

                storedKey.setUnclaimedAmount(Math.max(0, storedKey.getUnclaimedAmount() - absAmount));
                return success;
            });
        }
    }
}
