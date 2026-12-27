package com.pixvouch.dto;

import com.pixvouch.entity.ProjectStatus;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record UpdateProjectRequest(
        @Size(max = 150, message = "Project name must not exceed 150 characters")
        @Pattern(regexp = "(?s).*\\S.*", message = "Project name must not be blank")
        String name,

        @Size(max = 150, message = "Client name must not exceed 150 characters")
        @Pattern(regexp = "(?s).*\\S.*", message = "Client name must not be blank")
        String clientName,

        @Positive(message = "Client ID must be a positive number")
        Long clientId,

        ProjectStatus status
) {
}
