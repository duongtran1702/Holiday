package atmin.modules.payment.api;

import atmin.modules.payment.dto.PaymentRequestDto;
import atmin.modules.payment.entity.Invoice;
import atmin.modules.payment.repository.InvoiceRepository;
import atmin.modules.payment.service.PaymentServiceImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

@Service
@RequiredArgsConstructor
public class PaymentInternalApiImpl implements PaymentInternalApi {

    private final InvoiceRepository invoiceRepository;
    private final PaymentServiceImpl paymentService;

    @Override
    @Transactional(readOnly = true)
    public InvoiceDto getInvoiceByOrderId(String orderId) {
        Invoice invoice = invoiceRepository.findByOrderId(orderId)
                .orElseThrow(() -> new RuntimeException("Invoice not found for order: " + orderId));
        return InvoiceDto.builder()
                .id(invoice.getId())
                .orderId(invoice.getOrderId())
                .invoiceNumber(invoice.getInvoiceNumber())
                .issuedDate(invoice.getIssuedDate())
                .totalAmount(invoice.getTotalAmount())
                .paymentStatus(invoice.getPaymentStatus())
                .transactionReference(invoice.getTransactionReference())
                .build();
    }

    @Override
    public String createPaymentLink(PaymentRequestDto request) {
        return paymentService.createPaymentLink(request);
    }

    @Override
    @Transactional
    public InvoiceDto recordPaidInvoice(String orderId, BigDecimal totalAmount, String transactionReference) {
        return paymentService.recordPaidInvoice(orderId, totalAmount, transactionReference);
    }

    @Override
    @Transactional
    public void recordAnomaly(Long orderCode, BigDecimal expectedAmount, BigDecimal receivedAmount, String type) {
        paymentService.recordAnomaly(orderCode, expectedAmount, receivedAmount, type);
    }

    @Override
    @Transactional
    public void createRefundForReturn(String orderId, String returnRequestId, BigDecimal amount, String reason) {
        paymentService.createRefundForReturn(orderId, returnRequestId, amount, reason);
    }

    @Override
    @Transactional
    public boolean createPendingRefundIfAbsent(String orderId, BigDecimal amount, String reason) {
        return paymentService.createPendingRefundIfAbsent(orderId, amount, reason);
    }
}
