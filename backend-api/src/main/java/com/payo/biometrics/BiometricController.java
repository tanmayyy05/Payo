package com.payo.biometrics;

import com.payo.auth.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class BiometricController {

    private final BiometricService biometricService;

    public BiometricController(BiometricService biometricService) {
        this.biometricService = biometricService;
    }

    @GetMapping("/biometric/enrollment")
    @PreAuthorize("hasRole('CUSTOMER')")
    public BiometricService.EnrollmentStatusResponse getEnrollmentStatus(
            @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return biometricService.getStatus(principal);
    }

    @PostMapping("/biometric/enrollment")
    @PreAuthorize("hasRole('CUSTOMER')")
    public BiometricService.EnrollmentStatusResponse enroll(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody BiometricService.EnrollRequest request
    ) {
        return biometricService.enroll(principal, request);
    }

    @DeleteMapping("/biometric/enrollment")
    @PreAuthorize("hasRole('CUSTOMER')")
    public BiometricService.EnrollmentStatusResponse revoke(
            @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return biometricService.revoke(principal);
    }

    @PutMapping("/biometric/auto-approval")
    @PreAuthorize("hasRole('CUSTOMER')")
    public BiometricService.EnrollmentStatusResponse setAutoApproval(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody BiometricService.FaceAutoApprovalRequest request
    ) {
        return biometricService.setAutoApproval(principal, request.enabled());
    }

    @PostMapping("/payment-requests/{id}/verification")
    @PreAuthorize("hasRole('MERCHANT')")
    public BiometricService.VerificationOutcomeResponse verifyForRequest(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable UUID id,
            @Valid @RequestBody BiometricService.VerifyPaymentRequest request
    ) {
        return biometricService.verifyForPaymentRequest(principal, id, request);
    }
}
