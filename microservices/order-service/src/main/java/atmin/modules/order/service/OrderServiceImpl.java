package atmin.modules.order.service;

import atmin.modules.notification.api.NotificationInternalApi;
import atmin.modules.order.dto.OrderRequest;
import atmin.modules.order.dto.OrderResponse;
import atmin.modules.order.dto.OrderUpdateRequest;
import atmin.modules.order.entity.EmailStatus;
import atmin.modules.order.entity.ShippingStatus;
import atmin.modules.order.entity.Order;
import atmin.modules.order.entity.OrderItem;
import atmin.modules.product.api.ProductDto;
import atmin.modules.product.api.StockUpdateDto;
import atmin.modules.user.api.UserDto;
import atmin.modules.order.entity.OrderStatus;
import atmin.modules.payment.entity.PaymentMethod;
import atmin.modules.order.repository.OrderItemRepository;
import atmin.modules.order.repository.OrderRepository;
import atmin.modules.product.api.ProductInternalApi;
import atmin.modules.user.api.UserInternalApi;
import atmin.modules.payment.api.InvoiceDto;
import atmin.common.event.OrderEvents.OrderCancelledEvent;
import atmin.common.event.OrderEvents.OrderCreatedEvent;
import atmin.common.event.OrderEvents.OrderItemEventDto;
import atmin.common.event.OrderEvents.OrderStatusUpdatedEvent;
import atmin.modules.order.outbox.OutboxService;
import atmin.modules.promotion.dto.PromotionDTO;
import atmin.order.client.PaymentClient;
import atmin.order.client.PromotionClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.hibernate.Hibernate;
import java.util.stream.Collectors;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Collections;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.concurrent.ThreadLocalRandom;
import atmin.modules.payment.dto.PaymentRequestDto;

@Service
@RequiredArgsConstructor
@Slf4j
public class OrderServiceImpl implements OrderService {

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final ProductInternalApi productInternalApi;
    private final UserInternalApi userInternalApi;
    private final PaymentClient paymentClient;
    private final IOrderEmailService orderEmailService;
    private final NotificationInternalApi notificationInternalApi;
    private final PromotionClient promotionClient;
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

        Order order = new Order();
        order.setUserId(user.getId());
        order.setIdempotencyKey(normalizedKey);
        order.setShippingAddress(request.getShippingAddress());
        order.setPhoneNumber(request.getPhoneNumber());
        order.setPaymentMethod(request.getPaymentMethod());
        order.setShippingStatus(ShippingStatus.NOT_SHIPPED);
        order.setEstimatedDeliveryDate(LocalDate.now().plusDays(3));

        BigDecimal totalAmount = BigDecimal.ZERO;
        List<OrderItem> orderItems = new ArrayList<>();

        List<String> productIds = request.getItems().stream()
                .map(OrderRequest.OrderItemDto::getProductId)
                .distinct()
                .collect(Collectors.toList());
        List<ProductDto> products = productInternalApi.getProductsByIds(productIds);
        Map<String, ProductDto> productMap = products.stream()
                .collect(Collectors.toMap(ProductDto::getId, p -> p));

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

            BigDecimal price = product.getPrice() != null ? product.getPrice() : BigDecimal.ZERO;
            totalAmount = totalAmount.add(price.multiply(BigDecimal.valueOf(itemDto.getQuantity())));

            OrderItem orderItem = OrderItem.builder()
                    .orderId(order.getId())
                    .productId(product.getId())
                    .productName(product.getName())
                    .productImageUrl(product.getImage())
                    .quantity(itemDto.getQuantity())
                    .price(price)
                    .selectedColor(itemDto.getSelectedColor())
                    .selectedSize(itemDto.getSelectedSize())
                    .build();
            orderItems.add(orderItem);

