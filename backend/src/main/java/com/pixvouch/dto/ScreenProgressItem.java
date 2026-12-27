package com.pixvouch.dto;

import com.pixvouch.entity.ReviewStatus;

import java.math.BigDecimal;

public record ScreenProgressItem(
        String screenName,
        int earliestVersion,
        int latestVersion,
        int versionCount,
        BigDecimal firstMatchScore,
        BigDecimal latestMatchScore,
        BigDecimal scoreDelta,
        ReviewStatus latestStatus
) {
}
