package atmin.modules.promotion.api;

import atmin.modules.promotion.dto.PromotionDTO;

import java.math.BigDecimal;

public interface PromotionInternalApi {
    PromotionDTO validateVoucher(String code, BigDecimal totalAmount, String userId);
    BigDecimal applyVoucherForOrder(String code, BigDecimal subtotal, String userId, String orderId);
    void releaseVoucherForOrder(String orderId, String voucherCode, String userId);
}
