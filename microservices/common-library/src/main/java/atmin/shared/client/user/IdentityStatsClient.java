package atmin.shared.client.user;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.LocalDateTime;
import java.util.Map;

@FeignClient(
        name = "identity-service",
        contextId = "identityStatsClient",
        url = "${app.services.identity-url:http://localhost:8081}",
        fallback = IdentityStatsClientFallback.class
)
public interface IdentityStatsClient {

    @GetMapping("/api/v1/internal/stats/new-customers")
    Map<String, Object> countNewCustomers(
            @RequestParam(value = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(value = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to);
}
