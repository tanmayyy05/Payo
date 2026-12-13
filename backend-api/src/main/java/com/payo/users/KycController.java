package com.payo.users;

import com.payo.audit.AuditService;
import com.payo.auth.AuthenticatedUser;
import com.payo.config.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Simulated KYC verification boundary.
 * Never persists raw Aadhaar or PAN numbers; retains only masked last-4 reference and provider token.
 */
@Service
class KycService {

    private final UserAccountRepository userRepository;
    private final KycVerificationRepository kycRepository;
    private final AuditService auditService;

    KycService(
            UserAccountRepository userRepository,
            KycVerificationRepository kycRepository,
            AuditService auditService
    ) {
        this.userRepository = userRepository;
        this.kycRepository = kycRepository;
        this.auditService = auditService;
    }

    public record SandboxKycRequest(
            @NotBlank @Pattern(regexp = "^(AADHAAR_OTP_SANDBOX|PAN_SANDBOX)$") String verificationType,
            @NotBlank @Pattern(regexp = "^[A-Za-z0-9]{4,16}$") String documentInput,
            String otpCode
    ) {}

    public record KycStatusResponse(
            String currentKycStatus,
            List<KycVerification> history
    ) {}

    @Transactional(readOnly = true)
    public KycStatusResponse getStatus(AuthenticatedUser principal) {
        UserAccount user = userRepository.findById(principal.userId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found"));
        return new KycStatusResponse(user.getKycStatus(), kycRepository.findByUserIdOrderByCreatedAtDesc(user.getId()));
    }

    @Transactional
    public KycStatusResponse verifySandbox(AuthenticatedUser principal, SandboxKycRequest request) {
        UserAccount user = userRepository.findById(principal.userId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found"));

        if ("AADHAAR_OTP_SANDBOX".equals(request.verificationType())
                && !"123456".equals(request.otpCode())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SANDBOX_OTP", "Use sandbox test OTP 123456");
        }

        String trimmed = request.documentInput().trim().toUpperCase(Locale.ROOT);
        String tail = trimmed.length() >= 4 ? trimmed.substring(trimmed.length() - 4) : trimmed;
        String masked = "XXXX-XXXX-" + tail;

        Instant now = Instant.now();
        UUID id = UUID.randomUUID();
        KycVerification record = kycRepository.save(new KycVerification(
                id,
                user.getId(),
                "SIMULATED_KYC_PROVIDER",
                request.verificationType(),
                masked,
                "VERIFIED",
                "KYC-SBX-" + id.toString().substring(0, 8).toUpperCase(Locale.ROOT),
                now,
                now
        ));

        user.setKycStatus("SANDBOX_VERIFIED");
        userRepository.save(user);

        auditService.record(principal.userId(), principal.role().name(), "SANDBOX_KYC_VERIFIED",
                "KYC", record.getProviderReference(), "SUCCESS",
                "Simulated " + request.verificationType() + " verified (" + masked + ")");

        return new KycStatusResponse(user.getKycStatus(), kycRepository.findByUserIdOrderByCreatedAtDesc(user.getId()));
    }
}

@RestController
@RequestMapping("/api/v1/kyc")
@PreAuthorize("isAuthenticated()")
public class KycController {

    private final KycService kycService;

    public KycController(KycService kycService) {
        this.kycService = kycService;
    }

    @GetMapping("/status")
    public KycService.KycStatusResponse status(@AuthenticationPrincipal AuthenticatedUser principal) {
        return kycService.getStatus(principal);
    }

    @PostMapping("/sandbox-verify")
    public KycService.KycStatusResponse verifySandbox(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody KycService.SandboxKycRequest request
    ) {
        return kycService.verifySandbox(principal, request);
    }
}
