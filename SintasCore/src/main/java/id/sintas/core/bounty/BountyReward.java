package id.sintas.core.bounty;

import java.util.UUID;

/**
 * Satu antrean kepala reward bounty milik pembunuh.
 */
public record BountyReward(
        long id,
        UUID killerUuid,
        UUID victimUuid,
        String victimName,
        int victimBounty,
        int goldReward,
        long createdAt
) {
}
