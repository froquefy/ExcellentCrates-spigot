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

import su.nightexpress.engine.component.BaseController;
import su.nightexpress.engine.settings.ReadOnlySettings;
import su.nightexpress.excellentcrates.api.CratesPlugin;
import su.nightexpress.excellentcrates.api.key.registry.KeyRegistry;
import su.nightexpress.excellentcrates.keys.balance.KeyBalanceService;
import su.nightexpress.excellentcrates.keys.config.settings.KeyCoreSettings;
import su.nightexpress.nightcore.util.Players;

/**
 * Hands unclaimed keys to online players as soon as they have room for them, with no command and no permission.
 */
@NullMarked
public class KeyDeliveryController extends BaseController {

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
        this.stopTasks();
        this.runDeliveryTask();
    }

    @Override
    protected void onControllerShutdown() {
        this.balanceService.returnPending();
    }

    private void runDeliveryTask() {
        int interval = this.settings.get().unclaimedDeliveryInterval();
        if (interval > 0) {
            this.addSecondsTask(() -> Players.getOnline().forEach(this::deliver), interval);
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
