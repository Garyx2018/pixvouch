package com.pixvouch.dto;

import com.pixvouch.entity.DesignReview;
import com.pixvouch.entity.ReviewStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record ReviewSummaryResponse(
        Long id,
        Long projectId,
        String screenName,
        int versionNumber,
        BigDecimal matchScore,
        ReviewStatus status,
        ReviewImageUrls imageUrls,
        long openPinCount,
        ApprovalResponse approval,
        Instant createdAt
) {
    public static ReviewSummaryResponse from(DesignReview review, long openPinCount, ApprovalResponse approval) {
        return new ReviewSummaryResponse(
                review.getId(),
                review.getProject().getId(),
                review.getScreenName(),
                review.getVersionNumber(),
                review.getMatchScore(),
                review.getStatus(),
                ReviewImageUrls.forReview(review.getId(), review.getDiffImgPath() != null),
                openPinCount,
                approval,
                review.getCreatedAt()
        );
    }
}
