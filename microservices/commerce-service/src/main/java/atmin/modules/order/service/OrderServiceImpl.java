package atmin.modules.order.service;

import atmin.commerce.infrastructure.OutboxService;
import atmin.common.exception.ResourceNotFoundException;
import atmin.common.event.OrderEvents.OrderCancelledEvent;
import atmin.common.event.OrderEvents.OrderCreatedEvent;
import atmin.common.event.OrderEvents.OrderItemEventDto;
import atmin.common.event.OrderEvents.OrderStatusUpdatedEvent;
import atmin.modules.notification.api.NotificationInternalApi;
import atmin.modules.order.dto.OrderRequest;
import atmin.modules.order.dto.OrderResponse;
import atmin.modules.order.dto.OrderUpdateRequest;
import atmin.modules.order.entity.EmailStatus;
import atmin.modules.order.entity.Order;
import atmin.modules.order.entity.OrderEvent;
import atmin.modules.order.entity.OrderItem;
import atmin.modules.order.entity.OrderStatus;
import atmin.modules.order.entity.ShippingStatus;
import atmin.modules.order.repository.OrderEventRepository;
import atmin.modules.order.repository.OrderItemRepository;
import atmin.modules.order.repository.OrderRepository;
import atmin.modules.payment.api.InvoiceDto;
import atmin.modules.payment.api.PaymentInternalApi;
import atmin.modules.payment.dto.PaymentRequestDto;
import atmin.modules.payment.entity.PaymentMethod;
import atmin.modules.product.api.ProductDto;
import atmin.modules.product.api.ProductInternalApi;
import atmin.modules.product.api.StockReservationResult;
import atmin.modules.product.api.StockUpdateDto;
import atmin.modules.promotion.api.PromotionInternalApi;
import atmin.modules.user.api.UserDto;
import atmin.modules.user.api.UserInternalApi;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class OrderServiceImpl implements OrderService {

    private static final int PAYOS_EXPIRY_MINUTES = 15;

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderEventRepository orderEventRepository;
    private final ProductInternalApi productInternalApi;
    private final PromotionInternalApi promotionInternalApi;
    private final PaymentInternalApi paymentInternalApi;
    private final UserInternalApi userInternalApi;
    private final IOrderEmailService orderEmailService;
    private final NotificationInternalApi notificationInternalApi;
    private final OutboxService outboxService;
    private final TransactionTemplate transactionTemplate;

    @Override
    public OrderResponse createOrder(String username, OrderRequest request) {
        return createOrder(username, request, null);
    }

    @Override
    public OrderResponse createOrder(String username, OrderRequest request, String idempotencyKey) {
        UserDto user = userInternalApi.getUserByEmail(username);
        String normalizedKey = (idempotencyKey != null && !idempotencyKey.isBlank())
                ? idempotencyKey.trim()
                : null;

        if (normalizedKey != null) {
            Order existing = orderRepository.findByIdempotencyKeyAndUserId(normalizedKey, user.getId()).orElse(null);
            if (existing != null) {
                populateOrderItems(existing);
                return OrderResponse.fromEntity(
                        existing, existing.getPaymentUrl(), user.getFullName(), user.getEmail(), user.getPhoneNumber());
            }
        }

        try {
            userInternalApi.updateUserContactInfo(username, request.getPhoneNumber(), request.getShippingAddress());
        } catch (Exception e) {
            log.warn("Không thể đồng bộ thông tin liên hệ cho {}: {}", username, e.getMessage());
        }

        List<String> productIds = request.getItems().stream()
                .map(OrderRequest.OrderItemDto::getProductId)
                .distinct()
                .toList();
        List<ProductDto> products = productInternalApi.getProductsByIds(productIds);
        Map<String, ProductDto> productMap = products.stream()
                .collect(Collectors.toMap(ProductDto::getId, p -> p));

        BigDecimal subtotal = BigDecimal.ZERO;
        List<OrderItem> draftItems = new ArrayList<>();
        List<StockUpdateDto> stockUpdates = new ArrayList<>();

        for (OrderRequest.OrderItemDto itemDto : request.getItems()) {
            if (itemDto.getQuantity() == null || itemDto.getQuantity() <= 0) {
                throw new IllegalArgumentException("Số lượng sản phẩm phải lớn hơn 0 (sản phẩm: " + itemDto.getProductId() + ")");
            }
            ProductDto product = productMap.get(itemDto.getProductId());
            if (product == null) {
                throw new IllegalArgumentException("Không tìm thấy sản phẩm với ID: " + itemDto.getProductId());
            }
            if (!"ACTIVE".equalsIgnoreCase(product.getStatus())) {
                throw new IllegalArgumentException("Sản phẩm không còn được bán: " + product.getName());
            }

            BigDecimal price = product.resolveEffectivePrice();
            subtotal = subtotal.add(price.multiply(BigDecimal.valueOf(itemDto.getQuantity())));

            String normalizedColor = itemDto.getSelectedColor() != null && !itemDto.getSelectedColor().isBlank()
                    ? itemDto.getSelectedColor().trim()
                    : null;
            String normalizedSize = itemDto.getSelectedSize() != null ? itemDto.getSelectedSize().trim() : "";

            draftItems.add(OrderItem.builder()
                    .productId(product.getId())
                    .productName(product.getName())
                    .productImageUrl(product.getImage())
                    .quantity(itemDto.getQuantity())
                    .price(price)
                    .selectedColor(normalizedColor)
                    .selectedSize(normalizedSize)
                    .build());

            String variant = StockUpdateDto.buildVariantKey(normalizedSize, normalizedColor);
            stockUpdates.add(new StockUpdateDto(product.getId(), variant, itemDto.getQuantity()));
        }

        final BigDecimal orderSubtotal = subtotal;
        final String voucherCode = (request.getVoucherCode() != null && !request.getVoucherCode().isBlank())
                ? request.getVoucherCode().trim()
                : null;

        // Một transaction cục bộ duy nhất: tạo đơn + trừ kho catalog_variants + ghi voucher + order_events + outbox
        Order savedOrder = transactionTemplate.execute(status -> {
            String orderId = UUID.randomUUID().toString();
            long orderCode = (System.currentTimeMillis() % 10_000_000_000L) * 100
                    + ThreadLocalRandom.current().nextInt(100);

            List<StockReservationResult> reserved = productInternalApi
                    .reserveStockForOrder(orderId, user.getId(), stockUpdates);
            Map<String, StockReservationResult> variantMetaMap = reserved.stream()
                    .collect(Collectors.toMap(
                            r -> r.getProductId() + "\u0000" + r.getVariant(),
                            r -> r,
                            (a, b) -> a));

            BigDecimal discountAmount = BigDecimal.ZERO;
            if (voucherCode != null) {
                discountAmount = promotionInternalApi.applyVoucherForOrder(
                        voucherCode, orderSubtotal, user.getId(), orderId);
            }

            BigDecimal shippingFee = BigDecimal.ZERO;
            BigDecimal totalAmount = orderSubtotal.subtract(discountAmount).add(shippingFee).max(BigDecimal.ZERO);

            OrderStatus initialStatus = request.getPaymentMethod() == PaymentMethod.PAYOS
                    ? OrderStatus.PENDING_PAYMENT
                    : OrderStatus.PENDING;

            Order order = Order.builder()
                    .id(orderId)
                    .orderCode(orderCode)
                    .idempotencyKey(normalizedKey)
                    .userId(user.getId())
                    .subtotal(orderSubtotal)
                    .discountAmount(discountAmount)
                    .shippingFee(shippingFee)
                    .totalAmount(totalAmount)
                    .voucherCode(voucherCode)
                    .status(initialStatus)
                    .paymentStatus("UNPAID")
                    .paymentMethod(request.getPaymentMethod())
                    .paymentExpiresAt(request.getPaymentMethod() == PaymentMethod.PAYOS
                            ? LocalDateTime.now().plusMinutes(PAYOS_EXPIRY_MINUTES)
                            : null)
                    .shippingAddress(request.getShippingAddress())
                    .phoneNumber(request.getPhoneNumber())
                    .shippingStatus(ShippingStatus.NOT_SHIPPED)
                    .estimatedDeliveryDate(LocalDate.now().plusDays(3))
                    .build();
            Order persisted = orderRepository.save(order);

            for (OrderItem item : draftItems) {
                item.setOrderId(persisted.getId());
                String key = item.getProductId() + "\u0000"
                        + StockUpdateDto.buildVariantKey(item.getSelectedSize(), item.getSelectedColor());
                StockReservationResult meta = variantMetaMap.get(key);
                if (meta != null) {
                    item.setVariantId(meta.getVariantId());
                    item.setSku(meta.getSku());
                }
            }
            orderItemRepository.saveAll(draftItems);

            orderEventRepository.save(OrderEvent.builder()
                    .orderId(persisted.getId())
                    .fromStatus(null)
                    .toStatus(initialStatus.name())
                    .actor(user.getId())
                    .reason("Khách hàng đặt đơn hàng mới")
                    .build());

            List<OrderItemEventDto> outboxItems = draftItems.stream()
                    .map(item -> new OrderItemEventDto(
                            item.getProductId(),
                            item.getProductName(),
                            StockUpdateDto.buildVariantKey(item.getSelectedSize(), item.getSelectedColor()),
                            item.getQuantity(),
                            item.getPrice()))
                    .toList();
            OrderCreatedEvent createdEvent = new OrderCreatedEvent(
                    persisted.getId(),
                    persisted.getId(),
                    persisted.getOrderCode(),
                    persisted.getUserId(),
                    user.getEmail(),
                    user.getFullName(),
                    persisted.getPhoneNumber(),
                    persisted.getTotalAmount(),
                    voucherCode,
                    persisted.getPaymentMethod().name(),
                    outboxItems);
            outboxService.recordCommerceEvent("ORDER", persisted.getId(), "ORDER_CREATED", createdEvent);
            persisted.setOrderItems(draftItems);
            return persisted;
        });

        String paymentUrl = null;
        if (request.getPaymentMethod() == PaymentMethod.PAYOS) {
            try {
                PaymentRequestDto paymentReq = PaymentRequestDto.builder()
                        .orderCode(savedOrder.getOrderCode())
                        .amount(savedOrder.getTotalAmount())
                        .build();
                paymentUrl = paymentInternalApi.createPaymentLink(paymentReq);
                if (paymentUrl != null) {
                    savedOrder.setPaymentUrl(paymentUrl);
                    orderRepository.save(savedOrder);
                }
            } catch (Exception ex) {
                log.error("Tạo link PayOS thất bại cho đơn {}, tiến hành hủy và hoàn kho: {}",
                        savedOrder.getOrderCode(), ex.getMessage());
                releaseAndCancelOrderInternal(
                        savedOrder.getId(),
                        user.getId(),
                        "ORDER_CANCEL_RELEASE",
                        "Không thể tạo liên kết thanh toán PayOS");
                throw ex;
            }
        } else {
            orderEmailService.sendOrderConfirmationEmail(savedOrder, null);
        }

        return OrderResponse.fromEntity(savedOrder, paymentUrl, user.getFullName(), user.getEmail(), user.getPhoneNumber());
    }

    @Override
    @Transactional
    public void resendOrderEmail(String orderId, boolean isManual) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn hàng: " + orderId));
        populateOrderItems(order);

        if (isManual && order.getEmailStatus() == EmailStatus.SENT) {
            throw new IllegalStateException("Đơn hàng này đã được gửi email thành công rồi, không thể gửi lại.");
        }

        try {
            if (order.getPaymentMethod() == PaymentMethod.COD) {
                if (isManual) {
                    orderEmailService.sendOrderConfirmationEmailSync(order, null);
                } else {
                    orderEmailService.sendOrderConfirmationEmail(order, null);
                }
            } else if (order.getPaymentMethod() == PaymentMethod.PAYOS
                    && order.getStatus() != OrderStatus.PENDING_PAYMENT
                    && order.getStatus() != OrderStatus.CANCELLED) {
                InvoiceDto invoice = paymentInternalApi.getInvoiceByOrderId(orderId);
                if (isManual) {
                    orderEmailService.sendPaymentSuccessEmailSync(
                            order, invoice.getInvoiceNumber(), invoice.getIssuedDate(),
                            invoice.getTotalAmount(), invoice.getTransactionReference());
                } else {
                    orderEmailService.sendPaymentSuccessEmail(
                            order, invoice.getInvoiceNumber(), invoice.getIssuedDate(),
                            invoice.getTotalAmount(), invoice.getTransactionReference());
                }
            } else {
                throw new IllegalStateException("Không thể gửi lại email cho đơn hàng ở trạng thái này.");
            }

            if (isManual) {
                order.setEmailStatus(EmailStatus.SENT);
                orderRepository.save(order);
                notificationInternalApi.resolveNotification("ORDER_EMAIL_FAILED", "ORDER", orderId);
            }
        } catch (Exception e) {
            log.error("Failed to resend email: {}", e.getMessage());
            if (isManual) {
                throw new IllegalStateException("Gửi lại email thất bại: " + e.getMessage());
            }
        }
    }

    @Override
    @Transactional
    public int resendAllFailedEmails() {
        List<Order> failedOrders = orderRepository.findByEmailStatus(EmailStatus.FAILED);
        int successCount = 0;
        for (Order order : failedOrders) {
            try {
                resendOrderEmail(order.getId(), true);
                successCount++;
            } catch (Exception e) {
                log.error("Batch resend failed for order {}: {}", order.getId(), e.getMessage());
            }
        }
        return successCount;
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrderResponse> getMyOrders(String username) {
        UserDto user = userInternalApi.getUserByEmail(username);
        List<Order> orders = orderRepository.findByUserIdOrderByCreatedAtDesc(user.getId());
        populateOrderItems(orders);

        List<OrderResponse> responses = new ArrayList<>();
        for (Order order : orders) {
            responses.add(OrderResponse.fromEntity(order, null, user.getFullName(), user.getEmail(), user.getPhoneNumber()));
        }
        return responses;
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrderResponse> getAllOrders() {
        List<Order> orders = orderRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt"));
        populateOrderItems(orders);

        List<String> userIds = orders.stream().map(Order::getUserId).distinct().collect(Collectors.toList());
        Map<String, UserDto> userMap = new HashMap<>();
        if (!userIds.isEmpty()) {
            for (UserDto u : userInternalApi.getUsersByIds(userIds)) {
                userMap.put(u.getId(), u);
            }
        }

        List<OrderResponse> responses = new ArrayList<>();
        for (Order order : orders) {
            UserDto u = userMap.get(order.getUserId());
            String cName = u != null ? u.getFullName() : "Unknown";
            String cEmail = u != null ? u.getEmail() : "";
            String cPhone = u != null ? u.getPhoneNumber() : order.getPhoneNumber();
            responses.add(OrderResponse.fromEntity(order, null, cName, cEmail, cPhone));
        }
        return responses;
    }

    @Override
    @Transactional
    public OrderResponse cancelOrder(String username, String orderId) {
        UserDto user = userInternalApi.getUserByEmail(username);
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn hàng: " + orderId));
        populateOrderItems(order);

        if (!order.getUserId().equals(user.getId())) {
            throw new AccessDeniedException("Bạn không có quyền thao tác trên đơn hàng này");
        }
        if (order.getStatus() != OrderStatus.PENDING && order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw new IllegalStateException("Chỉ có thể hủy đơn hàng ở trạng thái chờ xử lý");
        }

        OrderStatus oldStatus = order.getStatus();
        applyCancellationEffects(order, user.getId(), "ORDER_CANCEL_RELEASE",
                "Khách hàng đã tự hủy đơn hàng #" + order.getOrderCode(), oldStatus);

        notificationInternalApi.createNotification(
                "ORDER_CANCELLED_BY_CUSTOMER",
                "ORDER",
                order.getId(),
                "Khách hàng hủy đơn",
                "Khách hàng đã tự hủy đơn hàng #" + order.getOrderCode(),
                "ALERT",
                "ADMIN",
                null,
                "/admin/orders?id=" + order.getId(),
                null
        );

        return OrderResponse.fromEntity(order, null, user.getFullName(), user.getEmail(), user.getPhoneNumber());
    }

    @Override
    @Transactional
    public OrderResponse updateOrder(String orderId, OrderUpdateRequest request) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn hàng: " + orderId));
        populateOrderItems(order);

        OrderStatus oldStatus = order.getStatus();
        if (request.getStatus() != null && request.getStatus() != oldStatus) {
            OrderStatus newStatus = request.getStatus();

            if (oldStatus == OrderStatus.CANCELLED || oldStatus == OrderStatus.COMPLETED) {
                throw new IllegalStateException("Không thể thay đổi trạng thái của đơn hàng đã hủy hoặc đã hoàn thành");
            }
            if (newStatus.ordinal() < oldStatus.ordinal() && newStatus != OrderStatus.CANCELLED) {
                throw new IllegalStateException("Không thể lùi trạng thái đơn hàng");
            }

            if (newStatus == OrderStatus.CANCELLED) {
                applyCancellationEffects(order, "ADMIN", "ORDER_CANCEL_RELEASE",
                        request.getReason() != null ? request.getReason() : "Admin hủy đơn hàng", oldStatus);
            } else {
                order.setStatus(newStatus);
                if (newStatus == OrderStatus.SHIPPING) {
                    order.setShippingStatus(ShippingStatus.SHIPPING);
                } else if (newStatus == OrderStatus.DELIVERED || newStatus == OrderStatus.COMPLETED) {
                    order.setShippingStatus(ShippingStatus.DELIVERED);
                    if (order.getDeliveredAt() == null) {
                        order.setDeliveredAt(LocalDateTime.now());
                    }
                    if (order.getPaymentMethod() == PaymentMethod.COD && "UNPAID".equals(order.getPaymentStatus())) {
                        order.setPaymentStatus("PAID");
                    }
                }

                orderEventRepository.save(OrderEvent.builder()
                        .orderId(order.getId())
                        .fromStatus(oldStatus.name())
                        .toStatus(newStatus.name())
                        .actor("ADMIN")
                        .reason(request.getReason() != null ? request.getReason() : "Cập nhật trạng thái đơn hàng")
                        .build());

                outboxService.recordCommerceEvent("ORDER", order.getId(), "ORDER_STATUS_CHANGED",
                        new OrderStatusUpdatedEvent(order.getId(), order.getOrderCode(), oldStatus.name(), newStatus.name()));
            }
        }

        if (request.getShippingStatus() != null && request.getShippingStatus() != order.getShippingStatus()) {
            order.setShippingStatus(request.getShippingStatus());
            if (request.getShippingStatus() == ShippingStatus.DELIVERED && order.getDeliveredAt() == null) {
                order.setDeliveredAt(LocalDateTime.now());
                if (order.getStatus() != OrderStatus.COMPLETED && order.getStatus() != OrderStatus.CANCELLED) {
                    OrderStatus prev = order.getStatus();
                    order.setStatus(OrderStatus.DELIVERED);
                    if (order.getPaymentMethod() == PaymentMethod.COD && "UNPAID".equals(order.getPaymentStatus())) {
                        order.setPaymentStatus("PAID");
                    }
                    orderEventRepository.save(OrderEvent.builder()
                            .orderId(order.getId())
                            .fromStatus(prev.name())
                            .toStatus(OrderStatus.DELIVERED.name())
                            .actor("ADMIN")
                            .reason("Đơn vị vận chuyển đã giao hàng")
                            .build());
                }
            } else if (request.getShippingStatus() == ShippingStatus.SHIPPING
                    && (order.getStatus() == OrderStatus.PENDING || order.getStatus() == OrderStatus.CONFIRMED || order.getStatus() == OrderStatus.PAID)) {
                order.setStatus(OrderStatus.SHIPPING);
            }
        }

        order = orderRepository.save(order);
        UserDto user = null;
        try {
            user = userInternalApi.getUserById(order.getUserId());
        } catch (Exception e) {
            log.warn("User not found for order {}", order.getId(), e);
        }

        String cName = user != null ? user.getFullName() : "Unknown";
        String cEmail = user != null ? user.getEmail() : "";
        String cPhone = user != null ? user.getPhoneNumber() : order.getPhoneNumber();
        return OrderResponse.fromEntity(order, null, cName, cEmail, cPhone);
    }

    @Transactional
    public void cancelExpiredPayosOrder(String orderId) {
        releaseAndCancelOrderInternal(
                orderId,
                "SYSTEM",
                "EXPIRED_PAYMENT_RELEASE",
                "Tự động hủy do quá hạn thanh toán PayOS 15 phút");
    }

    @Transactional
    public void autoCompleteDeliveredOrder(String orderId) {
        Order order = orderRepository.findByIdForUpdate(orderId).orElse(null);
        if (order == null || order.getStatus() != OrderStatus.DELIVERED) {
            return;
        }
        OrderStatus oldStatus = order.getStatus();
        order.setStatus(OrderStatus.COMPLETED);
        if ("UNPAID".equals(order.getPaymentStatus()) && order.getPaymentMethod() == PaymentMethod.COD) {
            order.setPaymentStatus("PAID");
        }
        orderRepository.save(order);

        orderEventRepository.save(OrderEvent.builder()
                .orderId(order.getId())
                .fromStatus(oldStatus.name())
                .toStatus(OrderStatus.COMPLETED.name())
                .actor("SYSTEM")
                .reason("Tự động hoàn tất đơn hàng sau 7 ngày giao thành công")
                .build());

        outboxService.recordCommerceEvent("ORDER", order.getId(), "ORDER_STATUS_CHANGED",
                new OrderStatusUpdatedEvent(order.getId(), order.getOrderCode(), oldStatus.name(), OrderStatus.COMPLETED.name()));
    }

    private void releaseAndCancelOrderInternal(String orderId, String actorId, String releaseReason, String cancelReason) {
        Order order = orderRepository.findByIdForUpdate(orderId).orElse(null);
        if (order == null || order.getStatus() == OrderStatus.CANCELLED) {
            return;
        }
        if ("EXPIRED_PAYMENT_RELEASE".equals(releaseReason)
                && (order.getStatus() != OrderStatus.PENDING_PAYMENT || !"UNPAID".equals(order.getPaymentStatus()))) {
            return;
        }
        populateOrderItems(order);
        applyCancellationEffects(order, actorId, releaseReason, cancelReason, order.getStatus());
    }

    private void applyCancellationEffects(Order order, String actorId, String stockReason,
                                          String cancelReason, OrderStatus fromStatus) {
        order.setStatus(OrderStatus.CANCELLED);
        if ("PAID".equalsIgnoreCase(order.getPaymentStatus())) {
            order.setPaymentStatus("REFUND_PENDING");
        }
        orderRepository.save(order);

        if (order.getOrderItems() != null) {
            for (OrderItem item : order.getOrderItems()) {
                String variant = StockUpdateDto.buildVariantKey(item.getSelectedSize(), item.getSelectedColor());
                productInternalApi.releaseStockForOrder(
                        item.getProductId(), variant, item.getQuantity(),
                        stockReason, "ORDER", order.getId(), actorId);
            }
        }
        if (order.getVoucherCode() != null && !order.getVoucherCode().isBlank()) {
            promotionInternalApi.releaseVoucherForOrder(order.getId(), order.getVoucherCode(), order.getUserId());
        }

        orderEventRepository.save(OrderEvent.builder()
                .orderId(order.getId())
                .fromStatus(fromStatus.name())
                .toStatus(OrderStatus.CANCELLED.name())
                .actor(actorId)
                .reason(cancelReason)
                .build());

        outboxService.recordCommerceEvent("ORDER", order.getId(), "ORDER_CANCELLED",
                new OrderCancelledEvent(order.getId(), order.getId(), order.getOrderCode(), order.getUserId(), cancelReason));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Long> getOrderCountsByUserIds(List<String> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Object[]> results = orderRepository.countOrdersByUserIds(userIds);
        Map<String, Long> map = new HashMap<>();
        for (Object[] result : results) {
            map.put((String) result[0], (Long) result[1]);
        }
        return map;
    }

    private void populateOrderItems(Order order) {
        if (order == null) return;
        order.setOrderItems(orderItemRepository.findByOrderId(order.getId()));
    }

    private void populateOrderItems(List<Order> orders) {
        if (orders == null || orders.isEmpty()) return;
        List<String> orderIds = orders.stream().map(Order::getId).toList();
        Map<String, List<OrderItem>> byOrderId = orderItemRepository.findByOrderIdIn(orderIds)
                .stream().collect(Collectors.groupingBy(OrderItem::getOrderId));
        for (Order o : orders) {
            o.setOrderItems(byOrderId.getOrDefault(o.getId(), Collections.emptyList()));
        }
    }
}
