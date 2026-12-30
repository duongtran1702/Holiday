package atmin.modules.chat.entity;

import atmin.modules.chat.dto.AttachedOrderDTO;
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

@Document(collection = "chat_messages")
@CompoundIndexes({
        @CompoundIndex(name = "idx_msg_conv_created", def = "{'conversationId': 1, 'createdAt': -1}"),
        @CompoundIndex(name = "idx_msg_conv_status_sender", def = "{'conversationId': 1, 'status': 1, 'senderId': 1}")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ChatMessage {

    @Id
    private String id;

    private String conversationId;
    private String senderId;
    private String senderName;
    private String senderAvatar;
    private String content;

    @Builder.Default
    private String contentType = "TEXT";

    private String mediaUrl;
    private String replyToId;
    private AttachedOrderDTO attachedOrder;

    @Builder.Default
    private String status = "SENT";

    private LocalDateTime deletedAt;

    @Indexed(name = "idx_msg_expire_at", expireAfter = "0s")
    private LocalDateTime expireAt;

    @CreatedDate
    private LocalDateTime createdAt;
}
