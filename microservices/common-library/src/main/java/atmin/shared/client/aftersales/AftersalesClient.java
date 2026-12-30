package atmin.shared.client.aftersales;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(
        name = "aftersales-service",
        url = "${app.services.aftersales-url:http://localhost:8083}",
        fallback = AftersalesClientFallback.class
)
public interface AftersalesClient {

    @GetMapping("/api/v1/internal/returns/open-orders")
    List<String> getOpenReturnOrders(@RequestParam("orderIds") List<String> orderIds);

    @GetMapping("/api/v1/internal/stats/returns")
    ReturnStatsDto getReturnStats();
}
