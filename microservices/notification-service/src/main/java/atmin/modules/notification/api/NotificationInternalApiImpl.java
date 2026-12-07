package atmin.modules.notification.api;

import atmin.modules.notification.entity.Notification;
import atmin.modules.notification.repository.NotificationRepository;
import atmin.modules.notification.sse.SseNotificationService;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationInternalApiImpl implements NotificationInternalApi {

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final NotificationRepository notificationRepository;
    private final SseNotificationService sseNotificationService;
    private final ObjectMapper objectMapper;

    @Override
    public void createNotification(String type, String entityType, String entityId, String title, String message,
                                   String severity, String targetRole, String targetUserId, String actionUrl, String metadata) {
        Optional<Notification> existing = notificationRepository
                .findFirstByTypeAndEntityIdAndIsResolvedFalse(type, entityId);

        if (existing.isPresent()) {
            log.info("Notification of type {} for entity {} already exists and is unresolved.", type, entityId);
            return;
        }

        Notification notification = Notification.builder()
                .type(type)
                .entityType(entityType)
                .entityId(entityId)
                .title(title)
                .message(message)
                .severity(severity)
                .targetRole(targetRole)
                .targetUserId(targetUserId)
                .actionUrl(actionUrl)
                .metadata(parseMetadata(metadata))
                .isRead(false)
                .isResolved(false)
                .build();

        notification = notificationRepository.save(notification);
        log.info("Created notification: {}", message);

        try {
            if (targetUserId != null && !targetUserId.isBlank()) {
                sseNotificationService.sendToUser(targetUserId, notification);
            }
            if (targetRole == null || "ADMIN".equalsIgnoreCase(targetRole) || "ALL".equalsIgnoreCase(targetRole)) {
                sseNotificationService.sendToAdmin(notification);
            }
        } catch (Exception e) {
            log.warn("Lỗi khi bắn thông báo SSE: {}", e.getMessage());
        }
    }

    @Override
    public void resolveNotification(String type, String entityType, String entityId) {
        notificationRepository.findFirstByTypeAndEntityIdAndIsResolvedFalse(type, entityId)
                .ifPresent(notification -> {
                    notification.setResolved(true);
                    notificationRepository.save(notification);
                    log.info("Resolved notification of type {} for entity {}", type, entityId);
                });
    }

    private Map<String, Object> parseMetadata(String rawMetadata) {
        if (rawMetadata == null || rawMetadata.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(rawMetadata, MAP_TYPE);
        } catch (Exception e) {
            return Map.of("raw", rawMetadata);
        }
    }
}
