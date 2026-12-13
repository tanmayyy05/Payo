package com.payo.admin;

import com.payo.audit.AuditEvent;
import com.payo.audit.AuditService;
import com.payo.auth.AuthenticatedUser;
import com.payo.config.ApiException;
import com.payo.config.PayoProperties;
import com.payo.ledger.LedgerService;
import com.payo.merchants.Merchant;
import com.payo.merchants.MerchantRepository;
import com.payo.payments.PaymentDtos;
import com.payo.payments.PaymentService;
import com.payo.payments.PaymentTransaction;
import com.payo.payments.PaymentTransactionRepository;
import com.payo.payments.ProviderReconciliationRun;
import com.payo.payments.ReconciliationService;
import com.payo.users.UserAccount;
import com.payo.users.UserAccountRepository;
import com.payo.users.UserStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

    private final UserAccountRepository userRepository;
    private final MerchantRepository merchantRepository;
    private final PaymentTransactionRepository transactionRepository;
    private final LedgerService ledgerService;
    private final PaymentService paymentService;
    private final ReconciliationService reconciliationService;
    private final AuditService auditService;
    private final PayoProperties properties;

    public AdminController(
            UserAccountRepository userRepository,
            MerchantRepository merchantRepository,
            PaymentTransactionRepository transactionRepository,
            LedgerService ledgerService,
            PaymentService paymentService,
            ReconciliationService reconciliationService,
            AuditService auditService,
            PayoProperties properties
    ) {
        this.userRepository = userRepository;
        this.merchantRepository = merchantRepository;
        this.transactionRepository = transactionRepository;
        this.ledgerService = ledgerService;
        this.paymentService = paymentService;
        this.reconciliationService = reconciliationService;
        this.auditService = auditService;
        this.properties = properties;
    }

    public record AdminUserRow(
            UUID id,
            String publicId,
            String fullName,
            String email,
            String role,
            String status,
            String kycStatus,
            Instant createdAt
    ) {}

    public record AdminOverviewResponse(
            boolean liveModeEnabled,
            boolean ledgerBalanced,
            long totalUsers,
            long totalMerchants,
            long totalTransactions,
            List<AdminUserRow> users,
            List<Merchant> merchants,
            List<PaymentTransaction> recentTransactions
    ) {}

    public record UpdateUserStatusRequest(@NotNull UserStatus status) {}

    @GetMapping("/overview")
    @Transactional(readOnly = true)
    public AdminOverviewResponse overview() {
        List<AdminUserRow> users = userRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(u -> new AdminUserRow(
                        u.getId(),
                        u.getPublicId(),
                        u.getFullName(),
                        u.getEmailNormalized(),
                        u.getRole().name(),
                        u.getStatus().name(),
                        u.getKycStatus(),
                        u.getCreatedAt()
                ))
                .toList();
        List<Merchant> merchants = merchantRepository.findAllByOrderByCreatedAtDesc();
        List<PaymentTransaction> txs = transactionRepository.findAllByOrderByCreatedAtDesc();

        return new AdminOverviewResponse(
                properties.isLiveModeEnabled(),
                ledgerService.isLedgerBalanced(),
                users.size(),
                merchants.size(),
                txs.size(),
                users,
                merchants,
                txs.stream().limit(50).toList()
        );
    }

    @GetMapping("/audit-events")
    public Page<AuditEvent> listAuditEvents(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "30") int size
    ) {
        return auditService.listRecent(PageRequest.of(page, Math.min(size, 100)));
    }

    @PatchMapping("/users/{id}/status")
    @Transactional
    public AdminUserRow updateUserStatus(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateUserStatusRequest request
    ) {
        UserAccount target = userRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found"));
        if (target.getId().equals(principal.userId()) && request.status() == UserStatus.SUSPENDED) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SELF_SUSPEND_FORBIDDEN", "Admin cannot suspend own account");
        }
        target.setStatus(request.status());
        userRepository.save(target);

        auditService.record(principal.userId(), principal.role().name(), "ADMIN_USER_STATUS_UPDATED",
                "USER", target.getPublicId(), "SUCCESS", "Set user status to " + request.status());

        return new AdminUserRow(
                target.getId(),
                target.getPublicId(),
                target.getFullName(),
                target.getEmailNormalized(),
                target.getRole().name(),
                target.getStatus().name(),
                target.getKycStatus(),
                target.getCreatedAt()
        );
    }

    @PostMapping("/transactions/{id}/reconcile")
    public PaymentDtos.TransactionView reconcileTransaction(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable UUID id,
            @Valid @RequestBody PaymentDtos.ReconcileRequest request
    ) {
        return paymentService.reconcilePending(principal, id, request);
    }

    @PostMapping("/reconciliation/run")
    public ProviderReconciliationRun runReconciliation(@AuthenticationPrincipal AuthenticatedUser principal) {
        return reconciliationService.runReconciliation(principal);
    }

    @GetMapping("/reconciliation/runs")
    public List<ProviderReconciliationRun> listReconciliationRuns() {
        return reconciliationService.listRecentRuns();
    }
}
