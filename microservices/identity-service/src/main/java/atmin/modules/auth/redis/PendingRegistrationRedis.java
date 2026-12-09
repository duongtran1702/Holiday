package atmin.modules.auth.redis;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PendingRegistrationRedis {
    private String email;
    private String passwordHash;
    private String fullName;
    private String phoneNumber;
}
