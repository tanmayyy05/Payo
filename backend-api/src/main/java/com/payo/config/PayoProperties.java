package com.payo.config;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "payo")
public class PayoProperties {

    private boolean liveModeEnabled = false;
    private String country = "IN";
    private String defaultCurrency = "INR";
    private long paymentRequestTtlSeconds = 180;
    private long maxSinglePaymentMinor = 10_000_000L;
    private Cors cors = new Cors();
    private Jwt jwt = new Jwt();
    private Seed seed = new Seed();
    private FaceService faceService = new FaceService();
    private RateLimit rateLimit = new RateLimit();

    @PostConstruct
    void validateSafetyGuardrails() {
        if (liveModeEnabled) {
            throw new IllegalStateException(
                    "Live payment mode is blocked: no approved production payment rail or regulatory sign-off is configured.");
        }
        if (jwt.secret == null || jwt.secret.getBytes().length < 32) {
            throw new IllegalStateException("payo.jwt.secret must be at least 32 bytes for HS256 signing.");
        }
        if (faceService.encryptionSecret == null || faceService.encryptionSecret.getBytes().length < 32) {
            throw new IllegalStateException("payo.face-service.encryption-secret must be at least 32 bytes for AES-256-GCM.");
        }
    }

    public boolean isLiveModeEnabled() {
        return liveModeEnabled;
    }

    public void setLiveModeEnabled(boolean liveModeEnabled) {
        this.liveModeEnabled = liveModeEnabled;
    }

    public String getCountry() {
        return country;
    }

    public void setCountry(String country) {
        this.country = country;
    }

    public String getDefaultCurrency() {
        return defaultCurrency;
    }

    public void setDefaultCurrency(String defaultCurrency) {
        this.defaultCurrency = defaultCurrency;
    }

    public long getPaymentRequestTtlSeconds() {
        return paymentRequestTtlSeconds;
    }

    public void setPaymentRequestTtlSeconds(long paymentRequestTtlSeconds) {
        this.paymentRequestTtlSeconds = paymentRequestTtlSeconds;
    }

    public long getMaxSinglePaymentMinor() {
        return maxSinglePaymentMinor;
    }

    public void setMaxSinglePaymentMinor(long maxSinglePaymentMinor) {
        this.maxSinglePaymentMinor = maxSinglePaymentMinor;
    }

    public Cors getCors() {
        return cors;
    }

    public void setCors(Cors cors) {
        this.cors = cors;
    }

    public Jwt getJwt() {
        return jwt;
    }

    public void setJwt(Jwt jwt) {
        this.jwt = jwt;
    }

    public Seed getSeed() {
        return seed;
    }

    public void setSeed(Seed seed) {
        this.seed = seed;
    }

    public FaceService getFaceService() {
        return faceService;
    }

    public void setFaceService(FaceService faceService) {
        this.faceService = faceService;
    }

    public RateLimit getRateLimit() {
        return rateLimit;
    }

    public void setRateLimit(RateLimit rateLimit) {
        this.rateLimit = rateLimit;
    }

    public static class RateLimit {
        private boolean enabled = true;
        private int maxRequestsPerMinute = 120;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public int getMaxRequestsPerMinute() {
            return maxRequestsPerMinute;
        }

        public void setMaxRequestsPerMinute(int maxRequestsPerMinute) {
            this.maxRequestsPerMinute = maxRequestsPerMinute;
        }
    }

    public static class FaceService {
        private String baseUrl = "http://localhost:8090";
        private String serviceToken = "dev-internal-face-token-2026";
        private String encryptionSecret = "dev-only-biometric-template-key-32b";

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public String getServiceToken() {
            return serviceToken;
        }

        public void setServiceToken(String serviceToken) {
            this.serviceToken = serviceToken;
        }

        public String getEncryptionSecret() {
            return encryptionSecret;
        }

        public void setEncryptionSecret(String encryptionSecret) {
            this.encryptionSecret = encryptionSecret;
        }
    }

    public static class Cors {
        private List<String> allowedOrigins = List.of("http://localhost:5173");

        public List<String> getAllowedOrigins() {
            return allowedOrigins;
        }

        public void setAllowedOrigins(List<String> allowedOrigins) {
            this.allowedOrigins = allowedOrigins;
        }
    }

    public static class Jwt {
        private String secret;
        private long expirationSeconds = 3600;

        public String getSecret() {
            return secret;
        }

        public void setSecret(String secret) {
            this.secret = secret;
        }

        public long getExpirationSeconds() {
            return expirationSeconds;
        }

        public void setExpirationSeconds(long expirationSeconds) {
            this.expirationSeconds = expirationSeconds;
        }
    }

    public static class Seed {
        private boolean enabled = true;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }
    }
}
