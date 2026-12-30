package atmin.modules.notification.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;
import java.util.Map;

@Document(collection = "notifications")
@CompoundIndexes({
        @CompoundIndex(name = "idx_user_read_created", def = "{'targetUserId': 1, 'isRead': 1, 'createdAt': -1}"),
        @CompoundIndex(name = "idx_role_read_created", def = "{'targetRole': 1, 'isRead': 1, 'createdAt': -1}"),
        @CompoundIndex(name = "idx_type_entity_resolved", def = "{'type': 1, 'entityId': 1, 'isResolved': 1}")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Notification {

    @Id
    private String id;

    private String type;
    private String entityType;
    private String entityId;
    private String title;
    private String message;
    private String severity;
    private String targetRole;
    private String targetUserId;
    private String actionUrl;
    private Map<String, Object> metadata;

    @Builder.Default
    private boolean isRead = false;

    @Builder.Default
    private boolean isResolved = false;

    // Auto-expire notifications after 90 days without a cleanup cron job
    @CreatedDate
    @Indexed(name = "idx_notifications_ttl", expireAfter = "90d")
    private LocalDateTime createdAt;
}
