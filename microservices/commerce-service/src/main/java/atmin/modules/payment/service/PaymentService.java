package atmin.modules.payment.service;

import atmin.modules.payment.dto.PaymentRequestDto;
import atmin.modules.payment.entity.Invoice;
import atmin.modules.payment.entity.PaymentAnomaly;
import atmin.modules.payment.entity.PaymentRefund;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.data.domain.Page;

import java.math.BigDecimal;

public interface PaymentService {
    String createPaymentLink(PaymentRequestDto request);
    void handlePayOSWebhook(ObjectNode webhookBody);
    void createRefundForReturn(String orderId, String returnRequestId, BigDecimal amount, String reason);
    Page<Invoice> getInvoices(int page, int size);
    Page<PaymentRefund> getRefunds(String status, int page, int size);
    Page<PaymentAnomaly> getAnomalies(Boolean resolved, int page, int size);
    PaymentRefund completeRefund(String refundId, String bankReference, String adminId);
    PaymentAnomaly resolveAnomaly(String anomalyId, String adminId);
}
