package com.example.productmanagement.application;

import java.time.Instant;
import java.util.Map;

public record CatalogSummaryDTO(
        long totalProducts,
        long totalStock,
        Map<String, Long> productsByCategory,
        Instant lastSyncedAt,
        String consistencyState
) {
}
