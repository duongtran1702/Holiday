package atmin.modules.user.repository;

import atmin.modules.user.entity.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuditLogRepository extends JpaRepository<AuditLog, String> {

    boolean existsByEventId(String eventId);

    @Query("SELECT a FROM AuditLog a WHERE "
            + "(:actorId IS NULL OR a.actorId = :actorId) AND "
            + "(:action IS NULL OR a.action = :action) AND "
            + "(:entityType IS NULL OR a.entityType = :entityType)")
    Page<AuditLog> search(@Param("actorId") String actorId,
                          @Param("action") String action,
                          @Param("entityType") String entityType,
                          Pageable pageable);
}
