package atmin.modules.notification.sse;

import atmin.modules.notification.dto.NotificationResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
@Slf4j
public class SseNotificationService {

    private static final Long SSE_TIMEOUT = 30 * 60 * 1000L; // 30 phút

    private final Map<String, List<SseEmitter>> userEmitters = new ConcurrentHashMap<>();
    private final List<SseEmitter> adminEmitters = new CopyOnWriteArrayList<>();

    public SseEmitter subscribe(String userId, boolean isAdmin) {
        return subscribe(userId, isAdmin, List.of());
    }

    public SseEmitter subscribe(String userId, boolean isAdmin, List<NotificationResponse> missedNotifications) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT);

        if (isAdmin) {
            adminEmitters.add(emitter);
            emitter.onCompletion(() -> adminEmitters.remove(emitter));
            emitter.onTimeout(() -> adminEmitters.remove(emitter));
            emitter.onError(e -> adminEmitters.remove(emitter));
        }

        if (userId != null && !userId.isBlank()) {
            userEmitters.computeIfAbsent(userId, k -> new CopyOnWriteArrayList<>()).add(emitter);
            emitter.onCompletion(() -> removeUserEmitter(userId, emitter));
            emitter.onTimeout(() -> removeUserEmitter(userId, emitter));
            emitter.onError(e -> removeUserEmitter(userId, emitter));
        }

        try {
            emitter.send(SseEmitter.event()
                    .name("CONNECTED")
                    .data("Kết nối thành công tới luồng Real-time SSE"));

            if (missedNotifications != null) {
                for (NotificationResponse missed : missedNotifications) {
                    String eventName = isAdmin && ("ADMIN".equalsIgnoreCase(missed.getTargetRole())
                            || "ALL".equalsIgnoreCase(missed.getTargetRole()))
                            ? "ADMIN_NOTIFICATION"
                            : "NOTIFICATION";
                    emitter.send(SseEmitter.event()
                            .id(formatEventId(missed))
                            .name(eventName)
                            .data(missed));
                }
            }
        } catch (IOException e) {
            log.warn("Lỗi khi gửi kết nối/phát bù SSE cho user {}: {}", userId, e.getMessage());
        }

        return emitter;
    }

    public void sendToUser(String userId, String sseEventId, Object data) {
        List<SseEmitter> emitters = userEmitters.get(userId);
        if (emitters != null && !emitters.isEmpty()) {
            deliverToEmitters(emitters, "NOTIFICATION", sseEventId, data);
        }
    }

    public void sendToAdmin(String sseEventId, Object data) {
        if (!adminEmitters.isEmpty()) {
            deliverToEmitters(adminEmitters, "ADMIN_NOTIFICATION", sseEventId, data);
        }
    }

    @Scheduled(fixedRate = 25_000)
    public void sendHeartbeat() {
        deliverHeartbeat(adminEmitters);
        for (List<SseEmitter> list : userEmitters.values()) {
            deliverHeartbeat(list);
        }
    }

    public static String formatEventId(NotificationResponse n) {
        long millis = n.getCreatedAt() != null
                ? n.getCreatedAt().toInstant(ZoneOffset.UTC).toEpochMilli()
                : System.currentTimeMillis();
        return millis + ":" + (n.getId() != null ? n.getId() : "");
    }

    private void deliverToEmitters(List<SseEmitter> emitters, String eventName, String sseEventId, Object data) {
        List<SseEmitter> deadEmitters = new ArrayList<>();
        for (SseEmitter emitter : emitters) {
            try {
                SseEmitter.SseEventBuilder builder = SseEmitter.event().name(eventName).data(data);
                if (sseEventId != null && !sseEventId.isBlank()) {
                    builder.id(sseEventId);
                }
                emitter.send(builder);
            } catch (IOException e) {
                deadEmitters.add(emitter);
            }
        }
        if (!deadEmitters.isEmpty()) {
            emitters.removeAll(deadEmitters);
        }
    }

    private void deliverHeartbeat(List<SseEmitter> emitters) {
        if (emitters == null || emitters.isEmpty()) {
            return;
        }
        List<SseEmitter> deadEmitters = new ArrayList<>();
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event().name("HEARTBEAT").data("ping"));
            } catch (IOException e) {
                deadEmitters.add(emitter);
            }
        }
        if (!deadEmitters.isEmpty()) {
            emitters.removeAll(deadEmitters);
        }
    }

    private void removeUserEmitter(String userId, SseEmitter emitter) {
        List<SseEmitter> list = userEmitters.get(userId);
        if (list != null) {
            list.remove(emitter);
            if (list.isEmpty()) {
                userEmitters.remove(userId);
            }
        }
    }
}
