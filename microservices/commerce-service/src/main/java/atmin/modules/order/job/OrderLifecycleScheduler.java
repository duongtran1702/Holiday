package atmin.modules.order.job;

import atmin.modules.order.entity.OrderStatus;
import atmin.modules.order.repository.OrderRepository;
import atmin.modules.order.service.OrderServiceImpl;
import atmin.modules.payment.entity.PaymentMethod;
import atmin.shared.client.aftersales.AftersalesClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
@RequiredArgsConstructor
@Slf4j
public class OrderLifecycleScheduler {

    private static final int AUTO_COMPLETE_DAYS = 7;

    private final OrderRepository orderRepository;
    private final OrderServiceImpl orderService;
    private final AftersalesClient aftersalesClient;

    @Scheduled(fixedDelay = 60_000)
    public void cancelExpiredPayosOrders() {
        List<String> expiredIds = orderRepository.findExpiredUnpaidOrderIds(
                PaymentMethod.PAYOS, OrderStatus.PENDING_PAYMENT, LocalDateTime.now());
        if (expiredIds.isEmpty()) {
            return;
        }
        log.info("[OrderScheduler] Phát hiện {} đơn PayOS quá hạn 15 phút, tiến hành hủy và hoàn kho...", expiredIds.size());
        for (String orderId : expiredIds) {
            try {
                orderService.cancelExpiredPayosOrder(orderId);
            } catch (Exception ex) {
                log.error("[OrderScheduler] Lỗi hủy đơn quá hạn {}: {}", orderId, ex.getMessage());
            }
        }
    }

    @Scheduled(fixedDelay = 3_600_000)
    public void autoCompleteDeliveredOrders() {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(AUTO_COMPLETE_DAYS);
        List<String> eligibleIds = orderRepository.findDeliveredOrderIdsBefore(OrderStatus.DELIVERED, cutoff);
        if (eligibleIds.isEmpty()) {
            return;
        }

        Set<String> openReturnIds;
        try {
            List<String> open = aftersalesClient.getOpenReturnOrders(eligibleIds);
            openReturnIds = open != null ? new HashSet<>(open) : new HashSet<>(eligibleIds);
        } catch (Exception ex) {
            log.warn("[OrderScheduler] Không thể kiểm tra đơn đổi trả mở trên aftersales-service, tạm hoãn auto-complete: {}", ex.getMessage());
            return;
        }

        for (String orderId : eligibleIds) {
            if (openReturnIds.contains(orderId)) {
                continue;
            }
            try {
                orderService.autoCompleteDeliveredOrder(orderId);
            } catch (Exception ex) {
                log.error("[OrderScheduler] Lỗi tự động hoàn tất đơn {}: {}", orderId, ex.getMessage());
            }
        }
    }
}
