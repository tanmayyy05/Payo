package com.payo.merchants;

import com.payo.audit.AuditService;
import com.payo.auth.AuthenticatedUser;
import com.payo.config.ApiException;
import com.payo.config.PayoProperties;
import com.payo.ledger.Account;
import com.payo.ledger.AccountKind;
import com.payo.ledger.LedgerService;
import com.payo.ledger.OwnerType;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class MerchantService {

    private final MerchantRepository merchantRepository;
    private final KioskRepository kioskRepository;
    private final LedgerService ledgerService;
    private final AuditService auditService;
    private final PayoProperties properties;

    public MerchantService(
            MerchantRepository merchantRepository,
            KioskRepository kioskRepository,
            LedgerService ledgerService,
            AuditService auditService,
            PayoProperties properties
    ) {
        this.merchantRepository = merchantRepository;
        this.kioskRepository = kioskRepository;
        this.ledgerService = ledgerService;
        this.auditService = auditService;
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public Merchant requireOwnedMerchant(AuthenticatedUser principal) {
        return merchantRepository.findByOwnerUserId(principal.userId())
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "MERCHANT_NOT_FOUND", "Merchant profile not found"));
    }

    @Transactional
    public MerchantDtos.MerchantProfileResponse getProfile(AuthenticatedUser principal) {
        Merchant merchant = requireOwnedMerchant(principal);
        Account settlement = ledgerService.ensureAccount(
                OwnerType.MERCHANT,
                merchant.getId(),
                AccountKind.SETTLEMENT,
                properties.getDefaultCurrency(),
                false
        );
        List<Kiosk> kiosks = kioskRepository.findByMerchantIdOrderByCreatedAtDesc(merchant.getId());
        return new MerchantDtos.MerchantProfileResponse(
                merchant.getId(),
                merchant.getPublicId(),
                merchant.getBusinessName(),
                merchant.getKybStatus(),
                merchant.getStatus(),
                settlement.getBalanceMinor(),
                settlement.getCurrency(),
                kiosks
        );
    }

    @Transactional
    public Kiosk registerKiosk(AuthenticatedUser principal, MerchantDtos.CreateKioskRequest req) {
        Merchant merchant = requireOwnedMerchant(principal);
        Instant now = Instant.now();
        UUID id = UUID.randomUUID();
        Kiosk saved = kioskRepository.save(new Kiosk(
                id,
                merchant.getId(),
                req.deviceLabel().trim(),
                "KSK-" + id.toString().substring(0, 8).toUpperCase(Locale.ROOT),
                "ACTIVE",
                now,
                now
        ));
        auditService.record(principal.userId(), principal.role().name(), "KIOSK_REGISTERED",
                "KIOSK", saved.getDeviceCode(), "SUCCESS", "Registered kiosk " + saved.getDeviceLabel());
        return saved;
    }
}
