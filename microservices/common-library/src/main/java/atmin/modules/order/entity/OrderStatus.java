package atmin.modules.order.entity;

public enum OrderStatus {
    PENDING,
    PENDING_PAYMENT,
    CONFIRMED,
    PAID,
    SHIPPING,
    DELIVERED,
    COMPLETED,
    CANCELLED
}
