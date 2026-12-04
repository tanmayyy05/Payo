package com.payo.auth;

import com.payo.audit.AuditService;
import com.payo.config.ApiException;
import com.payo.config.PayoProperties;
import com.payo.ledger.AccountKind;
import com.payo.ledger.LedgerService;
import com.payo.ledger.OwnerType;
import com.payo.merchants.Kiosk;
import com.payo.merchants.KioskRepository;
import com.payo.merchants.Merchant;
import com.payo.merchants.MerchantRepository;
import com.payo.users.UserAccount;
import com.payo.users.UserAccountRepository;
import com.payo.users.UserRole;
import com.payo.users.UserStatus;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

@Service
public class AuthService {

    private final UserAccountRepository userRepository;
    private final MerchantRepository merchantRepository;
    private final KioskRepository kioskRepository;
    private final LedgerService ledgerService;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuditService auditService;
    private final PayoProperties properties;

    public AuthService(
            UserAccountRepository userRepository,
            MerchantRepository merchantRepository,
            KioskRepository kioskRepository,
            LedgerService ledgerService,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            AuditService auditService,
            PayoProperties properties
    ) {
        this.userRepository = userRepository;
        this.merchantRepository = merchantRepository;
        this.kioskRepository = kioskRepository;
        this.ledgerService = ledgerService;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.auditService = auditService;
        this.properties = properties;
    }

    @Transactional
    public AuthDtos.AuthResponse register(AuthDtos.RegisterRequest request) {
        if (request.role() == UserRole.ADMIN) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ADMIN_SELF_REGISTER_FORBIDDEN", "Administrator accounts cannot self-register");
        }
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailNormalized(normalizedEmail)) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_ALREADY_REGISTERED", "An account with this email already exists");
        }
        String cleanPhone = (request.phone() == null || request.phone().isBlank()) ? null : request.phone().trim();
        if (cleanPhone != null && userRepository.existsByPhone(cleanPhone)) {
            throw new ApiException(HttpStatus.CONFLICT, "PHONE_ALREADY_REGISTERED", "An account with this phone already exists");
        }
        if (request.role() == UserRole.MERCHANT && (request.businessName() == null || request.businessName().isBlank())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "BUSINESS_NAME_REQUIRED", "Merchant registration requires a businessName");
        }

        Instant now = Instant.now();
        UUID userId = UUID.randomUUID();
        String publicId = "PAYO-" + userId.toString().substring(0, 8).toUpperCase(Locale.ROOT);
        String pinHash = (request.pin() != null && !request.pin().isBlank())
                ? passwordEncoder.encode(request.pin())
                : null;

        UserAccount user = userRepository.save(new UserAccount(
                userId,
                publicId,
                request.fullName().trim(),
                normalizedEmail,
                cleanPhone,
                passwordEncoder.encode(request.password()),
                pinHash,
                request.role(),
                UserStatus.ACTIVE,
                properties.getCountry(),
                "SANDBOX_UNVERIFIED",
                now,
                now
        ));

        UUID merchantId = null;
        String currency = properties.getDefaultCurrency();
        if (request.role() == UserRole.CUSTOMER) {
            ledgerService.ensureAccount(OwnerType.CUSTOMER, userId, AccountKind.AVAILABLE, currency, false);
        } else if (request.role() == UserRole.MERCHANT) {
            UUID mId = UUID.randomUUID();
            Merchant merchant = merchantRepository.save(new Merchant(
                    mId,
                    "MER-" + mId.toString().substring(0, 8).toUpperCase(Locale.ROOT),
                    userId,
                    request.businessName().trim(),
                    request.businessName().trim(),
                    "RETAIL",
                    "SANDBOX_PENDING",
                    "ACTIVE",
                    now,
                    now
            ));
            merchantId = merchant.getId();
            kioskRepository.save(new Kiosk(
                    UUID.randomUUID(),
                    merchantId,
                    "Primary Counter Kiosk",
                    "KSK-" + merchantId.toString().substring(0, 6).toUpperCase(Locale.ROOT),
                    "ACTIVE",
                    now,
                    now
            ));
            ledgerService.ensureAccount(OwnerType.MERCHANT, merchantId, AccountKind.SETTLEMENT, currency, false);
        }

        auditService.record(
                userId,
                user.getRole().name(),
                "USER_REGISTERED",
                "USER",
                user.getPublicId(),
                "SUCCESS",
                "Registered sandbox " + user.getRole().name() + " account"
        );

        String token = jwtService.issueToken(user);
        return new AuthDtos.AuthResponse(
                token,
                "Bearer",
                properties.getJwt().getExpirationSeconds(),
                toSummary(user, merchantId)
        );
    }

    @Transactional
    public AuthDtos.AuthResponse login(AuthDtos.LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        UserAccount user = userRepository.findByEmailNormalized(normalizedEmail)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid email or password"));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            auditService.record(user.getId(), user.getRole().name(), "LOGIN_FAILED", "USER", user.getPublicId(), "FAILED", "Invalid password");
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid email or password");
        }
        if (user.getStatus() != UserStatus.ACTIVE) {
            auditService.record(user.getId(), user.getRole().name(), "LOGIN_BLOCKED", "USER", user.getPublicId(), "DENIED", "Account suspended");
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_SUSPENDED", "Account is suspended");
        }

        UUID merchantId = user.getRole() == UserRole.MERCHANT
                ? merchantRepository.findByOwnerUserId(user.getId()).map(Merchant::getId).orElse(null)
                : null;

        auditService.record(user.getId(), user.getRole().name(), "LOGIN_SUCCEEDED", "USER", user.getPublicId(), "SUCCESS", "Authenticated session issued");
        String token = jwtService.issueToken(user);
        return new AuthDtos.AuthResponse(
                token,
                "Bearer",
                properties.getJwt().getExpirationSeconds(),
                toSummary(user, merchantId)
        );
    }

    @Transactional(readOnly = true)
    public AuthDtos.UserSummary me(AuthenticatedUser principal) {
        UserAccount user = userRepository.findById(principal.userId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found"));
        UUID merchantId = user.getRole() == UserRole.MERCHANT
                ? merchantRepository.findByOwnerUserId(user.getId()).map(Merchant::getId).orElse(null)
                : null;
        return toSummary(user, merchantId);
    }

    private AuthDtos.UserSummary toSummary(UserAccount user, UUID merchantId) {
        return new AuthDtos.UserSummary(
                user.getId(),
                user.getPublicId(),
                user.getFullName(),
                user.getEmailNormalized(),
                user.getRole(),
                user.getStatus().name(),
                user.getCountryCode(),
                user.getKycStatus(),
                merchantId
        );
    }
}
