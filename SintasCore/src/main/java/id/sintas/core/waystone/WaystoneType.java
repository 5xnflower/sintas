package id.sintas.core.waystone;

import java.util.Locale;

public enum WaystoneType {
    GLOBAL("Global"),
    PUBLIC("Public");

    private final String displayLabel;

    WaystoneType(String displayLabel) {
        this.displayLabel = displayLabel;
    }

    public String displayLabel() {
        return displayLabel;
    }

    public static WaystoneType fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "global" -> GLOBAL;
            case "public" -> PUBLIC;
            default -> null;
        };
    }
}
