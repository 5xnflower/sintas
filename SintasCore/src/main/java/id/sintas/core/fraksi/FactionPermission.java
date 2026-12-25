package id.sintas.core.fraksi;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Configurable permission flags assignable to custom faction roles.
 */
public enum FactionPermission {
    INVITE("Invite Members"),
    KICK("Kick Members"),
    MANAGE_ALLY("Manage Allies"),
    CHANGE_COLOR("Change Color"),
    UPGRADE_SLOTS("Upgrade Slots");

    private final String label;

    FactionPermission(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static String serialize(Set<FactionPermission> perms) {
        if (perms == null || perms.isEmpty()) {
            return "";
        }
        return perms.stream()
                .map(Enum::name)
                .sorted()
                .collect(Collectors.joining(","));
    }

    public static Set<FactionPermission> deserialize(String raw) {
        EnumSet<FactionPermission> set = EnumSet.noneOf(FactionPermission.class);
        if (raw == null || raw.isBlank()) {
            return set;
        }
        for (String token : raw.split(",")) {
            String trimmed = token.trim().toUpperCase(Locale.ROOT);
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                set.add(FactionPermission.valueOf(trimmed));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return set;
    }
}
