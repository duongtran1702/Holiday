package atmin.shared.client.user;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Map;

@Component
@Slf4j
public class IdentityStatsClientFallback implements IdentityStatsClient {

    @Override
    public Map<String, Object> countNewCustomers(LocalDateTime from, LocalDateTime to) {
        log.warn("[Circuit Breaker Fallback] Không thể lấy thống kê khách hàng mới từ identity-service");
        return Map.of("count", -1L, "degraded", true);
    }
}
