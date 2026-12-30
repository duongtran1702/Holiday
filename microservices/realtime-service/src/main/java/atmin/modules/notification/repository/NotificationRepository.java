package atmin.modules.notification.repository;

import atmin.modules.notification.entity.Notification;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface NotificationRepository extends MongoRepository<Notification, String> {

    long countByIsResolvedFalse();

    List<Notification> findAllByTargetRoleOrderByCreatedAtDesc(String targetRole, Pageable pageable);

    List<Notification> findByTargetUserIdOrderByCreatedAtDesc(String userId, Pageable pageable);

    long countByTargetUserIdAndIsReadFalse(String userId);

    long countByTargetRoleAndIsReadFalse(String targetRole);

    Optional<Notification> findFirstByTypeAndEntityIdAndIsResolvedFalse(String type, String entityId);
}
