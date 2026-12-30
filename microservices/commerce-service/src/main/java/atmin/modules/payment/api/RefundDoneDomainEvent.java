package atmin.modules.payment.api;

import java.math.BigDecimal;

public record RefundDoneDomainEvent(
        String refundId,
        String orderId,
        String returnRequestId,
        BigDecimal amount,
        String bankReference,
        String adminId
) {}
