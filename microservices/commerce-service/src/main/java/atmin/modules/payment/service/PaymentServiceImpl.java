package atmin.modules.payment.service;

import atmin.commerce.infrastructure.OutboxService;
import atmin.common.event.CommerceEvents.PaymentAnomalyEvent;
import atmin.common.exception.ResourceNotFoundException;
import atmin.modules.payment.api.InvoiceDto;
import atmin.modules.payment.api.PayosWebhookVerifiedEvent;
import atmin.modules.payment.api.RefundDoneDomainEvent;
import atmin.modules.payment.dto.PaymentRequestDto;
import atmin.modules.payment.entity.Invoice;
import atmin.modules.payment.entity.PaymentAnomaly;
import atmin.modules.payment.entity.PaymentRefund;
import atmin.modules.payment.repository.InvoiceRepository;
import atmin.modules.payment.repository.PaymentAnomalyRepository;
import atmin.modules.payment.repository.PaymentRefundRepository;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import vn.payos.PayOS;
import vn.payos.model.v2.paymentRequests.CreatePaymentLinkRequest;
import vn.payos.model.v2.paymentRequests.CreatePaymentLinkResponse;
import vn.payos.model.webhooks.WebhookData;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentServiceImpl implements PaymentService {

    private final PayOS payOS;
    private final InvoiceRepository invoiceRepository;
    private final PaymentRefundRepository paymentRefundRepository;
    private final PaymentAnomalyRepository paymentAnomalyRepository;
    private final OutboxService outboxService;
    private final ApplicationEventPublisher eventPublisher;
    private final TransactionTemplate transactionTemplate;

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl;

    @Override
    public String createPaymentLink(PaymentRequestDto request) {
        try {
            String desc = "Thanh toan don " + request.getOrderCode();
            if (desc.length() > 25) {
                desc = desc.substring(0, 25);
            }

            CreatePaymentLinkRequest paymentData = CreatePaymentLinkRequest.builder()
                    .orderCode(request.getOrderCode())
                    .amount(request.getAmount().longValue())
                    .description(desc)
                    .returnUrl(frontendUrl + "/payment/success")
                    .cancelUrl(frontendUrl + "/payment/cancel")
                    .build();

            CreatePaymentLinkResponse data = payOS.paymentRequests().create(paymentData);
            return data.getCheckoutUrl();
        } catch (Exception e) {
            log.error("Error creating PayOS payment link: ", e);
            throw new RuntimeException("Không thể tạo link thanh toán: " + e.getMessage());
        }
    }

    @Override
    public void handlePayOSWebhook(ObjectNode webhookBody) {
        WebhookData data;
        try {
            data = payOS.webhooks().verify(webhookBody);
        } catch (Exception e) {
            log.error("PayOS webhook verification failed: ", e);
            throw new IllegalArgumentException("Chữ ký hoặc dữ liệu Webhook PayOS không hợp lệ: " + e.getMessage(), e);
        }

        if (!"00".equals(data.getCode())) {
            log.warn("Webhook received non-success code: {}", data.getCode());
            return;
        }

        try {
            transactionTemplate.executeWithoutResult(status ->
                    eventPublisher.publishEvent(new PayosWebhookVerifiedEvent(
                            data.getOrderCode(), data.getAmount(), data.getReference())));
        } catch (DataIntegrityViolationException e) {
            log.info("Concurrent webhook ignored for orderCode {} (unique constraint)", data.getOrderCode());
        }
    }

    @Transactional
    public InvoiceDto recordPaidInvoice(String orderId, BigDecimal totalAmount, String transactionReference) {
        Invoice existing = invoiceRepository.findByOrderId(orderId).orElse(null);
        if (existing != null) {
            return mapInvoice(existing);
        }
        Invoice invoice = Invoice.builder()
                .orderId(orderId)
                .invoiceNumber("INV-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .issuedDate(LocalDateTime.now())
                .totalAmount(totalAmount)
                .paymentStatus("PAID")
                .transactionReference(transactionReference)
                .build();
        invoice = invoiceRepository.saveAndFlush(invoice);
        return mapInvoice(invoice);
    }

    @Transactional
    public void recordAnomaly(Long orderCode, BigDecimal expectedAmount, BigDecimal receivedAmount, String type) {
        PaymentAnomaly anomaly = paymentAnomalyRepository.save(PaymentAnomaly.builder()
                .orderCode(orderCode)
                .expectedAmount(expectedAmount)
                .receivedAmount(receivedAmount)
                .type(type)
                .resolved(false)
                .build());
        outboxService.recordCommerceEvent(
                "PAYMENT_ANOMALY",
                anomaly.getId(),
                "PAYMENT_ANOMALY",
                new PaymentAnomalyEvent(anomaly.getId(), orderCode, expectedAmount, receivedAmount, type));
        log.warn("[PayOS Anomaly] orderCode={}, type={}, expected={}, received={}",
                orderCode, type, expectedAmount, receivedAmount);
    }

    @Transactional
    public boolean createPendingRefundIfAbsent(String orderId, BigDecimal amount, String reason) {
        if (paymentRefundRepository.existsByOrderIdAndStatus(orderId, "PENDING")) {
            return false;
        }
        paymentRefundRepository.save(PaymentRefund.builder()
                .orderId(orderId)
                .amount(amount)
                .reason(reason)
                .status("PENDING")
                .build());
        return true;
    }

    @Override
    @Transactional
    public void createRefundForReturn(String orderId, String returnRequestId, BigDecimal amount, String reason) {
        if (returnRequestId != null && paymentRefundRepository.existsByReturnRequestId(returnRequestId)) {
            return;
        }
        paymentRefundRepository.save(PaymentRefund.builder()
                .orderId(orderId)
                .returnRequestId(returnRequestId)
                .amount(amount)
                .reason(reason)
                .status("PENDING")
                .build());
    }

    @Override
    @Transactional(readOnly = true)
    public Page<Invoice> getInvoices(int page, int size) {
        return invoiceRepository.findAllByOrderByIssuedDateDesc(PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PaymentRefund> getRefunds(String status, int page, int size) {
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        if (status != null && !status.isBlank()) {
            return paymentRefundRepository.findByStatusOrderByCreatedAtDesc(status.trim(), pageable);
        }
        return paymentRefundRepository.findAllByOrderByCreatedAtDesc(pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PaymentAnomaly> getAnomalies(Boolean resolved, int page, int size) {
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        if (resolved != null) {
            return paymentAnomalyRepository.findByResolvedOrderByCreatedAtDesc(resolved, pageable);
        }
        return paymentAnomalyRepository.findAllByOrderByCreatedAtDesc(pageable);
    }

    @Override
    @Transactional
    public PaymentRefund completeRefund(String refundId, String bankReference, String adminId) {
        PaymentRefund refund = paymentRefundRepository.findByIdForUpdate(refundId)
                .orElseThrow(() -> new ResourceNotFoundException("PaymentRefund", "id", refundId));
        if (!"PENDING".equalsIgnoreCase(refund.getStatus())) {
            throw new IllegalStateException("Yêu cầu hoàn tiền đã được xử lý trước đó (" + refund.getStatus() + ")");
        }

        refund.setStatus("DONE");
        refund.setProcessedBy(adminId);
        refund.setProcessedAt(LocalDateTime.now());
        refund.setBankReference(bankReference);
        PaymentRefund saved = paymentRefundRepository.save(refund);

        eventPublisher.publishEvent(new RefundDoneDomainEvent(
                saved.getId(),
                saved.getOrderId(),
                saved.getReturnRequestId(),
                saved.getAmount(),
                bankReference,
                adminId
        ));

        outboxService.recordAuditEvent(
                adminId,
                "REFUND_COMPLETED",
                "PAYMENT_REFUND",
                saved.getId(),
                "Xác nhận hoàn tiền " + saved.getAmount() + "đ cho đơn " + saved.getOrderId()
        );
        return saved;
    }

    @Override
    @Transactional
    public PaymentAnomaly resolveAnomaly(String anomalyId, String adminId) {
        PaymentAnomaly anomaly = paymentAnomalyRepository.findById(anomalyId)
                .orElseThrow(() -> new ResourceNotFoundException("PaymentAnomaly", "id", anomalyId));
        anomaly.setResolved(true);
        PaymentAnomaly saved = paymentAnomalyRepository.save(anomaly);

        outboxService.recordAuditEvent(
                adminId,
                "RESOLVE_PAYMENT_ANOMALY",
                "PAYMENT_ANOMALY",
                saved.getId(),
                "Đánh dấu đã xử lý bất thường thanh toán đơn #" + saved.getOrderCode() + " (" + saved.getType() + ")"
        );
        return saved;
    }

    private InvoiceDto mapInvoice(Invoice invoice) {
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
}
