package com.pixvouch.dto;

import com.pixvouch.entity.Role;

public record AuthResponse(
        String token,
        String tokenType,
        long expiresInMs,
        Long userId,
        String fullName,
        String email,
        Role role
) {
}
