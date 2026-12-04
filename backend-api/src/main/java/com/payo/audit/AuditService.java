package com.payo.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * Records operational and security audit events without ever persisting secrets, tokens, or biometric data.
 */
@Service
public class AuditService {

    private final AuditEventRepository auditEventRepository;

    public AuditService(AuditEventRepository auditEventRepository) {
        this.auditEventRepository = auditEventRepository;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void record(
            UUID actorUserId,
            String actorRole,
            String eventType,
            String targetType,
            String targetId,
            String outcome,
            String summary
    ) {
        String safeSummary = summary == null ? "" : summary.substring(0, Math.min(summary.length(), 500));
        auditEventRepository.save(new AuditEvent(
                UUID.randomUUID(),
                actorUserId,
                actorRole,
                eventType,
                targetType,
                targetId,
                outcome,
                safeSummary,
                Instant.now()
        ));
    }

    @Transactional(readOnly = true)
    public Page<AuditEvent> listRecent(Pageable pageable) {
        return auditEventRepository.findAllByOrderByCreatedAtDesc(pageable);
    }
}
