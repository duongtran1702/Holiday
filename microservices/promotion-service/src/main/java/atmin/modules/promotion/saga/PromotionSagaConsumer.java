package atmin.modules.promotion.saga;

import atmin.common.event.SagaCommands.VoucherApplicationFailedEvent;
import atmin.common.event.SagaCommands.VoucherAppliedEvent;
import atmin.common.event.SagaCommands.VoucherApplyCommand;
import atmin.common.event.SagaCommands.VoucherRollbackCommand;
import atmin.modules.promotion.dto.PromotionDTO;
import atmin.modules.promotion.repository.ProcessedEventRepository;
import atmin.modules.promotion.service.PromotionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.BackOff;
import org.springframework.kafka.annotation.DltHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.retrytopic.DltStrategy;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.concurrent.TimeUnit;

@Component
@RequiredArgsConstructor
@Slf4j
public class PromotionSagaConsumer {

    private static final long SEND_TIMEOUT_SECONDS = 5L;

    private final PromotionService promotionService;
    private final ProcessedEventRepository processedEventRepository;
    private final KafkaTemplate<String, Object> kafkaTemplate;

    @RetryableTopic(
            attempts = "3",
            backOff = @BackOff(delay = 1000, multiplier = 2.0),
            dltStrategy = DltStrategy.FAIL_ON_ERROR
    )
    @KafkaListener(topics = "voucher-apply-topic", groupId = "promotion-service-group")
    @Transactional
    public void handleVoucherApplyCommand(VoucherApplyCommand command) {
        if (!processedEventRepository.tryAcquire("voucher-apply:" + command.sagaId())) {
            log.info("[Saga {}] Bỏ qua VoucherApplyCommand trùng lặp cho order {}", command.sagaId(), command.orderId());
            return;
        }
        log.info("[Saga {}] Received VoucherApplyCommand for order {}, voucher {}",
                command.sagaId(), command.orderId(), command.voucherCode());
        try {
            PromotionDTO promo = promotionService.validateVoucher(
                    command.voucherCode(),
                    command.orderAmount(),
                    command.userId()
            );

            promotionService.useVoucher(command.voucherCode(), command.userId());

            BigDecimal discount = BigDecimal.ZERO;
            if (promo.getDiscountAmount() != null && promo.getDiscountAmount().compareTo(BigDecimal.ZERO) > 0) {
                discount = promo.getDiscountAmount();
            } else if (promo.getDiscountPercentage() != null && promo.getDiscountPercentage() > 0) {
                discount = command.orderAmount().multiply(BigDecimal.valueOf(promo.getDiscountPercentage()))
                        .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            }

            log.info("[Saga {}] Voucher applied successfully. Discount={}", command.sagaId(), discount);
            sendSync("voucher-applied-topic", command.sagaId(),
                    new VoucherAppliedEvent(command.sagaId(), command.orderId(), command.voucherCode(), discount));
        } catch (Exception e) {
            log.error("[Saga {}] Voucher application failed: {}", command.sagaId(), e.getMessage());
            sendSync("voucher-failed-topic", command.sagaId(),
                    new VoucherApplicationFailedEvent(command.sagaId(), command.orderId(), command.voucherCode(), e.getMessage()));
        }
    }

    @RetryableTopic(
            attempts = "3",
            backOff = @BackOff(delay = 1000, multiplier = 2.0),
            dltStrategy = DltStrategy.FAIL_ON_ERROR
    )
    @KafkaListener(topics = "voucher-rollback-topic", groupId = "promotion-service-group")
    @Transactional
    public void handleVoucherRollbackCommand(VoucherRollbackCommand command) {
        if (!processedEventRepository.tryAcquire("voucher-rollback:" + command.sagaId())) {
            log.info("[Saga {}] Bỏ qua VoucherRollbackCommand trùng lặp cho order {}", command.sagaId(), command.orderId());
            return;
        }
        log.info("[Saga {}] Received VoucherRollbackCommand (Compensating Transaction) for order {}",
                command.sagaId(), command.orderId());
        if (command.voucherCode() != null && !command.voucherCode().isBlank()) {
            promotionService.rollbackVoucher(command.voucherCode(), command.userId());
        }
        log.info("[Saga {}] Voucher rollback completed successfully", command.sagaId());
    }

    @DltHandler
    public void handlePromotionDlt(Object payload, @Header(KafkaHeaders.RECEIVED_TOPIC) String topic) {
        log.error("[DLT] Xử lý Promotion Saga message thất bại từ topic {}: {}", topic, payload);
    }

    private void sendSync(String topic, String key, Object payload) {
        try {
            kafkaTemplate.send(topic, key, payload).get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while sending Kafka event to " + topic, e);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to send Kafka event to " + topic, e);
        }
    }
}
