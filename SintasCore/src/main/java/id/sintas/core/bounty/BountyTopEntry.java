package id.sintas.core.bounty;

import java.util.UUID;

/**
 * Satu baris papan peringkat bounty.
 */
public record BountyTopEntry(
        UUID uuid,
        String name,
        int bounty
) {
}
