package com.payo.refunds;

import com.payo.audit.AuditService;
import com.payo.auth.AuthenticatedUser;
import com.payo.config.ApiException;
import com.payo.ledger.Account;
import com.payo.ledger.AccountKind;
import com.payo.ledger.LedgerService;
import com.payo.ledger.LedgerTransaction;
import com.payo.ledger.LedgerTransactionType;
import com.payo.ledger.OwnerType;
import com.payo.merchants.Merchant;
import com.payo.merchants.MerchantRepository;
import com.payo.payments.PaymentTransaction;
import com.payo.payments.PaymentTransactionRepository;
import com.payo.payments.TransactionStatus;
import com.payo.providers.PaymentProviderAdapter;
import com.payo.providers.ProviderExecutionResult;
import com.payo.providers.ProviderRegistry;
import com.payo.webhooks.WebhookService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class RefundService {

    private final RefundRepository refundRepository;
    private final PaymentTransactionRepository transactionRepository;
    private final MerchantRepository merchantRepository;
    private final LedgerService ledgerService;
    private final ProviderRegistry providerRegistry;
    private final WebhookService webhookService;
    private final AuditService auditService;

    public RefundService(
            RefundRepository refundRepository,
            PaymentTransactionRepository transactionRepository,
            MerchantRepository merchantRepository,
            LedgerService ledgerService,
            ProviderRegistry providerRegistry,
            WebhookService webhookService,
            AuditService auditService
    ) {
        this.refundRepository = refundRepository;
        this.transactionRepository = transactionRepository;
        this.merchantRepository = merchantRepository;
        this.ledgerService = ledgerService;
        this.providerRegistry = providerRegistry;
        this.webhookService = webhookService;
        this.auditService = auditService;
    }

    public record RefundRequest(long amountMinor, String reason) {}

    @Transactional
    public Refund issueRefund(
            AuthenticatedUser principal,
            UUID transactionId,
            String idempotencyKey,
            RefundRequest request
    ) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MISSING_IDEMPOTENCY_KEY", "Idempotency-Key header is required");
        }
        String cleanKey = idempotencyKey.trim();

        Merchant merchant = merchantRepository.findByOwnerUserId(principal.userId())
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "MERCHANT_NOT_FOUND", "Merchant not found"));

        Optional<Refund> existing = refundRepository.findByMerchantIdAndIdempotencyKey(merchant.getId(), cleanKey);
        if (existing.isPresent()) {
            if (!existing.get().getTransactionId().equals(transactionId)) {
                throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_CONFLICT", "Idempotency-Key already used for another refund");
            }
            return existing.get();
        }

        PaymentTransaction tx = transactionRepository.findByIdForUpdate(transactionId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "TRANSACTION_NOT_FOUND", "Transaction not found"));

        if (!tx.getMerchantId().equals(merchant.getId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Cannot refund another merchant's transaction");
        }
        if (tx.getStatus() != TransactionStatus.SUCCEEDED && tx.getStatus() != TransactionStatus.PARTIALLY_REFUNDED) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_REFUND_STATE", "Transaction cannot be refunded in status " + tx.getStatus());
        }

        long remaining = tx.getAmountMinor() - tx.getRefundedMinor();
        if (request.amountMinor() <= 0 || request.amountMinor() > remaining) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REFUND_AMOUNT", "Refund amount must be between 1 and " + remaining);
        }

        String reason = (request.reason() == null || request.reason().isBlank()) ? "Merchant refund" : request.reason().trim();
        PaymentProviderAdapter providerAdapter = providerRegistry.resolve(tx.getProviderCode());
        ProviderExecutionResult providerResult = providerAdapter.executeRefund(
                tx.getId(),
                request.amountMinor(),
                tx.getCurrency(),
                reason
        );
        if (providerResult.outcome() != ProviderExecutionResult.Outcome.SUCCEEDED) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "REFUND_PROVIDER_FAILED", providerResult.message());
        }

        Account merchantAccount = ledgerService.getAccount(OwnerType.MERCHANT, merchant.getId(), AccountKind.SETTLEMENT, tx.getCurrency());
        Account customerAccount = ledgerService.getAccount(OwnerType.CUSTOMER, tx.getCustomerUserId(), AccountKind.AVAILABLE, tx.getCurrency());

        UUID refundId = UUID.randomUUID();
        String refCode = "RFD-" + refundId.toString().substring(0, 8).toUpperCase(Locale.ROOT);
        LedgerTransaction ledgerTx = ledgerService.postBalancedTransfer(
                merchantAccount.getId(),
                customerAccount.getId(),
                request.amountMinor(),
                tx.getCurrency(),
                LedgerTransactionType.REFUND,
                "REFUND",
                refundId,
                "Refund " + refCode + " for " + tx.getReferenceCode()
        );

        tx.applyRefund(request.amountMinor());
        transactionRepository.save(tx);

        Refund saved = refundRepository.save(new Refund(
                refundId,
                refCode,
                tx.getId(),
                merchant.getId(),
                request.amountMinor(),
                tx.getCurrency(),
                reason,
                cleanKey,
                "SUCCEEDED",
                ledgerTx.getId(),
                Instant.now()
        ));

        webhookService.dispatchSimulatedEvent(
                merchant.getId(),
                "refund.succeeded",
                String.format("{\"refundId\":\"%s\",\"referenceCode\":\"%s\",\"transactionId\":\"%s\",\"amountMinor\":%d,\"currency\":\"%s\"}",
                        saved.getId(), saved.getReferenceCode(), tx.getId(), saved.getAmountMinor(), saved.getCurrency())
        );

        auditService.record(principal.userId(), principal.role().name(), "REFUND_SUCCEEDED",
                "REFUND", refCode, "SUCCESS",
                "Posted compensating refund " + ledgerTx.getReferenceCode() + " for " + request.amountMinor() + " " + tx.getCurrency());

        return saved;
    }

    @Transactional(readOnly = true)
    public List<Refund> listForTransaction(UUID transactionId) {
        return refundRepository.findByTransactionIdOrderByCreatedAtDesc(transactionId);
    }
}
