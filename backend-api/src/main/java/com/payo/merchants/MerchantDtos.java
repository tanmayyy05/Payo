package com.payo.merchants;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class MerchantDtos {

    private MerchantDtos() {
    }

    public record CreateKioskRequest(
            @NotBlank @Size(min = 2, max = 120) String deviceLabel
    ) {}

    public record RegisterWebhookRequest(
            @NotBlank @Size(min = 8, max = 500) String targetUrl
    ) {}

    public record MerchantProfileResponse(
            UUID merchantId,
            String publicId,
            String businessName,
            String kybStatus,
            String status,
            long settlementBalanceMinor,
            String currency,
            List<Kiosk> kiosks
    ) {}

    public record WebhookEndpointView(
            UUID id,
            String targetUrl,
            String signingSecretMasked,
            String status,
            Instant createdAt
    ) {}
}
