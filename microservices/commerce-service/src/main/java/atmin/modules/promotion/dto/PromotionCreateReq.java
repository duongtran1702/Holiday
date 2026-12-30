package atmin.modules.promotion.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class PromotionCreateReq {
    @NotBlank(message = "Mã khuyến mãi không được để trống")
    @Size(max = 50, message = "Mã khuyến mãi tối đa 50 ký tự")
    private String code;

    @DecimalMin(value = "0.01", message = "Phần trăm giảm phải lớn hơn 0")
    @DecimalMax(value = "100.0", message = "Phần trăm giảm tối đa là 100%")
    private Double discountPercentage;

    @DecimalMin(value = "1", message = "Số tiền giảm phải lớn hơn 0")
    private BigDecimal discountAmount;

    @DecimalMin(value = "1", message = "Mức giảm tối đa phải lớn hơn 0")
    private BigDecimal maxDiscountAmount;

    @NotNull(message = "Giá trị đơn tối thiểu không được để trống")
    @DecimalMin(value = "0", message = "Giá trị đơn tối thiểu không được âm")
    private BigDecimal minOrderValue;

    @NotBlank(message = "Loại khuyến mãi không được để trống")
    private String type; // PERCENT, FIXED

    private LocalDateTime startDate;
    private LocalDateTime expiryDate;

    @Min(value = 1, message = "Giới hạn lượt dùng phải lớn hơn 0")
    private Integer usageLimit;

    @Min(value = 1, message = "Giới hạn mỗi người dùng phải lớn hơn 0")
    private Integer perUserLimit;

    @NotBlank(message = "Đối tượng áp dụng không được để trống")
    private String targetType; // CUSTOMER, SPECIFIC_EMAILS, ALL

    private String specificEmails; // comma separated
}
