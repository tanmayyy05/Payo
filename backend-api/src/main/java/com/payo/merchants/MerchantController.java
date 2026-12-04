package com.payo.merchants;

import com.payo.auth.AuthenticatedUser;
import com.payo.payments.PaymentDtos;
import com.payo.payments.PaymentService;
import com.payo.refunds.Refund;
import com.payo.refunds.RefundService;
import com.payo.webhooks.WebhookDelivery;
import com.payo.webhooks.WebhookEndpoint;
import com.payo.webhooks.WebhookService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/merchant")
@PreAuthorize("hasRole('MERCHANT')")
public class MerchantController {

    private final MerchantService merchantService;
    private final PaymentService paymentService;
    private final RefundService refundService;
    private final WebhookService webhookService;

    public MerchantController(
            MerchantService merchantService,
            PaymentService paymentService,
            RefundService refundService,
            WebhookService webhookService
    ) {
        this.merchantService = merchantService;
        this.paymentService = paymentService;
        this.refundService = refundService;
        this.webhookService = webhookService;
    }

    public record IssueRefundRequest(
            @NotNull @Min(1) Long amountMinor,
            @Size(max = 255) String reason
    ) {}

    @GetMapping("/profile")
    public MerchantDtos.MerchantProfileResponse getProfile(@AuthenticationPrincipal AuthenticatedUser principal) {
        return merchantService.getProfile(principal);
    }

    @PostMapping("/kiosks")
    @ResponseStatus(HttpStatus.CREATED)
    public Kiosk createKiosk(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody MerchantDtos.CreateKioskRequest request
    ) {
        return merchantService.registerKiosk(principal, request);
    }

    @GetMapping("/transactions")
    public Page<PaymentDtos.TransactionView> listTransactions(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return paymentService.listMerchantTransactions(principal, PageRequest.of(page, Math.min(size, 100)));
    }

    @PostMapping("/transactions/{id}/refund")
    @ResponseStatus(HttpStatus.CREATED)
    public Refund issueRefund(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable UUID id,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody IssueRefundRequest request
    ) {
        return refundService.issueRefund(
                principal,
                id,
                idempotencyKey,
                new RefundService.RefundRequest(request.amountMinor(), request.reason())
        );
    }

    @PostMapping("/webhooks")
    @ResponseStatus(HttpStatus.CREATED)
    public MerchantDtos.WebhookEndpointView registerWebhook(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody MerchantDtos.RegisterWebhookRequest request
    ) {
        Merchant merchant = merchantService.requireOwnedMerchant(principal);
        WebhookEndpoint ep = webhookService.registerEndpoint(merchant.getId(), request.targetUrl());
        return toView(ep);
    }

    @GetMapping("/webhooks")
    public List<MerchantDtos.WebhookEndpointView> listWebhooks(@AuthenticationPrincipal AuthenticatedUser principal) {
        Merchant merchant = merchantService.requireOwnedMerchant(principal);
        return webhookService.listEndpoints(merchant.getId()).stream().map(this::toView).toList();
    }

    @GetMapping("/webhooks/deliveries")
    public List<WebhookDelivery> listWebhookDeliveries(@AuthenticationPrincipal AuthenticatedUser principal) {
        Merchant merchant = merchantService.requireOwnedMerchant(principal);
        return webhookService.listDeliveries(merchant.getId());
    }

    private MerchantDtos.WebhookEndpointView toView(WebhookEndpoint ep) {
        String s = ep.getSigningSecret();
        String masked = s.length() > 10 ? s.substring(0, 10) + "..." : "whsec_***";
        return new MerchantDtos.WebhookEndpointView(ep.getId(), ep.getTargetUrl(), masked, ep.getStatus(), ep.getCreatedAt());
    }
}
