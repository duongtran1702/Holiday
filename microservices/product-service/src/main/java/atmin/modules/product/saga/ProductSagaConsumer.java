package atmin.modules.product.saga;

import atmin.common.event.SagaCommands.StockItemDto;
import atmin.common.event.SagaCommands.StockReservationFailedEvent;
import atmin.common.event.SagaCommands.StockReserveCommand;
import atmin.common.event.SagaCommands.StockReservedEvent;
import atmin.common.event.SagaCommands.StockRollbackCommand;
import atmin.modules.product.api.ProductInternalApi;
import atmin.modules.product.api.StockUpdateDto;
import atmin.modules.product.repository.ProcessedEventRepository;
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

import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
@RequiredArgsConstructor
@Slf4j
public class ProductSagaConsumer {

    private static final long SEND_TIMEOUT_SECONDS = 5L;

    private final ProductInternalApi productInternalApi;
    private final ProcessedEventRepository processedEventRepository;
    private final KafkaTemplate<String, Object> kafkaTemplate;

    @RetryableTopic(
            attempts = "3",
            backOff = @BackOff(delay = 1000, multiplier = 2.0),
            dltStrategy = DltStrategy.FAIL_ON_ERROR
    )
    @KafkaListener(topics = "stock-reserve-topic", groupId = "product-service-group")
    @Transactional
    public void handleStockReserveCommand(StockReserveCommand command) {
        if (!processedEventRepository.tryAcquire("stock-reserve:" + command.sagaId())) {
            log.info("[Saga {}] Bỏ qua StockReserveCommand trùng lặp cho order {}", command.sagaId(), command.orderId());
            return;
        }
        log.info("[Saga {}] Received StockReserveCommand for order {}", command.sagaId(), command.orderId());
        try {
            List<StockUpdateDto> stockUpdates = command.items().stream()
                    .map(item -> new StockUpdateDto(item.productId(), item.variant(), item.quantity()))
                    .toList();

            productInternalApi.reduceStockBatch(stockUpdates);

            log.info("[Saga {}] Stock reserved successfully for order {}", command.sagaId(), command.orderId());
            sendSync("stock-reserved-topic", command.sagaId(),
                    new StockReservedEvent(command.sagaId(), command.orderId()));
        } catch (Exception e) {
            log.error("[Saga {}] Stock reservation failed for order {}: {}", command.sagaId(), command.orderId(), e.getMessage());
            sendSync("stock-reservation-failed-topic", command.sagaId(),
                    new StockReservationFailedEvent(command.sagaId(), command.orderId(), e.getMessage()));
        }
    }

    @RetryableTopic(
            attempts = "3",
            backOff = @BackOff(delay = 1000, multiplier = 2.0),
            dltStrategy = DltStrategy.FAIL_ON_ERROR
    )
    @KafkaListener(topics = "stock-rollback-topic", groupId = "product-service-group")
    @Transactional
    public void handleStockRollbackCommand(StockRollbackCommand command) {
        if (!processedEventRepository.tryAcquire("stock-rollback:" + command.sagaId())) {
            log.info("[Saga {}] Bỏ qua StockRollbackCommand trùng lặp cho order {}", command.sagaId(), command.orderId());
            return;
        }
        log.info("[Saga {}] Received StockRollbackCommand (Compensating Transaction) for order {}", command.sagaId(), command.orderId());
        if (command.items() != null) {
            for (StockItemDto item : command.items()) {
                productInternalApi.increaseStock(item.productId(), item.variant(), item.quantity());
            }
        }
        log.info("[Saga {}] Stock rollback completed successfully for order {}", command.sagaId(), command.orderId());
    }

    @DltHandler
    public void handleStockDlt(Object payload, @Header(KafkaHeaders.RECEIVED_TOPIC) String topic) {
        log.error("[DLT] Xử lý Stock Saga message thất bại từ topic {}: {}", topic, payload);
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
