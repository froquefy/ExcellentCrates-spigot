package su.nightexpress.excellentcrates.reward.broadcast.message;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.NullMarked;

/** froq: who hid the messages about other players' rewards. Kept in the player's own data, so it survives a relog. */
@NullMarked
public class HiddenBroadcasts {

    private final NamespacedKey key;

    public HiddenBroadcasts(Plugin plugin) {
        this.key = new NamespacedKey(plugin, "reward_broadcasts_hidden");
    }

    public boolean isHidden(Player player) {
        return player.getPersistentDataContainer().has(this.key);
    }

    /** @return true when the messages are hidden now */
    public boolean toggle(Player player) {
        PersistentDataContainer data = player.getPersistentDataContainer();
        if (data.has(this.key)) {
            data.remove(this.key);
            return false;
        }
        data.set(this.key, PersistentDataType.BOOLEAN, true);
        return true;
    }
}
