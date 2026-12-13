package com.payo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.payo.ledger.LedgerService;
import com.payo.payments.PaymentRequest;
import com.payo.payments.PaymentRequestRepository;
import com.payo.users.UserAccount;
import com.payo.users.UserAccountRepository;
import com.payo.users.UserRole;
import com.payo.users.UserStatus;
import com.payo.webhooks.WebhookService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class PaymentFlowIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private LedgerService ledgerService;

    @Autowired
    private PaymentRequestRepository paymentRequestRepository;

    @Autowired
    private UserAccountRepository userAccountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private String adminToken;

    @BeforeEach
    void setup() throws Exception {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();

        if (userAccountRepository.findByEmailNormalized("ops-test@payo.sandbox").isEmpty()) {
            Instant now = Instant.now();
            userAccountRepository.save(new UserAccount(
                    UUID.randomUUID(),
                    "PAYO-ADMINTST",
                    "Test Admin",
                    "ops-test@payo.sandbox",
                    null,
                    passwordEncoder.encode("AdminPass@123"),
                    null,
                    UserRole.ADMIN,
                    UserStatus.ACTIVE,
                    "IN",
                    "INTERNAL",
                    now,
                    now
            ));
        }
        adminToken = login("ops-test@payo.sandbox", "AdminPass@123");
    }

    @Test
    void fullSandboxPaymentRefundAndWebhookFlow() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        String customerToken = registerCustomer("cust-" + suffix + "@payo.test", "1234");
        String merchantToken = registerMerchant("merch-" + suffix + "@payo.test", "Chai Point " + suffix);

        // Register webhook endpoint for merchant
        mockMvc.perform(post("/api/v1/merchant/webhooks")
                        .header("Authorization", "Bearer " + merchantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetUrl\":\"https://example.invalid/payo-webhook\"}"))
                .andExpect(status().isCreated());

        // Sandbox topup INR 500.00 (50000 paise)
        mockMvc.perform(post("/api/v1/wallet/sandbox-topup")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountMinor\":50000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balanceMinor").value(50000));

        // Merchant creates expiring bill for INR 180.00 (18000 paise)
        MvcResult prResult = mockMvc.perform(post("/api/v1/merchant/payment-requests")
                        .header("Authorization", "Bearer " + merchantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountMinor\":18000,\"currency\":\"INR\",\"description\":\"Masala Chai x2\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("AWAITING_APPROVAL"))
                .andReturn();

        String requestId = objectMapper.readTree(prResult.getResponse().getContentAsString()).get("id").asText();

        // Wrong PIN is rejected
        mockMvc.perform(post("/api/v1/payment-requests/" + requestId + "/approve")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "wrong-pin-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approvalMethod\":\"PIN_FALLBACK\",\"pin\":\"9999\"}"))
                .andExpect(status().isUnauthorized());

        // Customer approves explicitly with correct PIN + Idempotency-Key
        String idemKey = "approve-" + suffix;
        MvcResult txResult = mockMvc.perform(post("/api/v1/payment-requests/" + requestId + "/approve")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", idemKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approvalMethod\":\"PIN_FALLBACK\",\"pin\":\"1234\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.amountMinor").value(18000))
                .andReturn();

        String txId = objectMapper.readTree(txResult.getResponse().getContentAsString()).get("id").asText();

        // Idempotent retry returns same transaction without double debit
        mockMvc.perform(post("/api/v1/payment-requests/" + requestId + "/approve")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", idemKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approvalMethod\":\"PIN_FALLBACK\",\"pin\":\"1234\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(txId));

        // Verify balances: Customer = 32000, Merchant = 18000
        mockMvc.perform(get("/api/v1/wallet")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balanceMinor").value(32000));

        mockMvc.perform(get("/api/v1/merchant/profile")
                        .header("Authorization", "Bearer " + merchantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.settlementBalanceMinor").value(18000));

        // Verify signed webhook delivery recorded
        MvcResult deliveriesRes = mockMvc.perform(get("/api/v1/merchant/webhooks/deliveries")
                        .header("Authorization", "Bearer " + merchantToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode deliveries = objectMapper.readTree(deliveriesRes.getResponse().getContentAsString());
        assertThat(deliveries).hasSize(1);
        assertThat(deliveries.get(0).get("signatureHeader").asText()).contains("v1=");

        // Partial refund INR 80.00 (8000 paise)
        mockMvc.perform(post("/api/v1/merchant/transactions/" + txId + "/refund")
                        .header("Authorization", "Bearer " + merchantToken)
                        .header("Idempotency-Key", "refund-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountMinor\":8000,\"reason\":\"One item out of stock\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SUCCEEDED"));

        mockMvc.perform(get("/api/v1/wallet")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balanceMinor").value(40000));

        assertThat(ledgerService.isLedgerBalanced()).isTrue();
    }

    @Test
    void negativeCases_insufficientFunds_expired_declined_timeout_and_roleIsolation() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        String customerToken = registerCustomer("neg-cust-" + suffix + "@payo.test", "1234");
        String merchantAToken = registerMerchant("neg-ma-" + suffix + "@payo.test", "Store A " + suffix);
        String merchantBToken = registerMerchant("neg-mb-" + suffix + "@payo.test", "Store B " + suffix);

        // Topup only 1000 paise
        mockMvc.perform(post("/api/v1/wallet/sandbox-topup")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountMinor\":1000}"))
                .andExpect(status().isOk());

        // Insufficient funds -> 422 and balance stays 1000
        MvcResult pr1 = mockMvc.perform(post("/api/v1/merchant/payment-requests")
                        .header("Authorization", "Bearer " + merchantAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountMinor\":5000,\"currency\":\"INR\",\"description\":\"Too expensive\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String req1 = objectMapper.readTree(pr1.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(post("/api/v1/payment-requests/" + req1 + "/approve")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "insuff-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approvalMethod\":\"APP_SESSION\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"));

        // Customer declines req1
        mockMvc.perform(post("/api/v1/payment-requests/" + req1 + "/decline")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Changed mind\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECLINED"));

        // Cross-merchant access blocked (TC-12)
        mockMvc.perform(get("/api/v1/payment-requests/" + req1)
                        .header("Authorization", "Bearer " + merchantBToken))
                .andExpect(status().isForbidden());

        // Role check: customer cannot hit admin endpoint
        mockMvc.perform(get("/api/v1/admin/overview")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        // Expired request rejection (TC-05)
        MvcResult prExpired = mockMvc.perform(post("/api/v1/merchant/payment-requests")
                        .header("Authorization", "Bearer " + merchantAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountMinor\":500,\"currency\":\"INR\",\"description\":\"Expire test\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        UUID expiredUuid = UUID.fromString(objectMapper.readTree(prExpired.getResponse().getContentAsString()).get("id").asText());
        PaymentRequest prEntity = paymentRequestRepository.findById(expiredUuid).orElseThrow();
        // Force expiry in DB via reflection/new instance is avoided; test via new expired record directly
        paymentRequestRepository.save(new PaymentRequest(
                prEntity.getId(),
                prEntity.getPublicId(),
                prEntity.getMerchantId(),
                prEntity.getKioskId(),
                prEntity.getAmountMinor(),
                prEntity.getCurrency(),
                prEntity.getDescription(),
                prEntity.getStatus(),
                prEntity.getVerificationMode(),
                prEntity.getCandidateCustomerUserId(),
                prEntity.getPreferredProviderCode(),
                Instant.now().minusSeconds(10),
                prEntity.getCreatedAt(),
                Instant.now()
        ));

        mockMvc.perform(post("/api/v1/payment-requests/" + expiredUuid + "/approve")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "exp-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approvalMethod\":\"APP_SESSION\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_REQUEST_EXPIRED"));

        // Simulated timeout -> PENDING_RECONCILIATION -> Admin reconcile (TC-10)
        MvcResult prTimeout = mockMvc.perform(post("/api/v1/merchant/payment-requests")
                        .header("Authorization", "Bearer " + merchantAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountMinor\":400,\"currency\":\"INR\",\"description\":\"Coffee [SIMULATE_TIMEOUT]\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String timeoutReqId = objectMapper.readTree(prTimeout.getResponse().getContentAsString()).get("id").asText();

        MvcResult timeoutTx = mockMvc.perform(post("/api/v1/payment-requests/" + timeoutReqId + "/approve")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "timeout-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approvalMethod\":\"APP_SESSION\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_RECONCILIATION"))
                .andReturn();
        String pendingTxId = objectMapper.readTree(timeoutTx.getResponse().getContentAsString()).get("id").asText();

        // Balance not yet debited while pending
        mockMvc.perform(get("/api/v1/wallet")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balanceMinor").value(1000));

        // Admin reconciles as succeeded -> posts ledger entries
        mockMvc.perform(post("/api/v1/admin/transactions/" + pendingTxId + "/reconcile")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"succeeded\":true,\"reason\":\"Provider confirmed\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCEEDED"));

        mockMvc.perform(get("/api/v1/wallet")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balanceMinor").value(600));

        assertThat(ledgerService.isLedgerBalanced()).isTrue();
        assertThat(WebhookService.computeHmacSha256("sec", "msg")).hasSize(64);
    }

    private String registerCustomer(String email, String pin) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format(
                                "{\"fullName\":\"Demo Customer\",\"email\":\"%s\",\"password\":\"Secret@123\",\"role\":\"CUSTOMER\",\"pin\":\"%s\"}",
                                email, pin)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private String registerMerchant(String email, String businessName) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format(
                                "{\"fullName\":\"Merchant Owner\",\"email\":\"%s\",\"password\":\"Secret@123\",\"role\":\"MERCHANT\",\"businessName\":\"%s\"}",
                                email, businessName)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private String login(String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"email\":\"%s\",\"password\":\"%s\"}", email, password)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }
}
