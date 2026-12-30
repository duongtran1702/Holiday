package atmin.modules.order.listener;

import atmin.commerce.infrastructure.OutboxService;
import atmin.common.event.AftersalesEvents.RefundCompletedEvent;
import atmin.common.event.CommerceEvents.PaymentSucceededEvent;
import atmin.modules.order.entity.Order;
import atmin.modules.order.entity.OrderEvent;
import atmin.modules.order.entity.OrderStatus;
import atmin.modules.order.repository.OrderEventRepository;
import atmin.modules.order.repository.OrderItemRepository;
import atmin.modules.order.repository.OrderRepository;
import atmin.modules.order.service.IOrderEmailService;
import atmin.modules.payment.api.InvoiceDto;
import atmin.modules.payment.api.PaymentInternalApi;
import atmin.modules.payment.api.PayosWebhookVerifiedEvent;
import atmin.modules.payment.api.RefundDoneDomainEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;

@Component
@RequiredArgsConstructor
@Slf4j
public class OrderPaymentCoordinator {

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderEventRepository orderEventRepository;
    private final PaymentInternalApi paymentInternalApi;
    private final OutboxService outboxService;
    private final IOrderEmailService orderEmailService;

    @EventListener
    @Transactional
    public void onPayosWebhookVerified(PayosWebhookVerifiedEvent event) {
        Order order = orderRepository.findByOrderCodeForUpdate(event.orderCode())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đơn hàng với mã: " + event.orderCode()));

        BigDecimal expectedAmount = order.getTotalAmount() != null ? order.getTotalAmount() : BigDecimal.ZERO;
        BigDecimal receivedAmount = event.amount() != null ? BigDecimal.valueOf(event.amount()) : expectedAmount;

        if (event.amount() != null && expectedAmount.longValue() != event.amount()) {
            paymentInternalApi.recordAnomaly(event.orderCode(), expectedAmount, receivedAmount, "AMOUNT_MISMATCH");
            return;
        }

        if (order.getStatus() == OrderStatus.CANCELLED) {
            paymentInternalApi.recordAnomaly(event.orderCode(), expectedAmount, receivedAmount, "LATE_WEBHOOK_ON_CANCELLED");
            boolean created = paymentInternalApi.createPendingRefundIfAbsent(
                    order.getId(),
                    receivedAmount,
                    "Thanh toán PayOS muộn sau khi đơn #" + event.orderCode() + " đã hủy");
            if (created) {
                order.setPaymentStatus("REFUND_PENDING");
                orderRepository.save(order);
                orderEventRepository.save(OrderEvent.builder()
                        .orderId(order.getId())
                        .fromStatus(order.getStatus().name())
                        .toStatus(order.getStatus().name())
                        .actor("PAYOS")
                        .reason("PayOS webhook về muộn sau khi đơn đã hủy, chuyển REFUND_PENDING")
                        .build());
            }
            return;
        }

        if ("PAID".equalsIgnoreCase(order.getPaymentStatus())
                || (order.getStatus() != OrderStatus.PENDING_PAYMENT && order.getStatus() != OrderStatus.PENDING)) {
            log.info("Idempotent PayOS webhook ignored for orderCode {} (status={}, paymentStatus={})",
                    event.orderCode(), order.getStatus(), order.getPaymentStatus());
            return;
        }

        InvoiceDto invoice = paymentInternalApi.recordPaidInvoice(
                order.getId(), expectedAmount, event.transactionReference());

        OrderStatus oldStatus = order.getStatus();
        order.setPaymentStatus("PAID");
        order.setStatus(OrderStatus.CONFIRMED);
        orderRepository.save(order);

        orderEventRepository.save(OrderEvent.builder()
                .orderId(order.getId())
                .fromStatus(oldStatus.name())
                .toStatus(OrderStatus.CONFIRMED.name())
                .actor("PAYOS")
                .reason("Xác nhận thanh toán PayOS thành công (" + invoice.getInvoiceNumber() + ")")
                .build());

        outboxService.recordCommerceEvent(
                "PAYMENT",
                order.getId(),
                "PAYMENT_SUCCEEDED",
                new PaymentSucceededEvent(
                        order.getId(),
                        order.getOrderCode(),
                        order.getUserId(),
                        event.transactionReference(),
                        invoice.getInvoiceNumber(),
                        invoice.getIssuedDate(),
                        invoice.getTotalAmount()
                ));

        order.setOrderItems(orderItemRepository.findByOrderId(order.getId()));
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    orderEmailService.sendPaymentSuccessEmail(
                            order,
                            invoice.getInvoiceNumber(),
                            invoice.getIssuedDate(),
                            invoice.getTotalAmount(),
                            event.transactionReference());
                }
            });
        } else {
            orderEmailService.sendPaymentSuccessEmail(
                    order, invoice.getInvoiceNumber(), invoice.getIssuedDate(),
                    invoice.getTotalAmount(), event.transactionReference());
        }
    }

    @EventListener
    @Transactional
    public void onRefundDone(RefundDoneDomainEvent event) {
        Order order = orderRepository.findByIdForUpdate(event.orderId()).orElse(null);
        String userId = null;
        if (order != null) {
            userId = order.getUserId();
            order.setPaymentStatus("REFUNDED");
            orderRepository.save(order);

            orderEventRepository.save(OrderEvent.builder()
                    .orderId(order.getId())
                    .fromStatus(order.getStatus().name())
                    .toStatus(order.getStatus().name())
                    .actor(event.adminId())
                    .reason("Hoàn tiền thành công (Mã tham chiếu: " + event.bankReference() + ")")
                    .build());
        }

        outboxService.recordCommerceEvent(
                "PAYMENT_REFUND",
                event.refundId(),
                "REFUND_COMPLETED",
                new RefundCompletedEvent(
                        event.refundId(),
                        event.orderId(),
                        event.returnRequestId(),
                        userId,
                        event.amount()
                ));
    }
}
