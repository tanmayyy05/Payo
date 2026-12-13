package com.payo.payments;

import com.payo.auth.AuthenticatedUser;
import com.payo.providers.ProviderRegistry;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class PaymentController {

    private final PaymentService paymentService;
    private final ProviderRegistry providerRegistry;

    public PaymentController(PaymentService paymentService, ProviderRegistry providerRegistry) {
        this.paymentService = paymentService;
        this.providerRegistry = providerRegistry;
    }

    @GetMapping("/providers")
    @PreAuthorize("isAuthenticated()")
    public List<String> listProviders() {
        return providerRegistry.listAvailableCodes();
    }

    @PostMapping("/merchant/payment-requests")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('MERCHANT')")
    public PaymentDtos.PaymentRequestView createRequest(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody PaymentDtos.CreatePaymentRequest request
    ) {
        return paymentService.createPaymentRequest(principal, request);
    }

    @GetMapping("/merchant/payment-requests")
    @PreAuthorize("hasRole('MERCHANT')")
    public List<PaymentDtos.PaymentRequestView> listMerchantRequests(
            @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return paymentService.listMerchantRequests(principal);
    }

    @GetMapping("/payment-requests/pending")
    @PreAuthorize("hasRole('CUSTOMER')")
    public List<PaymentDtos.PaymentRequestView> listPendingForCustomer() {
        return paymentService.listPendingForCustomer();
    }

    @GetMapping("/payment-requests/{id}")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'MERCHANT', 'ADMIN')")
    public PaymentDtos.PaymentRequestView getRequest(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable UUID id
    ) {
        return paymentService.getRequest(principal, id);
    }

    @PostMapping("/payment-requests/{id}/approve")
    @PreAuthorize("hasRole('CUSTOMER')")
    public PaymentDtos.TransactionView approveRequest(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable UUID id,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody PaymentDtos.ApprovePaymentRequest request
    ) {
        return paymentService.approveAndExecute(principal, id, idempotencyKey, request);
    }

    @PostMapping("/payment-requests/{id}/decline")
    @PreAuthorize("hasRole('CUSTOMER')")
    public PaymentDtos.PaymentRequestView declineRequest(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable UUID id,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody(required = false) PaymentDtos.DeclinePaymentRequest request
    ) {
        return paymentService.declineRequest(principal, id, idempotencyKey, request);
    }

    @PostMapping("/payment-requests/{id}/cancel")
    @PreAuthorize("hasRole('MERCHANT')")
    public PaymentDtos.PaymentRequestView cancelRequest(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable UUID id
    ) {
        return paymentService.cancelRequest(principal, id);
    }

    @GetMapping("/transactions/{id}")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'MERCHANT', 'ADMIN')")
    public PaymentDtos.TransactionView getTransaction(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable UUID id
    ) {
        return paymentService.getTransaction(principal, id);
    }
}
