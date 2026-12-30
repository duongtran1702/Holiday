package atmin.modules.dashboard.api;

import atmin.modules.order.api.OrderSummaryDto;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
public class DashboardResponse {
    private BigDecimal todayRevenue;
    private int newOrders;
    private int lowStockSkuCount;
    private int totalCustomers;
    private int newCustomersToday;

    private Object revenueChartData;
    private Object orderStatusData;
    private Object lowStockProducts;

    private List<OrderSummaryDto> recentOrders;

    private long pendingReturnsCount;
    private long totalReturnsCount;
    private BigDecimal totalRefundedAmount;
    private boolean partial;
}
