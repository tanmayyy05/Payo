package com.payo.auth;

import com.payo.users.UserRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record RegisterRequest(
            @NotBlank @Size(min = 2, max = 150) String fullName,
            @NotBlank @Email @Size(max = 254) String email,
            @Size(max = 30) String phone,
            @NotBlank @Size(min = 8, max = 100) String password,
            @NotNull UserRole role,
            @Size(max = 200) String businessName,
            @Pattern(regexp = "^$|^[0-9]{4,6}$", message = "Fallback PIN must be 4 to 6 digits") String pin
    ) {}

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank String password
    ) {}

    public record UserSummary(
            UUID id,
            String publicId,
            String fullName,
            String email,
            UserRole role,
            String status,
            String countryCode,
            String kycStatus,
            UUID merchantId
    ) {}

    public record AuthResponse(
            String accessToken,
            String tokenType,
            long expiresInSeconds,
            UserSummary user
    ) {}
}
