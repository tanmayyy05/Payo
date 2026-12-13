package com.payo.biometrics;

import com.payo.audit.AuditService;
import com.payo.auth.AuthenticatedUser;
import com.payo.config.ApiException;
import com.payo.merchants.Merchant;
import com.payo.merchants.MerchantRepository;
import com.payo.payments.PaymentRequest;
import com.payo.payments.PaymentRequestRepository;
import com.payo.payments.PaymentRequestStatus;
import com.payo.payments.PaymentDtos;
import com.payo.payments.PaymentService;
import com.payo.users.UserAccount;
import com.payo.users.UserAccountRepository;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class BiometricService {

    private static final String KEY_VERSION = "aes256-gcm-v1";

    private final BiometricEnrollmentRepository enrollmentRepository;
    private final VerificationSessionRepository verificationSessionRepository;
    private final PaymentRequestRepository paymentRequestRepository;
    private final MerchantRepository merchantRepository;
    private final UserAccountRepository userAccountRepository;
    private final FaceServiceClient faceServiceClient;
    private final PaymentService paymentService;
    private final TemplateCipher templateCipher;
    private final AuditService auditService;

    public BiometricService(
            BiometricEnrollmentRepository enrollmentRepository,
            VerificationSessionRepository verificationSessionRepository,
            PaymentRequestRepository paymentRequestRepository,
            MerchantRepository merchantRepository,
            UserAccountRepository userAccountRepository,
            FaceServiceClient faceServiceClient,
            PaymentService paymentService,
            TemplateCipher templateCipher,
            AuditService auditService
    ) {
        this.enrollmentRepository = enrollmentRepository;
        this.verificationSessionRepository = verificationSessionRepository;
        this.paymentRequestRepository = paymentRequestRepository;
        this.merchantRepository = merchantRepository;
        this.userAccountRepository = userAccountRepository;
        this.faceServiceClient = faceServiceClient;
        this.paymentService = paymentService;
        this.templateCipher = templateCipher;
        this.auditService = auditService;
    }

    public record EnrollmentStatusResponse(
            boolean enrolled,
            String consentVersion,
            String status,
            Instant enrolledAt,
            Instant revokedAt,
            boolean faceAutoApprovalEnabled,
            long faceAutoApprovalLimitMinor
    ) {}

    public record FaceAutoApprovalRequest(@NotNull Boolean enabled) {}

    public record EnrollRequest(
            boolean consentAccepted,
            String consentVersion,
            List<String> sampleFrames
    ) {}

    public record VerifyPaymentRequest(
            List<String> frames
    ) {}

    /**
     * Intentionally omits matched user ID, embeddings, and sensitive similarity scores
     * so untrusted merchant kiosks cannot enumerate or inspect customer biometric details.
     */
    public record VerificationOutcomeResponse(
            UUID verificationSessionId,
            UUID paymentRequestId,
            String result,
            String livenessResult,
            String modelVersion,
            String message,
            PaymentRequestStatus paymentRequestStatus,
            boolean autoApprovalApplied,
            String transactionStatus
    ) {}

    @Transactional(readOnly = true)
    public EnrollmentStatusResponse getStatus(AuthenticatedUser principal) {
        UserAccount user = userAccountRepository.findById(principal.userId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "Customer not found"));
        return enrollmentRepository.findFirstByUserIdOrderByEnrolledAtDesc(principal.userId())
                .map(e -> new EnrollmentStatusResponse(
                        "ACTIVE".equals(e.getStatus()),
                        e.getConsentVersion(),
                        e.getStatus(),
                        e.getEnrolledAt(),
                        e.getRevokedAt(),
                        user.isFaceAutoApprovalEnabled(),
                        PaymentService.FACE_AUTO_APPROVAL_LIMIT_MINOR
                ))
                .orElse(new EnrollmentStatusResponse(
                        false, null, "NOT_ENROLLED", null, null,
                        user.isFaceAutoApprovalEnabled(), PaymentService.FACE_AUTO_APPROVAL_LIMIT_MINOR
                ));
    }

    @Transactional
    public EnrollmentStatusResponse enroll(AuthenticatedUser principal, EnrollRequest request) {
        if (!request.consentAccepted()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CONSENT_REQUIRED",
                    "Explicit biometric consent is required before enrollment");
        }
        String consentVersion = (request.consentVersion() == null || request.consentVersion().isBlank())
                ? "v1.0-sandbox"
                : request.consentVersion().trim();

        if (request.sampleFrames() == null || request.sampleFrames().isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "FRAMES_REQUIRED",
                    "At least one live capture frame is required for face enrollment");
        }

        FaceServiceClient.ExtractResponse extracted = faceServiceClient.extractTemplate(request.sampleFrames());
        if (!extracted.ok() || extracted.embedding() == null || extracted.embedding().isEmpty()) {
            auditService.record(principal.userId(), principal.role().name(), "BIOMETRIC_ENROLL_REJECTED",
                    "BIOMETRIC_ENROLLMENT", principal.publicId(), "FAILED", extracted.reason());
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "BIOMETRIC_CAPTURE_REJECTED", extracted.reason());
        }

        Instant now = Instant.now();
        for (BiometricEnrollment active : enrollmentRepository.findByUserIdAndStatus(principal.userId(), "ACTIVE")) {
            active.revokeAndDeleteTemplate(now);
            enrollmentRepository.save(active);
        }

        String serializedEmbedding = extracted.embedding().stream()
                .map(String::valueOf)
                .collect(Collectors.joining(","));
        String encrypted = templateCipher.encrypt(serializedEmbedding);

        BiometricEnrollment saved = enrollmentRepository.save(new BiometricEnrollment(
                UUID.randomUUID(),
                principal.userId(),
                consentVersion,
                true,
                encrypted,
                KEY_VERSION,
                extracted.modelVersion(),
                "ACTIVE",
                now,
                null
        ));

        auditService.record(principal.userId(), principal.role().name(), "BIOMETRIC_ENROLLED",
                "BIOMETRIC_ENROLLMENT", saved.getId().toString(), "SUCCESS",
                "Enrolled protected face template with consent " + consentVersion);

        return getStatus(principal);
    }

    @Transactional
    public EnrollmentStatusResponse revoke(AuthenticatedUser principal) {
        UserAccount user = userAccountRepository.findByIdForUpdate(principal.userId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "Customer not found"));
        Instant now = Instant.now();
        List<BiometricEnrollment> activeList = enrollmentRepository.findByUserIdAndStatus(principal.userId(), "ACTIVE");
        for (BiometricEnrollment active : activeList) {
            active.revokeAndDeleteTemplate(now);
            enrollmentRepository.save(active);
        }
        user.setFaceAutoApprovalEnabled(false);
        userAccountRepository.save(user);
        auditService.record(principal.userId(), principal.role().name(), "BIOMETRIC_REVOKED",
                "BIOMETRIC_ENROLLMENT", principal.publicId(), "SUCCESS",
                "Revoked consent, disabled face auto-approval, and purged protected biometric template(s): " + activeList.size());

        return getStatus(principal);
    }

    @Transactional
    public EnrollmentStatusResponse setAutoApproval(AuthenticatedUser principal, boolean enabled) {
        UserAccount user = userAccountRepository.findByIdForUpdate(principal.userId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "Customer not found"));
        if (enabled && enrollmentRepository.findByUserIdAndStatus(principal.userId(), "ACTIVE").isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, "ACTIVE_BIOMETRIC_ENROLLMENT_REQUIRED",
                    "Enroll in face verification before enabling face auto-approval");
        }

        user.setFaceAutoApprovalEnabled(enabled);
        userAccountRepository.save(user);
        auditService.record(principal.userId(), principal.role().name(),
                enabled ? "FACE_AUTO_APPROVAL_ENABLED" : "FACE_AUTO_APPROVAL_DISABLED",
                "USER", principal.publicId(), "SUCCESS",
                enabled
                        ? "Customer opted into auto-approval for face-matched INR payments up to "
                                + PaymentService.FACE_AUTO_APPROVAL_LIMIT_MINOR + " minor units"
                        : "Customer disabled face auto-approval");
        return getStatus(principal);
    }

    @Transactional
    public VerificationOutcomeResponse verifyForPaymentRequest(
            AuthenticatedUser principal,
            UUID paymentRequestId,
            VerifyPaymentRequest body
    ) {
        if (body.frames() == null || body.frames().isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "FRAMES_REQUIRED", "Verification frames are required");
        }

        PaymentRequest pr = paymentRequestRepository.findByIdForUpdate(paymentRequestId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_REQUEST_NOT_FOUND", "Payment request not found"));
        Merchant merchant = merchantRepository.findById(pr.getMerchantId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MERCHANT_NOT_FOUND", "Merchant not found"));

        if (!merchant.getOwnerUserId().equals(principal.userId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Merchant does not own this payment request");
        }
        if (Instant.now().isAfter(pr.getExpiresAt())) {
            pr.transitionTo(PaymentRequestStatus.EXPIRED);
            paymentRequestRepository.save(pr);
            throw new ApiException(HttpStatus.CONFLICT, "PAYMENT_REQUEST_EXPIRED", "Payment request has expired");
        }
        if (!pr.getStatus().isApprovable()) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION", "Cannot verify request in status " + pr.getStatus());
        }

        List<BiometricEnrollment> activeEnrollments = enrollmentRepository.findByStatus("ACTIVE");
        List<FaceServiceClient.CandidateTemplate> candidates = new ArrayList<>();
        for (BiometricEnrollment enrollment : activeEnrollments) {
            if (enrollment.getProtectedTemplate() == null) {
                continue;
            }
            String csv = templateCipher.decrypt(enrollment.getProtectedTemplate());
            List<Double> vector = Arrays.stream(csv.split(","))
                    .map(Double::parseDouble)
                    .toList();
            candidates.add(new FaceServiceClient.CandidateTemplate(enrollment.getId().toString(), vector));
        }

        FaceServiceClient.VerifyResponse result = faceServiceClient.verify(body.frames(), candidates);
        UUID matchedUserId = null;
        UserAccount matchedCustomer = null;
        PaymentDtos.TransactionView autoApprovalTransaction = null;
        String autoApprovalFailure = null;
        if ("MATCH".equals(result.result()) && "PASS".equals(result.livenessResult()) && result.matchedEnrollmentId() != null) {
            UUID matchedEnrollmentUuid = UUID.fromString(result.matchedEnrollmentId());
            matchedUserId = activeEnrollments.stream()
                    .filter(e -> e.getId().equals(matchedEnrollmentUuid))
                    .map(BiometricEnrollment::getUserId)
                    .findFirst()
                    .orElse(null);
            if (matchedUserId != null) {
                pr.bindCandidateCustomer(matchedUserId);
                pr.transitionTo(PaymentRequestStatus.AWAITING_APPROVAL);
                paymentRequestRepository.save(pr);

                matchedCustomer = userAccountRepository.findById(matchedUserId)
                        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "Matched customer not found"));
                if (matchedCustomer.isFaceAutoApprovalEnabled()
                        && "INR".equals(pr.getCurrency())
                        && pr.getAmountMinor() <= PaymentService.FACE_AUTO_APPROVAL_LIMIT_MINOR) {
                    try {
                        Optional<PaymentDtos.TransactionView> tx = paymentService.autoApproveAfterFaceMatch(
                                matchedUserId, pr.getId());
                        autoApprovalTransaction = tx.orElse(null);
                    } catch (ApiException ex) {
                        autoApprovalFailure = ex.getMessage();
                    }
                }
            }
        }

        VerificationSession session = verificationSessionRepository.save(new VerificationSession(
                UUID.randomUUID(),
                pr.getId(),
                matchedUserId,
                result.result(),
                result.livenessResult(),
                result.modelVersion(),
                result.reason(),
                Instant.now()
        ));

        auditService.record(principal.userId(), principal.role().name(), "FACE_VERIFICATION_ATTEMPT",
                "PAYMENT_REQUEST", pr.getPublicId(), result.result(),
                "Verification outcome=" + result.result() + ", liveness=" + result.livenessResult());

        String safeMessage;
        if (autoApprovalTransaction != null) {
            safeMessage = "Face matched; customer opted into auto-approval up to INR 5,000. Payment status: "
                    + autoApprovalTransaction.status() + ".";
        } else if (autoApprovalFailure != null) {
            safeMessage = "Face matched, but auto-approval could not complete: " + autoApprovalFailure
                    + ". Explicit customer approval is still available.";
        } else if ("MATCH".equals(result.result()) && matchedUserId != null) {
            if (matchedCustomer == null || !matchedCustomer.isFaceAutoApprovalEnabled()) {
                safeMessage = "Face matched; customer has not opted into auto-approval. Explicit approval is required.";
            } else if (!"INR".equals(pr.getCurrency())
                    || pr.getAmountMinor() > PaymentService.FACE_AUTO_APPROVAL_LIMIT_MINOR) {
                safeMessage = "Face matched; only INR payments up to 5,000 qualify for auto-approval. Explicit approval is required.";
            } else {
                safeMessage = "Face matched, but auto-approval was not applied. Explicit approval is required.";
            }
        } else if ("MATCH".equals(result.result())) {
            safeMessage = "Face signal matched, but the enrolled customer could not be resolved. Explicit customer approval is required.";
        } else {
            safeMessage = result.reason() + " Please use non-face PIN/app fallback.";
        }

        return new VerificationOutcomeResponse(
                session.getId(),
                pr.getId(),
                result.result(),
                result.livenessResult(),
                result.modelVersion(),
                safeMessage,
                pr.getStatus(),
                autoApprovalTransaction != null,
                autoApprovalTransaction == null ? null : autoApprovalTransaction.status().name()
        );
    }
}
