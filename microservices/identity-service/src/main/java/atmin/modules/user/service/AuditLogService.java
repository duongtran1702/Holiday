package atmin.modules.user.service;

import atmin.modules.user.entity.AuditLog;
import atmin.modules.user.repository.AuditLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuditLogService {

    private final AuditLogRepository auditLogRepository;

    @Transactional
    public void recordLocalAudit(String action, String entityType, String entityId, String summary) {
        String actor = currentActor();
        AuditLog entry = AuditLog.builder()
                .eventId(UUID.randomUUID().toString())
                .sourceService("identity-service")
                .actorId(actor)
                .action(action)
                .entityType(entityType)
                .entityId(entityId)
                .summary(truncate(summary, 500))
                .build();
        auditLogRepository.save(entry);
    }

    @Transactional
    public void recordExternalAudit(
            String eventId,
            String sourceService,
            String actorId,
            String action,
            String entityType,
            String entityId,
            String summary,
            String ip) {
        if (eventId != null && !eventId.isBlank() && auditLogRepository.existsByEventId(eventId)) {
            return;
        }
        try {
            AuditLog entry = AuditLog.builder()
                    .eventId(eventId)
                    .sourceService(sourceService != null && !sourceService.isBlank() ? sourceService : "unknown")
                    .actorId(actorId)
                    .action(action != null && !action.isBlank() ? action : "AUDIT_RECORDED")
                    .entityType(entityType)
                    .entityId(entityId)
                    .summary(truncate(summary, 500))
                    .ip(ip)
                    .build();
            auditLogRepository.save(entry);
        } catch (DataIntegrityViolationException dup) {
            log.info("[AuditLog] Bỏ qua audit event trùng lặp {}", eventId);
        }
    }

    @Transactional(readOnly = true)
    public Page<AuditLog> getAuditLogs(String actorId, String action, String entityType, Pageable pageable) {
        return auditLogRepository.search(normalize(actorId), normalize(action), normalize(entityType), pageable);
    }

    private static String currentActor() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getName() != null ? auth.getName() : "SYSTEM";
    }

    private static String normalize(String val) {
        return (val == null || val.isBlank()) ? null : val.trim();
    }

    private static String truncate(String val, int max) {
        return val != null && val.length() > max ? val.substring(0, max) : val;
    }
}
