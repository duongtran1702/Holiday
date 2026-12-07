package atmin.modules.chat.repository;

import atmin.modules.chat.entity.Conversation;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ConversationRepository extends MongoRepository<Conversation, String> {

    Optional<Conversation> findByCustomerIdAndStatus(String customerId, String status);

    List<Conversation> findByCustomerIdOrderByUpdatedAtDesc(String customerId);

    List<Conversation> findAllByOrderByUpdatedAtDesc();
}
