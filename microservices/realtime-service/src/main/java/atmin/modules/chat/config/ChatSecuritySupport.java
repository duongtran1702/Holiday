package atmin.modules.chat.config;

import atmin.common.exception.ResourceNotFoundException;
import atmin.modules.user.api.UserDto;
import atmin.shared.client.user.UserClient;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.core.Authentication;

import java.security.Principal;

public final class ChatSecuritySupport {

    private static final String LOCKED_USER_PREFIX = "locked_user:";

    private ChatSecuritySupport() {
    }

    public static boolean hasSupportAccess(Principal principal) {
        if (!(principal instanceof Authentication authentication)) {
            return false;
        }
        return authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority())
                        || "VIEW_INBOX".equals(authority.getAuthority())
                        || "REPLY_INBOX".equals(authority.getAuthority()));
    }

    public static String extractUidFromDetails(Principal principal) {
        if (principal instanceof Authentication authentication
                && authentication.getDetails() instanceof String uid
                && !uid.isBlank()) {
            return uid;
        }
        return null;
    }

    public static String resolveUserId(Principal principal, UserClient userClient) {
        String uid = extractUidFromDetails(principal);
        if (uid != null) {
            return uid;
        }
        if (principal != null && principal.getName() != null) {
            UserDto user = userClient.getUserByEmail(principal.getName());
            if (user != null && user.getId() != null) {
                return user.getId();
            }
        }
        throw new ResourceNotFoundException("User not found");
    }

    public static boolean isUserLocked(StringRedisTemplate redisTemplate, String uid, String subject) {
        if (uid != null && !uid.isBlank() && Boolean.TRUE.equals(redisTemplate.hasKey(LOCKED_USER_PREFIX + uid))) {
            return true;
        }
        return subject != null && !subject.isBlank()
                && Boolean.TRUE.equals(redisTemplate.hasKey(LOCKED_USER_PREFIX + subject));
    }
}
