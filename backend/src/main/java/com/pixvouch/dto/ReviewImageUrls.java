package com.pixvouch.dto;

public record ReviewImageUrls(
        String design,
        String build,
        String diff
) {
    public static ReviewImageUrls forReview(Long reviewId, boolean hasDiff) {
        String base = "/api/v1/reviews/" + reviewId + "/images/";
        return new ReviewImageUrls(
                base + "design",
                base + "build",
                hasDiff ? base + "diff" : null
        );
    }
}
