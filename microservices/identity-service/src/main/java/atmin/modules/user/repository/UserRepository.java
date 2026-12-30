package atmin.modules.user.repository;

import atmin.modules.user.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, String> {
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"roles", "roles.permissions", "directPermissions"})
    Optional<User> findByEmailAndDeletedAtIsNull(String email);
    boolean existsByEmailAndDeletedAtIsNull(String email);
    boolean existsByPhoneNumberAndDeletedAtIsNull(String phoneNumber);

    @Query("SELECT u.passwordChangedAt FROM User u WHERE u.email = :username")
    Optional<LocalDateTime> findPasswordChangedAtByUsername(@Param("username") String username);

    Optional<User> findByResetToken(String resetToken);

    List<User> findByRoles_NameAndDeletedAtIsNull(String roleName);
    List<User> findByEmailInAndDeletedAtIsNull(List<String> emails);
    List<User> findByIdInAndDeletedAtIsNull(List<String> ids);

    long countByRoles_NameAndDeletedAtIsNullAndCreatedAtBetween(String roleName, LocalDateTime from, LocalDateTime to);
}
