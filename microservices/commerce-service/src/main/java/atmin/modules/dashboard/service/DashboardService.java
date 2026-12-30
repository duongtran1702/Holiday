package atmin.modules.dashboard.service;

import atmin.modules.dashboard.api.DashboardResponse;
import atmin.modules.order.api.DashboardOrderMetricsDto;
import atmin.modules.order.api.OrderReportingApi;
import atmin.modules.order.api.OrderSummaryDto;
import atmin.modules.product.api.LowStockVariantDto;
import atmin.modules.product.api.ProductInternalApi;
import atmin.modules.user.api.UserDto;
import atmin.modules.user.api.UserInternalApi;
import atmin.shared.client.aftersales.AftersalesClient;
import atmin.shared.client.aftersales.ReturnStatsDto;
import atmin.shared.client.user.IdentityStatsClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class DashboardService {

    private final OrderReportingApi orderReportingApi;
    private final ProductInternalApi productInternalApi;
    private final UserInternalApi userInternalApi;
    private final IdentityStatsClient identityStatsClient;
    private final AftersalesClient aftersalesClient;

    @Cacheable(value = "cache:dashboard", key = "'metrics'", unless = "#result.partial")
    public DashboardResponse getDashboardMetrics() {
        boolean partial = false;

        DashboardOrderMetricsDto orderMetrics = orderReportingApi.getDashboardOrderMetrics();

        List<OrderSummaryDto> recentOrders = orderMetrics.getRecentOrders() != null
                ? orderMetrics.getRecentOrders()
                : Collections.emptyList();
        List<String> recentUserIds = recentOrders.stream()
                .map(OrderSummaryDto::getUserId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<String, UserDto> recentUserMap = fetchUsersMap(recentUserIds);

        List<OrderSummaryDto> enrichedRecent = recentOrders.stream()
                .map(o -> {
                    UserDto u = recentUserMap.get(o.getUserId());
                    o.setCustomerName(u != null ? u.getFullName() : "Unknown");
                    o.setCustomerEmail(u != null ? u.getEmail() : "");
                    o.setCustomerPhone(u != null ? u.getPhoneNumber() : o.getFallbackPhone());
                    return o;
                })
                .toList();

        List<LowStockVariantDto> lowStockVariants = productInternalApi.getLowStockVariants();
        List<Map<String, Object>> lowStockProducts = lowStockVariants.stream()
                .limit(5)
                .map(v -> {
                    Map<String, Object> m = new HashMap<>();
                    m.put("variantId", v.getVariantId());
                    m.put("productId", v.getProductId());
                    m.put("productName", v.getProductName());
                    m.put("sku", v.getSku());
                    m.put("stock", v.getQuantity());
                    m.put("threshold", v.getLowStockThreshold());
                    return m;
                })
                .toList();

        LocalDateTime startOfDay = LocalDateTime.of(LocalDate.now(), LocalTime.MIN);
        LocalDateTime endOfDay = LocalDateTime.of(LocalDate.now(), LocalTime.MAX);

        long totalCustomers = 0;
        long newCustomersToday = 0;
        try {
            Map<String, Object> stats = identityStatsClient.countNewCustomers(startOfDay, endOfDay);
            if (Boolean.TRUE.equals(stats.get("degraded"))) {
                partial = true;
            } else if (stats.get("count") instanceof Number n) {
                newCustomersToday = n.longValue();
            }
        } catch (Exception ex) {
            log.warn("[Dashboard] Không thể lấy new-customers từ identity-service: {}", ex.getMessage());
            partial = true;
        }

        try {
            List<UserDto> users = userInternalApi.getAllUsers();
            if (users != null) {
                List<UserDto> customers = users.stream()
                        .filter(u -> u.getRoles() != null
                                && u.getRoles().stream().anyMatch(r -> r.equalsIgnoreCase("CUSTOMER")))
                        .toList();
                totalCustomers = customers.size();
                if (newCustomersToday == 0 && !customers.isEmpty()) {
                    newCustomersToday = customers.stream()
                            .filter(u -> u.getCreatedAt() != null
                                    && !u.getCreatedAt().isBefore(startOfDay)
                                    && !u.getCreatedAt().isAfter(endOfDay))
                            .count();
                }
            }
        } catch (Exception ex) {
            log.warn("[Dashboard] Không thể lấy tổng khách hàng từ identity-service: {}", ex.getMessage());
            partial = true;
        }

        ReturnStatsDto returnStats = null;
        try {
            returnStats = aftersalesClient.getReturnStats();
            if (returnStats == null || returnStats.isDegraded()) {
                partial = true;
            }
        } catch (Exception ex) {
            log.warn("[Dashboard] aftersales-service không phản hồi getReturnStats, đặt partial=true: {}", ex.getMessage());
            partial = true;
        }

        return DashboardResponse.builder()
                .todayRevenue(orderMetrics.getTodayRevenue())
                .newOrders(orderMetrics.getNewOrdersCount())
                .lowStockSkuCount(lowStockVariants.size())
                .totalCustomers((int) totalCustomers)
                .newCustomersToday((int) newCustomersToday)
                .revenueChartData(orderMetrics.getRevenueChartData())
                .orderStatusData(orderMetrics.getOrderStatusData())
                .lowStockProducts(lowStockProducts)
                .recentOrders(enrichedRecent)
                .pendingReturnsCount(returnStats != null ? returnStats.getPendingReturnsCount() : 0L)
                .totalReturnsCount(returnStats != null ? returnStats.getTotalReturnsCount() : 0L)
                .totalRefundedAmount(returnStats != null && returnStats.getTotalRefundedAmount() != null
                        ? returnStats.getTotalRefundedAmount()
                        : BigDecimal.ZERO)
                .partial(partial)
                .build();
    }

    private Map<String, UserDto> fetchUsersMap(List<String> userIds) {
        if (userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        try {
            return userInternalApi.getUsersByIds(userIds).stream()
                    .collect(Collectors.toMap(UserDto::getId, Function.identity(), (a, b) -> a));
        } catch (Exception e) {
            return Collections.emptyMap();
        }
    }
}
