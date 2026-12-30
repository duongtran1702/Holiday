package atmin.modules.user.kafka;

import atmin.modules.user.service.AuditLogService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

@Component
@RequiredArgsConstructor
@Slf4j
public class AuditLogConsumer {

    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = "audit.events", groupId = "identity-service-group")
    public void onAuditEvent(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return;
        }
        try {
            Map<String, Object> root = objectMapper.readValue(rawJson, new TypeReference<>() {});
            if (root == null || root.isEmpty()) {
                return;
            }
            Map<String, Object> payload = asMap(root.get("payload"));
            Map<String, Object> src = payload != null ? payload : root;

            String eventId = firstText(root.get("eventId"), src.get("eventId"));
            String sourceService = firstText(src.get("sourceService"), root.get("sourceService"));
            String actorId = firstText(src.get("actorId"), root.get("actorId"));
            String action = firstText(src.get("action"), root.get("eventType"));
            String entityType = firstText(src.get("entityType"), root.get("aggregateType"));
            String entityId = firstText(src.get("entityId"), root.get("aggregateId"));
            String summary = firstText(src.get("summary"), root.get("summary"));
            String ip = firstText(src.get("ip"), root.get("ip"));

            auditLogService.recordExternalAudit(
                    eventId, sourceService, actorId, action, entityType, entityId, summary, ip);
        } catch (Exception ex) {
            log.error("[AuditLogConsumer] Lỗi xử lý sự kiện audit: {}", ex.getMessage(), ex);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object obj) {
        return obj instanceof Map<?, ?> m ? (Map<String, Object>) m : null;
    }

    private static String firstText(Object primary, Object fallback) {
        if (primary instanceof String s && !s.isBlank()) {
            return s;
        }
        if (fallback instanceof String s && !s.isBlank()) {
            return s;
        }
        return null;
    }
}
