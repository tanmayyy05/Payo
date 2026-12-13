package com.payo.disputes;

import com.payo.auth.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class DisputeController {

    private final DisputeService disputeService;

    public DisputeController(DisputeService disputeService) {
        this.disputeService = disputeService;
    }

    public record OpenDisputeBody(
            @NotNull UUID transactionId,
            @NotBlank @Size(min = 2, max = 50) String reasonCode,
            @NotBlank @Size(min = 4, max = 1000) String description
    ) {}

    public record MessageBody(@NotBlank @Size(min = 1, max = 1000) String message) {}

    public record ResolveBody(@NotNull Boolean refundCustomer, @Size(max = 1000) String resolutionNotes) {}

    @PostMapping("/disputes")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('CUSTOMER')")
    public DisputeService.DisputeDetail open(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody OpenDisputeBody body
    ) {
        return disputeService.openDispute(
                principal,
                new DisputeService.CreateDisputeRequest(body.transactionId(), body.reasonCode(), body.description())
        );
    }

    @GetMapping("/disputes")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'MERCHANT', 'ADMIN')")
    public List<Dispute> list(@AuthenticationPrincipal AuthenticatedUser principal) {
        return disputeService.listForCaller(principal);
    }

    @GetMapping("/disputes/{id}")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'MERCHANT', 'ADMIN')")
    public DisputeService.DisputeDetail detail(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable UUID id
    ) {
        return disputeService.getDetail(principal, id);
    }

    @PostMapping("/disputes/{id}/messages")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'MERCHANT', 'ADMIN')")
    public DisputeService.DisputeDetail addMessage(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable UUID id,
            @Valid @RequestBody MessageBody body
    ) {
        return disputeService.addMessage(principal, id, new DisputeService.AddMessageRequest(body.message()));
    }

    @PostMapping("/admin/disputes/{id}/resolve")
    @PreAuthorize("hasRole('ADMIN')")
    public DisputeService.DisputeDetail resolve(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable UUID id,
            @Valid @RequestBody ResolveBody body
    ) {
        return disputeService.resolve(
                principal,
                id,
                new DisputeService.ResolveDisputeRequest(body.refundCustomer(), body.resolutionNotes())
        );
    }
}
