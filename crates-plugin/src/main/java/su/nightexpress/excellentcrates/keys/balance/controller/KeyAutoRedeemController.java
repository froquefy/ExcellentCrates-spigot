package su.nightexpress.excellentcrates.keys.balance.controller;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerJoinEvent;
import org.jspecify.annotations.NullMarked;

import su.nightexpress.engine.component.BaseEventController;
import su.nightexpress.engine1.action.ActionResult;
import su.nightexpress.engine1.settings.ReadOnlySettings;
import su.nightexpress.excellentcrates.api.CratesPlugin;
import su.nightexpress.excellentcrates.api.key.dispatcher.KeyMessageDispatcher;
import su.nightexpress.excellentcrates.api.key.registry.KeyRegistry;
import su.nightexpress.excellentcrates.keys.balance.KeyBalanceService;
import su.nightexpress.excellentcrates.keys.config.settings.KeyCoreSettings;
import su.nightexpress.excellentcrates.keys.permission.KeyPerms;

@NullMarked
public class KeyAutoRedeemController extends BaseEventController {

    private final KeyRegistry          keyRegistry;
    private final KeyBalanceService    balanceService;
    private final KeyMessageDispatcher dispatcher;

    private final ReadOnlySettings<KeyCoreSettings> settings;

    public KeyAutoRedeemController(CratesPlugin plugin,
                                   KeyRegistry keyRegistry,
                                   KeyBalanceService balanceService,
                                   KeyMessageDispatcher dispatcher,
                                   ReadOnlySettings<KeyCoreSettings> settings) {
        super(plugin);
        this.keyRegistry = keyRegistry;
        this.balanceService = balanceService;
        this.dispatcher = dispatcher;
        this.settings = settings;
    }

    @Override
    protected void onControllerReload() {

    }

    @Override
    protected void onControllerShutdown() {

    }

    @Override
    protected void onControllerStart() {

    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onJoin(PlayerJoinEvent event) {
        // KeyDeliveryController hands unclaimed keys to everyone.
        if (this.settings.get().unclaimedDeliveryInterval() > 0) return;

        Player player = event.getPlayer();
        if (player.hasPermission(KeyPerms.AUTO_REDEEM)) {
            this.redeemKeys(player);
        }
    }

    private void redeemKeys(Player player) {
        this.keyRegistry.values().forEach(key -> {
            if (this.balanceService.countUnclaimedKeys(player, key) > 0) {
                ActionResult result = this.balanceService.redeemKey(player, key);
                result.handleFeedback((locale, actionContext) -> {
                    this.dispatcher.sendBase(player, key, locale, actionContext);
                });
            }
        });
    }
}
