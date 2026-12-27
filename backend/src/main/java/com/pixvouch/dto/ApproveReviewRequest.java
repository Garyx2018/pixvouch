package com.pixvouch.dto;

import jakarta.validation.constraints.Size;

public record ApproveReviewRequest(
        @Size(max = 5000, message = "notes must not exceed 5000 characters")
        String notes
) {
}
