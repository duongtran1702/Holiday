package atmin.realtime.redis;

import atmin.modules.notification.dto.NotificationResponse;

import java.io.Serializable;

public record RedisNotificationPayload(
        String targetUserId,
        String targetRole,
        String sseEventId,
        NotificationResponse notification
) implements Serializable {}
