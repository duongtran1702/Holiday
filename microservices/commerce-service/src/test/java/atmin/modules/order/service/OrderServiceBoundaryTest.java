package atmin.modules.order.service;

import atmin.commerce.infrastructure.OutboxService;
import atmin.common.exception.ResourceNotFoundException;
import atmin.modules.notification.api.NotificationInternalApi;
import atmin.modules.order.dto.OrderRequest;
import atmin.modules.order.dto.OrderResponse;
import atmin.modules.order.entity.Order;
import atmin.modules.order.entity.OrderStatus;
import atmin.modules.payment.entity.PaymentMethod;
import atmin.modules.product.api.ProductDto;
import atmin.modules.product.api.StockReservationResult;
import atmin.modules.order.repository.OrderEventRepository;
import atmin.modules.order.repository.OrderItemRepository;
import atmin.modules.order.repository.OrderRepository;
import atmin.modules.payment.api.PaymentInternalApi;
import atmin.modules.product.api.ProductInternalApi;
import atmin.modules.promotion.api.PromotionInternalApi;
import atmin.modules.user.api.UserDto;
import atmin.modules.user.api.UserInternalApi;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OrderServiceBoundaryTest {

    private OrderServiceImpl createService(OrderRepository orderRepo, OrderItemRepository itemRepo, UserInternalApi userApi) {
        return new OrderServiceImpl(
                orderRepo,
                itemRepo,
                mock(OrderEventRepository.class),
                mock(ProductInternalApi.class),
                mock(PromotionInternalApi.class),
                mock(PaymentInternalApi.class),
                userApi,
                mock(IOrderEmailService.class),
                mock(NotificationInternalApi.class),
                mock(OutboxService.class),
                mock(TransactionTemplate.class)
        );
    }

    @Test
    void cancelOrderThrowsAccessDeniedOnIdorAttempt() {
        OrderRepository orderRepo = mock(OrderRepository.class);
        OrderItemRepository itemRepo = mock(OrderItemRepository.class);
        UserInternalApi userApi = mock(UserInternalApi.class);
        OrderServiceImpl service = createService(orderRepo, itemRepo, userApi);

        UserDto attacker = UserDto.builder().id("user-2").email("attacker@test.com").build();
        Order targetOrder = Order.builder().id("ord-1").userId("user-1").status(OrderStatus.PENDING).build();

        when(userApi.getUserByEmail("attacker@test.com")).thenReturn(attacker);
        when(orderRepo.findByIdForUpdate("ord-1")).thenReturn(Optional.of(targetOrder));
        when(itemRepo.findByOrderId("ord-1")).thenReturn(List.of());

        assertThrows(AccessDeniedException.class, () -> service.cancelOrder("attacker@test.com", "ord-1"));
    }

    @Test
    void cancelOrderThrowsNotFoundWhenOrderMissing() {
        OrderRepository orderRepo = mock(OrderRepository.class);
        UserInternalApi userApi = mock(UserInternalApi.class);
        OrderServiceImpl service = createService(orderRepo, mock(OrderItemRepository.class), userApi);

        when(userApi.getUserByEmail("u@test.com")).thenReturn(UserDto.builder().id("u-1").build());
        when(orderRepo.findByIdForUpdate("missing")).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.cancelOrder("u@test.com", "missing"));
    }

    @Test
    void cancelOrderThrowsIllegalStateWhenOrderAlreadyDelivered() {
        OrderRepository orderRepo = mock(OrderRepository.class);
        OrderItemRepository itemRepo = mock(OrderItemRepository.class);
        UserInternalApi userApi = mock(UserInternalApi.class);
        OrderServiceImpl service = createService(orderRepo, itemRepo, userApi);

        UserDto owner = UserDto.builder().id("user-1").email("owner@test.com").build();
        Order deliveredOrder = Order.builder().id("ord-1").userId("user-1").status(OrderStatus.DELIVERED).build();

        when(userApi.getUserByEmail("owner@test.com")).thenReturn(owner);
        when(orderRepo.findByIdForUpdate("ord-1")).thenReturn(Optional.of(deliveredOrder));
        when(itemRepo.findByOrderId("ord-1")).thenReturn(List.of());

        assertThrows(IllegalStateException.class, () -> service.cancelOrder("owner@test.com", "ord-1"));
    }

    @Test
    void createOrderChargesEffectiveSalePriceWhenProductIsOnSale() {
        OrderRepository orderRepo = mock(OrderRepository.class);
        OrderItemRepository itemRepo = mock(OrderItemRepository.class);
        OrderEventRepository eventRepo = mock(OrderEventRepository.class);
        ProductInternalApi productApi = mock(ProductInternalApi.class);
        UserInternalApi userApi = mock(UserInternalApi.class);
        TransactionTemplate txTemplate = mock(TransactionTemplate.class);
        when(txTemplate.execute(any())).thenAnswer(inv -> {
            org.springframework.transaction.support.TransactionCallback<?> cb = inv.getArgument(0);
            return cb.doInTransaction(mock(org.springframework.transaction.TransactionStatus.class));
        });

        OrderServiceImpl service = new OrderServiceImpl(
                orderRepo, itemRepo, eventRepo, productApi,
                mock(PromotionInternalApi.class), mock(PaymentInternalApi.class),
                userApi, mock(IOrderEmailService.class), mock(NotificationInternalApi.class),
                mock(OutboxService.class), txTemplate
        );

        when(userApi.getUserByEmail("buyer@test.com"))
                .thenReturn(UserDto.builder().id("u-1").email("buyer@test.com").fullName("Buyer").phoneNumber("0901234567").build());
        when(productApi.getProductsByIds(anyList())).thenReturn(List.of(
                ProductDto.builder()
                        .id("p-1").name("Áo Polo").status("ACTIVE")
                        .price(BigDecimal.valueOf(200_000))
                        .salePrice(BigDecimal.valueOf(120_000))
                        .build()
        ));
        when(productApi.reserveStockForOrder(anyString(), anyString(), anyList())).thenReturn(List.of(
                StockReservationResult.builder().productId("p-1").variant("M-Đen").variantId("v-1").sku("SKU-1").build()
        ));
        when(orderRepo.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderRequest.OrderItemDto item = new OrderRequest.OrderItemDto();
        item.setProductId("p-1");
        item.setQuantity(2);
        item.setSelectedSize("M");
        item.setSelectedColor("Đen");
        OrderRequest req = new OrderRequest();
        req.setShippingAddress("123 Lê Lợi");
        req.setPhoneNumber("0901234567");
        req.setPaymentMethod(PaymentMethod.COD);
        req.setItems(List.of(item));

        OrderResponse res = service.createOrder("buyer@test.com", req);
        assertEquals(BigDecimal.valueOf(240_000), res.getTotalAmount());
    }

    @Test
    void createOrderSupportsSizeOnlyVariantWithoutSelectedColor() {
        OrderRepository orderRepo = mock(OrderRepository.class);
        OrderItemRepository itemRepo = mock(OrderItemRepository.class);
        OrderEventRepository eventRepo = mock(OrderEventRepository.class);
        ProductInternalApi productApi = mock(ProductInternalApi.class);
        UserInternalApi userApi = mock(UserInternalApi.class);
        TransactionTemplate txTemplate = mock(TransactionTemplate.class);
        when(txTemplate.execute(any())).thenAnswer(inv -> {
            org.springframework.transaction.support.TransactionCallback<?> cb = inv.getArgument(0);
            return cb.doInTransaction(mock(org.springframework.transaction.TransactionStatus.class));
        });

        OrderServiceImpl service = new OrderServiceImpl(
                orderRepo, itemRepo, eventRepo, productApi,
                mock(PromotionInternalApi.class), mock(PaymentInternalApi.class),
                userApi, mock(IOrderEmailService.class), mock(NotificationInternalApi.class),
                mock(OutboxService.class), txTemplate
        );

        when(userApi.getUserByEmail("buyer@test.com"))
                .thenReturn(UserDto.builder().id("u-1").email("buyer@test.com").fullName("Buyer").phoneNumber("0901234567").build());
        when(productApi.getProductsByIds(anyList())).thenReturn(List.of(
                ProductDto.builder()
                        .id("p-1").name("Áo Polo").status("ACTIVE")
                        .price(BigDecimal.valueOf(200_000))
                        .build()
        ));
        when(productApi.reserveStockForOrder(anyString(), anyString(),
                org.mockito.ArgumentMatchers.argThat(list -> list.size() == 1 && "L".equals(list.getFirst().getVariant()))))
                .thenReturn(List.of(
                        StockReservationResult.builder().productId("p-1").variant("L").variantId("v-l").sku("SKU-L").build()
                ));
        when(orderRepo.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderRequest.OrderItemDto item = new OrderRequest.OrderItemDto();
        item.setProductId("p-1");
        item.setQuantity(1);
        item.setSelectedSize("L");
        item.setSelectedColor("");
        OrderRequest req = new OrderRequest();
        req.setShippingAddress("123 Lê Lợi, Q1");
        req.setPhoneNumber("0901234567");
        req.setPaymentMethod(PaymentMethod.COD);
        req.setItems(List.of(item));

        OrderResponse res = service.createOrder("buyer@test.com", req);
        assertEquals(BigDecimal.valueOf(200_000), res.getTotalAmount());
    }
}
