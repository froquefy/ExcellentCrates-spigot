package su.nightexpress.excellentcrates.keys.balance;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.jspecify.annotations.NullMarked;

import su.nightexpress.excellentcrates.api.key.CrateKey;

/**
 * The receipt of a hand-over of unclaimed keys. It lies in the player's own data from the hand-over until the
 * database has the keys off the account, so the player's file holds the keys and the receipt or neither, and a
 * hand-over cut off by a crash is settled at the next join.
 */
@NullMarked
record KeyDelivery(String id, int amount) {

    private static final String NAMESPACE = "excellentcrates";
    private static final String PREFIX    = "key_delivery.";

    static KeyDelivery of(int amount) {
        return new KeyDelivery(UUID.randomUUID().toString(), amount);
    }

    private static NamespacedKey dataKey(CrateKey key) {
        String id = key.getId().value();
        // A key id may hold any letter, a data key only these.
        boolean plain = id.chars().allMatch(c -> c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || "_-.".indexOf(c) >= 0);
        return new NamespacedKey(NAMESPACE, PREFIX +
            (plain ? id : "/" + HexFormat.of().formatHex(id.getBytes(StandardCharsets.UTF_8))));
    }

    static Optional<KeyDelivery> read(Player player, CrateKey key) {
        String raw = player.getPersistentDataContainer().get(dataKey(key), PersistentDataType.STRING);
        if (raw == null) return Optional.empty();

        String[] parts = raw.split(" ");
        return Optional.of(new KeyDelivery(parts[0], Integer.parseInt(parts[1])));
    }

    void write(Player player, CrateKey key) {
        player.getPersistentDataContainer().set(dataKey(key), PersistentDataType.STRING, this.id + " " + this.amount);
    }

    static void remove(Player player, CrateKey key) {
        player.getPersistentDataContainer().remove(dataKey(key));
    }
}
