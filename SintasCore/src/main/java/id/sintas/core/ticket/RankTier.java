package id.sintas.core.ticket;

import java.util.Locale;

/**
 * Tingkatan voucher membership yang didukung oleh Rank Ticket.
 */
public enum RankTier {
    REGULAR("regular"),
    PREMIUM("premium");

    private final String id;

    RankTier(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static RankTier fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "regular", "reg" -> REGULAR;
            case "premium", "prem" -> PREMIUM;
            default -> null;
        };
    }
}
