package su.nightexpress.excellentcrates.reward.broadcast.message;

import java.util.List;

import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.jspecify.annotations.NullMarked;

import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import su.nightexpress.engine.component.PluginComponent;
import su.nightexpress.engine1.settings.ReadOnlySettings;
import su.nightexpress.excellentcrates.api.CratesPlugin;
import su.nightexpress.excellentcrates.reward.broadcast.settings.BroadcastSettings;
import su.nightexpress.nightcore.util.Players;
import su.nightexpress.nightcore.util.text.night.NightMessage;

/** froq: the players' command, with no permission, that hides and shows the messages about other players' rewards. */
@NullMarked
public class BroadcastHideCommand implements PluginComponent, BasicCommand {

    private final CratesPlugin                        plugin;
    private final ReadOnlySettings<BroadcastSettings> settings;
    private final HiddenBroadcasts                    hidden;

    private boolean running;

    public BroadcastHideCommand(CratesPlugin plugin,
                                ReadOnlySettings<BroadcastSettings> settings,
                                HiddenBroadcasts hidden) {
        this.plugin = plugin;
        this.settings = settings;
        this.hidden = hidden;
    }

    @Override
    public void execute(CommandSourceStack source, String[] args) {
        if (!(source.getSender() instanceof Player player)) return;

        BroadcastSettings current = this.settings.get();
        List<String> text = this.hidden.toggle(player) ? current.hiddenText() : current.shownText();
        text.forEach(line -> Players.sendMessage(player, NightMessage.parse(line)));
    }

    @Override
    public void start() {
        String name = this.settings.get().hideCommand();
        if (!name.isEmpty() && this.plugin instanceof JavaPlugin java) {
            java.registerCommand(name, "Hides and shows the messages about other players' crate rewards", this);
        }
        this.running = true;
    }

    @Override
    public void reload() {
        // The texts are read from the settings on every use; the name is taken at the start only.
    }

    @Override
    public void shutdown() {
        this.running = false;
    }

    @Override
    public boolean isRunning() {
        return this.running;
    }
}
