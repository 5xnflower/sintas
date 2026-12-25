package id.sintas.core.report;

import java.util.UUID;

/**
 * Representasi satu laporan pemain dari perintah /report.
 */
public record ReportEntry(
        long id,
        UUID reporterUuid,
        String reporterName,
        String message,
        String world,
        int x,
        int y,
        int z,
        long createdAt
) {
}
