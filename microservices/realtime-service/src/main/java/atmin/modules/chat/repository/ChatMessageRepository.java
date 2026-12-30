package atmin.modules.chat.repository;

import atmin.modules.chat.entity.ChatMessage;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface ChatMessageRepository extends MongoRepository<ChatMessage, String> {

    List<ChatMessage> findByConversationIdOrderByCreatedAtDesc(String conversationId, Pageable pageable);

    List<ChatMessage> findByConversationIdAndCreatedAtLessThanOrderByCreatedAtDesc(
            String conversationId, LocalDateTime createdAt, Pageable pageable);

    ChatMessage findFirstByConversationIdOrderByCreatedAtDesc(String conversationId);
}
