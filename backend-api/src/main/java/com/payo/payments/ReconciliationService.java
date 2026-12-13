package com.payo.payments;

import com.payo.audit.AuditService;
import com.payo.auth.AuthenticatedUser;
import com.payo.ledger.LedgerService;
import com.payo.providers.PaymentProviderAdapter;
import com.payo.providers.ProviderExecutionResult;
import com.payo.providers.ProviderRegistry;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Reconciles PENDING_RECONCILIATION transactions against their originating sandbox provider adapter
 * and records an auditable zero-sum ledger verification run.
 */
@Service
public class ReconciliationService {

    private final PaymentTransactionRepository transactionRepository;
    private final PaymentRequestRepository requestRepository;
    private final ProviderReconciliationRunRepository runRepository;
    private final ProviderRegistry providerRegistry;
    private final PaymentService paymentService;
    private final LedgerService ledgerService;
    private final AuditService auditService;

    public ReconciliationService(
            PaymentTransactionRepository transactionRepository,
            PaymentRequestRepository requestRepository,
            ProviderReconciliationRunRepository runRepository,
            ProviderRegistry providerRegistry,
            PaymentService paymentService,
            LedgerService ledgerService,
            AuditService auditService
    ) {
        this.transactionRepository = transactionRepository;
        this.requestRepository = requestRepository;
        this.runRepository = runRepository;
        this.providerRegistry = providerRegistry;
        this.paymentService = paymentService;
        this.ledgerService = ledgerService;
        this.auditService = auditService;
    }

    @Transactional
    public ProviderReconciliationRun runReconciliation(AuthenticatedUser principal) {
        List<PaymentTransaction> pending = transactionRepository.findByStatusOrderByCreatedAtAsc(TransactionStatus.PENDING_RECONCILIATION);
        int reconciled = 0;

        for (PaymentTransaction tx : pending) {
            PaymentProviderAdapter adapter = providerRegistry.resolve(tx.getProviderCode());
            String desc = requestRepository.findById(tx.getPaymentRequestId())
                    .map(PaymentRequest::getDescription)
                    .orElse("");
            ProviderExecutionResult status = adapter.queryStatus(tx.getProviderReference(), desc);
            if (status.outcome() == ProviderExecutionResult.Outcome.SUCCEEDED) {
                paymentService.reconcilePending(principal, tx.getId(), new PaymentDtos.ReconcileRequest(true, status.message()));
                reconciled++;
            } else if (status.outcome() == ProviderExecutionResult.Outcome.FAILED) {
                paymentService.reconcilePending(principal, tx.getId(), new PaymentDtos.ReconcileRequest(false, status.message()));
                reconciled++;
            }
        }

        boolean balanced = ledgerService.isLedgerBalanced();
        String summary = String.format("Checked %d pending transactions; reconciled %d; ledgerBalanced=%s",
                pending.size(), reconciled, balanced);

        ProviderReconciliationRun run = runRepository.save(new ProviderReconciliationRun(
                UUID.randomUUID(),
                "ALL_SANDBOX_PROVIDERS",
                pending.size(),
                reconciled,
                balanced,
                summary,
                Instant.now()
        ));

        auditService.record(
                principal != null ? principal.userId() : null,
                principal != null ? principal.role().name() : "SYSTEM",
                "RECONCILIATION_RUN_COMPLETED",
                "RECONCILIATION",
                run.getId().toString(),
                balanced ? "SUCCESS" : "ALERT",
                summary
        );

        return run;
    }

    @Transactional(readOnly = true)
    public List<ProviderReconciliationRun> listRecentRuns() {
        return runRepository.findTop20ByOrderByCreatedAtDesc();
    }
}
