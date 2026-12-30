package atmin.identity.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;
import java.util.Map;

@FeignClient(
        name = "commerce-orders",
        url = "${app.services.commerce-url:http://localhost:8082}",
        path = "/api/v1/internal/orders"
)
public interface OrderClient {

    @PostMapping("/counts")
    Map<String, Long> getOrderCountsByUserIds(@RequestBody List<String> userIds);
}
