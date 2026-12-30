package atmin.modules.payment.api;

import atmin.modules.payment.dto.PaymentRequestDto;

import java.math.BigDecimal;

public interface PaymentInternalApi {
    InvoiceDto getInvoiceByOrderId(String orderId);
    String createPaymentLink(PaymentRequestDto request);
    InvoiceDto recordPaidInvoice(String orderId, BigDecimal totalAmount, String transactionReference);
    void recordAnomaly(Long orderCode, BigDecimal expectedAmount, BigDecimal receivedAmount, String type);
    void createRefundForReturn(String orderId, String returnRequestId, BigDecimal amount, String reason);
    boolean createPendingRefundIfAbsent(String orderId, BigDecimal amount, String reason);
}
