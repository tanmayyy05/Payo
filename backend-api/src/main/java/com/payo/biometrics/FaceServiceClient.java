package com.payo.biometrics;

import com.payo.config.PayoProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;

public interface FaceServiceClient {

    record ExtractResponse(
            boolean ok,
            String livenessResult,
            String modelVersion,
            String reason,
            List<Double> embedding
    ) {}

    record CandidateTemplate(String enrollmentId, List<Double> embedding) {}

    record VerifyResponse(
            String result,
            String livenessResult,
            String modelVersion,
            String matchedEnrollmentId,
            String reason
    ) {}

    ExtractResponse extractTemplate(List<String> frames);

    VerifyResponse verify(List<String> frames, List<CandidateTemplate> candidates);
}

@Component
class HttpFaceServiceClient implements FaceServiceClient {

    private static final Logger log = LoggerFactory.getLogger(HttpFaceServiceClient.class);

    private final RestClient restClient;
    private final PayoProperties properties;

    HttpFaceServiceClient(PayoProperties properties) {
        this.properties = properties;
        this.restClient = RestClient.builder()
                .baseUrl(properties.getFaceService().getBaseUrl())
                .build();
    }

    @Override
    public ExtractResponse extractTemplate(List<String> frames) {
        try {
            return restClient.post()
                    .uri("/api/v1/extract-template")
                    .header("X-Payo-Service-Token", properties.getFaceService().getServiceToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new ExtractRequest(frames))
                    .retrieve()
                    .body(ExtractResponse.class);
        } catch (Exception ex) {
            log.warn("Face service unavailable during extractTemplate: {}", ex.getMessage());
            return new ExtractResponse(false, "UNCERTAIN", "unavailable", "Face verification service unreachable", null);
        }
    }

    @Override
    public VerifyResponse verify(List<String> frames, List<CandidateTemplate> candidates) {
        try {
            return restClient.post()
                    .uri("/api/v1/verify")
                    .header("X-Payo-Service-Token", properties.getFaceService().getServiceToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new VerifyRequest(frames, candidates))
                    .retrieve()
                    .body(VerifyResponse.class);
        } catch (Exception ex) {
            log.warn("Face service unavailable during verify: {}", ex.getMessage());
            return new VerifyResponse("SERVICE_UNAVAILABLE", "UNCERTAIN", "unavailable", null,
                    "Face verification service unavailable; use non-face fallback");
        }
    }

    private record ExtractRequest(List<String> frames) {}

    private record VerifyRequest(List<String> frames, List<CandidateTemplate> candidates) {}
}
