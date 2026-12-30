package atmin.modules.promotion.api;

import atmin.modules.promotion.dto.PromotionDTO;
import atmin.modules.promotion.service.PromotionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

@Service
@RequiredArgsConstructor
public class PromotionInternalApiImpl implements PromotionInternalApi {

    private final PromotionService promotionService;

    @Override
    public PromotionDTO validateVoucher(String code, BigDecimal totalAmount, String userId) {
        return promotionService.validateVoucher(code, totalAmount, userId);
    }

    @Override
    public BigDecimal applyVoucherForOrder(String code, BigDecimal subtotal, String userId, String orderId) {
        return promotionService.applyVoucherForOrder(code, subtotal, userId, orderId);
    }

    @Override
    public void releaseVoucherForOrder(String orderId, String voucherCode, String userId) {
        promotionService.releaseVoucherForOrder(orderId, voucherCode, userId);
    }
}
