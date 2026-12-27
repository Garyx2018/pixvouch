package com.pixvouch.dto;

import com.pixvouch.entity.Project;
import com.pixvouch.entity.ProjectStatus;

import java.time.Instant;

public record ProjectResponse(
        Long id,
        String name,
        String clientName,
        Long ownerId,
        String ownerName,
        Long clientId,
        String clientUserName,
        ProjectStatus status,
        Instant createdAt
) {
    public static ProjectResponse from(Project project) {
        return new ProjectResponse(
                project.getId(),
                project.getName(),
                project.getClientName(),
                project.getOwner().getId(),
                project.getOwner().getFullName(),
                project.getClient() != null ? project.getClient().getId() : null,
                project.getClient() != null ? project.getClient().getFullName() : null,
                project.getStatus(),
                project.getCreatedAt()
        );
    }
}
