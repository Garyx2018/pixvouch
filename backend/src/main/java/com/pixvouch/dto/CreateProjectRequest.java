package com.pixvouch.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record CreateProjectRequest(
        @NotBlank(message = "Project name is required")
        @Size(max = 150, message = "Project name must not exceed 150 characters")
        String name,

        @NotBlank(message = "Client name is required")
        @Size(max = 150, message = "Client name must not exceed 150 characters")
        String clientName,

        @Positive(message = "Client ID must be a positive number")
        Long clientId
) {
}
