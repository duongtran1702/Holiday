package atmin.modules.payment.service;

import atmin.common.event.PaymentSuccessEvent;
import atmin.modules.order.api.OrderDto;
import atmin.modules.order.api.OrderInternalApi;
import atmin.modules.payment.dto.PaymentRequestDto;
import atmin.modules.payment.entity.Invoice;
import atmin.modules.payment.repository.InvoiceRepository;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import vn.payos.PayOS;
import vn.payos.model.v2.paymentRequests.CreatePaymentLinkRequest;
import vn.payos.model.v2.paymentRequests.CreatePaymentLinkResponse;
import vn.payos.model.webhooks.WebhookData;

import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentServiceImpl implements PaymentService {

    private static final long KAFKA_ACK_TIMEOUT_SECONDS = 5L;

    private final PayOS payOS;
    private final OrderInternalApi orderInternalApi;
    private final InvoiceRepository invoiceRepository;
    private final KafkaTemplate<String, Object> kafkaTemplate;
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

        Long orderCode = data.getOrderCode();
        OrderDto order = orderInternalApi.getOrderByCode(orderCode);
        if (order == null) {
            throw new IllegalArgumentException("Không tìm thấy đơn hàng với mã: " + orderCode);
        }

        if (invoiceRepository.existsByOrderId(order.getId())) {
            log.info("Invoice already exists for orderCode {} (Idempotency check)", orderCode);
            return;
        }

        try {
            transactionTemplate.executeWithoutResult(status -> {
                Invoice invoice = Invoice.builder()
                        .orderId(order.getId())
                        .invoiceNumber("INV-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                        .issuedDate(LocalDateTime.now())
                        .totalAmount(order.getTotalAmount())
                        .paymentStatus("PAID")
                        .transactionReference(data.getReference())
                        .build();
                invoiceRepository.saveAndFlush(invoice);

                PaymentSuccessEvent paymentSuccessEvent = new PaymentSuccessEvent(
                        orderCode,
                        data.getReference(),
                        invoice.getInvoiceNumber(),
                        invoice.getIssuedDate(),
                        invoice.getTotalAmount()
                );

                // Await Kafka ACK inside transaction so DB rolls back and PayOS retries if broker fails
                try {
                    kafkaTemplate.send("payment-success-topic", String.valueOf(orderCode), paymentSuccessEvent)
                            .get(KAFKA_ACK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                    log.info("PaymentSuccessEvent published to Kafka for orderCode {}", orderCode);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted while publishing PaymentSuccessEvent", ex);
                } catch (Exception ex) {
                    throw new IllegalStateException("Failed to publish PaymentSuccessEvent to Kafka", ex);
                }
            });
        } catch (DataIntegrityViolationException e) {
            // Concurrent duplicate webhook lost the unique(order_id) race — treat as idempotent success
            log.info("Concurrent webhook ignored for orderCode {} (unique order_id)", orderCode);
        }
    }
}
