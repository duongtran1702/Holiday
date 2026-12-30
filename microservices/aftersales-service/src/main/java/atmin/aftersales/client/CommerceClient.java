package atmin.aftersales.client;

import atmin.modules.aftersales.api.ReturnBasisDto;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(
        name = "commerce-service",
        url = "${app.services.commerce-url:http://localhost:8082}"
)
public interface CommerceClient {

    @GetMapping("/api/v1/internal/orders/{id}/return-basis")
    ReturnBasisDto getReturnBasis(@PathVariable("id") String orderId, @RequestParam("userId") String userId);
}
