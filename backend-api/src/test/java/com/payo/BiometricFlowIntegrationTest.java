package com.payo;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.payo.biometrics.BiometricEnrollment;
import com.payo.biometrics.BiometricEnrollmentRepository;
import com.payo.biometrics.FaceServiceClient;
import com.payo.users.UserAccount;
import com.payo.users.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class BiometricFlowIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private BiometricEnrollmentRepository enrollmentRepository;

    @Autowired
    private UserAccountRepository userRepository;

    @MockitoBean
    private FaceServiceClient faceServiceClient;

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setup() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    @Test
    void consentEnrollmentVerifyAndRevokeLifecycle() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        String custEmail = "bio-c-" + suffix + "@payo.test";
        String custToken = registerCustomer(custEmail, "1234");
        String otherCustToken = registerCustomer("bio-other-" + suffix + "@payo.test", "1234");
        String merchantToken = registerMerchant("bio-m-" + suffix + "@payo.test", "Bio Cafe " + suffix);

        // Topup customer wallet
        mockMvc.perform(post("/api/v1/wallet/sandbox-topup")
                        .header("Authorization", "Bearer " + custToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountMinor\":50000}"))
                .andExpect(status().isOk());

        // 1. Enrollment rejected without explicit consent
        mockMvc.perform(post("/api/v1/biometric/enrollment")
                        .header("Authorization", "Bearer " + custToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"consentAccepted\":false,\"consentVersion\":\"v1.0-sandbox\",\"sampleFrames\":[\"SIM_FRAME:A\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CONSENT_REQUIRED"));

        // 2. Enrollment with explicit consent stores encrypted template (not raw embedding)
        when(faceServiceClient.extractTemplate(anyList())).thenReturn(
                new FaceServiceClient.ExtractResponse(true, "PASS", "opencv-haar-lbp-sandbox-v1", "ok", List.of(0.5, 0.5, 0.707))
        );

        mockMvc.perform(post("/api/v1/biometric/enrollment")
                        .header("Authorization", "Bearer " + custToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"consentAccepted\":true,\"consentVersion\":\"v1.0-sandbox\",\"sampleFrames\":[\"SIM_FRAME:A\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enrolled").value(true))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        UserAccount custUser = userRepository.findByEmailNormalized(custEmail).orElseThrow();
        BiometricEnrollment activeEnrollment = enrollmentRepository.findFirstByUserIdOrderByEnrolledAtDesc(custUser.getId()).orElseThrow();
        assertThat(activeEnrollment.getProtectedTemplate()).isNotNull();
        assertThat(activeEnrollment.getProtectedTemplate()).doesNotContain("0.707");

        // 3. Merchant creates payment request & runs spoof check -> LIVENESS_FAILED
        MvcResult prRes = mockMvc.perform(post("/api/v1/merchant/payment-requests")
                        .header("Authorization", "Bearer " + merchantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountMinor\":15000,\"currency\":\"INR\",\"description\":\"Face Latte\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String requestId = objectMapper.readTree(prRes.getResponse().getContentAsString()).get("id").asText();

        when(faceServiceClient.verify(anyList(), anyList())).thenReturn(
                new FaceServiceClient.VerifyResponse("LIVENESS_FAILED", "FAIL", "opencv-haar-lbp-sandbox-v1", null, "Spoof detected")
        );
        mockMvc.perform(post("/api/v1/payment-requests/" + requestId + "/verification")
                        .header("Authorization", "Bearer " + merchantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"frames\":[\"SIM_FRAME:SPOOF\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("LIVENESS_FAILED"));

        // 4. Valid face match binds candidate customer WITHOUT auto-debiting wallet or exposing customer ID
        when(faceServiceClient.verify(anyList(), anyList())).thenReturn(
                new FaceServiceClient.VerifyResponse("MATCH", "PASS", "opencv-haar-lbp-sandbox-v1", activeEnrollment.getId().toString(), "Matched")
        );
        mockMvc.perform(post("/api/v1/payment-requests/" + requestId + "/verification")
                        .header("Authorization", "Bearer " + merchantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"frames\":[\"SIM_FRAME:A:FRAME1\",\"SIM_FRAME:A:FRAME2\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("MATCH"))
                .andExpect(jsonPath("$.autoApprovalApplied").value(false))
                .andExpect(jsonPath("$.matchedUserId").doesNotExist());

        // Balance is STILL 50000 because face match != payment authorization!
        mockMvc.perform(get("/api/v1/wallet")
                        .header("Authorization", "Bearer " + custToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balanceMinor").value(50000));

        // Another customer cannot approve a request bound to the verified customer
        mockMvc.perform(post("/api/v1/payment-requests/" + requestId + "/approve")
                        .header("Authorization", "Bearer " + otherCustToken)
                        .header("Idempotency-Key", "hijack-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approvalMethod\":\"APP_SESSION\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CUSTOMER_BINDING_MISMATCH"));

        // Matched customer explicitly approves -> wallet debited cleanly
        mockMvc.perform(post("/api/v1/payment-requests/" + requestId + "/approve")
                        .header("Authorization", "Bearer " + custToken)
                        .header("Idempotency-Key", "face-ok-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approvalMethod\":\"FACE_PLUS_APP\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCEEDED"));

        mockMvc.perform(get("/api/v1/wallet")
                        .header("Authorization", "Bearer " + custToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balanceMinor").value(35000));

        // 5. Revoke consent & verify template is deleted (TC-11)
        mockMvc.perform(delete("/api/v1/biometric/enrollment")
                        .header("Authorization", "Bearer " + custToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enrolled").value(false))
                .andExpect(jsonPath("$.status").value("REVOKED"));

        BiometricEnrollment revoked = enrollmentRepository.findById(activeEnrollment.getId()).orElseThrow();
        assertThat(revoked.getStatus()).isEqualTo("REVOKED");
        assertThat(revoked.getProtectedTemplate()).isNull();
        assertThat(revoked.getRevokedAt()).isNotNull();
    }

    @Test
    void optedInFaceMatchAutoApprovesAtFiveThousandButNotAboveIt() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        String customerToken = registerCustomer("auto-c-" + suffix + "@payo.test", "1234");
        String merchantToken = registerMerchant("auto-m-" + suffix + "@payo.test", "Auto Cafe " + suffix);

        mockMvc.perform(post("/api/v1/wallet/sandbox-topup")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountMinor\":500000}"))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/v1/biometric/auto-approval")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACTIVE_BIOMETRIC_ENROLLMENT_REQUIRED"));

        when(faceServiceClient.extractTemplate(anyList())).thenReturn(
                new FaceServiceClient.ExtractResponse(true, "PASS", "opencv-haar-lbp-sandbox-v1", "ok", List.of(0.5, 0.5, 0.707))
        );
        mockMvc.perform(post("/api/v1/biometric/enrollment")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"consentAccepted\":true,\"consentVersion\":\"v1.0-sandbox\",\"sampleFrames\":[\"SIM_FRAME:A\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.faceAutoApprovalEnabled").value(false));

        mockMvc.perform(put("/api/v1/biometric/auto-approval")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.faceAutoApprovalEnabled").value(true))
                .andExpect(jsonPath("$.faceAutoApprovalLimitMinor").value(500000));

        UserAccount customer = userRepository.findByEmailNormalized("auto-c-" + suffix + "@payo.test").orElseThrow();
        BiometricEnrollment enrollment = enrollmentRepository.findFirstByUserIdOrderByEnrolledAtDesc(customer.getId()).orElseThrow();
        when(faceServiceClient.verify(anyList(), anyList())).thenReturn(
                new FaceServiceClient.VerifyResponse("MATCH", "PASS", "opencv-haar-lbp-sandbox-v1", enrollment.getId().toString(), "Matched")
        );

        String atLimitRequestId = createPaymentRequest(merchantToken, 500000, "At limit " + suffix);
        mockMvc.perform(post("/api/v1/payment-requests/" + atLimitRequestId + "/verification")
                        .header("Authorization", "Bearer " + merchantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"frames\":[\"SIM_FRAME:A:FRAME1\",\"SIM_FRAME:A:FRAME2\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.autoApprovalApplied").value(true))
                .andExpect(jsonPath("$.transactionStatus").value("SUCCEEDED"))
                .andExpect(jsonPath("$.paymentRequestStatus").value("SUCCEEDED"));

        String overLimitRequestId = createPaymentRequest(merchantToken, 500001, "Over limit " + suffix);
        mockMvc.perform(post("/api/v1/payment-requests/" + overLimitRequestId + "/verification")
                        .header("Authorization", "Bearer " + merchantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"frames\":[\"SIM_FRAME:A:FRAME1\",\"SIM_FRAME:A:FRAME2\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.autoApprovalApplied").value(false))
                .andExpect(jsonPath("$.paymentRequestStatus").value("AWAITING_APPROVAL"));

        mockMvc.perform(get("/api/v1/wallet")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balanceMinor").value(0));

        mockMvc.perform(delete("/api/v1/biometric/enrollment")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.faceAutoApprovalEnabled").value(false));
    }

    private String registerCustomer(String email, String pin) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format(
                                "{\"fullName\":\"Bio Customer\",\"email\":\"%s\",\"password\":\"Secret@123\",\"role\":\"CUSTOMER\",\"pin\":\"%s\"}",
                                email, pin)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private String registerMerchant(String email, String businessName) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format(
                                "{\"fullName\":\"Bio Merchant\",\"email\":\"%s\",\"password\":\"Secret@123\",\"role\":\"MERCHANT\",\"businessName\":\"%s\"}",
                                email, businessName)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private String createPaymentRequest(String merchantToken, long amountMinor, String description) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/merchant/payment-requests")
                        .header("Authorization", "Bearer " + merchantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format(
                                "{\"amountMinor\":%d,\"currency\":\"INR\",\"description\":\"%s\"}",
                                amountMinor, description)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }
}
