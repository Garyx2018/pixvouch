package com.pixvouch.dto;

import com.pixvouch.entity.DesignReview;
import com.pixvouch.entity.ReviewStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record ReviewDetailResponse(
        Long id,
        Long projectId,
        String screenName,
        int versionNumber,
        BigDecimal matchScore,
        ReviewStatus status,
        ReviewImageUrls imageUrls,
        long openPinCount,
        List<FeedbackPinResponse> pins,
        ApprovalResponse approval,
        Instant createdAt
) {
    public ReviewDetailResponse {
        pins = pins == null ? List.of() : List.copyOf(pins);
    }

    public static ReviewDetailResponse from(
            DesignReview review,
            long openPinCount,
            List<FeedbackPinResponse> pins,
            ApprovalResponse approval
    ) {
        return new ReviewDetailResponse(
                review.getId(),
                review.getProject().getId(),
                review.getScreenName(),
                review.getVersionNumber(),
                review.getMatchScore(),
                review.getStatus(),
                ReviewImageUrls.forReview(review.getId(), review.getDiffImgPath() != null),
                openPinCount,
                pins,
                approval,
                review.getCreatedAt()
        );
    }
}
