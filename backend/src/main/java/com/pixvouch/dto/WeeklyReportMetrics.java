package com.pixvouch.dto;

import java.math.BigDecimal;
import java.util.List;

public record WeeklyReportMetrics(
        int totalReviews,
        int approvedReviews,
        int needsChangesReviews,
        int pendingReviews,
        BigDecimal averageMatchScore,
        long openPins,
        long resolvedPins,
        int approvalsCount,
        List<ScreenProgressItem> screenProgress
) {
    public WeeklyReportMetrics {
        screenProgress = screenProgress == null ? List.of() : List.copyOf(screenProgress);
    }
}
