package atmin.modules.notification.service;

import atmin.modules.notification.dto.NotificationListResponse;
import atmin.modules.notification.dto.NotificationResponse;
import atmin.modules.notification.entity.Notification;
import atmin.modules.notification.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final MongoTemplate mongoTemplate;

    public NotificationListResponse getNotifications() {
        long unresolvedCount = notificationRepository.countByIsResolvedFalse();
        long unreadCount = notificationRepository.countByTargetRoleAndIsReadFalse("ADMIN");

        List<NotificationResponse> responses = notificationRepository
                .findAllByTargetRoleOrderByCreatedAtDesc("ADMIN", PageRequest.of(0, 50))
                .stream()
                .map(NotificationResponse::fromEntity)
                .toList();

        return NotificationListResponse.builder()
                .unresolvedCount(unresolvedCount)
                .unreadCount(unreadCount)
                .notifications(responses)
                .build();
    }

    public NotificationListResponse getMyNotifications(String userId) {
        long unreadCount = notificationRepository.countByTargetUserIdAndIsReadFalse(userId);

        List<NotificationResponse> responses = notificationRepository
                .findByTargetUserIdOrderByCreatedAtDesc(userId, PageRequest.of(0, 50))
                .stream()
                .map(NotificationResponse::fromEntity)
                .toList();

        return NotificationListResponse.builder()
                .unresolvedCount(0)
                .unreadCount(unreadCount)
                .notifications(responses)
                .build();
    }

    public void markAsRead(List<String> notificationIds, String userId, boolean canManageAdminNotifications) {
        if (notificationIds == null || notificationIds.isEmpty()) {
            return;
        }
        Criteria targetCriteria = canManageAdminNotifications
                ? Criteria.where("targetRole").is("ADMIN")
                : Criteria.where("targetUserId").is(userId);
        Query query = Query.query(Criteria.where("_id").in(notificationIds).andOperator(targetCriteria));
        mongoTemplate.updateMulti(query, Update.update("isRead", true), Notification.class);
    }
}
