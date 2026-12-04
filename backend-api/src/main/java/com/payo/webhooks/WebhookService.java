package com.payo.webhooks;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/**
 * Signs merchant webhook events with HMAC-SHA256 (timestamp + payload) to support replay protection.
 * In Phase 1 sandbox mode, deliveries are recorded locally without making outbound HTTP calls.
 */
@Service
public class WebhookService {

    private final WebhookEndpointRepository endpointRepository;
    private final WebhookDeliveryRepository deliveryRepository;
    private final SecureRandom secureRandom = new SecureRandom();

    public WebhookService(
            WebhookEndpointRepository endpointRepository,
            WebhookDeliveryRepository deliveryRepository
    ) {
        this.endpointRepository = endpointRepository;
        this.deliveryRepository = deliveryRepository;
    }

    @Transactional
    public WebhookEndpoint registerEndpoint(UUID merchantId, String targetUrl) {
        byte[] secretBytes = new byte[24];
        secureRandom.nextBytes(secretBytes);
        String secret = "whsec_" + HexFormat.of().formatHex(secretBytes);
        return endpointRepository.save(new WebhookEndpoint(
                UUID.randomUUID(),
                merchantId,
                targetUrl.trim(),
                secret,
                "ACTIVE",
                Instant.now()
        ));
    }

    @Transactional(readOnly = true)
    public List<WebhookEndpoint> listEndpoints(UUID merchantId) {
        return endpointRepository.findByMerchantIdOrderByCreatedAtDesc(merchantId);
    }

    @Transactional(readOnly = true)
    public List<WebhookDelivery> listDeliveries(UUID merchantId) {
        List<UUID> endpointIds = endpointRepository.findByMerchantIdOrderByCreatedAtDesc(merchantId)
                .stream()
                .map(WebhookEndpoint::getId)
                .toList();
        if (endpointIds.isEmpty()) {
            return List.of();
        }
        return deliveryRepository.findByWebhookEndpointIdInOrderByCreatedAtDesc(endpointIds);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void dispatchSimulatedEvent(UUID merchantId, String eventType, String payloadJson) {
        List<WebhookEndpoint> active = endpointRepository.findByMerchantIdAndStatusOrderByCreatedAtDesc(merchantId, "ACTIVE");
        if (active.isEmpty()) {
            return;
        }
        long ts = Instant.now().getEpochSecond();
        for (WebhookEndpoint endpoint : active) {
            String sig = computeHmacSha256(endpoint.getSigningSecret(), ts + "." + payloadJson);
            deliveryRepository.save(new WebhookDelivery(
                    UUID.randomUUID(),
                    endpoint.getId(),
                    eventType,
                    payloadJson,
                    "t=" + ts + ",v1=" + sig,
                    "SIMULATED_DELIVERED",
                    1,
                    Instant.now()
            ));
        }
    }

    public static String computeHmacSha256(String secret, String message) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] raw = mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(raw);
        } catch (NoSuchAlgorithmException | InvalidKeyException ex) {
            throw new IllegalStateException("Failed to sign webhook payload", ex);
        }
    }
}
