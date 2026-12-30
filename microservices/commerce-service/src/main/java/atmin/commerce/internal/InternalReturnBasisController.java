package atmin.commerce.internal;

import atmin.modules.aftersales.api.ReturnBasisDto;
import atmin.modules.order.api.OrderReportingApi;
import atmin.modules.order.api.OrderReturnBasisData;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/internal/orders")
@RequiredArgsConstructor
public class InternalReturnBasisController {

    private final OrderReportingApi orderReportingApi;

    @GetMapping("/{id}/return-basis")
    public ReturnBasisDto getReturnBasis(@PathVariable String id, @RequestParam("userId") String userId) {
        OrderReturnBasisData basis = orderReportingApi.getReturnBasisData(id, userId);
        return ReturnBasisDto.builder()
                .orderId(basis.getOrderId())
                .orderCode(basis.getOrderCode())
                .userId(basis.getUserId())
                .orderStatus(basis.getOrderStatus())
                .shippingStatus(basis.getShippingStatus())
                .paymentMethod(basis.getPaymentMethod())
                .subtotal(basis.getSubtotal())
                .discountAmount(basis.getDiscountAmount())
                .shippingFee(basis.getShippingFee())
                .totalAmount(basis.getTotalAmount())
                .deliveredAt(basis.getDeliveredAt())
                .items(basis.getItems().stream()
                        .map(i -> ReturnBasisDto.OrderLineBasis.builder()
                                .orderItemId(i.getOrderItemId())
                                .productId(i.getProductId())
                                .productName(i.getProductName())
                                .imageUrl(i.getImageUrl())
                                .selectedSize(i.getSelectedSize())
                                .selectedColor(i.getSelectedColor())
                                .unitPrice(i.getUnitPrice())
                                .purchasedQuantity(i.getPurchasedQuantity())
                                .build())
                        .toList())
                .build();
    }
}
