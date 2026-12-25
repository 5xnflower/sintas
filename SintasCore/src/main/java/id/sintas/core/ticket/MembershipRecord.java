package id.sintas.core.ticket;

import java.util.UUID;

/**
 * Data masa aktif membership pemain untuk satu tingkatan rank.
 */
public record MembershipRecord(
        UUID playerUuid,
        String playerName,
        RankTier rank,
        long expiresAt,
        long updatedAt
) {
}
