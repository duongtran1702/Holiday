package atmin.modules.dashboard.service;

import atmin.modules.dashboard.api.DashboardResponse;
import atmin.modules.order.dto.OrderResponse;
import atmin.modules.order.entity.Order;
import atmin.modules.order.entity.OrderStatus;
import atmin.modules.order.repository.OrderRepository;
import atmin.modules.product.api.ProductDto;
import atmin.modules.product.api.ProductInternalApi;
import atmin.modules.user.api.UserDto;
import atmin.modules.user.api.UserInternalApi;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DashboardService {

    private final OrderRepository orderRepository;
    private final ProductInternalApi productInternalApi;
    private final UserInternalApi userInternalApi;

    @Transactional(readOnly = true)
    public DashboardResponse getDashboardMetrics() {
        LocalDateTime startOfDay = LocalDateTime.of(LocalDate.now(), LocalTime.MIN);
        LocalDateTime endOfDay = LocalDateTime.of(LocalDate.now(), LocalTime.MAX);

        List<Order> todayOrders = orderRepository.findByCreatedAtBetween(startOfDay, endOfDay);

        BigDecimal todayRevenue = todayOrders.stream()
                .filter(this::isRevenueOrder)
                .map(Order::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        int newOrdersCount = todayOrders.size();

        List<Order> recentOrdersEntities = orderRepository.findAll(
                PageRequest.of(0, 5, Sort.by(Sort.Direction.DESC, "createdAt"))
        ).getContent();

        List<String> recentUserIds = recentOrdersEntities.stream()
                .map(Order::getUserId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<String, UserDto> recentUserMap = fetchUsersMap(recentUserIds);

        List<OrderResponse> recentOrders = recentOrdersEntities.stream()
                .map(o -> {
                    UserDto u = recentUserMap.get(o.getUserId());
                    String cName = u != null ? u.getFullName() : "Unknown";
                    String cEmail = u != null ? u.getEmail() : "";
                    String cPhone = u != null ? u.getPhoneNumber() : o.getPhoneNumber();
                    return OrderResponse.fromEntity(o, null, cName, cEmail, cPhone);
                })
                .toList();

        List<ProductDto> products = productInternalApi.getAllProducts();
        List<Map<String, Object>> lowStockProducts = new ArrayList<>();
        long lowStockSkuCount = 0;

        for (ProductDto p : products) {
            if (p.getStock() != null) {
                for (Map.Entry<String, Integer> entry : p.getStock().entrySet()) {
                    if (entry.getValue() <= 5) {
                        lowStockSkuCount++;
                        Map<String, Object> map = new HashMap<>();
                        map.put("sku", entry.getKey());
                        map.put("stock", entry.getValue());
                        lowStockProducts.add(map);
                    }
                }
            }
        }

        lowStockProducts.sort(Comparator.comparing(m -> (Integer) m.get("stock")));
        if (lowStockProducts.size() > 5) {
            lowStockProducts = lowStockProducts.subList(0, 5);
        }

        List<UserDto> users = userInternalApi.getAllUsers();
        long activeAgents = 0;
        long totalCustomers = 0;
        long newCustomersToday = 0;
        if (users != null) {
            activeAgents = users.stream()
                    .filter(u -> "ACTIVE".equalsIgnoreCase(u.getStatus())
                            && u.getRoles() != null
                            && u.getRoles().stream().anyMatch(r -> r.equalsIgnoreCase("AGENT")))
                    .count();

            List<UserDto> customers = users.stream()
                    .filter(u -> u.getRoles() != null
                            && u.getRoles().stream().anyMatch(r -> r.equalsIgnoreCase("CUSTOMER")))
                    .toList();

            totalCustomers = customers.size();
            newCustomersToday = customers.stream()
                    .filter(u -> u.getCreatedAt() != null
                            && !u.getCreatedAt().isBefore(startOfDay)
                            && !u.getCreatedAt().isAfter(endOfDay))
                    .count();
        }

        Set<String> agentUserIds = users == null ? Set.of() : users.stream()
                .filter(user -> user.getRoles() != null
                        && user.getRoles().stream().anyMatch(role -> "AGENT".equalsIgnoreCase(role)))
                .map(UserDto::getId)
                .collect(Collectors.toSet());

        // Query only orders from the last 7 months instead of loading the entire table
        YearMonth currentMonth = YearMonth.now();
        LocalDateTime sevenMonthsStart = currentMonth.minusMonths(6).atDay(1).atStartOfDay();
        List<Order> recentSevenMonthsOrders = orderRepository.findByCreatedAtGreaterThanEqual(sevenMonthsStart);

        List<Map<String, Object>> revenueChartData = new ArrayList<>();
        for (int i = 6; i >= 0; i--) {
            YearMonth targetMonth = currentMonth.minusMonths(i);
            LocalDateTime startOfMonth = targetMonth.atDay(1).atStartOfDay();
            LocalDateTime endOfMonth = targetMonth.atEndOfMonth().atTime(23, 59, 59);

            List<Order> revenueOrders = recentSevenMonthsOrders.stream()
                    .filter(o -> !o.getCreatedAt().isBefore(startOfMonth) && !o.getCreatedAt().isAfter(endOfMonth))
                    .filter(this::isRevenueOrder)
                    .toList();

            BigDecimal b2cRevenue = sumRevenue(revenueOrders, agentUserIds, false);
            BigDecimal b2bRevenue = sumRevenue(revenueOrders, agentUserIds, true);

            Map<String, Object> monthData = new HashMap<>();
            monthData.put("month", "T" + targetMonth.getMonthValue());
            monthData.put("b2c", b2cRevenue.divide(BigDecimal.valueOf(1000000), 2, RoundingMode.HALF_UP));
            monthData.put("b2b", b2bRevenue.divide(BigDecimal.valueOf(1000000), 2, RoundingMode.HALF_UP));
            revenueChartData.add(monthData);
        }

        // Aggregate status counts directly in MySQL instead of scanning all rows in Java
        Map<OrderStatus, Long> statusCounts = new EnumMap<>(OrderStatus.class);
        long totalOrders = 0;
        for (Object[] row : orderRepository.countOrdersByStatus()) {
            OrderStatus status = (OrderStatus) row[0];
            long count = ((Number) row[1]).longValue();
            statusCounts.put(status, count);
            totalOrders += count;
        }

        long pendingCount = statusCounts.getOrDefault(OrderStatus.PENDING, 0L)
                + statusCounts.getOrDefault(OrderStatus.PENDING_PAYMENT, 0L);
        long processingCount = statusCounts.getOrDefault(OrderStatus.PAID, 0L);
        long completedCount = statusCounts.getOrDefault(OrderStatus.COMPLETED, 0L);
        long cancelledCount = statusCounts.getOrDefault(OrderStatus.CANCELLED, 0L);

        List<Map<String, Object>> orderStatusData = new ArrayList<>();
        orderStatusData.add(createStatusMap("Chờ xử lý", pendingCount, "bg-amber-400", totalOrders));
        orderStatusData.add(createStatusMap("Đang giao", processingCount, "bg-blue-400", totalOrders));
        orderStatusData.add(createStatusMap("Hoàn thành", completedCount, "bg-emerald-400", totalOrders));
        orderStatusData.add(createStatusMap("Đã hủy", cancelledCount, "bg-red-400", totalOrders));

        return DashboardResponse.builder()
                .todayRevenue(todayRevenue)
                .newOrders(newOrdersCount)
                .lowStockSkuCount((int) lowStockSkuCount)
                .activeAgents((int) activeAgents)
                .totalCustomers((int) totalCustomers)
                .newCustomersToday((int) newCustomersToday)
                .revenueChartData(revenueChartData)
                .orderStatusData(orderStatusData)
                .lowStockProducts(lowStockProducts)
                .recentOrders(recentOrders)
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

    private Map<String, Object> createStatusMap(String label, long count, String color, long total) {
        Map<String, Object> map = new HashMap<>();
        map.put("label", label);
        map.put("count", count);
        map.put("color", color);
        long pct = total > 0 ? (count * 100 / total) : 0;
        map.put("pct", pct);
        return map;
    }

    private boolean isRevenueOrder(Order order) {
        return order.getStatus() == OrderStatus.PAID || order.getStatus() == OrderStatus.COMPLETED;
    }

    private BigDecimal sumRevenue(List<Order> orders, Set<String> agentUserIds, boolean b2b) {
        return orders.stream()
                .filter(order -> agentUserIds.contains(order.getUserId()) == b2b)
                .map(Order::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
