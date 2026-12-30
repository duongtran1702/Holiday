package atmin.modules.returns.controller;

import atmin.modules.returns.service.ReturnService;
import atmin.shared.client.aftersales.ReturnStatsDto;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class InternalReturnsController {

    private final ReturnService returnService;

    @GetMapping("/api/v1/internal/returns/open-orders")
    public List<String> getOpenReturnOrders(@RequestParam("orderIds") List<String> orderIds) {
        return returnService.findOrderIdsWithOpenReturns(orderIds);
    }

    @GetMapping({"/api/v1/internal/stats/returns", "/internal/stats/returns"})
    public ReturnStatsDto getReturnStats() {
        return returnService.getAggregateReturnStats();
    }
}
