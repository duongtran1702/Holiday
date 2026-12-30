package atmin.modules.returns.dto;

import atmin.modules.returns.entity.ItemCondition;
import atmin.modules.returns.entity.ReturnItem;
import atmin.modules.returns.entity.ReturnReasonCode;
import atmin.modules.returns.entity.ReturnRequest;
import atmin.modules.returns.entity.ReturnStatus;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class ReturnResponse {
    private String id;
    private String orderId;
    private Long orderCode;
    private String userId;
    private ReturnStatus status;
    private String resolution;
    private ReturnReasonCode reasonCode;
    private String note;
    private BigDecimal refundAmount;
    private String maskedRefundBankInfo;
    private String rejectionReason;
    private List<String> photoUrls;
    private List<ReturnItemDto> items;
    private LocalDateTime createdAt;

    @Data
    @Builder
    public static class ReturnItemDto {
        private String id;
        private String orderItemId;
        private String productId;
        private String productName;
        private String imageUrl;
        private String selectedSize;
        private String selectedColor;
        private BigDecimal unitPrice;
        private BigDecimal discountShare;
        private Integer quantity;
        private ItemCondition condition;
    }

    public static ReturnResponse from(ReturnRequest req, List<ReturnItem> items) {
        return from(req, items, null);
    }

    public static ReturnResponse from(ReturnRequest req, List<ReturnItem> items, String maskedRefundBankInfo) {
        return ReturnResponse.builder()
                .id(req.getId())
                .orderId(req.getOrderId())
                .orderCode(req.getOrderCode())
                .userId(req.getUserId())
                .status(req.getStatus())
                .resolution(req.getResolution())
                .reasonCode(req.getReasonCode())
                .note(req.getNote())
                .refundAmount(req.getRefundAmount())
                .maskedRefundBankInfo(maskedRefundBankInfo)
                .rejectionReason(req.getRejectionReason())
                .photoUrls(req.getPhotoUrls() != null ? List.copyOf(req.getPhotoUrls()) : List.of())
                .items(items.stream()
                        .map(i -> ReturnItemDto.builder()
                                .id(i.getId())
                                .orderItemId(i.getOrderItemId())
                                .productId(i.getProductId())
                                .productName(i.getProductName())
                                .imageUrl(i.getImageUrl())
                                .selectedSize(i.getSelectedSize())
                                .selectedColor(i.getSelectedColor())
                                .unitPrice(i.getUnitPrice())
                                .discountShare(i.getDiscountShare())
                                .quantity(i.getQuantity())
                                .condition(i.getCondition())
                                .build())
                        .toList())
                .createdAt(req.getCreatedAt())
                .build();
    }
}
