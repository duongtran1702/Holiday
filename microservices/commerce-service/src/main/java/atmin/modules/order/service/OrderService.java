package atmin.modules.order.service;

import atmin.modules.order.dto.OrderRequest;
import atmin.modules.order.dto.OrderResponse;
import atmin.modules.order.dto.OrderUpdateRequest;

import java.util.List;
import java.util.Map;

public interface OrderService {
    OrderResponse createOrder(String username, OrderRequest request);
    OrderResponse createOrder(String username, OrderRequest request, String idempotencyKey);
    void resendOrderEmail(String orderId, boolean isManual);
    int resendAllFailedEmails();
    List<OrderResponse> getMyOrders(String username);
    OrderResponse cancelOrder(String username, String orderId);

    // Admin methods
    List<OrderResponse> getAllOrders();
    OrderResponse updateOrder(String orderId, OrderUpdateRequest request);
    Map<String, Long> getOrderCountsByUserIds(List<String> userIds);
}
