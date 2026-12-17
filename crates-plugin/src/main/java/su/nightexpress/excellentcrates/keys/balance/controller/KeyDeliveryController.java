package su.nightexpress.excellentcrates.keys.balance.controller;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import su.nightexpress.engine.component.BaseEventController;
import su.nightexpress.engine1.settings.ReadOnlySettings;
import su.nightexpress.excellentcrates.api.CratesPlugin;
import su.nightexpress.excellentcrates.api.key.registry.KeyRegistry;
import su.nightexpress.excellentcrates.keys.balance.KeyBalanceService;
import su.nightexpress.excellentcrates.keys.config.settings.KeyCoreSettings;
import su.nightexpress.nightcore.util.Players;
import su.nightexpress.nightcore.util.bukkit.NightTask;

/**
 * Hands unclaimed keys to online players as soon as they have room for them, with no command and no permission.
 */
@NullMarked
public class KeyDeliveryController extends BaseEventController {

    /** A joined player's inventory may still be put right by other plugins, and the chat is full of greetings. */
    private static final int SETTLE_TICKS = 60;

    private final KeyRegistry                       keyRegistry;
    private final KeyBalanceService                 balanceService;
    private final ReadOnlySettings<KeyCoreSettings> settings;

    /**
     * Players who joined, or were dead or held, since they were last looked at, with the tick they are looked at
     * next. One whose keys still have no room then is told once that they wait.
     */
    private final Map<UUID, Integer> returning;

    /** nightcore 2.17 has no controller that both listens and runs tasks, so this one keeps its task itself. */
    private @Nullable NightTask deliveryTask;

    public KeyDeliveryController(CratesPlugin plugin,
                                 KeyRegistry keyRegistry,
                                 KeyBalanceService balanceService,
                                 ReadOnlySettings<KeyCoreSettings> settings) {
        super(plugin);
        this.keyRegistry = keyRegistry;
        this.balanceService = balanceService;
        this.settings = settings;
        this.returning = new HashMap<>();
    }

    @Override
    protected void onControllerStart() {
        this.runDeliveryTask();
    }

    @Override
    protected void onControllerReload() {
        this.stopDeliveryTask();
        this.runDeliveryTask();
    }

    @Override
    protected void onControllerShutdown() {
        this.stopDeliveryTask();
        this.balanceService.returnPending();
    }

    private void runDeliveryTask() {
        int interval = this.settings.get().unclaimedDeliveryInterval();
        if (interval > 0) {
            this.deliveryTask = NightTask.create(this.plugin, () -> Players.getOnline().forEach(this::deliver), interval);
        }
    }

    private void stopDeliveryTask() {
        if (this.deliveryTask != null) {
            this.deliveryTask.stop();
            this.deliveryTask = null;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        this.returning.put(event.getPlayer().getUniqueId(), Bukkit.getCurrentTick() + SETTLE_TICKS);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        this.returning.remove(event.getPlayer().getUniqueId());
    }

    private void deliver(Player player) {
        UUID playerId = player.getUniqueId();
        Integer settledAt = this.returning.get(playerId);
        if (settledAt != null && Bukkit.getCurrentTick() < settledAt) return;
        if (this.balanceService.isBusy(player)) {
            this.returning.put(playerId, Bukkit.getCurrentTick());
            return;
        }

        this.returning.remove(playerId);

        this.keyRegistry.values().forEach(key -> {
            int waiting = this.balanceService.deliverUnclaimed(player, key);
            if (waiting > 0 && settledAt != null) {
                this.balanceService.notifyWaiting(player, key, waiting);
            }
        });
    }
}
