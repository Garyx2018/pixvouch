package com.pixvouch.dto;

import com.pixvouch.entity.Approval;

import java.time.Instant;

public record ApprovalResponse(
        Long id,
        Long reviewId,
        Long approvedById,
        String approvedByName,
        String notes,
        Instant approvedAt
) {
    public static ApprovalResponse from(Approval approval) {
        return new ApprovalResponse(
                approval.getId(),
                approval.getReview().getId(),
                approval.getApprovedBy().getId(),
                approval.getApprovedBy().getFullName(),
                approval.getNotes(),
                approval.getApprovedAt()
        );
    }
}