            String variant = itemDto.getSelectedSize() + "-" + itemDto.getSelectedColor();
            stockUpdates.add(new StockUpdateDto(product.getId(), variant, itemDto.getQuantity()));
        }

        productInternalApi.reduceStockBatch(stockUpdates);

        boolean voucherUsed = false;
        if (request.getVoucherCode() != null && !request.getVoucherCode().trim().isEmpty()) {
            try {
                PromotionDTO promotion = promotionClient.validateVoucher(request.getVoucherCode(), totalAmount, user.getId());
                if (promotion.getDiscountAmount() != null) {
                    totalAmount = totalAmount.subtract(promotion.getDiscountAmount());
                } else if (promotion.getDiscountPercentage() != null) {
                    BigDecimal discount = totalAmount.multiply(BigDecimal.valueOf(promotion.getDiscountPercentage())).divide(BigDecimal.valueOf(100));
                    totalAmount = totalAmount.subtract(discount);
                }
                if (totalAmount.compareTo(BigDecimal.ZERO) < 0) {
                    totalAmount = BigDecimal.ZERO;
                }
                promotionClient.useVoucher(request.getVoucherCode(), user.getId());
                voucherUsed = true;
            } catch (Exception e) {
                rollbackCheckoutReservations(stockUpdates, null, user.getId());
                log.warn("Không thể áp dụng mã giảm giá {}: {}", request.getVoucherCode(), e.getMessage());
                throw new RuntimeException("Mã giảm giá không hợp lệ: " + e.getMessage());
            }
        }

        order.setTotalAmount(totalAmount);
        order.setStatus(request.getPaymentMethod() == PaymentMethod.PAYOS
                ? OrderStatus.PENDING_PAYMENT
                : OrderStatus.PENDING);

        // Hold DB connection only for local persistence (Order + OrderItems + Outbox)
        Order savedOrder = persistOrderWithOutbox(
                order, orderItems, user, voucherUsed ? request.getVoucherCode() : null, stockUpdates);
        savedOrder.setOrderItems(orderItems);

        String paymentUrl = null;
        if (request.getPaymentMethod() == PaymentMethod.PAYOS) {
            PaymentRequestDto paymentReq = PaymentRequestDto.builder()
                    .orderCode(savedOrder.getOrderCode())
                    .amount(savedOrder.getTotalAmount())
                    .build();
            paymentUrl = paymentClient.createPaymentLink(paymentReq);
            if (paymentUrl != null) {
                savedOrder.setPaymentUrl(paymentUrl);
                orderRepository.save(savedOrder);
            }
        } else {
            orderEmailService.sendOrderConfirmationEmail(savedOrder, null);
        }

        return OrderResponse.fromEntity(savedOrder, paymentUrl, user.getFullName(), user.getEmail(), user.getPhoneNumber());
    }

    private Order persistOrderWithOutbox(Order order, List<OrderItem> orderItems, UserDto user,
                                         String voucherCode, List<StockUpdateDto> stockUpdates) {
        int maxRetries = 3;
        for (int i = 0; i < maxRetries; i++) {
            try {
                return transactionTemplate.execute(status -> {
                    long orderCode = (System.currentTimeMillis() % 10_000_000_000L) * 100
                            + ThreadLocalRandom.current().nextInt(100);
                    order.setOrderCode(orderCode);
                    Order persisted = orderRepository.save(order);

                    for (OrderItem item : orderItems) {
                        item.setOrderId(persisted.getId());
                    }
                    orderItemRepository.saveAll(orderItems);

                    List<OrderItemEventDto> outboxItems = orderItems.stream()
                            .map(item -> new OrderItemEventDto(
                                    item.getProductId(),
                                    item.getProductName(),
                                    item.getSelectedSize() + "-" + item.getSelectedColor(),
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
                    outboxService.recordEvent("ORDER", persisted.getId(), "ORDER_CREATED", "order-created-topic", createdEvent);
                    return persisted;
                });
            } catch (DataIntegrityViolationException e) {
                if (i == maxRetries - 1) {
                    rollbackCheckoutReservations(stockUpdates, voucherCode, user.getId());
                    throw new RuntimeException("Không thể tạo đơn hàng do trùng mã, vui lòng thử lại.", e);
                }
            } catch (RuntimeException e) {
                rollbackCheckoutReservations(stockUpdates, voucherCode, user.getId());
                throw e;
            }
        }
        throw new IllegalStateException("Không thể lưu đơn hàng");
    }

    private void rollbackCheckoutReservations(List<StockUpdateDto> stockUpdates, String voucherCode, String userId) {
        for (StockUpdateDto update : stockUpdates) {
            try {
                productInternalApi.increaseStock(update.getProductId(), update.getVariant(), update.getQuantity());
            } catch (Exception ex) {
                log.error("Không thể hoàn tồn kho cho sản phẩm {} ({}): {}",
                        update.getProductId(), update.getVariant(), ex.getMessage());
            }
        }
        if (voucherCode != null && !voucherCode.isBlank()) {
            try {
                promotionClient.rollbackVoucher(voucherCode, userId);
            } catch (Exception ex) {
                log.error("Không thể hoàn voucher {} cho user {}: {}", voucherCode, userId, ex.getMessage());
            }
        }
    }

    @Override
    @Transactional
    public void resendOrderEmail(String orderId, boolean isManual) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Order not found: " + orderId));
        populateOrderItems(order);
        
        if (isManual) {
            if (order.getEmailStatus() == EmailStatus.SENT) {
                throw new RuntimeException("Đơn hàng này đã được gửi email thành công rồi, không thể gửi lại.");
            }
        }

        try {
            if (order.getPaymentMethod() == PaymentMethod.COD) {
                if (isManual) {
                    orderEmailService.sendOrderConfirmationEmailSync(order, null);
                } else {
                    orderEmailService.sendOrderConfirmationEmail(order, null);
                }
            } else if (order.getPaymentMethod() == PaymentMethod.PAYOS && order.getStatus() != OrderStatus.PENDING_PAYMENT && order.getStatus() != OrderStatus.CANCELLED) {
                InvoiceDto invoice = paymentClient.getInvoiceByOrderId(orderId);
                if (isManual) {
                    orderEmailService.sendPaymentSuccessEmailSync(
                            order, invoice.getInvoiceNumber(), invoice.getIssuedDate(), 
                            invoice.getTotalAmount(), invoice.getTransactionReference()
                    );
                } else {
                    orderEmailService.sendPaymentSuccessEmail(
                            order, invoice.getInvoiceNumber(), invoice.getIssuedDate(), 
                            invoice.getTotalAmount(), invoice.getTransactionReference()
                    );
                }
            } else {
                throw new RuntimeException("Không thể gửi lại email cho đơn hàng ở trạng thái này.");
            }
            
            // If manual and sync succeeded, we update status and resolve notification
            if (isManual) {
                order.setEmailStatus(EmailStatus.SENT);
                orderRepository.save(order);
                notificationInternalApi.resolveNotification("ORDER_EMAIL_FAILED", "ORDER", orderId);
            }
            
        } catch (Exception e) {
            log.error("Failed to resend email: {}", e.getMessage());
            if (isManual) {
                // Return synchronous error for UI to show toast
                throw new RuntimeException("Gửi lại email thất bại: " + e.getMessage());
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
        
        List<String> userIds = orders.stream()
                .map(Order::getUserId)
                .distinct()
                .collect(Collectors.toList());
                
        Map<String, UserDto> userMap = new HashMap<>();
        if (!userIds.isEmpty()) {
            List<UserDto> users = userInternalApi.getUsersByIds(userIds);
            for (UserDto u : users) {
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
                .orElseThrow(() -> new RuntimeException("Không tìm thấy đơn hàng: " + orderId));
        populateOrderItems(order);

        if (!order.getUserId().equals(user.getId())) {
            throw new RuntimeException("Bạn không có quyền thao tác trên đơn hàng này");
        }

        if (order.getStatus() != OrderStatus.PENDING && order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw new RuntimeException("Chỉ có thể hủy đơn hàng ở trạng thái chờ xử lý (PENDING)");
        }

        order.setStatus(OrderStatus.CANCELLED);
        order = orderRepository.save(order);

        // Transactional Outbox: Lưu sự kiện hủy đơn nguyên tử
        OrderCancelledEvent cancelledEvent = new OrderCancelledEvent(
                order.getId(),
                order.getId(),
                order.getOrderCode(),
                order.getUserId(),
                "Khách hàng đã tự hủy đơn hàng #" + order.getOrderCode()
        );
        outboxService.recordEvent("ORDER", order.getId(), "ORDER_CANCELLED", "order-cancelled-topic", cancelledEvent);

        for (OrderItem item : order.getOrderItems()) {
            String variant = item.getSelectedSize() + "-" + item.getSelectedColor();
            productInternalApi.increaseStock(item.getProductId(), variant, item.getQuantity());
        }

        // Notify Admin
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
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy đơn hàng: " + orderId));
        populateOrderItems(order);
        
        if (request.getStatus() != null) {
            OrderStatus oldStatus = order.getStatus();
            OrderStatus newStatus = request.getStatus();
            
            if (oldStatus == OrderStatus.CANCELLED || oldStatus == OrderStatus.COMPLETED) {
                throw new RuntimeException("Không thể thay đổi trạng thái của đơn hàng đã hủy hoặc đã hoàn thành");
            }
            
            if (newStatus.ordinal() < oldStatus.ordinal() && newStatus != OrderStatus.CANCELLED) {
                throw new RuntimeException("Không thể lùi trạng thái đơn hàng");
            }
            
            if (newStatus == OrderStatus.CANCELLED && oldStatus != OrderStatus.CANCELLED) {
                for (OrderItem item : order.getOrderItems()) {
                    String variant = item.getSelectedSize() + "-" + item.getSelectedColor();
                    productInternalApi.increaseStock(item.getProductId(), variant, item.getQuantity());
                }
            }
            order.setStatus(newStatus);

            // Transactional Outbox: Lưu sự kiện đổi trạng thái đơn
            OrderStatusUpdatedEvent statusUpdatedEvent = new OrderStatusUpdatedEvent(
                    order.getId(),
                    order.getOrderCode(),
                    oldStatus.name(),
                    newStatus.name()
            );
            outboxService.recordEvent("ORDER", order.getId(), "ORDER_STATUS_CHANGED", "order-status-updated-topic", statusUpdatedEvent);
        }
        if (request.getShippingStatus() != null) {
            order.setShippingStatus(request.getShippingStatus());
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

    @Override
    @Transactional(readOnly = true)
    public Map<String, Long> getOrderCountsByUserIds(List<String> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Object[]> results = orderRepository.countOrdersByUserIds(userIds);
        Map<String, Long> map = new HashMap<>();
        for (Object[] result : results) {
            String userId = (String) result[0];
            Long count = (Long) result[1];
            map.put(userId, count);
        }
        return map;
    }

    private void populateOrderItems(Order order) {
        if (order != null) {
            order.setOrderItems(orderItemRepository.findByOrderId(order.getId()));
        }
    }

    private void populateOrderItems(List<Order> orders) {
        if (orders == null || orders.isEmpty()) return;
        List<String> orderIds = orders.stream().map(Order::getId).collect(Collectors.toList());
        List<OrderItem> allItems = orderItemRepository.findByOrderIdIn(orderIds);
        Map<String, List<OrderItem>> itemsByOrderId = new HashMap<>();
        for (OrderItem item : allItems) {
            itemsByOrderId.computeIfAbsent(item.getOrderId(), k -> new ArrayList<>()).add(item);
        }
        for (Order order : orders) {
            order.setOrderItems(itemsByOrderId.getOrDefault(order.getId(), new ArrayList<>()));
        }
    }
}
