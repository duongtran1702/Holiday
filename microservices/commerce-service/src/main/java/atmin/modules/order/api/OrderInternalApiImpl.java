package atmin.modules.order.api;

import atmin.modules.order.entity.Order;
import atmin.modules.order.entity.OrderStatus;
import atmin.modules.order.repository.OrderItemRepository;
import atmin.modules.order.repository.OrderRepository;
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
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class OrderInternalApiImpl implements OrderInternalApi, OrderReportingApi {

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;

    @Override
    @Transactional(readOnly = true)
    public OrderDto getOrderByCode(Long orderCode) {
        return orderRepository.findByOrderCode(orderCode).map(this::mapToDto).orElse(null);
    }

    @Override
    @Transactional(readOnly = true)
    public OrderDto getOrderById(String orderId) {
        return orderRepository.findById(orderId).map(this::mapToDto).orElse(null);
    }

    @Override
    @Transactional(readOnly = true)
    public OrderReturnBasisData getReturnBasisData(String orderId, String userId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đơn hàng: " + orderId));
        if (!order.getUserId().equals(userId)) {
            throw new IllegalArgumentException("Bạn không có quyền truy cập đơn hàng này");
        }
        return OrderReturnBasisData.builder()
                .orderId(order.getId())
                .orderCode(order.getOrderCode())
                .userId(order.getUserId())
                .orderStatus(order.getStatus())
                .shippingStatus(order.getShippingStatus())
                .paymentMethod(order.getPaymentMethod())
                .subtotal(order.getSubtotal())
                .discountAmount(order.getDiscountAmount())
                .shippingFee(order.getShippingFee())
                .totalAmount(order.getTotalAmount())
                .deliveredAt(order.getDeliveredAt() != null ? order.getDeliveredAt() : order.getUpdatedAt())
                .items(orderItemRepository.findByOrderId(order.getId()).stream()
                        .map(i -> OrderReturnBasisData.OrderLineData.builder()
                                .orderItemId(i.getId())
                                .productId(i.getProductId())
                                .productName(i.getProductName())
                                .imageUrl(i.getProductImageUrl())
                                .selectedSize(i.getSelectedSize())
                                .selectedColor(i.getSelectedColor())
                                .unitPrice(i.getPrice())
                                .purchasedQuantity(i.getQuantity())
                                .build())
                        .toList())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public DashboardOrderMetricsDto getDashboardOrderMetrics() {
        LocalDateTime startOfDay = LocalDateTime.of(LocalDate.now(), LocalTime.MIN);
        LocalDateTime endOfDay = LocalDateTime.of(LocalDate.now(), LocalTime.MAX);

        List<Order> todayOrders = orderRepository.findByCreatedAtBetween(startOfDay, endOfDay);
        BigDecimal todayRevenue = todayOrders.stream()
                .filter(this::isRevenueOrder)
                .map(Order::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<OrderSummaryDto> recentOrders = orderRepository.findAll(
                PageRequest.of(0, 5, Sort.by(Sort.Direction.DESC, "createdAt"))
        ).getContent().stream().map(this::mapToSummaryDto).toList();

        YearMonth currentMonth = YearMonth.now();
        LocalDateTime sevenMonthsStart = currentMonth.minusMonths(6).atDay(1).atStartOfDay();
        List<Order> recentSevenMonthsOrders = orderRepository.findByCreatedAtGreaterThanEqual(sevenMonthsStart);

        List<Map<String, Object>> revenueChartData = new ArrayList<>();
        for (int i = 6; i >= 0; i--) {
            YearMonth targetMonth = currentMonth.minusMonths(i);
            LocalDateTime startOfMonth = targetMonth.atDay(1).atStartOfDay();
            LocalDateTime endOfMonth = targetMonth.atEndOfMonth().atTime(23, 59, 59);

            BigDecimal revenue = recentSevenMonthsOrders.stream()
                    .filter(o -> !o.getCreatedAt().isBefore(startOfMonth) && !o.getCreatedAt().isAfter(endOfMonth))
                    .filter(this::isRevenueOrder)
                    .map(Order::getTotalAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            Map<String, Object> monthData = new HashMap<>();
            monthData.put("month", "T" + targetMonth.getMonthValue());
            monthData.put("revenue", revenue.divide(BigDecimal.valueOf(1_000_000), 2, RoundingMode.HALF_UP));
            revenueChartData.add(monthData);
        }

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
        long processingCount = statusCounts.getOrDefault(OrderStatus.CONFIRMED, 0L)
                + statusCounts.getOrDefault(OrderStatus.PAID, 0L)
                + statusCounts.getOrDefault(OrderStatus.SHIPPING, 0L);
        long completedCount = statusCounts.getOrDefault(OrderStatus.DELIVERED, 0L)
                + statusCounts.getOrDefault(OrderStatus.COMPLETED, 0L);
        long cancelledCount = statusCounts.getOrDefault(OrderStatus.CANCELLED, 0L);

        List<Map<String, Object>> orderStatusData = List.of(
                createStatusMap("Chờ xử lý", pendingCount, "bg-amber-400", totalOrders),
                createStatusMap("Đang giao", processingCount, "bg-blue-400", totalOrders),
                createStatusMap("Hoàn thành", completedCount, "bg-emerald-400", totalOrders),
                createStatusMap("Đã hủy", cancelledCount, "bg-red-400", totalOrders)
        );

        return DashboardOrderMetricsDto.builder()
                .todayRevenue(todayRevenue)
                .newOrdersCount(todayOrders.size())
                .revenueChartData(revenueChartData)
                .orderStatusData(orderStatusData)
                .recentOrders(recentOrders)
                .build();
    }

    private boolean isRevenueOrder(Order order) {
        if (order.getStatus() == OrderStatus.CANCELLED) {
            return false;
        }
        return "PAID".equalsIgnoreCase(order.getPaymentStatus())
                || order.getStatus() == OrderStatus.PAID
                || order.getStatus() == OrderStatus.COMPLETED;
    }

    private Map<String, Object> createStatusMap(String label, long count, String color, long total) {
        Map<String, Object> map = new HashMap<>();
        map.put("label", label);
        map.put("count", count);
        map.put("color", color);
        map.put("pct", total > 0 ? (count * 100 / total) : 0L);
        return map;
    }

    private OrderDto mapToDto(Order order) {
        return OrderDto.builder()
                .id(order.getId())
                .orderCode(order.getOrderCode())
                .userId(order.getUserId())
                .subtotal(order.getSubtotal())
                .discountAmount(order.getDiscountAmount())
                .shippingFee(order.getShippingFee())
                .totalAmount(order.getTotalAmount())
                .status(order.getStatus())
                .paymentStatus(order.getPaymentStatus())
                .paymentMethod(order.getPaymentMethod())
                .paymentExpiresAt(order.getPaymentExpiresAt())
                .deliveredAt(order.getDeliveredAt())
                .shippingStatus(order.getShippingStatus())
                .estimatedDeliveryDate(order.getEstimatedDeliveryDate())
                .build();
    }

    private OrderSummaryDto mapToSummaryDto(Order order) {
        return OrderSummaryDto.builder()
                .id(order.getId())
                .orderCode(order.getOrderCode())
                .userId(order.getUserId())
                .totalAmount(order.getTotalAmount())
                .status(order.getStatus())
                .paymentStatus(order.getPaymentStatus())
                .paymentMethod(order.getPaymentMethod())
                .shippingStatus(order.getShippingStatus())
                .estimatedDeliveryDate(order.getEstimatedDeliveryDate())
                .createdAt(order.getCreatedAt())
                .fallbackPhone(order.getPhoneNumber())
                .build();
    }
}
