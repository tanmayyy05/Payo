package com.payo.seed;

import com.payo.audit.AuditService;
import com.payo.config.PayoProperties;
import com.payo.ledger.Account;
import com.payo.ledger.AccountKind;
import com.payo.ledger.LedgerService;
import com.payo.ledger.LedgerTransactionType;
import com.payo.ledger.OwnerType;
import com.payo.merchants.Kiosk;
import com.payo.merchants.KioskRepository;
import com.payo.merchants.Merchant;
import com.payo.merchants.MerchantRepository;
import com.payo.users.UserAccount;
import com.payo.users.UserAccountRepository;
import com.payo.users.UserRole;
import com.payo.users.UserStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * Seeds isolated sandbox demo accounts (Customer, Merchant + Kiosk, Admin) when payo.seed.enabled=true.
 */
@Component
public class SandboxDataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(SandboxDataSeeder.class);

    private final UserAccountRepository userRepository;
    private final MerchantRepository merchantRepository;
    private final KioskRepository kioskRepository;
    private final LedgerService ledgerService;
    private final AuditService auditService;
    private final PasswordEncoder passwordEncoder;
    private final PayoProperties properties;

    public SandboxDataSeeder(
            UserAccountRepository userRepository,
            MerchantRepository merchantRepository,
            KioskRepository kioskRepository,
            LedgerService ledgerService,
            AuditService auditService,
            PasswordEncoder passwordEncoder,
            PayoProperties properties
    ) {
        this.userRepository = userRepository;
        this.merchantRepository = merchantRepository;
        this.kioskRepository = kioskRepository;
        this.ledgerService = ledgerService;
        this.auditService = auditService;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (!properties.getSeed().isEnabled() || userRepository.count() > 0) {
            return;
        }

        Instant now = Instant.now();
        String currency = properties.getDefaultCurrency();

        Account faucet = ledgerService.ensureAccount(
                OwnerType.SYSTEM,
                LedgerService.SANDBOX_FAUCET_OWNER_ID,
                AccountKind.SANDBOX_FAUCET,
                currency,
                true
        );

        UUID customerId = UUID.randomUUID();
        userRepository.save(new UserAccount(
                customerId,
                "PAYO-CUST0001",
                "Aarav Demo Customer",
                "customer@payo.sandbox",
                "+919000000001",
                passwordEncoder.encode("PayoDemo@123"),
                passwordEncoder.encode("1234"),
                UserRole.CUSTOMER,
                UserStatus.ACTIVE,
                "IN",
                "SANDBOX_VERIFIED",
                now,
                now
        ));
        Account customerAccount = ledgerService.ensureAccount(OwnerType.CUSTOMER, customerId, AccountKind.AVAILABLE, currency, false);
        ledgerService.postBalancedTransfer(
                faucet.getId(),
                customerAccount.getId(),
                250_000L, // INR 2,500.00 in paise
                currency,
                LedgerTransactionType.SANDBOX_TOPUP,
                "SANDBOX_SEED",
                customerId,
                "Initial sandbox demo customer balance"
        );

        UUID merchantUserId = UUID.randomUUID();
        userRepository.save(new UserAccount(
                merchantUserId,
                "PAYO-MERC0001",
                "Cafe Demo Owner",
                "merchant@payo.sandbox",
                "+919000000002",
                passwordEncoder.encode("PayoDemo@123"),
                null,
                UserRole.MERCHANT,
                UserStatus.ACTIVE,
                "IN",
                "SANDBOX_VERIFIED",
                now,
                now
        ));
        UUID merchantId = UUID.randomUUID();
        merchantRepository.save(new Merchant(
                merchantId,
                "MER-CAFEDEMO",
                merchantUserId,
                "Cafe Demo",
                "Cafe Demo Hospitality Pvt Ltd (Sandbox)",
                "FOOD_BEVERAGE",
                "SANDBOX_VERIFIED",
                "ACTIVE",
                now,
                now
        ));
        kioskRepository.save(new Kiosk(
                UUID.randomUUID(),
                merchantId,
                "Counter 1 Kiosk",
                "KSK-CAFE01",
                "ACTIVE",
                now,
                now
        ));
        ledgerService.ensureAccount(OwnerType.MERCHANT, merchantId, AccountKind.SETTLEMENT, currency, false);

        UUID adminId = UUID.randomUUID();
        userRepository.save(new UserAccount(
                adminId,
                "PAYO-ADMN0001",
                "Payo Ops Admin",
                "admin@payo.sandbox",
                "+919000000003",
                passwordEncoder.encode("PayoAdmin@123"),
                null,
                UserRole.ADMIN,
                UserStatus.ACTIVE,
                "IN",
                "INTERNAL",
                now,
                now
        ));

        auditService.record(null, "SYSTEM", "SANDBOX_DATA_SEEDED", "SYSTEM", "SEED", "SUCCESS",
                "Seeded sandbox demo customer, merchant, kiosk, and admin accounts");
        log.info("Seeded Payo sandbox demo accounts (customer@payo.sandbox, merchant@payo.sandbox, admin@payo.sandbox)");
    }
}
