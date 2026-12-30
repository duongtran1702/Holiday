package atmin.modules.order.api;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DashboardOrderMetricsDto {
    private BigDecimal todayRevenue;
    private int newOrdersCount;
    private List<Map<String, Object>> revenueChartData;
    private List<Map<String, Object>> orderStatusData;
    private List<OrderSummaryDto> recentOrders;
}
