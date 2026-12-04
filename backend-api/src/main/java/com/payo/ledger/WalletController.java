package com.payo.ledger;

import com.payo.audit.AuditService;
import com.payo.auth.AuthenticatedUser;
import com.payo.config.PayoProperties;
import com.payo.payments.PaymentDtos;
import com.payo.payments.PaymentService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/wallet")
@PreAuthorize("hasRole('CUSTOMER')")
public class WalletController {

    private final LedgerService ledgerService;
    private final PaymentService paymentService;
    private final AuditService auditService;
    private final PayoProperties properties;

    public WalletController(
            LedgerService ledgerService,
            PaymentService paymentService,
            AuditService auditService,
            PayoProperties properties
    ) {
        this.ledgerService = ledgerService;
        this.paymentService = paymentService;
        this.auditService = auditService;
        this.properties = properties;
    }

    public record WalletSummary(
            UUID accountId,
            long balanceMinor,
            String currency,
            String status,
            boolean simulated
    ) {}

    public record SandboxTopupRequest(
            @NotNull @Min(100) @Max(5_000_000) Long amountMinor
    ) {}

    @GetMapping
    public WalletSummary getWallet(@AuthenticationPrincipal AuthenticatedUser principal) {
        Account acc = ledgerService.ensureAccount(
                OwnerType.CUSTOMER,
                principal.userId(),
                AccountKind.AVAILABLE,
                properties.getDefaultCurrency(),
                false
        );
        return new WalletSummary(acc.getId(), acc.getBalanceMinor(), acc.getCurrency(), acc.getStatus().name(), true);
    }

    @PostMapping("/sandbox-topup")
    public WalletSummary sandboxTopup(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody SandboxTopupRequest request
    ) {
        String currency = properties.getDefaultCurrency();
        Account faucet = ledgerService.ensureAccount(
                OwnerType.SYSTEM,
                LedgerService.SANDBOX_FAUCET_OWNER_ID,
                AccountKind.SANDBOX_FAUCET,
                currency,
                true
        );
        Account customerAccount = ledgerService.ensureAccount(
                OwnerType.CUSTOMER,
                principal.userId(),
                AccountKind.AVAILABLE,
                currency,
                false
        );
        ledgerService.postBalancedTransfer(
                faucet.getId(),
                customerAccount.getId(),
                request.amountMinor(),
                currency,
                LedgerTransactionType.SANDBOX_TOPUP,
                "SANDBOX_TOPUP",
                principal.userId(),
                "Sandbox faucet test credit"
        );
        auditService.record(principal.userId(), principal.role().name(), "SANDBOX_WALLET_TOPUP",
                "ACCOUNT", customerAccount.getId().toString(), "SUCCESS",
                "Credited simulated test funds: " + request.amountMinor() + " " + currency);

        Account updated = ledgerService.getAccount(OwnerType.CUSTOMER, principal.userId(), AccountKind.AVAILABLE, currency);
        return new WalletSummary(updated.getId(), updated.getBalanceMinor(), updated.getCurrency(), updated.getStatus().name(), true);
    }

    @GetMapping("/transactions")
    public Page<PaymentDtos.TransactionView> getTransactions(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return paymentService.listCustomerTransactions(principal.userId(), PageRequest.of(page, Math.min(size, 100)));
    }
}
