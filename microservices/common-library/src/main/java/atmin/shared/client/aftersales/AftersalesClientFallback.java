package atmin.shared.client.aftersales;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

@Component
@Slf4j
public class AftersalesClientFallback implements AftersalesClient {

    @Override
    public List<String> getOpenReturnOrders(List<String> orderIds) {
        log.warn("[Circuit Breaker Fallback] Không thể kiểm tra đơn đang đổi trả trên aftersales-service");
        return orderIds != null ? orderIds : Collections.emptyList();
    }

    @Override
    public ReturnStatsDto getReturnStats() {
        log.warn("[Circuit Breaker Fallback] Không thể lấy thống kê đổi trả từ aftersales-service, bật partial=true");
        return ReturnStatsDto.builder()
                .pendingReturnsCount(0L)
                .totalReturnsCount(0L)
                .totalRefundedAmount(BigDecimal.ZERO)
                .degraded(true)
                .build();
    }
}
