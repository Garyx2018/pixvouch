package com.pixvouch.dto;

import com.pixvouch.entity.User;

public record ClientUserResponse(
        Long id,
        String fullName,
        String email
) {
    public static ClientUserResponse from(User user) {
        return new ClientUserResponse(user.getId(), user.getFullName(), user.getEmail());
    }
}
