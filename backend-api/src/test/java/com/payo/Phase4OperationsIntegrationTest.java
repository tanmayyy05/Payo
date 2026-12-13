package com.payo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.payo.config.PayoProperties;
import com.payo.config.RateLimitFilter;
import com.payo.ledger.LedgerService;
import com.payo.users.KycVerification;
import com.payo.users.KycVerificationRepository;
import com.payo.users.UserAccount;
import com.payo.users.UserAccountRepository;
import com.payo.users.UserRole;
import com.payo.users.UserStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class Phase4OperationsIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private LedgerService ledgerService;

    @Autowired
    private KycVerificationRepository kycRepository;

    @Autowired
    private UserAccountRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private String adminToken;

    @BeforeEach
    void setup() throws Exception {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();

        if (userRepository.findByEmailNormalized("ops4@payo.sandbox").isEmpty()) {
            Instant now = Instant.now();
            userRepository.save(new UserAccount(
                    UUID.randomUUID(),
                    "PAYO-OPS40001",
                    "Phase 4 Admin",
                    "ops4@payo.sandbox",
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
        adminToken = login("ops4@payo.sandbox", "AdminPass@123");
    }

    @Test
    void disputesProviderReconciliationAndMaskedKycLifecycle() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        String custEmail = "p4-cust-" + suffix + "@payo.test";
        String custToken = registerCustomer(custEmail, "1234");
        String otherCustToken = registerCustomer("p4-other-" + suffix + "@payo.test", "1234");
        String merchantToken = registerMerchant("p4-merch-" + suffix + "@payo.test", "Phase4 Store " + suffix);

        // 1. Providers discovery includes all sandbox adapters
        MvcResult providersRes = mockMvc.perform(get("/api/v1/providers")
                        .header("Authorization", "Bearer " + merchantToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(providersRes.getResponse().getContentAsString())
                .contains("SIMULATED_SANDBOX_WALLET", "UPI_SANDBOX_ADAPTER", "RAZORPAY_SANDBOX_ADAPTER");

        // 2. Masked KYC sandbox verification (never retains raw national ID)
        mockMvc.perform(post("/api/v1/kyc/sandbox-verify")
                        .header("Authorization", "Bearer " + custToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"verificationType\":\"AADHAAR_OTP_SANDBOX\",\"documentInput\":\"123456789012\",\"otpCode\":\"000000\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SANDBOX_OTP"));

        mockMvc.perform(post("/api/v1/kyc/sandbox-verify")
                        .header("Authorization", "Bearer " + custToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"verificationType\":\"AADHAAR_OTP_SANDBOX\",\"documentInput\":\"123456789012\",\"otpCode\":\"123456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentKycStatus").value("SANDBOX_VERIFIED"))
                .andExpect(jsonPath("$.history[0].maskedReference").value("XXXX-XXXX-9012"));

        UserAccount custUser = userRepository.findByEmailNormalized(custEmail).orElseThrow();
        List<KycVerification> kycHistory = kycRepository.findByUserIdOrderByCreatedAtDesc(custUser.getId());
        assertThat(kycHistory).hasSize(1);
        assertThat(kycHistory.get(0).getMaskedReference()).isEqualTo("XXXX-XXXX-9012");

        // 3. Topup & UPI sandbox payment + dispute resolution with compensating reversal
        mockMvc.perform(post("/api/v1/wallet/sandbox-topup")
                        .header("Authorization", "Bearer " + custToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountMinor\":50000}"))
                .andExpect(status().isOk());

        MvcResult pr1Res = mockMvc.perform(post("/api/v1/merchant/payment-requests")
                        .header("Authorization", "Bearer " + merchantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountMinor\":20000,\"currency\":\"INR\",\"description\":\"Order #401\",\"providerCode\":\"UPI_SANDBOX_ADAPTER\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.preferredProviderCode").value("UPI_SANDBOX_ADAPTER"))
                .andReturn();
        String pr1Id = objectMapper.readTree(pr1Res.getResponse().getContentAsString()).get("id").asText();

        MvcResult tx1Res = mockMvc.perform(post("/api/v1/payment-requests/" + pr1Id + "/approve")
                        .header("Authorization", "Bearer " + custToken)
                        .header("Idempotency-Key", "p4-pay-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approvalMethod\":\"PIN_FALLBACK\",\"pin\":\"1234\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.providerCode").value("UPI_SANDBOX_ADAPTER"))
                .andReturn();
        String tx1Id = objectMapper.readTree(tx1Res.getResponse().getContentAsString()).get("id").asText();

        // Customer opens dispute
        MvcResult dspRes = mockMvc.perform(post("/api/v1/disputes")
                        .header("Authorization", "Bearer " + custToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"transactionId\":\"%s\",\"reasonCode\":\"ITEM_NOT_DELIVERED\",\"description\":\"Order was never handed over\"}", tx1Id)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.dispute.status").value("OPEN"))
                .andReturn();
        String disputeId = objectMapper.readTree(dspRes.getResponse().getContentAsString()).get("dispute").get("id").asText();

        // Other customer cannot access dispute
        mockMvc.perform(get("/api/v1/disputes/" + disputeId)
                        .header("Authorization", "Bearer " + otherCustToken))
                .andExpect(status().isForbidden());

        // Merchant responds on dispute thread
        mockMvc.perform(post("/api/v1/disputes/" + disputeId + "/messages")
                        .header("Authorization", "Bearer " + merchantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Confirming item was out of stock, approve refund.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dispute.status").value("MERCHANT_RESPONDED"));

        // Admin resolves in customer favor -> triggers compensating REVERSAL ledger posting
        mockMvc.perform(post("/api/v1/admin/disputes/" + disputeId + "/resolve")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refundCustomer\":true,\"resolutionNotes\":\"Merchant confirmed non-delivery\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dispute.status").value("RESOLVED_REFUNDED"));

        // Customer balance restored to 50000
        mockMvc.perform(get("/api/v1/wallet")
                        .header("Authorization", "Bearer " + custToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balanceMinor").value(50000));

        // 4. Razorpay sandbox timeout -> automated admin reconciliation run settles it
        MvcResult pr2Res = mockMvc.perform(post("/api/v1/merchant/payment-requests")
                        .header("Authorization", "Bearer " + merchantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountMinor\":10000,\"currency\":\"INR\",\"description\":\"RZP [SIMULATE_TIMEOUT]\",\"providerCode\":\"RAZORPAY_SANDBOX_ADAPTER\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String pr2Id = objectMapper.readTree(pr2Res.getResponse().getContentAsString()).get("id").asText();

        MvcResult tx2Res = mockMvc.perform(post("/api/v1/payment-requests/" + pr2Id + "/approve")
                        .header("Authorization", "Bearer " + custToken)
                        .header("Idempotency-Key", "p4-rzp-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approvalMethod\":\"APP_SESSION\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_RECONCILIATION"))
                .andReturn();
        String tx2Id = objectMapper.readTree(tx2Res.getResponse().getContentAsString()).get("id").asText();

        MvcResult reconRunRes = mockMvc.perform(post("/api/v1/admin/reconciliation/run")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ledgerBalanced").value(true))
                .andReturn();
        JsonNode reconRun = objectMapper.readTree(reconRunRes.getResponse().getContentAsString());
        assertThat(reconRun.get("reconciledCount").asInt()).isGreaterThanOrEqualTo(1);

        mockMvc.perform(get("/api/v1/transactions/" + tx2Id)
                        .header("Authorization", "Bearer " + custToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCEEDED"));

        assertThat(ledgerService.isLedgerBalanced()).isTrue();
    }

    @Test
    void rateLimiterBlocksExcessiveAuthBursts() throws Exception {
        PayoProperties props = new PayoProperties();
        props.getRateLimit().setEnabled(true);
        props.getRateLimit().setMaxRequestsPerMinute(2);
        RateLimitFilter filter = new RateLimitFilter(props);

        for (int i = 0; i < 2; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/auth/login");
            req.setRemoteAddr("10.10.10.5");
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, new MockFilterChain());
            assertThat(res.getStatus()).isEqualTo(200);
        }

        MockHttpServletRequest blockedReq = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        blockedReq.setRemoteAddr("10.10.10.5");
        MockHttpServletResponse blockedRes = new MockHttpServletResponse();
        filter.doFilter(blockedReq, blockedRes, new MockFilterChain());
        assertThat(blockedRes.getStatus()).isEqualTo(429);
        assertThat(blockedRes.getContentAsString()).contains("RATE_LIMIT_EXCEEDED");
    }

    private String registerCustomer(String email, String pin) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format(
                                "{\"fullName\":\"Phase4 Customer\",\"email\":\"%s\",\"password\":\"Secret@123\",\"role\":\"CUSTOMER\",\"pin\":\"%s\"}",
                                email, pin)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private String registerMerchant(String email, String businessName) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format(
                                "{\"fullName\":\"Phase4 Merchant\",\"email\":\"%s\",\"password\":\"Secret@123\",\"role\":\"MERCHANT\",\"businessName\":\"%s\"}",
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
