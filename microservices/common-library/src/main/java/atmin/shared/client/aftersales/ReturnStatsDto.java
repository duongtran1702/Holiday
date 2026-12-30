package atmin.shared.client.aftersales;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReturnStatsDto {
    private long pendingReturnsCount;
    private long totalReturnsCount;
    private BigDecimal totalRefundedAmount;
    private boolean degraded;
}
