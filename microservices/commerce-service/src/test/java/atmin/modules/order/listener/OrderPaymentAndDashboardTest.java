package atmin.modules.order.listener;

import atmin.commerce.infrastructure.OutboxService;
import atmin.modules.dashboard.api.DashboardResponse;
import atmin.modules.dashboard.service.DashboardService;
import atmin.modules.order.api.DashboardOrderMetricsDto;
import atmin.modules.order.api.OrderReportingApi;
import atmin.modules.order.entity.Order;
import atmin.modules.order.entity.OrderStatus;
import atmin.modules.order.repository.OrderEventRepository;
import atmin.modules.order.repository.OrderItemRepository;
import atmin.modules.order.repository.OrderRepository;
import atmin.modules.order.service.IOrderEmailService;
import atmin.modules.payment.api.InvoiceDto;
import atmin.modules.payment.api.PaymentInternalApi;
import atmin.modules.payment.api.PayosWebhookVerifiedEvent;
import atmin.modules.product.api.LowStockVariantDto;
import atmin.modules.product.api.ProductInternalApi;
import atmin.modules.user.api.UserInternalApi;
import atmin.shared.client.aftersales.AftersalesClient;
import atmin.shared.client.user.IdentityStatsClient;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class OrderPaymentAndDashboardTest {

    @Test
    void lateWebhookOnCancelledOrderCreatesPendingRefundAndSetsRefundPending() {
        OrderRepository orderRepo = mock(OrderRepository.class);
        OrderItemRepository itemRepo = mock(OrderItemRepository.class);
        OrderEventRepository eventRepo = mock(OrderEventRepository.class);
        PaymentInternalApi paymentApi = mock(PaymentInternalApi.class);
        OutboxService outbox = mock(OutboxService.class);
        IOrderEmailService emailService = mock(IOrderEmailService.class);

        OrderPaymentCoordinator coordinator = new OrderPaymentCoordinator(
                orderRepo, itemRepo, eventRepo, paymentApi, outbox, emailService);

        Order cancelledOrder = Order.builder()
                .id("ord-1")
                .orderCode(123456L)
                .totalAmount(BigDecimal.valueOf(250_000))
                .status(OrderStatus.CANCELLED)
                .paymentStatus("UNPAID")
                .build();

        when(orderRepo.findByOrderCodeForUpdate(123456L)).thenReturn(Optional.of(cancelledOrder));
        when(paymentApi.createPendingRefundIfAbsent(eq("ord-1"), eq(BigDecimal.valueOf(250_000)), anyString()))
                .thenReturn(true);

        coordinator.onPayosWebhookVerified(new PayosWebhookVerifiedEvent(123456L, 250_000L, "TX-99"));

        assertEquals("REFUND_PENDING", cancelledOrder.getPaymentStatus());
        verify(paymentApi).recordAnomaly(123456L, BigDecimal.valueOf(250_000), BigDecimal.valueOf(250_000), "LATE_WEBHOOK_ON_CANCELLED");
        verify(paymentApi, never()).recordPaidInvoice(any(), any(), any());
    }

    @Test
    void amountMismatchRecordsAnomalyWithoutConfirmingOrder() {
        OrderRepository orderRepo = mock(OrderRepository.class);
        PaymentInternalApi paymentApi = mock(PaymentInternalApi.class);
        OrderPaymentCoordinator coordinator = new OrderPaymentCoordinator(
                orderRepo, mock(OrderItemRepository.class), mock(OrderEventRepository.class),
                paymentApi, mock(OutboxService.class), mock(IOrderEmailService.class));

        Order order = Order.builder()
                .id("ord-2")
                .orderCode(999L)
                .totalAmount(BigDecimal.valueOf(300_000))
                .status(OrderStatus.PENDING_PAYMENT)
                .paymentStatus("UNPAID")
                .build();

        when(orderRepo.findByOrderCodeForUpdate(999L)).thenReturn(Optional.of(order));

        coordinator.onPayosWebhookVerified(new PayosWebhookVerifiedEvent(999L, 100_000L, "TX-1"));

        assertEquals(OrderStatus.PENDING_PAYMENT, order.getStatus());
        verify(paymentApi).recordAnomaly(999L, BigDecimal.valueOf(300_000), BigDecimal.valueOf(100_000), "AMOUNT_MISMATCH");
    }

    @Test
    void validPayosWebhookConfirmsOrderAndEmitsPaymentSucceeded() {
        OrderRepository orderRepo = mock(OrderRepository.class);
        OrderItemRepository itemRepo = mock(OrderItemRepository.class);
        OrderEventRepository eventRepo = mock(OrderEventRepository.class);
        PaymentInternalApi paymentApi = mock(PaymentInternalApi.class);
        OutboxService outbox = mock(OutboxService.class);
        IOrderEmailService emailService = mock(IOrderEmailService.class);

        OrderPaymentCoordinator coordinator = new OrderPaymentCoordinator(
                orderRepo, itemRepo, eventRepo, paymentApi, outbox, emailService);

        Order order = Order.builder()
                .id("ord-3")
                .orderCode(777L)
                .userId("u-1")
                .totalAmount(BigDecimal.valueOf(400_000))
                .status(OrderStatus.PENDING_PAYMENT)
                .paymentStatus("UNPAID")
                .build();

        when(orderRepo.findByOrderCodeForUpdate(777L)).thenReturn(Optional.of(order));
        when(paymentApi.recordPaidInvoice("ord-3", BigDecimal.valueOf(400_000), "TX-777"))
                .thenReturn(InvoiceDto.builder()
                        .id("inv-1")
                        .orderId("ord-3")
                        .invoiceNumber("INV-777")
                        .issuedDate(LocalDateTime.now())
                        .totalAmount(BigDecimal.valueOf(400_000))
                        .build());

        coordinator.onPayosWebhookVerified(new PayosWebhookVerifiedEvent(777L, 400_000L, "TX-777"));

        assertEquals(OrderStatus.CONFIRMED, order.getStatus());
        assertEquals("PAID", order.getPaymentStatus());
        verify(outbox).recordCommerceEvent(eq("PAYMENT"), eq("ord-3"), eq("PAYMENT_SUCCEEDED"), any());
    }

    @Test
    void dashboardSetsPartialTrueWhenAftersalesUnavailable() {
        OrderReportingApi reportingApi = mock(OrderReportingApi.class);
        ProductInternalApi productApi = mock(ProductInternalApi.class);
        UserInternalApi userApi = mock(UserInternalApi.class);
        IdentityStatsClient identityStats = mock(IdentityStatsClient.class);
        AftersalesClient aftersalesClient = mock(AftersalesClient.class);

        when(reportingApi.getDashboardOrderMetrics()).thenReturn(DashboardOrderMetricsDto.builder()
                .todayRevenue(BigDecimal.TEN)
                .newOrdersCount(1)
                .revenueChartData(List.of())
                .orderStatusData(List.of())
                .recentOrders(List.of())
                .build());
        when(productApi.getLowStockVariants()).thenReturn(List.of(LowStockVariantDto.builder()
                .variantId("v1").productId("p1").productName("Polo").sku("SKU1").quantity(2).lowStockThreshold(5).build()));
        when(identityStats.countNewCustomers(any(), any())).thenReturn(Map.of("count", 3L));
        when(userApi.getAllUsers()).thenReturn(List.of());
        when(aftersalesClient.getReturnStats()).thenThrow(new RuntimeException("Connection refused"));

        DashboardService service = new DashboardService(reportingApi, productApi, userApi, identityStats, aftersalesClient);
        DashboardResponse res = service.getDashboardMetrics();

        assertTrue(res.isPartial());
        assertEquals(1, res.getLowStockSkuCount());
        assertEquals(3, res.getNewCustomersToday());
    }
}
