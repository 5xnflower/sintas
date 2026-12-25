package id.sintas.core.kit;

import java.util.Locale;

public enum KitCategory {
    FREE,
    DONOR;

    public static KitCategory fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return FREE;
        }
        return switch (raw.trim().toUpperCase(Locale.ROOT)) {
            case "DONOR", "PAID", "MEMBERSHIP" -> DONOR;
            default -> FREE;
        };
    }
}
