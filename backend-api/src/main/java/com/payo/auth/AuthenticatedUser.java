package com.payo.auth;

import com.payo.users.UserRole;

import java.util.UUID;

public record AuthenticatedUser(
        UUID userId,
        String publicId,
        String email,
        UserRole role
) {}
