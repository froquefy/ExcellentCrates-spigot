package su.nightexpress.excellentcrates.keys.config.settings;

import org.jspecify.annotations.NullMarked;

import su.nightexpress.nightcore.config.FileConfig;
import su.nightexpress.nightcore.configuration.codec.ConfigCodecs;
import su.nightexpress.nightcore.configuration.property.ConfigProperty;

@NullMarked
public record KeyCoreSettings(String[] commandAliases,
                              int dataSaveInterval,
                              int unclaimedDeliveryInterval,
                              String[] unclaimedDeliveryHoldMetadata,
                              KeyStorageSettings storage) {

    public static KeyCoreSettings defaults() {
        return new KeyCoreSettings(
            Schema.COMMAND_ALIASES.getDefaultValue(),
            Schema.DATA_SAVE_INTERVAL.getDefaultValue(),
            Schema.UNCLAIMED_DELIVERY_INTERVAL.getDefaultValue(),
            Schema.UNCLAIMED_DELIVERY_HOLD_METADATA.getDefaultValue(),
            KeyStorageSettings.defaults()
        );
    }

    public static KeyCoreSettings loadFrom(FileConfig config) {
        String[] commandAliases = config.getOrSet(Schema.COMMAND_ALIASES);
        int dataSaveInterval = config.getOrSet(Schema.DATA_SAVE_INTERVAL);
        int deliveryInterval = config.getOrSet(Schema.UNCLAIMED_DELIVERY_INTERVAL);
        String[] deliveryHoldMetadata = config.getOrSet(Schema.UNCLAIMED_DELIVERY_HOLD_METADATA);

        KeyStorageSettings storage = KeyStorageSettings.loadFrom(config);

        return new KeyCoreSettings(commandAliases, dataSaveInterval, deliveryInterval, deliveryHoldMetadata, storage);
    }

    private static final class Schema {

        static final ConfigProperty<String[]> COMMAND_ALIASES = ConfigProperty.of(
            ConfigCodecs.STRING_ARRAY,
            "command_aliases",
            new String[]{"cratekey", "cratekeys", "ckey", "casekey", "casekeys"},
            "The command aliases for key commands."
        );

        static final ConfigProperty<Integer> DATA_SAVE_INTERVAL = ConfigProperty.of(
            ConfigCodecs.INT,
            "data_save_interval",
            5,
            "The interval in seconds at which key data is saved."
        );

        static final ConfigProperty<Integer> UNCLAIMED_DELIVERY_INTERVAL = ConfigProperty.of(
            ConfigCodecs.INT,
            "unclaimed_delivery_interval",
            2,
            "How often, in seconds, unclaimed keys are handed to online players who have room for them.",
            "Physical keys that do not fit into a player's inventory wait as unclaimed, as keys given to offline players do.",
            "Set to 0 to disable: unclaimed keys then come with the redeem command or the auto redeem permission only."
        );

        static final ConfigProperty<String[]> UNCLAIMED_DELIVERY_HOLD_METADATA = ConfigProperty.of(
            ConfigCodecs.STRING_ARRAY,
            "unclaimed_delivery_hold_metadata",
            new String[]{"froq-held"},
            "While a player has any of these metadata keys, their keys wait as unclaimed and come once it is gone.",
            "For plugins that hold a player's own inventory for a while: 'froq-held' is FroqCore's, set during",
            "a duel, a parkour run and spectating."
        );
    }
}
