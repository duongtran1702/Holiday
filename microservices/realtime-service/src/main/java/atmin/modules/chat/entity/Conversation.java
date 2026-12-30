package atmin.modules.chat.entity;

import atmin.modules.chat.dto.AttachedOrderDTO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

@Document(collection = "conversations")
@CompoundIndexes({
        @CompoundIndex(name = "idx_conv_customer_status", def = "{'customerId': 1, 'status': 1}"),
        @CompoundIndex(name = "idx_conv_updated", def = "{'updatedAt': -1}")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Conversation {

    @Id
    private String id;

    @Builder.Default
    private String type = "DIRECT";

    private String name;
    private String avatarUrl;
    private String customerId;

    @Builder.Default
    private String status = "OPEN";

    @Builder.Default
    private boolean aiEnabled = true;

    @Indexed(name = "idx_conv_expire_at", expireAfter = "0s")
    private LocalDateTime expireAt;

    // Embedded preview to avoid extra chat_messages query when listing conversations
    private LastMessage lastMessage;

    @CreatedDate
    private LocalDateTime createdAt;

    @LastModifiedDate
    private LocalDateTime updatedAt;

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class LastMessage {
        private String id;
        private String senderId;
        private String senderName;
        private String senderAvatar;
        private String content;
        private String contentType;
        private String mediaUrl;
        private String replyToId;
        private AttachedOrderDTO attachedOrder;
        private String status;
        private LocalDateTime createdAt;
    }
}
