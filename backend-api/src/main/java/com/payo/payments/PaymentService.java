package com.payo.payments;

import com.payo.audit.AuditService;
import com.payo.auth.AuthenticatedUser;
import com.payo.config.ApiException;
import com.payo.config.PayoProperties;
import com.payo.ledger.Account;
import com.payo.ledger.AccountKind;
import com.payo.ledger.LedgerService;
import com.payo.ledger.LedgerTransaction;
import com.payo.ledger.LedgerTransactionType;
import com.payo.ledger.OwnerType;
import com.payo.merchants.KioskRepository;
import com.payo.merchants.Merchant;
import com.payo.merchants.MerchantRepository;
import com.payo.providers.PaymentProviderAdapter;
import com.payo.providers.ProviderExecutionResult;
import com.payo.providers.ProviderRegistry;
import com.payo.users.UserAccount;
import com.payo.users.UserAccountRepository;
import com.payo.users.UserRole;
import com.payo.webhooks.WebhookService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class PaymentService {

    public static final long FACE_AUTO_APPROVAL_LIMIT_MINOR = 500_000L;

    private final PaymentRequestRepository requestRepository;
    private final PaymentApprovalRepository approvalRepository;
    private final PaymentTransactionRepository transactionRepository;
    private final MerchantRepository merchantRepository;
    private final KioskRepository kioskRepository;
    private final UserAccountRepository userRepository;
    private final LedgerService ledgerService;
    private final ProviderRegistry providerRegistry;
    private final WebhookService webhookService;
    private final AuditService auditService;
    private final PasswordEncoder passwordEncoder;
    private final PayoProperties properties;

    public PaymentService(
            PaymentRequestRepository requestRepository,
            PaymentApprovalRepository approvalRepository,
            PaymentTransactionRepository transactionRepository,
            MerchantRepository merchantRepository,
            KioskRepository kioskRepository,
            UserAccountRepository userRepository,
            LedgerService ledgerService,
            ProviderRegistry providerRegistry,
            WebhookService webhookService,
            AuditService auditService,
            PasswordEncoder passwordEncoder,
            PayoProperties properties
    ) {
        this.requestRepository = requestRepository;
        this.approvalRepository = approvalRepository;
        this.transactionRepository = transactionRepository;
        this.merchantRepository = merchantRepository;
        this.kioskRepository = kioskRepository;
        this.userRepository = userRepository;
        this.ledgerService = ledgerService;
        this.providerRegistry = providerRegistry;
        this.webhookService = webhookService;
        this.auditService = auditService;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
    }

    @Transactional
    public PaymentDtos.PaymentRequestView createPaymentRequest(
            AuthenticatedUser principal,
            PaymentDtos.CreatePaymentRequest cmd
    ) {
        Merchant merchant = merchantRepository.findByOwnerUserId(principal.userId())
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "MERCHANT_NOT_FOUND", "Authenticated user does not own a merchant"));

        if (!"ACTIVE".equals(merchant.getStatus())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "MERCHANT_SUSPENDED", "Merchant account is not active");
        }

        if (cmd.kioskId() != null && kioskRepository.findByIdAndMerchantId(cmd.kioskId(), merchant.getId()).isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_KIOSK", "Kiosk does not belong to this merchant");
        }

        String currency = (cmd.currency() == null || cmd.currency().isBlank())
                ? properties.getDefaultCurrency()
                : cmd.currency().trim().toUpperCase(Locale.ROOT);

        if (cmd.amountMinor() > properties.getMaxSinglePaymentMinor()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "AMOUNT_EXCEEDS_LIMIT", "Amount exceeds sandbox single-payment limit");
        }

        Instant now = Instant.now();
        UUID requestId = UUID.randomUUID();
        String publicId = "PR-" + requestId.toString().substring(0, 8).toUpperCase(Locale.ROOT);
        VerificationMode mode = cmd.verificationMode() != null ? cmd.verificationMode() : VerificationMode.NON_FACE_FALLBACK;
        PaymentProviderAdapter selectedProvider = providerRegistry.resolve(cmd.providerCode());

        PaymentRequest saved = requestRepository.save(new PaymentRequest(
                requestId,
                publicId,
                merchant.getId(),
                cmd.kioskId(),
                cmd.amountMinor(),
                currency,
                cmd.description().trim(),
                PaymentRequestStatus.AWAITING_APPROVAL,
                mode,
                null,
                selectedProvider.providerCode(),
                now.plusSeconds(properties.getPaymentRequestTtlSeconds()),
                now,
                now
        ));

        auditService.record(
                principal.userId(),
                principal.role().name(),
                "PAYMENT_REQUEST_CREATED",
                "PAYMENT_REQUEST",
                saved.getPublicId(),
                "SUCCESS",
                "Created payment request for " + saved.getAmountMinor() + " " + saved.getCurrency()
        );

        return toRequestView(saved, merchant);
    }

    @Transactional(readOnly = true)
    public List<PaymentDtos.PaymentRequestView> listMerchantRequests(AuthenticatedUser principal) {
        Merchant merchant = merchantRepository.findByOwnerUserId(principal.userId())
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "MERCHANT_NOT_FOUND", "Merchant not found"));
        return requestRepository.findByMerchantIdOrderByCreatedAtDesc(merchant.getId())
                .stream()
                .map(pr -> toRequestView(pr, merchant))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<PaymentDtos.PaymentRequestView> listPendingForCustomer() {
        Instant now = Instant.now();
        return requestRepository.findByStatusInOrderByCreatedAtDesc(
                        List.of(PaymentRequestStatus.CREATED, PaymentRequestStatus.VERIFYING, PaymentRequestStatus.AWAITING_APPROVAL))
                .stream()
                .filter(pr -> pr.getExpiresAt().isAfter(now))
                .map(pr -> {
                    Merchant merchant = merchantRepository.findById(pr.getMerchantId()).orElse(null);
                    return toRequestView(pr, merchant);
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public PaymentDtos.PaymentRequestView getRequest(AuthenticatedUser principal, UUID requestId) {
        PaymentRequest pr = requestRepository.findById(requestId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_REQUEST_NOT_FOUND", "Payment request not found"));
        Merchant merchant = merchantRepository.findById(pr.getMerchantId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MERCHANT_NOT_FOUND", "Merchant not found"));

        if (principal.role() == UserRole.MERCHANT && !merchant.getOwnerUserId().equals(principal.userId())) {
            auditService.record(principal.userId(), principal.role().name(), "CROSS_MERCHANT_ACCESS_DENIED",
                    "PAYMENT_REQUEST", pr.getPublicId(), "DENIED", "Blocked cross-merchant read");
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Cannot access another merchant's payment request");
        }
        return toRequestView(pr, merchant);
    }

    @Transactional
    public PaymentDtos.PaymentRequestView cancelRequest(AuthenticatedUser principal, UUID requestId) {
        PaymentRequest pr = requestRepository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_REQUEST_NOT_FOUND", "Payment request not found"));
        Merchant merchant = merchantRepository.findById(pr.getMerchantId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MERCHANT_NOT_FOUND", "Merchant not found"));

        if (!merchant.getOwnerUserId().equals(principal.userId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Cannot cancel another merchant's payment request");
        }
        if (!pr.getStatus().isApprovable()) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION", "Request cannot be cancelled in status " + pr.getStatus());
        }
        pr.transitionTo(PaymentRequestStatus.CANCELLED);
        requestRepository.save(pr);
        auditService.record(principal.userId(), principal.role().name(), "PAYMENT_REQUEST_CANCELLED",
                "PAYMENT_REQUEST", pr.getPublicId(), "SUCCESS", "Merchant cancelled payment request");
        return toRequestView(pr, merchant);
    }

    @Transactional
    public PaymentDtos.PaymentRequestView declineRequest(
            AuthenticatedUser principal,
            UUID requestId,
            String idempotencyKey,
            PaymentDtos.DeclinePaymentRequest body
    ) {
        PaymentRequest pr = requestRepository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_REQUEST_NOT_FOUND", "Payment request not found"));
        Merchant merchant = merchantRepository.findById(pr.getMerchantId()).orElse(null);

        if (pr.getStatus() == PaymentRequestStatus.DECLINED) {
            return toRequestView(pr, merchant);
        }
        if (!pr.getStatus().isApprovable()) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION", "Request cannot be declined in status " + pr.getStatus());
        }

        String key = (idempotencyKey == null || idempotencyKey.isBlank()) ? "decline-" + requestId : idempotencyKey.trim();
        if (approvalRepository.findByCustomerUserIdAndIdempotencyKey(principal.userId(), key).isEmpty()) {
            approvalRepository.save(new PaymentApproval(
                    UUID.randomUUID(),
                    pr.getId(),
                    principal.userId(),
                    ApprovalDecision.DECLINED,
                    ApprovalMethod.APP_SESSION,
                    key,
                    Instant.now()
            ));
        }

        pr.transitionTo(PaymentRequestStatus.DECLINED);
        requestRepository.save(pr);
        auditService.record(principal.userId(), principal.role().name(), "PAYMENT_DECLINED",
                "PAYMENT_REQUEST", pr.getPublicId(), "SUCCESS",
                "Customer declined payment request" + (body != null && body.reason() != null ? ": " + body.reason() : ""));
        return toRequestView(pr, merchant);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public PaymentDtos.TransactionView approveAndExecute(
            AuthenticatedUser principal,
            UUID requestId,
            String idempotencyKey,
            PaymentDtos.ApprovePaymentRequest cmd
    ) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MISSING_IDEMPOTENCY_KEY", "Idempotency-Key header is required");
        }
        String cleanKey = idempotencyKey.trim();

        // 1. Idempotency replay check before acquiring payment state locks
        Optional<PaymentTransaction> existingByKey = transactionRepository.findByCustomerUserIdAndIdempotencyKey(principal.userId(), cleanKey);
        if (existingByKey.isPresent()) {
            PaymentTransaction tx = existingByKey.get();
            if (!tx.getPaymentRequestId().equals(requestId)) {
                throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_CONFLICT", "Idempotency-Key already used for another request");
            }
            Merchant merchant = merchantRepository.findById(tx.getMerchantId()).orElse(null);
            return toTransactionView(tx, merchant);
        }

        // 2. Lock payment request row and verify state + expiry
        PaymentRequest pr = requestRepository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_REQUEST_NOT_FOUND", "Payment request not found"));
        Merchant merchant = merchantRepository.findById(pr.getMerchantId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MERCHANT_NOT_FOUND", "Merchant not found"));

        Optional<PaymentTransaction> existingForRequest = transactionRepository.findByPaymentRequestId(pr.getId());
        if (existingForRequest.isPresent()) {
            PaymentTransaction tx = existingForRequest.get();
            if (tx.getCustomerUserId().equals(principal.userId())) {
                return toTransactionView(tx, merchant);
            }
            throw new ApiException(HttpStatus.CONFLICT, "REQUEST_ALREADY_PROCESSED", "Payment request has already been processed");
        }

        if (pr.getStatus() == PaymentRequestStatus.EXPIRED || Instant.now().isAfter(pr.getExpiresAt())) {
            if (pr.getStatus() != PaymentRequestStatus.EXPIRED) {
                pr.transitionTo(PaymentRequestStatus.EXPIRED);
                requestRepository.save(pr);
                auditService.record(principal.userId(), principal.role().name(), "PAYMENT_EXPIRED",
                        "PAYMENT_REQUEST", pr.getPublicId(), "REJECTED", "Rejected approval of expired request");
            }
            throw new ApiException(HttpStatus.CONFLICT, "PAYMENT_REQUEST_EXPIRED", "Payment request has expired");
        }

        if (!pr.getStatus().isApprovable()) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION", "Payment request is in status " + pr.getStatus());
        }

        if (pr.getCandidateCustomerUserId() != null && !pr.getCandidateCustomerUserId().equals(principal.userId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "CUSTOMER_BINDING_MISMATCH", "Request is bound to another verified customer");
        }

        // 3. Validate customer fallback PIN if PIN_FALLBACK selected
        UserAccount customer = userRepository.findById(principal.userId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "Customer not found"));
        if (cmd.approvalMethod() == ApprovalMethod.PIN_FALLBACK) {
            if (customer.getPinHash() == null || cmd.pin() == null || !passwordEncoder.matches(cmd.pin(), customer.getPinHash())) {
                auditService.record(principal.userId(), principal.role().name(), "PIN_VERIFICATION_FAILED",
                        "PAYMENT_REQUEST", pr.getPublicId(), "FAILED", "Invalid fallback PIN");
                throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_PIN", "Invalid fallback PIN");
            }
        }

        // 4. Lookup IDs without pre-caching entities, then lock accounts in deterministic order
        UUID customerAccountId = ledgerService.getAccountId(OwnerType.CUSTOMER, customer.getId(), AccountKind.AVAILABLE, pr.getCurrency());
        UUID merchantAccountId = ledgerService.getAccountId(OwnerType.MERCHANT, merchant.getId(), AccountKind.SETTLEMENT, pr.getCurrency());
        Account[] lockedAccounts = ledgerService.lockAccountPair(customerAccountId, merchantAccountId);
        Account customerAccount = lockedAccounts[0];
        Account merchantAccount = lockedAccounts[1];
        if (!customerAccount.isAllowNegative() && customerAccount.getBalanceMinor() < pr.getAmountMinor()) {
            auditService.record(principal.userId(), principal.role().name(), "PAYMENT_INSUFFICIENT_FUNDS",
                    "PAYMENT_REQUEST", pr.getPublicId(), "FAILED", "Insufficient simulated wallet balance");
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INSUFFICIENT_FUNDS", "Insufficient wallet balance");
        }

        // 5. Persist explicit request-bound approval and move to PROCESSING
        Instant now = Instant.now();
        approvalRepository.save(new PaymentApproval(
                UUID.randomUUID(),
                pr.getId(),
                customer.getId(),
                ApprovalDecision.APPROVED,
                cmd.approvalMethod(),
                cleanKey,
                now
        ));
        pr.transitionTo(PaymentRequestStatus.PROCESSING);
        requestRepository.save(pr);

        // 6. Execute via selected sandbox provider SPI
        PaymentProviderAdapter providerAdapter = providerRegistry.resolve(pr.getPreferredProviderCode());
        ProviderExecutionResult providerResult = providerAdapter.executePayment(
                pr.getId(),
                customer.getId(),
                merchant.getId(),
                pr.getAmountMinor(),
                pr.getCurrency(),
                pr.getDescription()
        );

        UUID txId = UUID.randomUUID();
        String txRef = "PAY-" + txId.toString().substring(0, 8).toUpperCase(Locale.ROOT);

        if (providerResult.outcome() == ProviderExecutionResult.Outcome.PENDING_RECONCILIATION) {
            pr.transitionTo(PaymentRequestStatus.PENDING_RECONCILIATION);
            requestRepository.save(pr);
            PaymentTransaction pendingTx = transactionRepository.save(new PaymentTransaction(
                    txId,
                    txRef,
                    pr.getId(),
                    customer.getId(),
                    merchant.getId(),
                    pr.getAmountMinor(),
                    pr.getCurrency(),
                    providerResult.providerCode(),
                    providerResult.providerReference(),
                    cleanKey,
                    TransactionStatus.PENDING_RECONCILIATION,
                    0L,
                    null,
                    providerResult.message(),
                    now,
                    now
            ));
            auditService.record(customer.getId(), principal.role().name(), "PAYMENT_PENDING_RECONCILIATION",
                    "TRANSACTION", txRef, "PENDING", providerResult.message());
            return toTransactionView(pendingTx, merchant);
        }

        if (providerResult.outcome() == ProviderExecutionResult.Outcome.FAILED) {
            pr.transitionTo(PaymentRequestStatus.FAILED);
            requestRepository.save(pr);
            PaymentTransaction failedTx = transactionRepository.save(new PaymentTransaction(
                    txId,
                    txRef,
                    pr.getId(),
                    customer.getId(),
                    merchant.getId(),
                    pr.getAmountMinor(),
                    pr.getCurrency(),
                    providerResult.providerCode(),
                    providerResult.providerReference(),
                    cleanKey,
                    TransactionStatus.FAILED,
                    0L,
                    null,
                    providerResult.message(),
                    now,
                    now
            ));
            auditService.record(customer.getId(), principal.role().name(), "PAYMENT_FAILED",
                    "TRANSACTION", txRef, "FAILED", providerResult.message());
            return toTransactionView(failedTx, merchant);
        }

        // 7. Post atomic double-entry ledger transfer (Customer DEBIT == Merchant CREDIT)
        LedgerTransaction ledgerTx = ledgerService.postBalancedTransfer(
                customerAccount.getId(),
                merchantAccount.getId(),
                pr.getAmountMinor(),
                pr.getCurrency(),
                LedgerTransactionType.PAYMENT,
                "PAYMENT_TRANSACTION",
                txId,
                "Payment " + txRef + " to " + merchant.getBusinessName()
        );

        pr.transitionTo(PaymentRequestStatus.SUCCEEDED);
        requestRepository.save(pr);

        PaymentTransaction succeededTx = transactionRepository.save(new PaymentTransaction(
                txId,
                txRef,
                pr.getId(),
                customer.getId(),
                merchant.getId(),
                pr.getAmountMinor(),
                pr.getCurrency(),
                providerResult.providerCode(),
                providerResult.providerReference(),
                cleanKey,
                TransactionStatus.SUCCEEDED,
                0L,
                ledgerTx.getId(),
                null,
                now,
                now
        ));

        webhookService.dispatchSimulatedEvent(
                merchant.getId(),
                "payment.succeeded",
                String.format("{\"transactionId\":\"%s\",\"referenceCode\":\"%s\",\"paymentRequestId\":\"%s\",\"amountMinor\":%d,\"currency\":\"%s\"}",
                        succeededTx.getId(), succeededTx.getReferenceCode(), pr.getId(), succeededTx.getAmountMinor(), succeededTx.getCurrency())
        );

        auditService.record(customer.getId(), principal.role().name(), "PAYMENT_SUCCEEDED",
                "TRANSACTION", txRef, "SUCCESS",
                "Posted balanced ledger transfer " + ledgerTx.getReferenceCode() + " for " + pr.getAmountMinor() + " " + pr.getCurrency());

        return toTransactionView(succeededTx, merchant);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public Optional<PaymentDtos.TransactionView> autoApproveAfterFaceMatch(UUID customerUserId, UUID requestId) {
        PaymentRequest pr = requestRepository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_REQUEST_NOT_FOUND", "Payment request not found"));
        UserAccount customer = userRepository.findByIdForUpdate(customerUserId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "Matched customer not found"));

        if (customer.getRole() != UserRole.CUSTOMER
                || !customer.isFaceAutoApprovalEnabled()
                || !"INR".equals(pr.getCurrency())
                || pr.getAmountMinor() > FACE_AUTO_APPROVAL_LIMIT_MINOR
                || !customerUserId.equals(pr.getCandidateCustomerUserId())
                || pr.getStatus() != PaymentRequestStatus.AWAITING_APPROVAL) {
            return Optional.empty();
        }

        AuthenticatedUser principal = new AuthenticatedUser(
                customer.getId(),
                customer.getPublicId(),
                customer.getEmailNormalized(),
                customer.getRole()
        );
        PaymentDtos.TransactionView transaction = approveAndExecute(
                principal,
                requestId,
                "face-auto-" + requestId,
                new PaymentDtos.ApprovePaymentRequest(ApprovalMethod.FACE_PLUS_APP, null)
        );
        auditService.record(customer.getId(), customer.getRole().name(), "FACE_AUTO_APPROVAL_APPLIED",
                "PAYMENT_REQUEST", pr.getPublicId(), transaction.status().name(),
                "Face-match payment auto-approved under customer opt-in; transaction status " + transaction.status());
        return Optional.of(transaction);
    }

    @Transactional
    public PaymentDtos.TransactionView reconcilePending(
            AuthenticatedUser principal,
            UUID transactionId,
            PaymentDtos.ReconcileRequest cmd
    ) {
        PaymentTransaction tx = transactionRepository.findByIdForUpdate(transactionId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "TRANSACTION_NOT_FOUND", "Transaction not found"));
        if (tx.getStatus() != TransactionStatus.PENDING_RECONCILIATION) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_PENDING_RECONCILIATION", "Transaction is not pending reconciliation");
        }
        PaymentRequest pr = requestRepository.findByIdForUpdate(tx.getPaymentRequestId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_REQUEST_NOT_FOUND", "Payment request not found"));
        Merchant merchant = merchantRepository.findById(tx.getMerchantId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MERCHANT_NOT_FOUND", "Merchant not found"));

        if (Boolean.TRUE.equals(cmd.succeeded())) {
            Account customerAccount = ledgerService.getAccount(OwnerType.CUSTOMER, tx.getCustomerUserId(), AccountKind.AVAILABLE, tx.getCurrency());
            Account merchantAccount = ledgerService.getAccount(OwnerType.MERCHANT, merchant.getId(), AccountKind.SETTLEMENT, tx.getCurrency());
            LedgerTransaction ledgerTx = ledgerService.postBalancedTransfer(
                    customerAccount.getId(),
                    merchantAccount.getId(),
                    tx.getAmountMinor(),
                    tx.getCurrency(),
                    LedgerTransactionType.PAYMENT,
                    "PAYMENT_TRANSACTION",
                    tx.getId(),
                    "Reconciled payment " + tx.getReferenceCode()
            );
            tx.markReconciled(TransactionStatus.SUCCEEDED, ledgerTx.getId(), cmd.reason());
            pr.transitionTo(PaymentRequestStatus.SUCCEEDED);
        } else {
            tx.markReconciled(TransactionStatus.FAILED, null, cmd.reason() != null ? cmd.reason() : "Reconciled as failed");
            pr.transitionTo(PaymentRequestStatus.FAILED);
        }

        transactionRepository.save(tx);
        requestRepository.save(pr);
        auditService.record(principal.userId(), principal.role().name(), "TRANSACTION_RECONCILED",
                "TRANSACTION", tx.getReferenceCode(), tx.getStatus().name(), "Reconciled pending transaction");
        return toTransactionView(tx, merchant);
    }

    @Transactional(readOnly = true)
    public Page<PaymentDtos.TransactionView> listCustomerTransactions(UUID customerUserId, Pageable pageable) {
        return transactionRepository.findByCustomerUserIdOrderByCreatedAtDesc(customerUserId, pageable)
                .map(tx -> toTransactionView(tx, merchantRepository.findById(tx.getMerchantId()).orElse(null)));
    }

    @Transactional(readOnly = true)
    public Page<PaymentDtos.TransactionView> listMerchantTransactions(AuthenticatedUser principal, Pageable pageable) {
        Merchant merchant = merchantRepository.findByOwnerUserId(principal.userId())
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "MERCHANT_NOT_FOUND", "Merchant not found"));
        return transactionRepository.findByMerchantIdOrderByCreatedAtDesc(merchant.getId(), pageable)
                .map(tx -> toTransactionView(tx, merchant));
    }

    @Transactional(readOnly = true)
    public PaymentDtos.TransactionView getTransaction(AuthenticatedUser principal, UUID transactionId) {
        PaymentTransaction tx = transactionRepository.findById(transactionId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "TRANSACTION_NOT_FOUND", "Transaction not found"));
        Merchant merchant = merchantRepository.findById(tx.getMerchantId()).orElse(null);

        if (principal.role() == UserRole.CUSTOMER && !tx.getCustomerUserId().equals(principal.userId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Cannot access another customer's transaction");
        }
        if (principal.role() == UserRole.MERCHANT && (merchant == null || !merchant.getOwnerUserId().equals(principal.userId()))) {
            auditService.record(principal.userId(), principal.role().name(), "CROSS_MERCHANT_ACCESS_DENIED",
                    "TRANSACTION", tx.getReferenceCode(), "DENIED", "Blocked cross-merchant receipt read");
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Cannot access another merchant's transaction");
        }
        return toTransactionView(tx, merchant);
    }

    private PaymentDtos.PaymentRequestView toRequestView(PaymentRequest pr, Merchant merchant) {
        UUID txId = transactionRepository.findByPaymentRequestId(pr.getId()).map(PaymentTransaction::getId).orElse(null);
        return new PaymentDtos.PaymentRequestView(
                pr.getId(),
                pr.getPublicId(),
                pr.getMerchantId(),
                merchant != null ? merchant.getPublicId() : null,
                merchant != null ? merchant.getBusinessName() : "Unknown Merchant",
                pr.getKioskId(),
                pr.getAmountMinor(),
                pr.getCurrency(),
                pr.getDescription(),
                pr.getStatus(),
                pr.getVerificationMode(),
                pr.getPreferredProviderCode(),
                pr.getExpiresAt(),
                pr.getCreatedAt(),
                txId
        );
    }

    private PaymentDtos.TransactionView toTransactionView(PaymentTransaction tx, Merchant merchant) {
        return new PaymentDtos.TransactionView(
                tx.getId(),
                tx.getReferenceCode(),
                tx.getPaymentRequestId(),
                tx.getCustomerUserId(),
                tx.getMerchantId(),
                merchant != null ? merchant.getBusinessName() : "Unknown Merchant",
                tx.getAmountMinor(),
                tx.getRefundedMinor(),
                tx.getCurrency(),
                tx.getProviderCode(),
                tx.getProviderReference(),
                tx.getStatus(),
                tx.getLedgerTransactionId(),
                tx.getFailureReason(),
                tx.getCreatedAt()
        );
    }
}
