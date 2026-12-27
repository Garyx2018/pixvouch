package com.pixvouch.dto;

import com.pixvouch.entity.FeedbackPin;
import com.pixvouch.entity.PinStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record FeedbackPinResponse(
        Long id,
        Long reviewId,
        Long authorId,
        String authorName,
        BigDecimal posX,
        BigDecimal posY,
        String commentText,
        PinStatus status,
        Instant createdAt,
        Instant resolvedAt
) {
    public static FeedbackPinResponse from(FeedbackPin pin) {
        return new FeedbackPinResponse(
                pin.getId(),
                pin.getReview().getId(),
                pin.getAuthor().getId(),
                pin.getAuthor().getFullName(),
                pin.getPosX(),
                pin.getPosY(),
                pin.getCommentText(),
                pin.getStatus(),
                pin.getCreatedAt(),
                pin.getResolvedAt()
        );
    }
}
