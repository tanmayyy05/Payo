package com.payo.disputes;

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
import com.payo.refunds.Refund;
import com.payo.refunds.RefundRepository;
import com.payo.users.UserRole;
import com.payo.webhooks.WebhookService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class DisputeService {

    private final DisputeRepository disputeRepository;
    private final DisputeMessageRepository messageRepository;
    private final PaymentTransactionRepository transactionRepository;
    private final MerchantRepository merchantRepository;
    private final LedgerService ledgerService;
    private final RefundRepository refundRepository;
    private final WebhookService webhookService;
    private final AuditService auditService;

    public DisputeService(
            DisputeRepository disputeRepository,
            DisputeMessageRepository messageRepository,
            PaymentTransactionRepository transactionRepository,
            MerchantRepository merchantRepository,
            LedgerService ledgerService,
            RefundRepository refundRepository,
            WebhookService webhookService,
            AuditService auditService
    ) {
        this.disputeRepository = disputeRepository;
        this.messageRepository = messageRepository;
        this.transactionRepository = transactionRepository;
        this.merchantRepository = merchantRepository;
        this.ledgerService = ledgerService;
        this.refundRepository = refundRepository;
        this.webhookService = webhookService;
        this.auditService = auditService;
    }

    public record CreateDisputeRequest(UUID transactionId, String reasonCode, String description) {}

    public record AddMessageRequest(String message) {}

    public record ResolveDisputeRequest(boolean refundCustomer, String resolutionNotes) {}

    public record DisputeDetail(Dispute dispute, List<DisputeMessage> messages) {}

    @Transactional
    public DisputeDetail openDispute(AuthenticatedUser principal, CreateDisputeRequest cmd) {
        PaymentTransaction tx = transactionRepository.findById(cmd.transactionId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "TRANSACTION_NOT_FOUND", "Transaction not found"));
        if (!tx.getCustomerUserId().equals(principal.userId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Cannot open dispute on another user's transaction");
        }
        if (tx.getStatus() != TransactionStatus.SUCCEEDED && tx.getStatus() != TransactionStatus.PARTIALLY_REFUNDED) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_DISPUTE_STATE", "Only settled transactions can be disputed");
        }
        long disputableAmount = tx.getAmountMinor() - tx.getRefundedMinor();
        if (disputableAmount <= 0) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_REFUNDED", "Transaction is already fully refunded");
        }
        if (disputeRepository.existsByTransactionIdAndStatusIn(
                tx.getId(), List.of(DisputeStatus.OPEN, DisputeStatus.MERCHANT_RESPONDED, DisputeStatus.UNDER_REVIEW))) {
            throw new ApiException(HttpStatus.CONFLICT, "DISPUTE_ALREADY_OPEN", "An active dispute already exists for this transaction");
        }

        Instant now = Instant.now();
        UUID id = UUID.randomUUID();
        String ref = "DSP-" + id.toString().substring(0, 8).toUpperCase(Locale.ROOT);
        Dispute saved = disputeRepository.save(new Dispute(
                id,
                ref,
                tx.getId(),
                principal.userId(),
                tx.getMerchantId(),
                cmd.reasonCode().trim().toUpperCase(Locale.ROOT),
                cmd.description().trim(),
                disputableAmount,
                tx.getCurrency(),
                DisputeStatus.OPEN,
                null,
                now,
                now,
                null
        ));

        DisputeMessage initialMsg = messageRepository.save(new DisputeMessage(
                UUID.randomUUID(),
                saved.getId(),
                principal.userId(),
                principal.role().name(),
                cmd.description().trim(),
                now
        ));

        webhookService.dispatchSimulatedEvent(
                tx.getMerchantId(),
                "dispute.opened",
                String.format("{\"disputeId\":\"%s\",\"referenceCode\":\"%s\",\"transactionId\":\"%s\",\"amountMinor\":%d}",
                        saved.getId(), saved.getReferenceCode(), tx.getId(), saved.getAmountMinor())
        );

        auditService.record(principal.userId(), principal.role().name(), "DISPUTE_OPENED",
                "DISPUTE", ref, "OPEN", "Opened dispute on transaction " + tx.getReferenceCode());

        return new DisputeDetail(saved, List.of(initialMsg));
    }

    @Transactional(readOnly = true)
    public List<Dispute> listForCaller(AuthenticatedUser principal) {
        if (principal.role() == UserRole.ADMIN) {
            return disputeRepository.findAllByOrderByCreatedAtDesc();
        }
        if (principal.role() == UserRole.MERCHANT) {
            Merchant merchant = merchantRepository.findByOwnerUserId(principal.userId())
                    .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "MERCHANT_NOT_FOUND", "Merchant not found"));
            return disputeRepository.findByMerchantIdOrderByCreatedAtDesc(merchant.getId());
        }
        return disputeRepository.findByCustomerUserIdOrderByCreatedAtDesc(principal.userId());
    }

    @Transactional(readOnly = true)
    public DisputeDetail getDetail(AuthenticatedUser principal, UUID disputeId) {
        Dispute dispute = requireAuthorizedDispute(principal, disputeId);
        return new DisputeDetail(dispute, messageRepository.findByDisputeIdOrderByCreatedAtAsc(dispute.getId()));
    }

    @Transactional
    public DisputeDetail addMessage(AuthenticatedUser principal, UUID disputeId, AddMessageRequest cmd) {
        Dispute dispute = requireAuthorizedDispute(principal, disputeId);
        if (dispute.getStatus().isTerminal()) {
            throw new ApiException(HttpStatus.CONFLICT, "DISPUTE_CLOSED", "Cannot post messages to a resolved dispute");
        }
        Instant now = Instant.now();
        messageRepository.save(new DisputeMessage(
                UUID.randomUUID(),
                dispute.getId(),
                principal.userId(),
                principal.role().name(),
                cmd.message().trim(),
                now
        ));
        if (principal.role() == UserRole.MERCHANT && dispute.getStatus() == DisputeStatus.OPEN) {
            dispute.updateStatus(DisputeStatus.MERCHANT_RESPONDED, null);
            disputeRepository.save(dispute);
        }
        return new DisputeDetail(dispute, messageRepository.findByDisputeIdOrderByCreatedAtAsc(dispute.getId()));
    }

    @Transactional
    public DisputeDetail resolve(AuthenticatedUser principal, UUID disputeId, ResolveDisputeRequest cmd) {
        Dispute dispute = disputeRepository.findById(disputeId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "DISPUTE_NOT_FOUND", "Dispute not found"));
        if (dispute.getStatus().isTerminal()) {
            throw new ApiException(HttpStatus.CONFLICT, "DISPUTE_ALREADY_RESOLVED", "Dispute is already resolved");
        }

        String notes = (cmd.resolutionNotes() == null || cmd.resolutionNotes().isBlank())
                ? "Resolved by operations admin"
                : cmd.resolutionNotes().trim();

        if (cmd.refundCustomer()) {
            PaymentTransaction tx = transactionRepository.findByIdForUpdate(dispute.getTransactionId())
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "TRANSACTION_NOT_FOUND", "Transaction not found"));
            long remaining = tx.getAmountMinor() - tx.getRefundedMinor();
            long refundAmount = Math.min(dispute.getAmountMinor(), remaining);
            if (refundAmount > 0) {
                Account merchantAccount = ledgerService.getAccount(OwnerType.MERCHANT, tx.getMerchantId(), AccountKind.SETTLEMENT, tx.getCurrency());
                Account customerAccount = ledgerService.getAccount(OwnerType.CUSTOMER, tx.getCustomerUserId(), AccountKind.AVAILABLE, tx.getCurrency());

                UUID refundId = UUID.randomUUID();
                String refCode = "RFD-DSP-" + refundId.toString().substring(0, 6).toUpperCase(Locale.ROOT);
                LedgerTransaction ledgerTx = ledgerService.postBalancedTransfer(
                        merchantAccount.getId(),
                        customerAccount.getId(),
                        refundAmount,
                        tx.getCurrency(),
                        LedgerTransactionType.REVERSAL,
                        "DISPUTE_RESOLUTION",
                        dispute.getId(),
                        "Dispute resolution reversal " + dispute.getReferenceCode()
                );
                tx.applyRefund(refundAmount);
                transactionRepository.save(tx);

                refundRepository.save(new Refund(
                        refundId,
                        refCode,
                        tx.getId(),
                        tx.getMerchantId(),
                        refundAmount,
                        tx.getCurrency(),
                        "Dispute resolved in customer favor: " + notes,
                        "dispute-" + dispute.getId(),
                        "SUCCEEDED",
                        ledgerTx.getId(),
                        Instant.now()
                ));
            }
            dispute.updateStatus(DisputeStatus.RESOLVED_REFUNDED, notes);
        } else {
            dispute.updateStatus(DisputeStatus.RESOLVED_UPHELD, notes);
        }

        disputeRepository.save(dispute);
        auditService.record(principal.userId(), principal.role().name(), "DISPUTE_RESOLVED",
                "DISPUTE", dispute.getReferenceCode(), dispute.getStatus().name(), notes);

        return new DisputeDetail(dispute, messageRepository.findByDisputeIdOrderByCreatedAtAsc(dispute.getId()));
    }

    private Dispute requireAuthorizedDispute(AuthenticatedUser principal, UUID disputeId) {
        Dispute dispute = disputeRepository.findById(disputeId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "DISPUTE_NOT_FOUND", "Dispute not found"));
        if (principal.role() == UserRole.ADMIN) {
            return dispute;
        }
        if (principal.role() == UserRole.CUSTOMER && dispute.getCustomerUserId().equals(principal.userId())) {
            return dispute;
        }
        if (principal.role() == UserRole.MERCHANT) {
            Merchant merchant = merchantRepository.findByOwnerUserId(principal.userId()).orElse(null);
            if (merchant != null && merchant.getId().equals(dispute.getMerchantId())) {
                return dispute;
            }
        }
        throw new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "You do not have access to this dispute");
    }
}
