package com.pixvouch.service;

import com.pixvouch.entity.Project;
import com.pixvouch.exception.AccessForbiddenException;
import com.pixvouch.security.UserPrincipal;

final class ProjectAccessPolicy {

    private ProjectAccessPolicy() {
    }

    static boolean canView(Project project, UserPrincipal currentUser) {
        return switch (currentUser.getRole()) {
            case MANAGER -> true;
            case DEVELOPER -> project.getOwner().getId().equals(currentUser.getId());
            case CLIENT -> project.getClient() != null && project.getClient().getId().equals(currentUser.getId());
        };
    }

    static boolean canManage(Project project, UserPrincipal currentUser) {
        return switch (currentUser.getRole()) {
            case MANAGER -> true;
            case DEVELOPER -> project.getOwner().getId().equals(currentUser.getId());
            case CLIENT -> false;
        };
    }

    static boolean canApprove(Project project, UserPrincipal currentUser) {
        return switch (currentUser.getRole()) {
            case MANAGER -> true;
            case CLIENT -> project.getClient() != null && project.getClient().getId().equals(currentUser.getId());
            case DEVELOPER -> false;
        };
    }

    static void assertCanView(Project project, UserPrincipal currentUser, String message) {
        if (!canView(project, currentUser)) {
            throw new AccessForbiddenException(message);
        }
    }

    static void assertCanManage(Project project, UserPrincipal currentUser, String message) {
        if (!canManage(project, currentUser)) {
            throw new AccessForbiddenException(message);
        }
    }

    static void assertCanApprove(Project project, UserPrincipal currentUser, String message) {
        if (!canApprove(project, currentUser)) {
            throw new AccessForbiddenException(message);
        }
    }
}
